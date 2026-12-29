package io.github.nooknfi.sayit.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Languages
import io.github.nooknfi.sayit.core.TextChunks
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** Callbacks always arrive on the main thread. [lang] is null when the listener could not tell. */
interface HeardListener {
    fun onPartial(text: String, lang: Lang?)
    fun onFinal(text: String, lang: Lang?)
    fun onLevel(level: Float) {}
    fun onFailed(message: String, languageUnsupported: Boolean = false)
}

interface Listener {
    /** While true, sound is ignored, so the app doesn't translate its own voice. */
    var muted: Boolean
    fun stop()
}

/**
 * Splits live sound into phrases and transcribes them with Whisper, which also names the language.
 * While someone is still talking it re-reads the phrase so far, giving running captions.
 */
class AutoDetector(pack: SpeechPack, private val out: HeardListener) {
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val queued = AtomicInteger()

    private val recognizer = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(encoder = pack.encoder, decoder = pack.decoder, language = "", task = "transcribe"),
                tokens = pack.tokens,
                modelType = "whisper",
                numThreads = Runtime.getRuntime().availableProcessors().div(2).coerceIn(1, 4),
            ),
        ),
    )
    private val vad = Vad(
        config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = pack.vad, threshold = 0.5f, minSilenceDuration = 0.45f,
                minSpeechDuration = 0.25f, windowSize = WINDOW, maxSpeechDuration = 12f,
            ),
            sampleRate = RATE,
        ),
    )

    private val phrase = ArrayDeque<FloatArray>()
    private var sincePartial = 0

    /** Feed exactly [WINDOW] samples at a time, always from the same thread. */
    fun feed(window: FloatArray) {
        vad.acceptWaveform(window)
        phrase.addLast(window)
        if (drain()) return
        if (vad.isSpeechDetected()) {
            sincePartial += window.size
            if (sincePartial >= RATE * 1.2 && queued.get() == 0) {
                sincePartial = 0
                decode(join(), final = false)
            }
        } else {
            sincePartial = 0
            while (phrase.size > PRE_ROLL) phrase.removeFirst()
        }
    }

    fun flush() {
        vad.flush()
        drain()
    }

    fun reset() {
        vad.reset()
        vad.clear()
        phrase.clear()
        sincePartial = 0
    }

    /**
     * The voice detector only says when a phrase has ended. Its own cut trims quiet word endings,
     * which loses words and confuses language detection, so transcribe our copy with its pauses intact.
     */
    private fun drain(): Boolean {
        if (vad.empty()) return false
        while (!vad.empty()) vad.pop()
        decode(join(), final = true)
        phrase.clear()
        sincePartial = 0
        return true
    }

    private fun join(): FloatArray {
        val all = FloatArray(phrase.sumOf { it.size })
        var at = 0
        for (p in phrase) { p.copyInto(all, at); at += p.size }
        return all
    }

    private fun decode(samples: FloatArray, final: Boolean) {
        queued.incrementAndGet()
        worker.execute {
            try {
                // A finished phrase is waiting, so running captions can be skipped.
                if (!final && queued.get() > 1) return@execute
                val stream = recognizer.createStream()
                val (text, lang) = try {
                    stream.acceptWaveform(samples, RATE)
                    recognizer.decode(stream)
                    val r = recognizer.getResult(stream)
                    TextChunks.cleanTranscript(r.text) to Languages.fromAnyCode(r.lang.filter { it.isLetter() || it == '-' })
                } finally {
                    stream.release()
                }
                ui.post {
                    if (final) out.onFinal(text, lang) else if (text.isNotEmpty()) out.onPartial(text, lang)
                }
            } catch (e: Exception) {
                ui.post { out.onFailed("Auto-detect stopped working: ${e.message}") }
            } finally {
                queued.decrementAndGet()
            }
        }
    }

    /** Call after the last [feed]. Phrases already heard are still delivered. */
    fun close() {
        vad.release()
        worker.execute { recognizer.release() }
        worker.shutdown()
    }

    companion object {
        const val RATE = 16_000
        const val WINDOW = 512
        private const val PRE_ROLL = 16
    }
}

/** Runs [AutoDetector] on the microphone. */
class AutoListener(pack: SpeechPack, private val out: HeardListener, onReady: () -> Unit) : Listener {
    private val ui = Handler(Looper.getMainLooper())
    @Volatile override var muted = false
    @Volatile private var running = true

