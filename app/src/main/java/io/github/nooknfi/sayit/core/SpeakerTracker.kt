package io.github.nooknfi.sayit.core

import kotlin.math.sqrt

/** A numeric fingerprint of the voice in one phrase, and how long the phrase was. */
class VoicePrint(val values: FloatArray, val seconds: Float)

/**
 * Tells the people in a conversation apart by voice, numbering them in the order they first speak.
 * Labels are good guesses: thresholds were tuned on recorded conversations of two and three people.
 */
class SpeakerTracker {
    private val people = ArrayList<FloatArray>()

    fun reset() = people.clear()

    /** The person's number from 1, or null when the phrase is too short to be sure. */
    fun identify(print: VoicePrint): Int? {
        val voice = unit(print.values) ?: return null
        val scores = people.map { p -> unit(p)?.let { dot(it, voice) } ?: -1f }
        val best = scores.indices.maxByOrNull { scores[it] } ?: -1
        val score = if (best >= 0) scores[best] else -1f
        return when {
            score >= SAME -> best.also { learn(people[it], voice, print.seconds) } + 1
            print.seconds >= MIN_SECONDS && people.size < MAX_PEOPLE -> {
                people += FloatArray(voice.size).also { learn(it, voice, print.seconds) }
                people.size
            }
            score >= MAYBE -> best + 1
            else -> null
        }
    }

    private fun learn(person: FloatArray, voice: FloatArray, seconds: Float) {
        val weight = seconds.coerceIn(0.2f, 4f)
        for (i in person.indices) person[i] += voice[i] * weight
    }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    private fun unit(v: FloatArray): FloatArray? {
        val n = sqrt(dot(v, v))
        return if (n > 1e-6f && n.isFinite()) FloatArray(v.size) { v[it] / n } else null
    }

    private companion object {
        const val SAME = 0.45f
        const val MAYBE = 0.15f
        const val MIN_SECONDS = 1f
        const val MAX_PEOPLE = 8
    }
}
