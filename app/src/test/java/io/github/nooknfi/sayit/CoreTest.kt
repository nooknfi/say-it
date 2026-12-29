package io.github.nooknfi.sayit

import io.github.nooknfi.sayit.core.Gender
import io.github.nooknfi.sayit.core.Languages
import io.github.nooknfi.sayit.core.Pcm
import io.github.nooknfi.sayit.core.Pitch
import io.github.nooknfi.sayit.core.RawVoice
import io.github.nooknfi.sayit.core.SpeakerTracker
import io.github.nooknfi.sayit.core.TextChunks
import io.github.nooknfi.sayit.core.VoicePrint
import io.github.nooknfi.sayit.core.Typo
import io.github.nooknfi.sayit.core.Typos
import io.github.nooknfi.sayit.core.VoicePlanner
import io.github.nooknfi.sayit.core.Wav
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class CoreTest {
    private fun voice(name: String, country: String = "US", network: Boolean = false) = RawVoice(name, country, 400, network)

    /** A buzzy tone with overtones, like a voice. */
    private fun tone(hz: Double, rate: Int = 24000) = Pcm(
        FloatArray(rate * 2) { i -> (1..6).sumOf { h -> 0.2 / h * sin(2 * PI * hz * h * i / rate) }.toFloat() }, rate,
    )

    @Test fun pitchOfKnownTones() {
        for (hz in listOf(90.0, 120.0, 150.0, 190.0, 220.0, 260.0)) assertEquals(hz, Pitch.low(tone(hz))!!, hz * 0.05)
        assertNull(Pitch.low(Pcm(FloatArray(48000), 24000)))
    }

    @Test fun recordedFemaleVoiceIsFemale() {
        val pcm = Wav.read(javaClass.getResourceAsStream("/en.wav")!!)!!
        assertEquals(16000, pcm.sampleRate)
        assertEquals(Gender.FEMALE, VoicePlanner.genderOf(Pitch.low(pcm)!!))
    }

    @Test fun everyPhoneGetsAtLeastTwelveDistinctVoices() {
        val cases = listOf(
            mapOf("a" to 200.0), mapOf("a" to 110.0), mapOf<String, Double?>("a" to null),
            mapOf("a" to 200.0, "b" to 110.0), (1..20).associate { "v$it" to (90.0 + it * 8) },
        )
        for (hz in cases) {
            val v = VoicePlanner.plan(hz.keys.map { voice(it) }, hz)
            assertTrue(v.count { it.gender == Gender.FEMALE } >= 6)
            assertTrue(v.count { it.gender == Gender.MALE } >= 6)
            assertEquals("duplicate voices for $hz", v.size, v.map { it.id }.toSet().size)
        }
        assertTrue(VoicePlanner.plan(emptyList(), emptyMap()).isEmpty())
    }

    @Test fun offlineCopyWinsAndAliasesGo() {
        val c = VoicePlanner.candidates(
            listOf(voice("en-gb-x-a-local", "GB"), voice("en-us-x-b-network", network = true), voice("en-us-x-b-local"), voice("en-US-language")), "US",
        )
        assertEquals(listOf("en-us-x-b-local", "en-gb-x-a-local"), c.map { it.name })
    }

    @Test fun peopleAreNumberedInOrderAndRecognisedAgain() {
        val t = SpeakerTracker()
        fun say(x: Float, y: Float, z: Float, seconds: Float = 2f) = t.identify(VoicePrint(floatArrayOf(x, y, z), seconds))
        assertEquals(1, say(5f, 0.2f, 0f))
        assertEquals(2, say(0f, 1f, 0.1f))
        assertEquals(1, say(0.9f, 0.3f, 0.1f))
        assertEquals("a quick word still matches", 2, say(0.2f, 1f, 0f, 0.4f))
        assertNull("too short to be someone new", say(0f, 0f, 1f, 0.4f))
        assertEquals(3, say(0f, 0f, 1f))
        assertNull(say(0f, 0f, 0f))
        t.reset()
        assertEquals(1, say(0f, 0f, 1f))
    }

    @Test fun typoMarksFollowTheText() {
        val text = "I recieve teh"
        val a = Typo(2, 9, "recieve", listOf("receive"))
        val b = Typo(10, 13, "teh", listOf("the"))
        assertEquals("I receive teh", Typos.fix(text, a, "receive"))
        assertEquals("stale marks change nothing", "I receive teh", Typos.fix("I receive teh", a, "x"))
        assertEquals(listOf(a), Typos.finished(listOf(a, b), text))
        assertEquals("typing on keeps marks", listOf(a, b), Typos.keep(listOf(a, b), text, "$text "))
        assertEquals("a growing word loses its mark", listOf(a), Typos.keep(listOf(a, b), text, text + "m"))
        assertEquals("edits drop later marks", emptyList<Typo>(), Typos.keep(listOf(a, b), text, "We recieve teh"))
    }

    @Test fun languageCodes() {
        assertEquals("tl", Languages.fromAnyCode("fil-PH")?.code)
        assertEquals("he", Languages.fromAnyCode("iw")?.code)
        assertEquals("zh", Languages.fromAnyCode("zh-Hans-CN")?.code)
        assertNull(Languages.fromAnyCode("xx"))
        assertEquals(Languages.all.size, Languages.all.map { it.code }.toSet().size)
        assertEquals("en", Languages.english.code)
    }

    @Test fun longTextIsSplitWithoutLosingWords() {
        val text = (1..2000).joinToString(" ") { if (it % 9 == 0) "word$it." else "word$it" }
        val parts = TextChunks.split(text, 500)
        assertTrue(parts.all { it.length <= 500 })
        assertEquals(text, parts.joinToString(" "))
        assertEquals(1200, TextChunks.split("字".repeat(1200), 500).sumOf { it.length })
    }

    @Test fun nonSpeechIsDropped() {
        assertEquals("", TextChunks.cleanTranscript(" [Music] (applause) ..."))
        assertEquals("Hola", TextChunks.cleanTranscript("[Music] Hola"))
    }
}