    init {
        thread(name = "say-it-mic") { capture(pack, onReady) }
    }

    @SuppressLint("MissingPermission") // MainActivity asks before starting.
    private fun capture(pack: SpeechPack, onReady: () -> Unit) {
        var detector: AutoDetector? = null
        var mic: AudioRecord? = null
        try {
            detector = AutoDetector(pack, object : HeardListener by out {
                override fun onPartial(text: String, lang: Lang?) { if (running) out.onPartial(text, lang) }
                override fun onFailed(message: String, languageUnsupported: Boolean) { if (running) out.onFailed(message) }
            })
            val min = AudioRecord.getMinBufferSize(AutoDetector.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            mic = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, AutoDetector.RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, AutoDetector.RATE * 2),
            )
            check(mic.state == AudioRecord.STATE_INITIALIZED) { "the microphone is busy" }
            mic.startRecording()
            ui.post { if (running) onReady() }
            val buf = ShortArray(AutoDetector.WINDOW)
            var wasMuted = false
            var tick = 0
            while (running) {
                var n = 0
                while (n < buf.size && running) {
                    val r = mic.read(buf, n, buf.size - n)
                    check(r >= 0) { "the microphone stopped" }
                    n += r
                }
                if (!running) break
                if (muted) { wasMuted = true; continue }
                if (wasMuted) { detector.reset(); wasMuted = false }
                val window = FloatArray(buf.size) { buf[it] / 32768f }
                detector.feed(window)
                if (++tick % 3 == 0) {
                    val level = (sqrt(window.sumOf { (it * it).toDouble() } / window.size) * 8).toFloat().coerceIn(0f, 1f)
                    ui.post { if (running) out.onLevel(level) }
                }
            }
            // Stopped mid-sentence: translate what was said so far.
            if (!muted) detector.flush()
        } catch (e: Throwable) {
            ui.post { if (running) out.onFailed("Couldn't listen: ${e.message}") }
        } finally {
            mic?.runCatching { stop() }
            mic?.release()
            detector?.close()
        }
    }

    override fun stop() { running = false }
}

/** Android's own speech recognition, for when the language is already known. Restarts after each phrase. */
class KnownLanguageListener(private val context: Context, private val lang: Lang, private val out: HeardListener) : Listener, RecognitionListener {
    private val ui = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var running = true
    private var failures = 0
    private var unfinished = ""
    override var muted = false
        set(value) {
            if (field == value) return
            field = value
            if (value) { unfinished = ""; ui.removeCallbacksAndMessages(null); recognizer?.cancel() } else restart(150)
        }

    init { begin() }

    private fun begin() {
        if (!running || muted) return
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(this)
            recognizer = it
        }
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.tag)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName),
        )
    }

    private fun restart(delay: Long) { ui.postDelayed(::begin, delay) }

    override fun stop() {
        running = false
        ui.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        // Stopped mid-sentence: translate what was said so far.
        if (unfinished.isNotBlank()) out.onFinal(unfinished, lang)
        unfinished = ""
    }

    private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    override fun onPartialResults(b: Bundle?) { best(b).let { if (running && !muted && it.isNotBlank()) { unfinished = it; out.onPartial(it, lang) } } }

    override fun onResults(b: Bundle?) {
        if (!running) return
        failures = 0
        unfinished = ""
        best(b).let { if (!muted && it.isNotBlank()) out.onFinal(it, lang) }
        restart(50)
    }

    override fun onError(error: Int) {
        if (!running || muted) return
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restart(100)
            ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE ->
                out.onFailed("This phone's speech recognition doesn't have ${lang.name}.", languageUnsupported = true)
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                out.onFailed("No internet connection for ${lang.name} speech. Auto-detect works offline.")
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> out.onFailed("Say it needs permission to use the microphone.")
            else -> if (++failures > 4) out.onFailed("Speech recognition isn't responding. Please try again.") else {
                recognizer?.destroy()
                recognizer = null
                restart(400)
            }
        }
    }

    override fun onRmsChanged(db: Float) = out.onLevel(((db + 2) / 12).coerceIn(0f, 1f))
    override fun onReadyForSpeech(p: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(t: Int, p: Bundle?) {}

    private companion object {
        // Named constants only exist from Android 12.
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
