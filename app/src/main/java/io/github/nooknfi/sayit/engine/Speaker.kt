package io.github.nooknfi.sayit.engine

import android.content.Context
import android.os.Bundle
import android.util.Log
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Languages
import io.github.nooknfi.sayit.core.Pitch
import io.github.nooknfi.sayit.core.RawVoice
import io.github.nooknfi.sayit.core.SayVoice
import io.github.nooknfi.sayit.core.TextChunks
import io.github.nooknfi.sayit.core.VoicePlanner
import io.github.nooknfi.sayit.core.Wav
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class NoVoiceException(val lang: Lang) : Exception("No voice for ${lang.name}")

/** One text-to-speech connection whose calls can be awaited. */
private class Tts(context: Context) {
    private val started = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val counter = AtomicInteger()
    val engine: TextToSpeech = TextToSpeech(context) { started.complete(it == TextToSpeech.SUCCESS) }

    suspend fun ready(): Boolean {
        val ok = withTimeoutOrNull(15_000) { started.await() } ?: false
        if (ok) engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) { pending.remove(id)?.complete(true) }
            override fun onStop(id: String, interrupted: Boolean) { pending.remove(id)?.complete(false) }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) { pending.remove(id)?.complete(false) }
            override fun onError(id: String, code: Int) { pending.remove(id)?.complete(false) }
        })
        return ok
    }

    suspend fun run(call: (String) -> Int): Boolean {
        val id = "u${counter.incrementAndGet()}"
        val done = CompletableDeferred<Boolean>()
        pending[id] = done
        if (call(id) != TextToSpeech.SUCCESS) {
            pending.remove(id)
            return false
        }
        return done.await()
    }

    fun stop() {
        engine.stop()
        pending.keys.toList().forEach { pending.remove(it)?.complete(false) }
    }
}

class Speaker(private val context: Context) {
    private val prefs = context.getSharedPreferences("voice_low_pitch", Context.MODE_PRIVATE)
    private val main = Tts(context)

    // A second connection measures voices quietly, without holding up speech.
    private val measuring = Tts(context)
    private val measureLock = Mutex()

    private fun rawVoices(tts: TextToSpeech, lang: Lang): List<RawVoice> =
        runCatching { tts.voices }.getOrNull().orEmpty()
            .filter { Languages.fromAnyCode(it.locale.toLanguageTag())?.code == lang.code }
            .filterNot { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty() }
            .map { RawVoice(it.name, it.locale.country, it.quality, it.isNetworkConnectionRequired) }

    /** All voices offered for [lang]. The first call per language takes a few seconds to measure them. */
    suspend fun voices(lang: Lang): List<SayVoice> = measureLock.withLock {
        if (!measuring.ready()) return emptyList()
        withContext(Dispatchers.IO) {
            val country = Locale.forLanguageTag(lang.tag).country
            val candidates = VoicePlanner.candidates(rawVoices(measuring.engine, lang), country)
            VoicePlanner.plan(candidates, candidates.associate { it.name to pitchOf(it.name) })
        }
    }

    private suspend fun pitchOf(voice: String): Double? {
        val saved = prefs.getFloat(voice, -1f)
        if (saved > 0) return saved.toDouble()
        val match = measuring.engine.voices?.firstOrNull { it.name == voice } ?: return null
        measuring.engine.voice = match
        val file = File(context.cacheDir, "measure.wav")
        val ok = withTimeoutOrNull(10_000) {
            measuring.run { id -> measuring.engine.synthesizeToFile("1, 2, 3, 4, 5, 6, 7, 8.", Bundle(), file, id) }
        } ?: false
        val hz = if (ok) runCatching { Wav.read(file.inputStream())?.let(Pitch::low) }.getOrNull() else null
        Log.d("SayIt", "voice $voice measured ${hz?.toInt()} Hz")
        file.delete()
        if (hz != null) prefs.edit().putFloat(voice, hz.toFloat()).apply()
        return hz
    }

    /** Speaks and returns once finished or stopped. */
    suspend fun speak(text: String, lang: Lang, voice: SayVoice?, rate: Float, pitch: Float) {
        if (!main.ready()) throw IllegalStateException("This phone's text-to-speech isn't available.")
        main.stop()
        val tts = main.engine
        val match = voice?.let { v -> tts.voices?.firstOrNull { it.name == v.engineVoice } }
        if (match != null) {
            tts.voice = match
        } else if (tts.setLanguage(Locale.forLanguageTag(lang.tag)) < TextToSpeech.LANG_AVAILABLE) {
            throw NoVoiceException(lang)
        }
        tts.setSpeechRate(rate)
        tts.setPitch(((if (match != null) voice?.pitch ?: 1f else 1f) * pitch).coerceIn(0.4f, 2.2f))
        for (part in TextChunks.split(text)) {
            if (!main.run { id -> tts.speak(part, TextToSpeech.QUEUE_ADD, null, id) }) return
        }
    }

    fun stop() = main.stop()

    fun close() {
        main.engine.shutdown()
        measuring.engine.shutdown()
    }
}
