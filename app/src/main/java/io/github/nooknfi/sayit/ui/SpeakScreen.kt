package io.github.nooknfi.sayit.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.nooknfi.sayit.AppViewModel
import io.github.nooknfi.sayit.R
import io.github.nooknfi.sayit.UiState
import io.github.nooknfi.sayit.core.Gender
import io.github.nooknfi.sayit.core.SayVoice
import io.github.nooknfi.sayit.core.Typo

@Composable
fun SpeakScreen(state: UiState, vm: AppViewModel, installVoices: () -> Unit) {
    val focus = LocalFocusManager.current
    val translating = state.speakLang != state.myLang
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LanguageButton("Speak in", state.speakLang, vm::setSpeakLang, Modifier.fillMaxWidth(), "speak_lang")
            OutlinedTextField(
                state.text, vm::setText,
                Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 320.dp).testTag("input"),
                placeholder = { Text("Type something to say", style = MaterialTheme.typography.headlineSmall) },
                textStyle = MaterialTheme.typography.headlineSmall,
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = true),
                visualTransformation = underline(state.typos),
                trailingIcon = if (state.text.isEmpty()) null else {
                    { IconButton({ vm.setText("") }) { SmallIcon(R.drawable.ic_close, "Clear text") } }
                },
            )
            state.typos.firstOrNull()?.let { Fixes(it, vm) }
            if (translating) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Translate from ${state.myLang.name} first", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(state.translateFirst, vm::setTranslateFirst)
                }
                if (state.spokenTranslation.isNotEmpty()) Text(
                    state.spokenTranslation, Modifier.testTag("spoken_translation"),
                    style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
                )
            }
            Voices(state, vm, installVoices)
            Adjust("Speed", state.rate, 0.5f..2f, vm::setRate)
            Adjust("Pitch", state.pitch, 0.6f..1.6f, vm::setPitch)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Check spelling", style = MaterialTheme.typography.bodyLarge)
                    state.noSpellCheckFor?.let {
                        Text(
                            "Not available for ${it.name} on this phone.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(state.spellCheck, vm::setSpellCheck, Modifier.semantics { contentDescription = "Check spelling" })
            }
        }
        Button(
            onClick = { focus.clearFocus(); if (state.speaking) vm.stopSpeaking() else vm.sayIt() },
            enabled = state.speaking || state.text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 60.dp).testTag("say"),
            shape = RoundedCornerShape(20.dp),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        ) {
            SmallIcon(if (state.speaking) R.drawable.ic_stop else R.drawable.ic_volume, null)
            Spacer(Modifier.width(10.dp))
            Text(if (state.speaking) "Stop" else "Say it", style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** Underlines misspelled words in red. The text itself is unchanged, so the cursor stays in step. */
@Composable
private fun underline(typos: List<Typo>): VisualTransformation {
    if (typos.isEmpty()) return VisualTransformation.None
    val style = SpanStyle(color = MaterialTheme.colorScheme.error, textDecoration = TextDecoration.Underline)
    return VisualTransformation { text ->
        TransformedText(
            buildAnnotatedString {
                append(text)
                for (t in typos) if (t.end <= text.length) addStyle(style, t.start, t.end)
            },
            OffsetMapping.Identity,
        )
    }
}

/** Fixes for the first misspelled word; the next one follows once it's dealt with. */
@Composable
private fun Fixes(typo: Typo, vm: AppViewModel) = Column(Modifier.testTag("fixes")) {
    // Ignore sits up here so long suggestions can't push it off the screen.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (typo.suggestions.isEmpty()) "Check the spelling of “${typo.word}”" else "Replace “${typo.word}” with",
            Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
        )
        TextButton({ vm.ignoreTypo(typo) }) { Text("Ignore") }
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (s in typo.suggestions) SuggestionChip({ vm.fixTypo(typo, s) }, { Text(s, style = MaterialTheme.typography.titleMedium) })
    }
}

@Composable
private fun Voices(state: UiState, vm: AppViewModel, installVoices: () -> Unit) {
    val list = state.voices[state.speakLang.code].orEmpty()
    when {
        list.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (g in Gender.entries) {
                Text(
                    if (g == Gender.FEMALE) "Female voices" else "Male voices",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                )
                VoiceRow(list.filter { it.gender == g }, state.voiceFor(state.speakLang), vm::chooseVoice)
            }
            if (list.any { !it.natural }) Text(
                "Voices marked “tuned” are one of your phone's voices with the pitch changed.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.voicesLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text("Checking this phone's voices")
        }
        else -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("This phone has no ${state.speakLang.name} voice yet.", Modifier.weight(1f))
            TextButton(installVoices) { Text("Get voices") }
        }
    }
}

@Composable
private fun VoiceRow(voices: List<SayVoice>, chosen: SayVoice?, choose: (SayVoice) -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (v in voices) FilterChip(
            selected = v.id == chosen?.id,
            onClick = { choose(v) },
            modifier = Modifier.testTag("voice"),
            label = {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text(v.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        listOf(v.accent, if (v.natural) "" else "tuned").filter { it.isNotEmpty() }.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
        )
    }

@Composable
private fun Adjust(label: String, value: Float, range: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(56.dp), style = MaterialTheme.typography.titleSmall)
        Slider(value, change, Modifier.weight(1f).semantics { contentDescription = label }, valueRange = range)
        TextButton({ change(1f) }, Modifier.width(76.dp)) { Text("%.1f×".format(value)) }
    }
