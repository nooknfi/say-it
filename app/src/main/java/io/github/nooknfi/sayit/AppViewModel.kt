package io.github.nooknfi.sayit

import android.app.Application
import android.content.Context
import android.speech.SpeechRecognizer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Languages
import io.github.nooknfi.sayit.core.SayVoice
import io.github.nooknfi.sayit.core.SpeakerTracker
import io.github.nooknfi.sayit.core.Typo
import io.github.nooknfi.sayit.core.Typos
import io.github.nooknfi.sayit.core.VoicePrint
import io.github.nooknfi.sayit.engine.AutoListener
import io.github.nooknfi.sayit.engine.DetectorHolder
import io.github.nooknfi.sayit.engine.HeardListener
import io.github.nooknfi.sayit.engine.KnownLanguageListener
import io.github.nooknfi.sayit.engine.Listener
import io.github.nooknfi.sayit.engine.NoVoiceException
import io.github.nooknfi.sayit.engine.Speaker
import io.github.nooknfi.sayit.engine.SpeechPack
import io.github.nooknfi.sayit.engine.SpellChecker
import io.github.nooknfi.sayit.engine.TranslationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class Tab { SPEAK, TRANSLATE, LANGUAGES }

/** AUTO: any language to mine. THEM: a chosen language to mine. ME: mine to theirs. */
enum class Mode { OFF, AUTO, THEM, ME }

/** Joining a conversation: your turn to talk, then your translation plays, then listening resumes. */
enum class Join { NO, TALKING, PLAYING }

data class Line(
    val id: Long,
    val mine: Boolean,
    val from: Lang,
    val to: Lang,
    val text: String,
    val translation: String? = null,
    val error: String? = null,
    /** Which voice said it, numbered from 1, when known. */
    val person: Int? = null,
)

data class Live(val text: String, val from: Lang?, val translation: String = "")

data class Message(val text: String, val installVoices: Boolean = false)

sealed interface PackState {
    data object Missing : PackState
    data class Downloading(val progress: Float) : PackState
    data object Ready : PackState
}

