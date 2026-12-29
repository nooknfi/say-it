package io.github.nooknfi.sayit.engine

import android.content.Context
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Typo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** Finds misspelled words with the phone's own spell checker, usually part of its keyboard. Main thread only. */
class SpellChecker(context: Context) : SpellCheckerSession.SpellCheckerSessionListener {
    private val service = context.getSystemService(TextServicesManager::class.java)
    private val lock = Mutex()
    private var session: SpellCheckerSession? = null
    private var sessionLang: Lang? = null
    private var waiting: CompletableDeferred<Array<out SentenceSuggestionsInfo>>? = null

    /** Misspelled words in [text], or null when this phone can't check [lang]. */
    suspend fun check(text: String, lang: Lang): List<Typo>? = lock.withLock {
        if (sessionLang != lang || session?.isSessionDisconnected != false) {
            session?.close()
            session = service?.newSpellCheckerSession(null, Locale.forLanguageTag(lang.tag), this, false)
            sessionLang = lang
        }
        val s = session ?: return null
        val answer = CompletableDeferred<Array<out SentenceSuggestionsInfo>>()
        waiting = answer
        s.getSentenceSuggestions(arrayOf(TextInfo(text)), 4)
        val found = withTimeoutOrNull(5_000) { answer.await() } ?: return null
        found.filterNotNull().flatMap { typosIn(it, text) }.distinctBy { it.start }.sortedBy { it.start }
    }

    private fun typosIn(info: SentenceSuggestionsInfo, text: String): List<Typo> =
        (0 until info.suggestionsCount).mapNotNull { i ->
            val word = info.getSuggestionsInfoAt(i)
            val start = info.getOffsetAt(i)
            val end = start + info.getLengthAt(i)
            val wrong = word.suggestionsAttributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO != 0
            if (!wrong || start < 0 || end <= start || end > text.length) return@mapNotNull null
            // The count is -1 when there are no suggestions.
            val options = (0 until word.suggestionsCount).mapNotNull { word.getSuggestionAt(it) }
            Typo(start, end, text.substring(start, end), options.filter { it.isNotBlank() }.distinct().take(4))
        }

    override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>?) {
        waiting?.complete(results ?: emptyArray())
    }

    @Deprecated("Deprecated in Java")
    override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) {}

    fun close() {
        session?.close()
        session = null
    }
}
