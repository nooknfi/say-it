package io.github.nooknfi.sayit.core

import java.util.Locale

/**
 * @param code   ML Kit translation code
 * @param tag    regional tag used for speech recognition and voices
 * @param starter one of the most-spoken languages in US homes, offered first
 */
data class Lang(val code: String, val name: String, val tag: String, val starter: Boolean = false) {
    val nativeName: String
        get() {
            val l = Locale.forLanguageTag(tag)
            val n = l.getDisplayLanguage(l)
            return if (n.isBlank() || n == code) name else n
        }
}

object Languages {
    private fun s(code: String, name: String, tag: String) = Lang(code, name, tag, starter = true)
    private fun l(code: String, name: String, tag: String) = Lang(code, name, tag)

    val starters = listOf(
        s("en", "English", "en-US"), s("es", "Spanish", "es-US"), s("zh", "Chinese", "zh-CN"),
        s("tl", "Tagalog", "fil-PH"), s("vi", "Vietnamese", "vi-VN"), s("ar", "Arabic", "ar-EG"),
        s("fr", "French", "fr-FR"), s("ko", "Korean", "ko-KR"), s("ru", "Russian", "ru-RU"),
        s("pt", "Portuguese", "pt-BR"), s("ht", "Haitian Creole", "ht-HT"), s("hi", "Hindi", "hi-IN"),
    )

    private val others = listOf(
        l("af", "Afrikaans", "af-ZA"), l("sq", "Albanian", "sq-AL"), l("be", "Belarusian", "be-BY"),
        l("bn", "Bengali", "bn-BD"), l("bg", "Bulgarian", "bg-BG"), l("ca", "Catalan", "ca-ES"),
        l("hr", "Croatian", "hr-HR"), l("cs", "Czech", "cs-CZ"), l("da", "Danish", "da-DK"),
        l("nl", "Dutch", "nl-NL"), l("eo", "Esperanto", "eo"), l("et", "Estonian", "et-EE"),
        l("fi", "Finnish", "fi-FI"), l("gl", "Galician", "gl-ES"), l("ka", "Georgian", "ka-GE"),
        l("de", "German", "de-DE"), l("el", "Greek", "el-GR"), l("gu", "Gujarati", "gu-IN"),
        l("he", "Hebrew", "he-IL"), l("hu", "Hungarian", "hu-HU"), l("is", "Icelandic", "is-IS"),
        l("id", "Indonesian", "id-ID"), l("ga", "Irish", "ga-IE"), l("it", "Italian", "it-IT"),
        l("ja", "Japanese", "ja-JP"), l("kn", "Kannada", "kn-IN"), l("lv", "Latvian", "lv-LV"),
        l("lt", "Lithuanian", "lt-LT"), l("mk", "Macedonian", "mk-MK"), l("ms", "Malay", "ms-MY"),
        l("mt", "Maltese", "mt-MT"), l("mr", "Marathi", "mr-IN"), l("no", "Norwegian", "nb-NO"),
        l("fa", "Persian", "fa-IR"), l("pl", "Polish", "pl-PL"), l("ro", "Romanian", "ro-RO"),
        l("sk", "Slovak", "sk-SK"), l("sl", "Slovenian", "sl-SI"), l("sw", "Swahili", "sw-KE"),
        l("sv", "Swedish", "sv-SE"), l("ta", "Tamil", "ta-IN"), l("te", "Telugu", "te-IN"),
        l("th", "Thai", "th-TH"), l("tr", "Turkish", "tr-TR"), l("uk", "Ukrainian", "uk-UA"),
        l("ur", "Urdu", "ur-PK"), l("cy", "Welsh", "cy-GB"),
    )

    val all = starters + others
    val english = starters.first()
    private val byCode = all.associateBy { it.code }

    fun get(code: String): Lang = byCode[code] ?: english

    /** Different engines spell some languages differently; this maps them all to our codes. */
    fun fromAnyCode(raw: String?): Lang? {
        val c = raw?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_') ?: return null
        return byCode[
            when (c) {
                "iw", "heb" -> "he"
                "in" -> "id"
                "fil" -> "tl"
                "nb", "nn" -> "no"
                "yue", "cmn" -> "zh"
                else -> c
            },
        ]
    }
}
