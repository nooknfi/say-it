package io.github.nooknfi.sayit.core

/** A word that looks misspelled, where it is in the text, and what it might be instead. */
data class Typo(val start: Int, val end: Int, val word: String, val suggestions: List<String>)

object Typos {
    /** After an edit, keeps only the marks in the part that didn't change, so they never point at the wrong letters. */
    fun keep(typos: List<Typo>, before: String, after: String): List<Typo> {
        val same = before.commonPrefixWith(after).length
        return typos.filter { it.end < same || (it.end == same && after.getOrNull(same)?.isLetterOrDigit() != true) }
    }

    /** Leaves out the word at the very end, which is probably still being typed. */
    fun finished(typos: List<Typo>, text: String) = typos.filter { it.end < text.length }

    fun fix(text: String, typo: Typo, with: String): String =
        if (typo.end <= text.length && text.substring(typo.start, typo.end) == typo.word) {
            text.replaceRange(typo.start, typo.end, with)
        } else {
            text
        }
}
