package io.github.nooknfi.sayit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nooknfi.sayit.AppViewModel
import io.github.nooknfi.sayit.Join
import io.github.nooknfi.sayit.Line
import io.github.nooknfi.sayit.Mode
import io.github.nooknfi.sayit.PackState
import io.github.nooknfi.sayit.R
import io.github.nooknfi.sayit.UiState

@Composable
fun TranslateScreen(state: UiState, vm: AppViewModel, listen: (Mode) -> Unit) {
    val scroll = rememberLazyListState()
    val count = state.lines.size + if (state.live != null) 1 else 0
    var listHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(count, state.live, state.lines.lastOrNull()?.translation, listHeight) {
        if (count > 0) {
            scroll.animateScrollToItem(count - 1)
            // Then on to the very end, in case the last bubble is taller than the space left.
            scroll.scrollBy(100_000f)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LanguageButton("They speak", state.theirLang, vm::setTheirLang, Modifier.weight(1f), "their_lang")
            LanguageButton("I speak", state.myLang, vm::setMyLang, Modifier.weight(1f), "my_lang")
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Read translations aloud", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            if (state.lines.isNotEmpty()) TextButton(vm::clearLines) { Text("Clear") }
            Switch(state.speakAloud, vm::setSpeakAloud, Modifier.testTag("aloud"))
        }
        if (count == 0) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        state.starting -> "Getting ready to listen"
                        state.mode == Mode.ME -> "Go ahead, speak ${state.myLang.name}"
                        state.mode != Mode.OFF -> "Listening to everyone nearby"
                        else -> "Tap Auto-detect and let someone talk. You'll see and hear it in ${state.myLang.name}."
                    },
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else LazyColumn(
            Modifier.weight(1f).fillMaxWidth().onSizeChanged { listHeight = it.height }, scroll,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.lines, key = { it.id }) { Bubble(it) { vm.replay(it) } }
            state.live?.let { live ->
                item(key = "live") {
                    Card(state.mode == Mode.ME, live.from?.name.orEmpty(), live.text, live.translation.ifEmpty { "…" }, faded = true)
                }
            }
        }
        Text(
            "Translated on your phone by Google ML Kit",
            Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Controls(state, vm, listen)
    }
}

@Composable
private fun Bubble(line: Line, replay: () -> Unit) = Card(
    line.mine,
    listOfNotNull(
        if (line.mine) "You" else line.person?.let { "Person $it" },
        "${line.from.name} to ${line.to.name}".takeIf { line.from != line.to } ?: line.from.name,
    ).joinToString(", "),
    if (line.from == line.to) null else line.text, line.error ?: line.translation ?: "Translating…",
    faded = line.translation == null, replay = replay.takeIf { line.translation != null }, person = line.person,
)

/** Bubble colors for person 2, 3 and 4 as light background, light text, dark background, dark text. Person 1 is green. */
private val peopleColors = listOf(
    listOf(0xFFFFE3C2, 0xFF4A2800, 0xFF6B4210, 0xFFFFE3C2),
    listOf(0xFFF3DCF7, 0xFF42104C, 0xFF5E2C69, 0xFFF3DCF7),
    listOf(0xFFFFDAD9, 0xFF4F1216, 0xFF71292D, 0xFFFFDAD9),
)

@Composable
private fun Card(
    mine: Boolean, label: String, original: String?, main: String, faded: Boolean,
    replay: (() -> Unit)? = null, person: Int? = null,
) {
    val c = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val own = if (mine || person == null) null else peopleColors.getOrNull((person - 1) % 4 - 1)
    val on = if (mine) c.onPrimaryContainer else own?.let { Color(it[if (dark) 3 else 1]) } ?: c.onSecondaryContainer
    val back = if (mine) c.primaryContainer else own?.let { Color(it[if (dark) 2 else 0]) } ?: c.secondaryContainer
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(
            shape = RoundedCornerShape(20.dp, 20.dp, if (mine) 4.dp else 20.dp, if (mine) 20.dp else 4.dp),
            color = back, contentColor = on,
            modifier = Modifier.fillMaxWidth(0.92f),
        ) {
            Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelMedium)
                    Text(
                        main, Modifier.padding(vertical = 2.dp).testTag("translation"), style = MaterialTheme.typography.headlineSmall,
                        color = on.copy(alpha = if (faded) 0.75f else 1f),
                    )
                    if (original != null) Text(original, style = MaterialTheme.typography.bodyMedium)
                }
                if (replay != null) IconButton(replay) { SmallIcon(R.drawable.ic_volume, "Play translation") }
                else Spacer(Modifier.width(12.dp))
            }
        }
    }
}

@Composable
private fun Controls(state: UiState, vm: AppViewModel, listen: (Mode) -> Unit) = Column(
    Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    val shape = RoundedCornerShape(20.dp)
    if (state.mode != Mode.OFF) {
        val level by animateFloatAsState(state.level, label = "level")
        if (state.starting) LinearProgressIndicator(Modifier.fillMaxWidth())
        else Box(Modifier.fillMaxWidth().height(6.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(level.coerceIn(0.02f, 1f)).height(6.dp).background(MaterialTheme.colorScheme.secondary))
        }
        if (state.join != Join.NO) Text(
            if (state.join == Join.TALKING) "Your turn. Speak ${state.myLang.name} and they'll hear ${state.theirLang.name}."
            else "Playing it in ${state.theirLang.name}",
            Modifier.fillMaxWidth().testTag("turn"), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
        )
        if (state.mode == Mode.AUTO) Button(
            vm::joinIn, Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("join"), shape = shape,
        ) {
            SmallIcon(R.drawable.ic_mic, null)
            Spacer(Modifier.width(10.dp))
            Text("Join in", style = MaterialTheme.typography.titleLarge)
        }
        if (state.join == Join.TALKING) Button(
            { vm.startListening(Mode.AUTO) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = shape,
            colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer),
        ) { Text("Back to listening", style = MaterialTheme.typography.titleMedium) }
        Button(
            vm::stopListening, Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("stop"), shape = shape,
            colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
        ) {
            SmallIcon(R.drawable.ic_stop, null)
            Spacer(Modifier.width(10.dp))
            Text("Stop listening", style = MaterialTheme.typography.titleLarge)
        }
        return@Column
    }
    val pack = state.pack
    Button(
        { listen(Mode.AUTO) }, Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("auto"), shape = shape,
        colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSecondary),
    ) {
        SmallIcon(R.drawable.ic_mic, null)
        Spacer(Modifier.width(10.dp))
        Text(
            if (pack is PackState.Downloading) "Downloading ${(pack.progress * 100).toInt()}%" else "Auto-detect",
            style = MaterialTheme.typography.titleLarge,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val c = MaterialTheme.colorScheme
        for ((mode, name, colors) in listOf(
            Triple(Mode.THEM, state.theirLang.name, c.secondaryContainer to c.onSecondaryContainer),
            Triple(Mode.ME, state.myLang.name, c.primaryContainer to c.onPrimaryContainer),
        )) Button(
            { listen(mode) }, Modifier.weight(1f).heightIn(min = 52.dp).testTag("listen_$mode"), shape = shape,
            colors = ButtonDefaults.buttonColors(colors.first, colors.second),
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
            SmallIcon(R.drawable.ic_mic, "Listen in")
            Spacer(Modifier.width(8.dp))
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
