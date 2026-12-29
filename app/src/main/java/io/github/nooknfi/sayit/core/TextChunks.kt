package io.github.nooknfi.sayit.core

object TextChunks {
    /** Android refuses very long text in one go, so split it, preferring sentence and word breaks. */
    fun split(text: String, max: Int = 3000): List<String> {
        val out = ArrayList<String>()
        var rest = text.trim()
        while (rest.length > max) {
            val head = rest.substring(0, max)
            val sentence = head.indexOfLast { it in ".!?\n。！？।؟" }
            val cut = when {
                sentence > max / 2 -> sentence + 1
                head.lastIndexOf(' ') > max / 2 -> head.lastIndexOf(' ')
                Character.isHighSurrogate(head.last()) -> max - 1
                else -> max
            }
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }

    /** Speech models emit tags such as [Music] or (applause) for non-speech sound. */
    fun cleanTranscript(text: String): String {
        val t = text.replace(Regex("\\[[^\\]]*]|\\([^)]*\\)|♪"), "").trim()
        return if (t.any { it.isLetterOrDigit() }) t else ""
    }
}