data class UiState(
    val tab: Tab = Tab.SPEAK,
    val myLang: Lang = Languages.english,
    // Speak
    val text: String = "",
    val speakLang: Lang = Languages.english,
    val translateFirst: Boolean = true,
    val spokenTranslation: String = "",
    val voices: Map<String, List<SayVoice>> = emptyMap(),
    val voicesLoading: Boolean = true,
    val chosenVoice: Map<String, String> = emptyMap(),
    val rate: Float = 1f,
    val pitch: Float = 1f,
    val speaking: Boolean = false,
    val spellCheck: Boolean = true,
    val typos: List<Typo> = emptyList(),
    /** The language this phone turned out not to have a spell checker for. */
    val noSpellCheckFor: Lang? = null,
    // Translate
    val theirLang: Lang = Languages.get("es"),
    val mode: Mode = Mode.OFF,
    val join: Join = Join.NO,
    val starting: Boolean = false,
    val level: Float = 0f,
    val live: Live? = null,
    val lines: List<Line> = emptyList(),
    val speakAloud: Boolean = true,
    // Languages
    val downloaded: Set<String> = setOf("en"),
    val downloading: Set<String> = emptySet(),
    val pack: PackState = PackState.Missing,
    val offerPack: Boolean = false,
    val message: Message? = null,
) {
    /** The language being typed, which isn't the spoken one when the text gets translated first. */
    val typingLang get() = if (translateFirst && speakLang != myLang) myLang else speakLang

    fun voiceFor(lang: Lang): SayVoice? {
        val list = voices[lang.code].orEmpty()
        return list.firstOrNull { it.id == chosenVoice[lang.code] } ?: list.firstOrNull()
    }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val speaker = Speaker(app)
    private val translator = TranslationEngine()
    private val pack = SpeechPack(app)
    private val detector = DetectorHolder(pack)
    private val people = SpeakerTracker()
    private val spelling = SpellChecker(app)
    private val ignoredWords = HashSet<String>()
    private var spellJob: Job? = null

    private var listener: Listener? = null
    private var speakJob: Job? = null
    private var liveJob: Job? = null
    private var packJob: Job? = null
    private val phraseOrder = Mutex()
    private var nextId = 0L
    private var speakTurn = 0

    private val _state = MutableStateFlow(
        UiState(
            myLang = Languages.get(prefs.getString("my", "en")!!),
            speakLang = Languages.get(prefs.getString("speak", "en")!!),
            theirLang = Languages.get(prefs.getString("their", "es")!!),
            translateFirst = prefs.getBoolean("translateFirst", true),
            spellCheck = prefs.getBoolean("spellCheck", true),
            speakAloud = prefs.getBoolean("aloud", true),
            rate = prefs.getFloat("rate", 1f),
            pitch = prefs.getFloat("pitch", 1f),
            chosenVoice = Languages.all.mapNotNull { l -> prefs.getString("voice_${l.code}", null)?.let { l.code to it } }.toMap(),
            pack = if (pack.installed) PackState.Ready else PackState.Missing,
        ),
    )
    val state = _state.asStateFlow()

    init {
        loadVoices(_state.value.speakLang)
        refreshDownloaded()
    }

    private inline fun set(crossinline f: (UiState) -> UiState) = _state.update { f(it) }
    fun show(text: String, installVoices: Boolean = false) = set { it.copy(message = Message(text, installVoices)) }
    fun messageShown() = set { it.copy(message = null) }

    fun openTab(tab: Tab) {
        if (tab != Tab.TRANSLATE) rest()
        set { it.copy(tab = tab) }
    }

    // ---- Speak ----

    fun setText(t: String) {
        set { it.copy(text = t, spokenTranslation = "", typos = Typos.keep(it.typos, it.text, t)) }
        checkSpelling()
    }

    fun setSpellCheck(on: Boolean) {
        prefs.edit().putBoolean("spellCheck", on).apply()
        set { it.copy(spellCheck = on) }
        checkSpelling()
    }

    fun fixTypo(typo: Typo, with: String) = setText(Typos.fix(_state.value.text, typo, with))

    fun ignoreTypo(typo: Typo) {
        ignoredWords += typo.word.lowercase()
        set { s -> s.copy(typos = s.typos.filter { it.word.lowercase() !in ignoredWords }) }
    }

    private fun checkSpelling() {
        spellJob?.cancel()
        val s = _state.value
        if (!s.spellCheck || s.text.isBlank()) {
            set { it.copy(typos = emptyList(), noSpellCheckFor = null) }
            return
        }
        spellJob = viewModelScope.launch {
            delay(400)
            val lang = s.typingLang
            val found = spelling.check(s.text, lang)
            if (found == null) {
                set { it.copy(typos = emptyList(), noSpellCheckFor = lang) }
                return@launch
            }
            val typos = found.filter { it.word.lowercase() !in ignoredWords }
            set { it.copy(typos = Typos.finished(typos, s.text), noSpellCheckFor = null) }
            delay(800)
            set { it.copy(typos = typos) }
        }
    }

    fun setSpeakLang(l: Lang) {
        stopSpeaking()
        prefs.edit().putString("speak", l.code).apply()
        set { it.copy(speakLang = l, spokenTranslation = "", typos = emptyList()) }
        checkSpelling()
        loadVoices(l)
    }

    fun setTranslateFirst(on: Boolean) {
        prefs.edit().putBoolean("translateFirst", on).apply()
        set { it.copy(translateFirst = on, spokenTranslation = "", typos = emptyList()) }
        checkSpelling()
    }

    fun setRate(v: Float) { prefs.edit().putFloat("rate", v).apply(); set { it.copy(rate = v) } }
    fun setPitch(v: Float) { prefs.edit().putFloat("pitch", v).apply(); set { it.copy(pitch = v) } }

    fun chooseVoice(v: SayVoice) {
        val lang = _state.value.speakLang
        prefs.edit().putString("voice_${lang.code}", v.id).apply()
        set { it.copy(chosenVoice = it.chosenVoice + (lang.code to v.id)) }
    }

    /** Re-checks the phone's voices, for example after the user installs more. */
    fun reloadVoices() {
        set { it.copy(voices = emptyMap()) }
        loadVoices(_state.value.speakLang)
    }

    private fun loadVoices(lang: Lang) {
        if (_state.value.voices[lang.code]?.isNotEmpty() == true) return
        set { it.copy(voicesLoading = true) }
        viewModelScope.launch {
            val list = speaker.voices(lang)
            set { it.copy(voices = it.voices + (lang.code to list), voicesLoading = if (it.speakLang == lang) false else it.voicesLoading) }
        }
    }

    fun sayIt() {
        val s = _state.value
        if (s.text.isBlank()) return
        speakJob?.cancel()
        val turn = ++speakTurn
        speakJob = viewModelScope.launch {
            set { it.copy(speaking = true) }
            try {
                var words = s.text
                if (s.translateFirst && s.speakLang != s.myLang) {
                    if (s.speakLang.code !in s.downloaded || s.myLang.code !in s.downloaded) {
                        show("Getting the ${s.speakLang.name} language pack. This only happens once.")
                    }
                    words = translator.translate(s.text, s.myLang.code, s.speakLang.code)
                    set { it.copy(spokenTranslation = words) }
                    refreshDownloaded()
                }
                speaker.speak(words, s.speakLang, s.voiceFor(s.speakLang), s.rate, s.pitch)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                explain(e)
            } finally {
                if (turn == speakTurn) set { it.copy(speaking = false) }
            }
        }
    }

    fun stopSpeaking() {
        speakTurn++
        speakJob?.cancel()
        speakJob = null
        speaker.stop()
        set { it.copy(speaking = false) }
    }

    private fun explain(e: Exception) {
        if (e is NoVoiceException) show("This phone has no ${e.lang.name} voice yet.", installVoices = true)
        else show("That didn't work. New languages need an internet connection the first time.")
    }

    // ---- Translate ----

    fun setMyLang(l: Lang) {
        stopListening()
        prefs.edit().putString("my", l.code).apply()
        set { it.copy(myLang = l, typos = emptyList()) }
        checkSpelling()
        loadVoices(l)
    }

    fun setTheirLang(l: Lang) {
        stopListening()
        rememberTheirs(l)
    }

    private fun rememberTheirs(l: Lang) {
        prefs.edit().putString("their", l.code).apply()
        set { it.copy(theirLang = l) }
    }

    fun setSpeakAloud(on: Boolean) {
        prefs.edit().putBoolean("aloud", on).apply()
        set { it.copy(speakAloud = on) }
        if (!on) speaker.stop()
    }

    fun clearLines() {
        people.reset()
        set { it.copy(lines = emptyList()) }
    }

    fun dismissPackOffer() = set { it.copy(offerPack = false) }

    fun startListening(mode: Mode) = begin(mode, Join.NO)

    /** Your turn in a conversation being followed: talk once, it plays in their language, then listening resumes. */
    fun joinIn() = begin(Mode.ME, Join.TALKING)

    private fun begin(mode: Mode, join: Join) {
        stopListening()
        stopSpeaking()
        val s = _state.value
        val app = getApplication<Application>()
        val useAuto = mode == Mode.AUTO || !SpeechRecognizer.isRecognitionAvailable(app)
        if (useAuto && !pack.installed) {
            set { it.copy(offerPack = it.pack !is PackState.Downloading) }
            if (s.pack is PackState.Downloading) show("Auto-detect is still downloading.")
            return
        }
        set { it.copy(mode = mode, join = join, starting = useAuto, level = 0f, live = null) }
        val heard = object : HeardListener {
            override fun onPartial(text: String, lang: Lang?) = showLive(text, lang, mode)
            override fun onFinal(text: String, lang: Lang?, voice: VoicePrint?) {
                if (join == Join.TALKING) {
                    finishTurn(text)
                } else {
                    finishPhrase(text, lang, mode, voice?.takeIf { mode == Mode.AUTO }?.let(people::identify))
                }
            }
            override fun onLevel(level: Float) = set { it.copy(level = level) }
            override fun onFailed(message: String, languageUnsupported: Boolean) {
                stopListening()
                show(if (languageUnsupported) "$message Try Auto-detect instead." else message)
            }
        }
        listener = if (useAuto) {
            AutoListener(detector, heard) { set { it.copy(starting = false) } }
        } else {
            KnownLanguageListener(app, if (mode == Mode.ME) s.myLang else s.theirLang, heard)
        }
    }

    fun stopListening() {
        listener?.stop()
        listener = null
        liveJob?.cancel()
        if (_state.value.join == Join.PLAYING) speaker.stop()
        set { it.copy(mode = Mode.OFF, join = Join.NO, starting = false, live = null, level = 0f) }
    }

    /** Stops listening and frees the speech model's memory. */
    fun rest() {
        stopListening()
        detector.release()
    }

    internal fun finishTurn(text: String) {
        if (_state.value.join != Join.TALKING || text.isBlank()) return
        set { it.copy(join = Join.PLAYING, level = 0f) }
        listener?.stop()
        listener = null
        val turn = finishPhrase(text, null, Mode.ME, aloud = true)
        viewModelScope.launch {
            turn.join()
            if (_state.value.join == Join.PLAYING) startListening(Mode.AUTO)
        }
    }

    /** Which way to translate something heard in [heard]. */
    private fun direction(heard: Lang?, mode: Mode): Pair<Lang, Lang> {
        val s = _state.value
        return if (mode == Mode.ME) s.myLang to s.theirLang else (heard ?: s.theirLang) to s.myLang
    }

    private fun showLive(text: String, lang: Lang?, mode: Mode) {
        val (from, to) = direction(lang, mode)
        set { it.copy(live = Live(text, from, it.live?.translation.orEmpty())) }
        val have = _state.value.downloaded
        if (from == to || from.code !in have || to.code !in have) return
        liveJob?.cancel()
        liveJob = viewModelScope.launch {
            runCatching { translator.translate(text, from.code, to.code) }
                .onSuccess { t -> set { st -> st.copy(live = st.live?.copy(translation = t)) } }
        }
    }

    internal fun finishPhrase(text: String, lang: Lang?, mode: Mode, person: Int? = null, aloud: Boolean = false): Job {
        liveJob?.cancel()
        set { it.copy(live = null) }
        return viewModelScope.launch {
            if (text.isBlank()) return@launch
            phraseOrder.withLock {
                val heard = lang ?: if (mode == Mode.AUTO) runCatching { translator.identify(text) }.getOrNull() else null
                val s = _state.value
                val (from, to) = direction(heard, mode)
                // Remember who we're talking to, so a reply goes back in the same language.
                if (mode == Mode.AUTO && from != s.myLang) rememberTheirs(from)
                val id = nextId++
                val same = from == to
                set { it.copy(lines = it.lines + Line(id, mode == Mode.ME, from, to, text, if (same) text else null, person = person)) }
                if (same) return@withLock
                try {
                    val t = translator.translate(text, from.code, to.code)
                    set { st -> st.copy(lines = st.lines.map { if (it.id == id) it.copy(translation = t) else it }) }
                    refreshDownloaded()
                    // Don't talk over someone who is taking their turn.
                    if (aloud || _state.value.let { it.speakAloud && it.join == Join.NO }) playAloud(t, to)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NoVoiceException) {
                    explain(e)
                } catch (e: Exception) {
                    set { st ->
                        st.copy(lines = st.lines.map {
                            if (it.id == id) it.copy(error = "Couldn't translate. ${from.name} may need to download first.") else it
                        })
                    }
                }
            }
        }
    }

    private suspend fun playAloud(text: String, lang: Lang) {
        loadVoices(lang)
        val during = listener
        during?.muted = true
        try {
            speaker.speak(text, lang, _state.value.voiceFor(lang), 1f, 1f)
        } finally {
            during?.muted = false
        }
    }

    fun replay(line: Line) {
        val t = line.translation ?: return
        viewModelScope.launch {
            try { playAloud(t, line.to) } catch (e: CancellationException) { throw e } catch (e: Exception) { explain(e) }
        }
    }

    // ---- Languages ----

    private fun refreshDownloaded() {
        viewModelScope.launch {
            runCatching { translator.downloaded() }.onSuccess { d -> set { it.copy(downloaded = d) } }
        }
    }

    fun download(langs: List<Lang>) {
        val want = langs.filter { it.code !in _state.value.downloaded && it.code !in _state.value.downloading }
        set { it.copy(downloading = it.downloading + want.map(Lang::code)) }
        viewModelScope.launch {
            var failed = 0
            for (l in want) {
                try {
                    translator.download(l.code)
                    set { it.copy(downloaded = it.downloaded + l.code) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                }
                set { it.copy(downloading = it.downloading - l.code) }
            }
            if (failed > 0) show("$failed ${if (failed == 1) "language" else "languages"} didn't download. Check your connection and try again.")
        }
    }

    fun delete(l: Lang) {
        viewModelScope.launch {
            runCatching { translator.delete(l.code) }
                .onSuccess { set { it.copy(downloaded = it.downloaded - l.code) } }
                .onFailure { show("Couldn't remove ${l.name}.") }
        }
    }

    fun downloadPack() {
        if (packJob?.isActive == true) return
        set { it.copy(offerPack = false, pack = PackState.Downloading(0f)) }
        packJob = viewModelScope.launch {
            try {
                var last = 0f
                pack.download { p ->
                    if (p - last > 0.005f) { last = p; set { it.copy(pack = PackState.Downloading(p)) } }
                }
                set { it.copy(pack = PackState.Ready) }
                show("Auto-detect is ready.")
            } catch (e: CancellationException) {
                set { it.copy(pack = PackState.Missing) }
                throw e
            } catch (e: Exception) {
                set { it.copy(pack = PackState.Missing) }
                show("Auto-detect didn't finish downloading. Try again to continue where it stopped.")
            }
        }
    }

    fun cancelPack() { packJob?.cancel() }

    fun deletePack() {
        rest()
        pack.delete()
        set { it.copy(pack = PackState.Missing) }
    }

    override fun onCleared() {
        listener?.stop()
        detector.release()
        spelling.close()
        speaker.close()
        translator.close()
    }
}
