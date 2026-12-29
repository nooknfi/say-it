package io.github.nooknfi.sayit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nooknfi.sayit.AppViewModel
import io.github.nooknfi.sayit.Line
import io.github.nooknfi.sayit.Mode
import io.github.nooknfi.sayit.PackState
import io.github.nooknfi.sayit.R
import io.github.nooknfi.sayit.UiState

@Composable
fun TranslateScreen(state: UiState, vm: AppViewModel, listen: (Mode) -> Unit) {
    val scroll = rememberLazyListState()
    val count = state.lines.size + if (state.live != null) 1 else 0
    LaunchedEffect(count, state.live, state.lines.lastOrNull()?.translation) {
        if (count > 0) scroll.animateScrollToItem(count - 1)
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
                        state.mode != Mode.OFF -> "Listening"
                        else -> "Tap Auto-detect and let someone talk. You'll see and hear it in ${state.myLang.name}."
                    },
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), scroll,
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
    line.mine, "${line.from.name} to ${line.to.name}".takeIf { line.from != line.to } ?: line.from.name,
    if (line.from == line.to) null else line.text, line.error ?: line.translation ?: "Translating…",
    faded = line.translation == null, replay = replay.takeIf { line.translation != null },
)

@Composable
private fun Card(mine: Boolean, label: String, original: String?, main: String, faded: Boolean, replay: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val on = if (mine) c.onPrimaryContainer else c.onSecondaryContainer
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(
            shape = RoundedCornerShape(20.dp, 20.dp, if (mine) 4.dp else 20.dp, if (mine) 20.dp else 4.dp),
            color = if (mine) c.primaryContainer else c.secondaryContainer, contentColor = on,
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
