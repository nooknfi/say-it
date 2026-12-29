package io.github.nooknfi.sayit

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.github.nooknfi.sayit.core.Gender
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Languages
import io.github.nooknfi.sayit.core.Wav
import io.github.nooknfi.sayit.engine.AutoDetector
import io.github.nooknfi.sayit.engine.HeardListener
import io.github.nooknfi.sayit.engine.SpeechPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AppTest {
    @get:Rule(order = 0) val mic: GrantPermissionRule = GrantPermissionRule.grant(android.Manifest.permission.RECORD_AUDIO)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()

    private val ins = InstrumentationRegistry.getInstrumentation()
    private val state get() = ui.activity.vm.state.value

    private fun shot(name: String) {
        ui.waitForIdle()
        Thread.sleep(800)
        ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("screencap -p /sdcard/Download/$name.png")).use { it.readBytes() }
    }

    private fun until(seconds: Int, what: String, ok: () -> Boolean) = try {
        ui.waitUntil(seconds * 1000L) { ok() }
    } catch (e: Throwable) {
        shot("failed")
        throw AssertionError("Timed out: $what. State: $state", e)
    }

    @Test fun speaksTypedTextInTenOrMoreVoices() {
        until(120, "voices") { state.voices["en"]?.isNotEmpty() == true }
        val voices = state.voices["en"]!!
        voices.forEach { Log.i("SayItTest", "voice $it") }
        assertTrue(voices.count { it.gender == Gender.FEMALE } >= 5)
        assertTrue(voices.count { it.gender == Gender.MALE } >= 5)
        ui.onNodeWithTag("input").performTextInput("Hello! Could I get a coffee, please?")
        shot("1-speak")
        for (v in listOf(voices.first(), voices.last())) {
            ui.runOnUiThread { ui.activity.vm.chooseVoice(v) }
            ui.onNodeWithTag("say").performClick()
            until(20, "speech starts") { state.speaking }
            until(60, "speech ends") { !state.speaking }
            assertEquals(null, state.message)
        }
    }

    /** Saves each engine voice so its measured gender can be checked by ear. */
    @Test fun recordsVoices() {
        val ready = java.util.concurrent.CountDownLatch(1)
        val tts = android.speech.tts.TextToSpeech(ui.activity) { ready.countDown() }
        assertTrue(ready.await(30, TimeUnit.SECONDS))
        Thread.sleep(2000)
        for (v in tts.voices.filter { it.name.startsWith("en-us") && it.name.endsWith("-local") }) {
            val f = java.io.File(ui.activity.cacheDir, "${v.name}.wav")
            tts.voice = v
            tts.synthesizeToFile("1, 2, 3, 4, 5, 6, 7, 8.", android.os.Bundle(), f, v.name)
            for (i in 0 until 50) { Thread.sleep(200); if (!tts.isSpeaking && f.length() > 1000) break }
            Thread.sleep(500)
            Log.i("SayItTest", "raw ${v.name} ${io.github.nooknfi.sayit.core.Pitch.median(Wav.read(f.inputStream())!!)} Hz ${f.length()} bytes")
            ui.activity.contentResolver.openOutputStream(
                ui.activity.contentResolver.insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    android.content.ContentValues().apply { put("_display_name", f.name); put("mime_type", "audio/x-wav") },
                )!!,
            )!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        }
        tts.shutdown()
    }

    @Test fun translatesTypedText() {
        ui.runOnUiThread { ui.activity.vm.setSpeakLang(Languages.get("es")); ui.activity.vm.setText("Where is the train station?") }
        ui.onNodeWithTag("say").performClick()
        until(180, "translation") { state.spokenTranslation.isNotEmpty() }
        assertTrue(state.spokenTranslation, state.spokenTranslation.lowercase().contains("tren"))
        shot("2-speak-spanish")
        ui.runOnUiThread { ui.activity.vm.stopSpeaking(); ui.activity.vm.setSpeakLang(Languages.english) }
    }

    @Test fun detectsLanguageAndTranslates() {
        ui.runOnUiThread { ui.activity.vm.setSpeakAloud(false) }
        ui.onNodeWithTag("tab_TRANSLATE").performClick()
        shot("3-translate-empty")
        ui.onNodeWithTag("auto").performClick()
        ui.onNodeWithText("Download auto-detect?").assertExists()
        shot("4-auto-detect-offer")
        ui.runOnUiThread { ui.activity.vm.downloadPack() }
        until(400, "speech pack") { state.pack == PackState.Ready }

        val pack = SpeechPack(ui.activity)
        val finals = LinkedBlockingQueue<Pair<String, Lang?>>()
        var partials = 0
        val detector = AutoDetector(pack, object : HeardListener {
            override fun onPartial(text: String, lang: Lang?) { partials++; Log.i("SayItTest", "partial ${lang?.code} $text") }
            override fun onFinal(text: String, lang: Lang?) { finals += text to lang }
            override fun onFailed(message: String, languageUnsupported: Boolean) { finals += message to null }
        })
        for (code in listOf("es", "fr", "vi")) {
            val pcm = Wav.read(ins.context.assets.open("$code.wav"))!!
            val t0 = System.currentTimeMillis()
            for (i in 0 until pcm.samples.size / AutoDetector.WINDOW) {
                detector.feed(pcm.samples.copyOfRange(i * AutoDetector.WINDOW, (i + 1) * AutoDetector.WINDOW))
                // Play it at the speed of real speech.
                val due = t0 + (i + 1) * AutoDetector.WINDOW * 1000L / AutoDetector.RATE
                Thread.sleep((due - System.currentTimeMillis()).coerceAtLeast(0))
            }
            detector.flush()
            val said = System.currentTimeMillis()
            val heard = finals.poll(60, TimeUnit.SECONDS) ?: throw AssertionError("nothing heard for $code")
            Log.i("SayItTest", "final $code -> ${heard.second?.code} ${heard.first} after ${System.currentTimeMillis() - said} ms")
            assertEquals(code, heard.second?.code)
            val before = state.lines.size
            ui.runOnUiThread { ui.activity.vm.finishPhrase(heard.first, heard.second, Mode.AUTO) }
            until(180, "translation of $code") { state.lines.size > before && state.lines.last().let { it.translation != null || it.error != null } }
            Log.i("SayItTest", "translated ${state.lines.last()}")
            assertEquals(null, state.lines.last().error)
            assertEquals(code, state.theirLang.code)
        }
        detector.close()
        assertTrue("running captions appeared", partials > 0)
        shot("5-translate")

        // The real microphone path: starts, stays up, and stops.
        ui.onNodeWithTag("auto").performClick()
        until(60, "microphone") { state.mode == Mode.AUTO && !state.starting }
        shot("6-listening")
        ui.onNodeWithTag("stop").performClick()
        until(10, "stopped") { state.mode == Mode.OFF }
        assertEquals(null, state.message?.takeIf { it.text.startsWith("Couldn't") })
    }

    @Test fun managesLanguages() {
        ui.onNodeWithTag("tab_LANGUAGES").performClick()
        shot("7-languages")
        ui.runOnUiThread { ui.activity.vm.download(listOf(Languages.get("de"))) }
        until(180, "German") { "de" in state.downloaded }
        ui.runOnUiThread { ui.activity.vm.delete(Languages.get("de")) }
        until(20, "German removed") { "de" !in state.downloaded }
    }
}
