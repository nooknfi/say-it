package io.github.nooknfi.sayit

import io.github.nooknfi.sayit.core.Dictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DictionaryTest {
    private fun load(lang: String) = Dictionary(lang, File("src/main/assets/words/$lang.txt").readLines().asSequence())

    private fun topFixes(lang: String, vararg pairs: Pair<String, String>) {
        val d = load(lang)
        val wrong = pairs.mapNotNull { (typed, meant) ->
            val got = d.check(typed).singleOrNull()?.suggestions
            if (got?.firstOrNull() == meant) null else "$typed should be $meant, got $got"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    private fun accepts(lang: String, text: String) = assertEquals(emptyList<String>(), load(lang).check(text).map { it.word })

    @Test fun englishFixes() = topFixes(
        "en", "recieve" to "receive", "tomorow" to "tomorrow", "teh" to "the", "definately" to "definitely",
        "seperate" to "separate", "occured" to "occurred", "untill" to "until", "begining" to "beginning",
        "freind" to "friend", "becuase" to "because", "adress" to "address", "neccessary" to "necessary",
        "goverment" to "government", "restaraunt" to "restaurant", "thier" to "their", "wierd" to "weird",
        "beleive" to "believe", "realy" to "really", "alot" to "a lot", "dont" to "don't", "im" to "I'm",
        "pronounciation" to "pronunciation", "Tomorow" to "Tomorrow", "grammer" to "grammar", "basicly" to "basically",
    )

    @Test fun otherLanguagesFix() {
        topFixes("es", "estacion" to "estación", "manana" to "mañana", "grasias" to "gracias", "nesecito" to "necesito", "tambien" to "también", "ospital" to "hospital")
        topFixes("fr", "bonjoor" to "bonjour", "beaucop" to "beaucoup", "ecole" to "école", "francais" to "français", "aujourdhui" to "aujourd'hui")
        topFixes("it", "grazzie" to "grazie", "stazzione" to "stazione", "perche" to "perché")
        topFixes("de", "strase" to "straße", "morgn" to "morgen")
        topFixes("ru", "здраствуйте" to "здравствуйте", "спосибо" to "спасибо", "пожалуста" to "пожалуйста")
    }

    @Test fun everydayTextIsNotFlagged() {
        accepts("en", "Hey! Could y'all grab me a latte and two burritos? I'm at Costco with Nguyen, it's 3pm. OK, thanks!")
        accepts("en", "My mom's wifi password isn't working. Email me at joey.smithx@gmail.com or see www.sayitx.com, I'd've called.".replace("I'd've", "I would've"))
        accepts("en", "Omg lol, grandma took a selfie on Halloween. We're gonna text the babysitter's friend about daycare.")
        accepts("es", "Hola, ¿cómo están ustedes? Dámelo por favor. Quisiera comprármelo mañana. ¡Muchas gracias, abuelita!")
        accepts("fr", "Bonjour, s'il vous plaît, où est l'hôpital ? J'ai mal aujourd'hui, d'accord. Qu'est-ce que c'est ?")
        accepts("it", "Buongiorno, dov'è l'ospedale? Vorrei dell'acqua, grazie. C'è un problema.")
        accepts("de", "Guten Morgen! Wo ist das Krankenhaus? Die Straßenbahn fährt zur Bahnhofstraße. Wie geht's?")
        accepts("ru", "Привет! Всё хорошо, спасибо. Где её телефон?")
        accepts("en", "¿ 你好 привет ? 🙂")
    }

    @Test fun marksPointAtTheWord() {
        val text = "Hi 🙂 I recieve it"
        val t = load("en").check(text).single()
        assertEquals("recieve", text.substring(t.start, t.end))
        assertTrue(t.suggestions.size <= 4)
    }
}
