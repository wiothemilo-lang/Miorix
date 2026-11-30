package com.miorix.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.miorix.app.data.ConfigStore
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ConfigStore(this).load().stealthMode) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        setContent {
            MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme()) {
                val vm: MainViewModel = viewModel()
                AppRoot(vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: MainViewModel) {
    val state = vm.uiState
    BackHandler(enabled = state.screen in setOf(Screen.DETAIL, Screen.READER, Screen.UPDATE)) {
        vm.back()
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (state.screen) {
                            Screen.SEARCH -> "Miorix — search"
                            Screen.LIBRARY -> "Miorix — library"
                            Screen.SETTINGS -> "Miorix — settings"
                            Screen.DETAIL -> state.selected?.title ?: "Series"
                            Screen.READER -> state.readerTitle
                            Screen.UPDATE -> "Miorix — update"
                        }
                    )
                }
            )
        },
        bottomBar = {
            if (state.screen in setOf(Screen.SEARCH, Screen.LIBRARY, Screen.SETTINGS)) {
                NavigationBar {
                    NavigationBarItem(
                        selected = state.screen == Screen.SEARCH,
                        onClick = { vm.setTab(Screen.SEARCH) },
                        label = { Text("Search") },
                        icon = {}
                    )
                    NavigationBarItem(
                        selected = state.screen == Screen.LIBRARY,
                        onClick = { vm.setTab(Screen.LIBRARY) },
                        label = { Text("Library") },
                        icon = {}
                    )
                    NavigationBarItem(
                        selected = state.screen == Screen.SETTINGS,
                        onClick = { vm.setTab(Screen.SETTINGS) },
                        label = { Text("Settings") },
                        icon = {}
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (state.screen) {
                Screen.SEARCH -> SearchScreen(vm)
                Screen.LIBRARY -> LibraryScreen(vm)
                Screen.SETTINGS -> SettingsScreen(vm)
                Screen.DETAIL -> DetailScreen(vm)
                Screen.READER -> ReaderScreen(vm)
                Screen.UPDATE -> UpdateScreen(vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: MainViewModel) {
    val state = vm.uiState
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Button(onClick = { expanded = true }) {
            Text(state.sourceNames.firstOrNull { it.first == state.sourceId }?.second ?: state.sourceId)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.sourceNames.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = { vm.setSource(id); expanded = false }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.query,
            onValueChange = vm::setQuery,
            label = { Text("Title") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = vm::search, enabled = !state.busy) { Text("Search") }
            if (state.busy) {
                Spacer(Modifier.width(12.dp))
                CircularProgressIndicator(Modifier.height(24.dp))
            }
        }
        Text(state.message)
        LazyColumn {
            items(state.results, key = { it.id }) { hit ->
                Card(
                    onClick = { vm.openSeries(hit) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(Modifier.padding(12.dp)) {
                        if (hit.cover.isNotBlank()) {
                            AsyncImage(
                                model = hit.cover,
                                contentDescription = null,
                                modifier = Modifier.width(48.dp).height(72.dp),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Column {
                            Text(hit.title, style = MaterialTheme.typography.titleMedium)
                            Text(hit.author, style = MaterialTheme.typography.bodySmall)
                            Text("source: ${hit.source}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(vm: MainViewModel) {
    val state = vm.uiState
    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        items(state.library.series, key = { it.id }) { series ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(series.title, style = MaterialTheme.typography.titleMedium)
                    Text("source: ${series.source} · ${series.chapters.count { it.downloaded }}/${series.chapters.size} downloaded")
                    series.chapters.filter { it.downloaded }.forEach { chapter ->
                        Button(
                            onClick = { vm.readChapter(chapter.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Read ${chapter.number} — ${chapter.title}")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(vm: MainViewModel) {
    val state = vm.uiState
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row {
            Button(onClick = vm::back) { Text("Back") }
            Spacer(Modifier.width(12.dp))
            Button(onClick = vm::downloadAll, enabled = !state.busy) { Text("Download all") }
        }
        Text(state.message)
        LazyColumn {
            items(state.chapters, key = { it.id }) { chapter ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${chapter.number} — ${chapter.title}")
                            Text(chapter.group, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { vm.download(chapter) }, enabled = !state.busy) {
                            Text("Get")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(vm: MainViewModel) {
    val state = vm.uiState
    Column(Modifier.fillMaxSize()) {
        Button(onClick = vm::back, modifier = Modifier.padding(12.dp)) { Text("Back") }
        val images = remember(state.readerPath) {
            File(state.readerPath).listFiles()
                ?.filter { it.extension.lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp") }
                ?.sortedBy { it.name }
                .orEmpty()
        }
        LazyColumn {
            items(images, key = { it.absolutePath }) { image ->
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth
                )
            }
        }
        if (images.isEmpty()) Text("no pages in ${state.readerPath}", Modifier.padding(16.dp))
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val state = vm.uiState
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) {
        OutlinedTextField(
            value = state.config.proxyHost,
            onValueChange = { value -> vm.setConfigField { it.copy(proxyHost = value) } },
            label = { Text("Proxy host") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.config.proxyPort.toString(),
            onValueChange = { value -> vm.setConfigField { it.copy(proxyPort = value.toIntOrNull() ?: 0) } },
            label = { Text("Proxy port") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.config.proxyType,
            onValueChange = { value -> vm.setConfigField { it.copy(proxyType = value) } },
            label = { Text("Proxy type (HTTP or SOCKS)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.config.proxyList,
            onValueChange = { value -> vm.setConfigField { it.copy(proxyList = value) } },
            label = { Text("Proxy list (host:port:TYPE, one per line)") },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 4
        )
        OutlinedTextField(
            value = state.config.dohProvider,
            onValueChange = { value -> vm.setConfigField { it.copy(dohProvider = value) } },
            label = { Text("DNS-over-HTTPS URL") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.config.flaresolverrUrl,
            onValueChange = { value -> vm.setConfigField { it.copy(flaresolverrUrl = value) } },
            label = { Text("FlareSolverr URL (optional)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.config.language,
            onValueChange = { value -> vm.setConfigField { it.copy(language = value) } },
            label = { Text("Chapter language") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.config.concurrency.toString(),
            onValueChange = { value -> vm.setConfigField { it.copy(concurrency = value.toIntOrNull() ?: 4) } },
            label = { Text("Concurrent page fetches") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = state.config.dataSaver,
                onCheckedChange = { value -> vm.setConfigField { it.copy(dataSaver = value) } }
            )
            Spacer(Modifier.width(8.dp))
            Text("Data saver pages")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = state.config.stealthMode,
                onCheckedChange = { value -> vm.setStealth(value) }
            )
            Spacer(Modifier.width(8.dp))
            Text("Stealth launcher (Device Care)")
        }
        Button(onClick = vm::saveSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Save settings")
        }
        Button(onClick = vm::openUpdate, modifier = Modifier.fillMaxWidth()) {
            Text("Check for updates")
        }
        Spacer(Modifier.height(16.dp))
        Text("Sources JSON", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = state.sourcesJson,
            onValueChange = vm::setSourcesJson,
            modifier = Modifier.fillMaxWidth().height(220.dp),
            maxLines = 12
        )
        Button(onClick = vm::saveSources, modifier = Modifier.fillMaxWidth()) {
            Text("Save sources")
        }
        Text(state.message)
        Text(
            "No root needed. Files stay in the app's private storage. " +
                "Point sources at endpoints you are authorised to use.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

@Composable
fun UpdateScreen(vm: MainViewModel) {
    val state = vm.uiState
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) {
        Button(onClick = vm::back) { Text("Back") }
        Spacer(Modifier.height(12.dp))
        Button(onClick = vm::checkUpdate, enabled = !state.updateBusy) { Text("Check for updates") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = vm::downloadUpdate,
            enabled = !state.updateBusy && state.updateInfo != null
        ) { Text("Download") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = vm::installUpdate,
            enabled = state.updateFile.isNotBlank() && !state.updateBusy
        ) { Text("Install") }
        Spacer(Modifier.height(12.dp))
        if (state.updateBusy) {
            LinearProgressIndicator(
                progress = { state.updateProgress / 100f },
                modifier = Modifier.fillMaxWidth()
            )
            Text("${state.updateProgress}%")
        }
        Text(state.updateMessage)
        state.updateInfo?.let { info ->
            Text("Latest: ${info.name} (${info.version})", style = MaterialTheme.typography.titleMedium)
            Text("Size: ${info.size / 1024 / 1024} MB")
            Text("Checksum: ${info.digest.take(24)}…")
            Text(info.notes)
        }
    }
}
