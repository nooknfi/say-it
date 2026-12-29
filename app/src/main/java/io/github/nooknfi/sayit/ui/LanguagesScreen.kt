package io.github.nooknfi.sayit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.nooknfi.sayit.AppViewModel
import io.github.nooknfi.sayit.PackState
import io.github.nooknfi.sayit.R
import io.github.nooknfi.sayit.UiState
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Languages

@Composable
fun LanguagesScreen(state: UiState, vm: AppViewModel, installVoices: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val found = matching(query)
    val missing = Languages.starters.filter { it.code !in state.downloaded }
    LazyColumn(Modifier.fillMaxSize().testTag("languages"), contentPadding = PaddingValues(16.dp)) {
        if (query.isBlank()) {
            item { AutoDetectPack(state, vm) }
            if (missing.isNotEmpty()) item {
                val busy = missing.all { it.code in state.downloading }
                Panel("Common US languages", "Download the ${missing.size} you don't have, about ${missing.size * 30} MB in total. Wi-Fi is best.") {
                    Button({ vm.download(missing) }, enabled = !busy) { Text(if (busy) "Downloading" else "Download all") }
                }
            }
            item {
                Panel("Voices", "Add or update your phone's voices for any language.") {
                    TextButton(installVoices) { Text("Get voices") }
                }
            }
        }
        item { SearchField(query, { query = it }, Modifier.padding(vertical = 8.dp)) }
        section("Common in the US", found.filter { it.starter }, state, vm)
        section("More languages", found.filterNot { it.starter }, state, vm)
        if (found.isEmpty()) item { Text("No language matches “$query”.", Modifier.padding(16.dp)) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(title: String, langs: List<Lang>, state: UiState, vm: AppViewModel) {
    if (langs.isEmpty()) return
    item(key = title) {
        Text(title, Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
    items(langs, key = { it.code }) { l ->
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            LanguageName(l, Modifier.weight(1f))
            when {
                l.code == "en" -> Text("Built in", Modifier.padding(end = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                l.code in state.downloading -> CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                l.code in state.downloaded -> IconButton({ vm.delete(l) }) { SmallIcon(R.drawable.ic_delete, "Remove ${l.name}") }
                else -> IconButton({ vm.download(listOf(l)) }) { SmallIcon(R.drawable.ic_download, "Download ${l.name}") }
            }
        }
    }
}

@Composable
private fun AutoDetectPack(state: UiState, vm: AppViewModel) = when (val p = state.pack) {
    PackState.Missing -> Panel("Auto-detect", "Recognizes which language is spoken and who is talking, offline. 190 MB.") {
        Button(vm::downloadPack) { Text("Download") }
    }
    is PackState.Downloading -> Panel("Auto-detect", "Downloading ${(p.progress * 100).toInt()}%. Keep Say it open.") {
        LinearProgressIndicator({ p.progress }, Modifier.weight(1f))
        TextButton(vm::cancelPack) { Text("Cancel") }
    }
    PackState.Ready -> Panel("Auto-detect", "Ready to use offline.") {
        TextButton(vm::deletePack) { Text("Remove") }
    }
}

@Composable
private fun Panel(title: String, body: String, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Surface(
    shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
) {
    Column(Modifier.padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions,
        )
    }
}
