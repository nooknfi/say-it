package io.github.nooknfi.sayit

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.nooknfi.sayit.core.Gender
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Languages
import io.github.nooknfi.sayit.core.SpeakerTracker
import io.github.nooknfi.sayit.core.VoicePrint
import io.github.nooknfi.sayit.core.Wav
import io.github.nooknfi.sayit.engine.AutoDetector
import io.github.nooknfi.sayit.engine.HeardListener
import io.github.nooknfi.sayit.engine.SpeechPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AppTest {
    @get:Rule(order = 0) val mic: GrantPermissionRule = GrantPermissionRule.grant(android.Manifest.permission.RECORD_AUDIO)
    @get:Rule(order = 1) val scenario = ActivityScenarioRule(MainActivity::class.java)

    private val ins = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(ins)
    private lateinit var activity: MainActivity
    private val vm get() = activity.vm
    private val state get() = vm.state.value

    @Before fun open() {
        scenario.scenario.onActivity { activity = it }
    }

    private fun onMain(f: () -> Unit) = ins.runOnMainSync(f)

    /** Taps the last match, because titles come before buttons. */
    private fun tap(text: String) {
        assertTrue("$text is on screen", device.wait(Until.hasObject(By.text(text)), 15_000))
        device.findObjects(By.text(text)).last().click()
    }

    private fun shot(name: String) {
        Thread.sleep(1500)
        ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("screencap -p /sdcard/Download/$name.png")).use { it.readBytes() }
    }

    private fun until(seconds: Int, what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (!ok()) {
            if (System.currentTimeMillis() > end) {
                shot("failed")
                throw AssertionError("Timed out: $what. State: $state")
            }
            Thread.sleep(20)
        }
    }

    @Test fun speaksTypedTextInTenOrMoreVoices() {
        until(120, "voices") { state.voices["en"]?.isNotEmpty() == true }
        val voices = state.voices["en"]!!
        voices.forEach { Log.i("SayItTest", "voice $it") }
        assertTrue(voices.count { it.gender == Gender.FEMALE } >= 5)
        assertTrue(voices.count { it.gender == Gender.MALE } >= 5)
        // Checked against the voices' measured resonance as well as their pitch.
        for ((name, gender) in mapOf("iol" to Gender.MALE, "tpd" to Gender.MALE, "sfg" to Gender.FEMALE, "tpc" to Gender.FEMALE)) {
            voices.firstOrNull { it.natural && "-$name-" in it.engineVoice }?.let { assertEquals(name, gender, it.gender) }
        }
        device.findObject(By.clazz("android.widget.EditText")).text = "Hello! Could I get a coffee, please?"
        until(10, "typing") { state.text.startsWith("Hello") }
        shot("1-speak")
        for (v in listOf(voices.first(), voices.last())) {
            onMain { vm.chooseVoice(v) }
            tap("Say it")
            until(20, "speech starts") { state.speaking }
            until(60, "speech ends") { !state.speaking }
            assertEquals(null, state.message)
        }
    }

    @Test fun suggestsSpellingFixes() {
        onMain { vm.setSpellCheck(true) }
        device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 15_000)
        device.findObject(By.clazz("android.widget.EditText")).text = "I will recieve the package tomorow"
        until(30, "spelling is checked") { state.typos.size == 2 || state.noSpellCheckFor != null }
        Log.i("SayItTest", "typos ${state.typos} unavailable=${state.noSpellCheckFor}")
        shot("8-spelling")
        assertEquals(null, state.noSpellCheckFor)
        tap("receive")
        until(10, "first word fixed") { state.text == "I will receive the package tomorow" }
        until(10, "second word offered") { state.typos.singleOrNull()?.word == "tomorow" }
        tap("Ignore")
        until(10, "ignored") { state.typos.isEmpty() }
        // Text that gets translated first is checked in the language it's typed in.
        onMain { vm.setSpeakLang(Languages.get("es")); vm.setText("Were is the hospitl ") }
        until(30, "English checked") { state.typos.map { it.word } == listOf("hospitl") }
        onMain { vm.setTranslateFirst(false); vm.setText("Donde esta la estacion ") }
        until(30, "Spanish checked") { state.typos.any { it.suggestions.firstOrNull() == "estación" } }
        shot("9-spelling-spanish")
        onMain { vm.setTranslateFirst(true); vm.setSpeakLang(Languages.english); vm.setText("") }
    }

    @Test fun translatesTypedText() {
        onMain { vm.setSpeakLang(Languages.get("es")); vm.setText("Where is the train station?") }
        tap("Say it")
        until(180, "translation") { state.spokenTranslation.isNotEmpty() }
        assertTrue(state.spokenTranslation, state.spokenTranslation.lowercase().contains("tren"))
        shot("2-speak-spanish")
        onMain { vm.stopSpeaking(); vm.setSpeakLang(Languages.english) }
    }

    @Test fun detectsLanguageAndTranslates() {
        onMain { vm.setSpeakAloud(false) }
        tap("Translate")
        shot("3-translate-empty")
        tap("Auto-detect")
        assertTrue(device.wait(Until.hasObject(By.text("Download auto-detect?")), 10_000))
        shot("4-auto-detect-offer")
        tap("Download")
        until(400, "speech pack") { state.pack == PackState.Ready }

        val pack = SpeechPack(activity)
        val finals = LinkedBlockingQueue<Triple<String, Lang?, VoicePrint?>>()
        val people = SpeakerTracker()
        val persons = ArrayList<Int?>()
        var partials = 0
        val detector = AutoDetector(pack)
        detector.out = object : HeardListener {
            override fun onPartial(text: String, lang: Lang?) { partials++; Log.i("SayItTest", "partial ${lang?.code} $text") }
            override fun onFinal(text: String, lang: Lang?, voice: VoicePrint?) { finals += Triple(text, lang, voice) }
            override fun onFailed(message: String, languageUnsupported: Boolean) { finals += Triple(message, null, null) }
        }
        for (clip in listOf("es", "fr", "es2", "vi", "fr")) {
            val code = clip.take(2)
            val pcm = Wav.read(ins.context.assets.open("$clip.wav"))!!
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
            val person = heard.third?.let(people::identify)
            persons += person
            val before = state.lines.size
            onMain { vm.finishPhrase(heard.first, heard.second, Mode.AUTO, person) }
            until(180, "translation of $code") { state.lines.size > before && state.lines.last().let { it.translation != null || it.error != null } }
            Log.i("SayItTest", "translated ${state.lines.last()}")
            assertEquals(null, state.lines.last().error)
            assertEquals(code, state.theirLang.code)
        }
        detector.close()
        Log.i("SayItTest", "persons $persons")
        assertEquals(listOf<Int?>(1, 2, 1, 3, 2), persons)
        assertTrue("running captions appeared", partials > 0)
        shot("5-translate")

        // The real microphone path: starts, stays up, and stops.
        tap("Auto-detect")
        until(60, "microphone") { state.mode == Mode.AUTO && !state.starting }
        shot("6-listening")

        // Take a turn: it plays in their language even with reading aloud off, then listening resumes.
        tap("Join in")
        until(10, "my turn") { state.join == Join.TALKING }
        shot("6b-join")
        assertEquals(Join.TALKING, state.join)
        val spoken = state.lines.size
        onMain { vm.finishTurn("Nice to meet you both.") }
        until(180, "my turn was translated") { state.lines.size > spoken && state.lines.last().translation != null }
        assertTrue(state.lines.last().mine)
        Log.i("SayItTest", "my turn ${state.lines.last().translation}")
        until(60, "listening again") { state.mode == Mode.AUTO && state.join == Join.NO && !state.starting }
        shot("6c-after-join")
        tap("Stop listening")
        until(10, "stopped") { state.mode == Mode.OFF }
        assertEquals(null, state.message?.takeIf { it.text.startsWith("Couldn't") })
    }

    @Test fun managesLanguages() {
        tap("Languages")
        shot("7-languages")
        onMain { vm.download(listOf(Languages.get("de"))) }
        until(180, "German") { "de" in state.downloaded }
        onMain { vm.delete(Languages.get("de")) }
        until(20, "German removed") { "de" !in state.downloaded }
    }
}
