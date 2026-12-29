package io.github.nooknfi.sayit.engine

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Languages
import kotlinx.coroutines.tasks.await

/** On-device translation with Google ML Kit. Each language is a pack of roughly 30 MB. */
class TranslationEngine {
    private val models = RemoteModelManager.getInstance()
    private val identifier = LanguageIdentification.getClient()
    private val translators = object : LinkedHashMap<Pair<String, String>, Translator>(4, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Pair<String, String>, Translator>): Boolean {
            if (size <= 3) return false
            e.value.close()
            return true
        }
    }

    suspend fun downloaded(): Set<String> =
        models.getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }.toSet() + "en"

    suspend fun download(code: String) {
        if (code == "en") return
        models.download(TranslateRemoteModel.Builder(code).build(), DownloadConditions.Builder().build()).await()
    }

    suspend fun delete(code: String) {
        translators.keys.filter { it.first == code || it.second == code }
            .forEach { translators.remove(it)?.close() }
        models.deleteDownloadedModel(TranslateRemoteModel.Builder(code).build()).await()
    }

    /** Translates [text], downloading either language first when it is missing. Call from the main thread. */
    suspend fun translate(text: String, from: String, to: String): String {
        if (from == to || text.isBlank()) return text
        val t = translators.getOrPut(from to to) {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build())
        }
        t.downloadModelIfNeeded().await()
        return t.translate(text).await()
    }

    suspend fun identify(text: String): Lang? =
        Languages.fromAnyCode(identifier.identifyLanguage(text).await().takeIf { it != "und" })

    fun close() {
        translators.values.forEach { it.close() }
        translators.clear()
        identifier.close()
    }
}
