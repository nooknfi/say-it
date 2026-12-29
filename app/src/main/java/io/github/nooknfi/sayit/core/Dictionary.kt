package io.github.nooknfi.sayit.core

/**
 * A built-in spell checker for one language, so spelling works on every phone and offline.
 * [words] come most common first, which is how likely corrections are ranked.
 */
class Dictionary(private val lang: String, words: Sequence<String>) {
    private val rank = HashMap<String, Int>(200_000).apply { words.forEach { if (it.isNotEmpty()) putIfAbsent(it, size) } }
    private val letters = LETTERS.getValue(lang)
    private val cache = HashMap<String, List<String>>()

    fun check(text: String): List<Typo> = WORD.findAll(text).mapNotNull { m ->
        val word = m.value
        if (skip(text, m.range.first, word) || known(normal(word))) null
        else Typo(m.range.first, m.range.last + 1, word, suggest(word))
    }.toList()

    private fun normal(word: String): String {
        val w = word.lowercase().replace('’', '\'')
        return if (lang == "ru") w.replace('ё', 'е') else w
    }

    private fun skip(text: String, start: Int, word: String): Boolean {
        val end = start + word.length
        // Parts of web and email addresses, handles, and codes such as A4 or 3pm.
        val before = text.getOrNull(start - 1)
        val after = text.getOrNull(end)
        if (before != null && (before.isDigit() || before in "@#/_.")) return true
        if (after != null && (after.isDigit() || after in "@/_" || (after == '.' && text.getOrNull(end + 1)?.isLetter() == true))) return true
        if (word.length < 2 || (word.length > 1 && word == word.uppercase())) return true
        // Another alphabet, or a likely name: capitalized in the middle of a sentence.
        if (normal(word).none { it in letters }) return true
        if (lang == "de" || !word.first().isUpperCase()) return false
        val previous = text.substring(0, start).trimEnd().lastOrNull()
        return previous != null && previous !in ".!?¿¡\n:\"“"
    }

    private fun known(w: String): Boolean {
        if (lang == "en" && w in EN_FIXES) return false
        if (w in rank) return true
        return when (lang) {
            "en" -> (w.endsWith("'s") || w.endsWith("s'")) && w.dropLast(if (w.endsWith("'s")) 2 else 1) in rank
            // l'eau, dell'acqua, geht's
            "fr", "it", "de" -> ('\'' in w && w.split('\'').all { it.length <= 2 || it in rank || it in ELISIONS }) ||
                (lang == "de" && compound(w))
            // dámelo, comprármelo: a verb with pronouns attached
            "es" -> PRONOUNS.any { p -> w.endsWith(p) && w.dropLast(p.length).let { v -> v in rank || plain(v) in rank } }
            else -> false
        }
    }

    private fun compound(w: String) = (4..w.length - 4).any { i ->
        (rank[w.take(i)] ?: Int.MAX_VALUE) < 30_000 && (rank[w.drop(i)] ?: Int.MAX_VALUE) < 30_000
    }

    fun suggest(word: String): List<String> {
        val w = normal(word)
        val found = cache.getOrPut(w) {
            EN_FIXES[w]?.takeIf { lang == "en" }?.let { return@getOrPut listOf(it) }
            val near = LinkedHashSet<String>()
            val once = edits(w)
            once.filterTo(near) { it != w && it in rank }
            val best = near.sortedByDescending { score(w, it) }
            if (best.size >= MAX || w.length !in 4..16) return@getOrPut best.take(MAX)
            val far = HashSet<String>()
            for (e in once) forEachEdit(e) { if (it !in near && it != w && it in rank) far += it }
            (best + far.sortedByDescending { score(w, it) }).take(MAX)
        }
        return if (word.first().isUpperCase()) found.map { it.replaceFirstChar(Char::titlecase) } else found
    }

    /** Common words first, favoring the slips people actually make. */
    private fun score(typed: String, candidate: String): Double {
        var s = 1.0 / (rank.getValue(candidate) + 20)
        if (plain(candidate) == plain(typed)) s *= 200
        if (squeeze(candidate) == squeeze(typed)) s *= 20
        if (candidate.first() == typed.first()) s *= 4
        return s
    }

    private fun squeeze(w: String) = w.filterIndexed { i, c -> i == 0 || w[i - 1] != c }

    private fun edits(w: String) = HashSet<String>().also { all -> forEachEdit(w) { all += it } }

    private inline fun forEachEdit(w: String, each: (String) -> Unit) {
        for (i in 0..w.length) {
            val a = w.substring(0, i)
            val b = w.substring(i)
            if (b.isNotEmpty()) each(a + b.substring(1))
            if (b.length > 1) each(a + b[1] + b[0] + b.substring(2))
            for (c in letters) {
                if (b.isNotEmpty()) each(a + c + b.substring(1))
                each(a + c + b)
            }
        }
    }

    companion object {
        private const val MAX = 4
        private val WORD = Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*")
        private val LETTERS = mapOf(
            "en" to "abcdefghijklmnopqrstuvwxyz'",
            "es" to "abcdefghijklmnopqrstuvwxyzáéíóúüñ",
            "fr" to "abcdefghijklmnopqrstuvwxyzàâæçéèêëîïôœùûüÿ'",
            "de" to "abcdefghijklmnopqrstuvwxyzäöüß",
            "it" to "abcdefghijklmnopqrstuvwxyzàèéìòù'",
            "ru" to "абвгдежзийклмнопрстуфхцчшщъыьэюя",
        )
        val languages: Set<String> = LETTERS.keys

        private val PRONOUNS = listOf("los", "las", "les", "nos", "lo", "la", "le", "me", "te", "se")
        private val ELISIONS = setOf("qu", "jusqu", "lorsqu", "puisqu", "quelqu", "presqu", "aujourd", "dell", "nell", "sull", "dall", "all", "quell", "un", "cos", "dov", "com", "quant", "sant", "bell")
        private const val ACCENTED = "áàâäéèêëíìîïóòôöúùûüÿñç"
        private const val PLAIN = "aaaaeeeeiiiioooouuuuync"
        private fun plain(w: String) = buildString {
            for (c in w) {
                val i = ACCENTED.indexOf(c)
                if (i >= 0) append(PLAIN[i]) else if (c != '\'') append(c)
            }
        }

        /** Slips with one obvious fix, some of which are rare words in their own right. */
        private val EN_FIXES = mapOf(
            "alot" to "a lot", "im" to "I'm", "ive" to "I've", "cant" to "can't", "wont" to "won't", "dont" to "don't",
            "didnt" to "didn't", "doesnt" to "doesn't", "isnt" to "isn't", "arent" to "aren't", "wasnt" to "wasn't",
            "werent" to "weren't", "couldnt" to "couldn't", "wouldnt" to "wouldn't", "shouldnt" to "shouldn't",
            "havent" to "haven't", "hasnt" to "hasn't", "thats" to "that's", "whats" to "what's", "youre" to "you're",
            "theyre" to "they're", "youve" to "you've", "teh" to "the", "infront" to "in front", "aswell" to "as well", "basicly" to "basically",
        )
    }
}
