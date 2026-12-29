package io.github.nooknfi.sayit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nooknfi.sayit.AppViewModel
import io.github.nooknfi.sayit.Mode
import io.github.nooknfi.sayit.R
import io.github.nooknfi.sayit.Tab
import io.github.nooknfi.sayit.UiState
import io.github.nooknfi.sayit.core.Lang
import io.github.nooknfi.sayit.core.Languages

@Composable
fun SayItApp(state: UiState, vm: AppViewModel, listen: (Mode) -> Unit, installVoices: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        val r = snackbar.showSnackbar(m.text, if (m.installVoices) "Get voices" else null, duration = SnackbarDuration.Long)
        if (r == SnackbarResult.ActionPerformed) installVoices()
        vm.messageShown()
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                for ((tab, label, icon) in listOf(
                    Triple(Tab.SPEAK, "Speak", R.drawable.ic_chat),
                    Triple(Tab.TRANSLATE, "Translate", R.drawable.ic_translate),
                    Triple(Tab.LANGUAGES, "Languages", R.drawable.ic_download),
                )) NavigationBarItem(
                    selected = state.tab == tab,
                    onClick = { vm.openTab(tab) },
                    icon = { Icon(painterResource(icon), null) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("tab_$tab"),
                )
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).consumeWindowInsets(pad).imePadding()) {
            when (state.tab) {
                Tab.SPEAK -> SpeakScreen(state, vm, installVoices)
                Tab.TRANSLATE -> TranslateScreen(state, vm, listen)
                Tab.LANGUAGES -> LanguagesScreen(state, vm, installVoices)
            }
        }
    }
    if (state.offerPack) AlertDialog(
        onDismissRequest = vm::dismissPackOffer,
        title = { Text("Download auto-detect?") },
        text = { Text("Auto-detect needs a one-time 190 MB download. After that it works offline, and what it hears stays on your phone.") },
        confirmButton = { TextButton(vm::downloadPack) { Text("Download") } },
        dismissButton = { TextButton(vm::dismissPackOffer) { Text("Not now") } },
    )
}

/** A labelled button that opens the language list. */
@Composable
fun LanguageButton(label: String, lang: Lang, onPick: (Lang) -> Unit, modifier: Modifier = Modifier, tag: String = "") {
    var open by remember { mutableStateOf(false) }
    Surface(
        onClick = { open = true },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.testTag(tag),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(lang.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.ic_down), null)
        }
    }
    if (open) LanguageSheet(lang, { open = false }) { open = false; onPick(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageSheet(current: Lang, close: () -> Unit, pick: (Lang) -> Unit) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SearchField(query, { query = it }, Modifier.padding(horizontal = 16.dp))
        LazyColumn(Modifier.testTag("language_list")) {
            items(matching(query), key = { it.code }) { l ->
                Row(
                    Modifier.fillMaxWidth().clickable { pick(l) }.padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LanguageName(l, Modifier.weight(1f))
                    if (l == current) Icon(painterResource(R.drawable.ic_check), "Selected", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

fun matching(query: String): List<Lang> {
    val q = query.trim()
    return if (q.isEmpty()) Languages.all else Languages.all.filter { it.name.contains(q, true) || it.nativeName.contains(q, true) }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(),
    placeholder = { Text("Find a language") }, singleLine = true, shape = RoundedCornerShape(16.dp),
)

@Composable
fun LanguageName(l: Lang, modifier: Modifier = Modifier) = Column(modifier) {
    Text(l.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    if (l.nativeName != l.name) Text(l.nativeName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun SmallIcon(id: Int, description: String?) = Icon(painterResource(id), description, Modifier.size(20.dp))
