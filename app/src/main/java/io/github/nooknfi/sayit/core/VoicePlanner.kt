package io.github.nooknfi.sayit.core

import java.util.Locale

enum class Gender { FEMALE, MALE }

data class RawVoice(
    val name: String,
    val country: String,
    val quality: Int,
    val network: Boolean,
)

/** A voice the user can pick: a real phone voice, sometimes with its pitch adjusted. */
data class SayVoice(
    val id: String,
    val label: String,
    val gender: Gender,
    val engineVoice: String,
    val pitch: Float,
    val natural: Boolean,
    val accent: String,
)

/**
 * Turns whatever voices a phone has into a list with at least [MIN_PER_GENDER] female and
 * [MIN_PER_GENDER] male choices. Android does not report a voice's gender, so it is judged from the
 * measured pitch. Real voices come first; pitch-adjusted ones only fill the gaps.
 */
object VoicePlanner {
    const val MIN_PER_GENDER = 6
    const val MAX_CANDIDATES = 16
    private const val SPLIT_HZ = 160.0

    private val femaleNames = listOf("Ava", "Grace", "Maya", "Emma", "Lily", "Zoe", "Nora", "Ruby", "Clara", "Ivy", "Hazel", "June", "Stella", "Rose", "Violet", "Pearl")
    private val maleNames = listOf("Leo", "Jack", "Owen", "Miles", "Henry", "Max", "Eli", "Theo", "Oscar", "Felix", "Hugo", "Dean", "Cole", "Reid", "Grant", "Wade")
    private val shifts = listOf(0.90f, 1.10f, 0.82f, 1.20f, 0.95f, 1.05f, 0.76f, 1.28f)

    /** Drops duplicates and generic aliases, and puts the preferred country and best quality first. */
    fun candidates(raw: List<RawVoice>, preferredCountry: String): List<RawVoice> {
        val unique = raw.groupBy { it.name.removeSuffix("-local").removeSuffix("-network") }
            .map { (_, same) -> same.minBy { if (it.network) 1 else 0 } }
        val specific = unique.filterNot { it.name.endsWith("-language") }
        val offline = specific.ifEmpty { unique }.let { v -> v.filterNot { it.network }.ifEmpty { v } }
        return offline.sortedWith(
            compareBy({ !it.country.equals(preferredCountry, true) }, { -it.quality }, { it.name }),
        ).take(MAX_CANDIDATES)
    }

    fun plan(voices: List<RawVoice>, hz: Map<String, Double?>): List<SayVoice> {
        if (voices.isEmpty()) return emptyList()
        return Gender.entries.flatMap { gender -> planGender(voices, hz, gender) }
    }

    private fun planGender(voices: List<RawVoice>, hz: Map<String, Double?>, gender: Gender): List<SayVoice> {
        val real = voices.filter { v -> hz[v.name]?.let { genderOf(it) } == gender }
        val slots = real.map { Triple(it, 1f, true) }.toMutableList()
        val bases: List<Pair<RawVoice, Float>> = if (real.isNotEmpty()) {
            real.map { it to 1f }
        } else {
            val target = if (gender == Gender.FEMALE) 210.0 else 112.0
            voices.map { v ->
                val from = hz[v.name] ?: if (gender == Gender.FEMALE) 120.0 else 200.0
                v to (target / from).coerceIn(0.5, 1.8).toFloat()
            }
        }
        val fill = (if (real.isEmpty()) listOf(1f) + shifts else shifts)
        for (s in fill) for ((v, base) in bases) {
            if (slots.size < MIN_PER_GENDER) slots += Triple(v, base * s, false)
        }
        val names = if (gender == Gender.FEMALE) femaleNames else maleNames
        return slots.mapIndexed { i, (v, pitch, natural) ->
            SayVoice(
                id = "${v.name}|${"%.2f".format(Locale.US, pitch)}",
                label = names.getOrElse(i) { "Voice ${i + 1}" },
                gender = gender,
                engineVoice = v.name,
                pitch = pitch,
                natural = natural,
                accent = v.country.uppercase().takeIf { it.length == 2 }
                    ?.let { Locale("", it).getDisplayCountry(Locale.ENGLISH) } ?: "",
            )
        }
    }

    fun genderOf(hz: Double) = if (hz >= SPLIT_HZ) Gender.FEMALE else Gender.MALE
}
