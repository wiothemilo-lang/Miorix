package com.miorix.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.miorix.app.data.ConfigStore
import com.miorix.app.ui.BenchBody
import com.miorix.app.ui.BenchButton
import com.miorix.app.ui.BenchCard
import com.miorix.app.ui.BenchField
import com.miorix.app.ui.BenchMeter
import com.miorix.app.ui.BenchNav
import com.miorix.app.ui.BenchNumber
import com.miorix.app.ui.BenchSmall
import com.miorix.app.ui.BenchToggle
import com.miorix.app.ui.BenchTopBar
import com.miorix.app.ui.BenchLabel
import com.miorix.app.ui.BenchTitle
import com.miorix.app.ui.Bench
import com.miorix.app.ui.SectionLabel
import com.miorix.app.ui.Space
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        if (ConfigStore(this).load().stealthMode) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        setContent {
            MaterialTheme(
                colorScheme = androidx.compose.material3.darkColorScheme(
                    background = Bench.Bg,
                    surface = Bench.Panel,
                    onBackground = Bench.Ink,
                    onSurface = Bench.Ink,
                    primary = Bench.Ember
                )
            ) {
                val vm: MainViewModel = viewModel()
                AppRoot(vm)
            }
        }
    }
}

@Composable
fun AppRoot(vm: MainViewModel) {
    val state = vm.uiState
    BackHandler(enabled = state.screen in setOf(Screen.DETAIL, Screen.READER, Screen.UPDATE)) {
        vm.back()
    }
    Box(Modifier.fillMaxSize().background(Bench.Bg)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            BenchTopBar(
                title = when (state.screen) {
                    Screen.SEARCH -> "SEARCH"
                    Screen.LIBRARY -> "LIBRARY"
                    Screen.SETTINGS -> "SETTINGS"
                    Screen.DETAIL -> state.selected?.title ?: "SERIES"
                    Screen.READER -> state.readerTitle
                    Screen.UPDATE -> "UPDATE"
                },
                onBack = if (state.screen in setOf(Screen.DETAIL, Screen.READER, Screen.UPDATE)) {
                    { vm.back() }
                } else {
                    null
                }
            )
            Box(Modifier.weight(1f)) {
                when (state.screen) {
                    Screen.SEARCH -> SearchScreen(vm)
                    Screen.LIBRARY -> LibraryScreen(vm)
                    Screen.SETTINGS -> SettingsScreen(vm)
                    Screen.DETAIL -> DetailScreen(vm)
                    Screen.READER -> ReaderScreen(vm)
                    Screen.UPDATE -> UpdateScreen(vm)
                }
            }
            if (state.screen in setOf(Screen.SEARCH, Screen.LIBRARY, Screen.SETTINGS)) {
                BenchNav(state.screen, { screen -> vm.setTab(screen) })
            }
        }
    }
}

@Composable
fun SearchScreen(vm: MainViewModel) {
    val state = vm.uiState
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(Space.LG)) {
        SectionLabel("SOURCE")
        Box {
            BenchButton(
                text = state.sourceNames.firstOrNull { it.first == state.sourceId }?.second ?: state.sourceId,
                onClick = { expanded = true },
                primary = false,
                modifier = Modifier.fillMaxWidth()
            )
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                state.sourceNames.forEach { (id, name) ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        onClick = { vm.setSource(id); expanded = false }
                    )
                }
            }
        }
        Spacer(Modifier.height(Space.MD))
        SectionLabel("TITLE")
        BenchField(
            value = state.query,
            onValueChange = { value -> vm.setQuery(value) },
            label = "search title",
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(Space.MD))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BenchButton("SEARCH", { vm.search() }, enabled = !state.busy)
            Spacer(Modifier.width(Space.MD))
            Text(if (state.busy) "working..." else "enter a title", style = BenchSmall)
        }
        if (state.message.isNotBlank()) {
            Spacer(Modifier.height(Space.SM))
            Text(state.message, style = BenchSmall)
        }
        Spacer(Modifier.height(Space.SM))
        LazyColumn {
            itemsIndexed(state.results, key = { _, hit -> hit.id }) { index, hit ->
                BenchCard(
                    onClick = { vm.openSeries(hit) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = Space.XS)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(String.format("%02d", index + 1), style = BenchNumber)
                        Spacer(Modifier.width(Space.MD))
                        if (hit.cover.isNotBlank()) {
                            AsyncImage(
                                model = hit.cover,
                                contentDescription = null,
                                modifier = Modifier
                                    .width(52.dp)
                                    .height(76.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.width(Space.MD))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(hit.title, style = BenchBody)
                            Spacer(Modifier.height(Space.XS))
                            Text(
                                "${hit.source}${if (hit.author.isNotBlank()) " · ${hit.author}" else ""}",
                                style = BenchSmall
                            )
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
    if (state.library.series.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("NO TICKETS ON THE RAIL", style = BenchLabel)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(Space.LG)) {
        items(state.library.series, key = { it.id }) { series ->
            BenchCard(Modifier.fillMaxWidth().padding(vertical = Space.XS)) {
                Text(series.title, style = BenchTitle)
                Spacer(Modifier.height(Space.XS))
                Text(
                    "${series.source} · ${series.chapters.count { it.downloaded }}/${series.chapters.size} downloaded",
                    style = BenchSmall
                )
                series.chapters.filter { it.downloaded }.forEach { chapter ->
                    Spacer(Modifier.height(Space.SM))
                    BenchButton(
                        text = "CH ${String.format("%.1f", chapter.number)} — ${chapter.title}",
                        onClick = { vm.readChapter(chapter.id) },
                        primary = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun DetailScreen(vm: MainViewModel) {
    val state = vm.uiState
    val downloaded = remember(state.library, state.selected?.id) {
        state.library.series.firstOrNull { it.id == state.selected?.id }
            ?.chapters?.filter { it.downloaded }?.map { it.id }?.toSet().orEmpty()
    }
    val chapters = remember(state.chapters) { state.chapters.distinctBy { it.id } }
    Column(Modifier.fillMaxSize().padding(Space.LG)) {
        BenchButton("DOWNLOAD ALL", { vm.downloadAll() }, enabled = !state.busy)
        if (state.message.isNotBlank()) {
            Spacer(Modifier.height(Space.SM))
            Text(state.message, style = BenchSmall)
        }
        Spacer(Modifier.height(Space.SM))
        LazyColumn {
            items(chapters, key = { it.id }) { chapter ->
                BenchCard(Modifier.fillMaxWidth().padding(vertical = Space.XS)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(String.format("%.1f", chapter.number), style = BenchNumber)
                            Spacer(Modifier.height(Space.XS))
                            Text(chapter.title, style = BenchBody)
                            if (chapter.group.isNotBlank()) {
                                Text(chapter.group, style = BenchSmall)
                            }
                        }
                        if (chapter.id in downloaded) {
                            Text("SAVED", style = BenchSmall.copy(color = Bench.Acid))
                        } else {
                            BenchButton("GET", { vm.download(chapter) }, enabled = !state.busy, primary = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReaderScreen(vm: MainViewModel) {
    val state = vm.uiState
    val images = remember(state.readerPath) {
        File(state.readerPath).listFiles()
            ?.filter { it.extension.lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp") }
            ?.sortedBy { it.name }
            .orEmpty()
    }
    if (images.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("NO PAGES IN THIS CHAPTER", style = BenchLabel)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().background(Color.Black)) {
        itemsIndexed(images, key = { _, image -> image.absolutePath }) { index, image ->
            Column(Modifier.fillMaxWidth().padding(bottom = Space.SM)) {
                Text(
                    "PAGE ${index + 1} / ${images.size}",
                    style = BenchSmall,
                    modifier = Modifier.padding(horizontal = Space.SM, vertical = Space.XS)
                )
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val state = vm.uiState
    val scroll = rememberScrollState()
    val activity = LocalContext.current as? ComponentActivity
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(Space.LG)) {
        SectionLabel("ROUTING")
        BenchField(state.config.proxyHost, { value -> vm.setConfigField { it.copy(proxyHost = value) } }, "proxy host", Modifier.fillMaxWidth())
        BenchField(state.config.proxyPort.toString(), { value -> vm.setConfigField { it.copy(proxyPort = value.toIntOrNull() ?: 0) } }, "proxy port", Modifier.fillMaxWidth())
        BenchField(state.config.proxyType, { value -> vm.setConfigField { it.copy(proxyType = value) } }, "proxy type — HTTP or SOCKS", Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.SM))
        BenchField(state.config.proxyList, { value -> vm.setConfigField { it.copy(proxyList = value) } }, "proxy list — host:port:TYPE per line", Modifier.fillMaxWidth(), singleLine = false, maxLines = 4)
        Spacer(Modifier.height(Space.SM))
        BenchField(state.config.dohProvider, { value -> vm.setConfigField { it.copy(dohProvider = value) } }, "dns-over-https", Modifier.fillMaxWidth())
        BenchField(state.config.flaresolverrUrl, { value -> vm.setConfigField { it.copy(flaresolverrUrl = value) } }, "flaresolverr url", Modifier.fillMaxWidth())
        BenchField(state.config.language, { value -> vm.setConfigField { it.copy(language = value) } }, "chapter language", Modifier.fillMaxWidth())
        BenchField(state.config.concurrency.toString(), { value -> vm.setConfigField { it.copy(concurrency = value.toIntOrNull() ?: 4) } }, "concurrent fetches", Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.SM))
        BenchToggle("data saver pages", state.config.dataSaver) { vm.setConfigField { cfg -> cfg.copy(dataSaver = it) } }
        BenchToggle("stealth launcher — Device Care", state.config.stealthMode) { value ->
            vm.setStealth(value)
            activity?.window?.let { window ->
                if (value) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        Spacer(Modifier.height(Space.MD))
        BenchButton("SAVE SETTINGS", { vm.saveSettings() }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.SM))
        BenchButton("CHECK FOR UPDATES", { vm.openUpdate() }, modifier = Modifier.fillMaxWidth(), primary = false)

        Spacer(Modifier.height(Space.XL))
        SectionLabel("SOURCE DEFINITIONS")
        BenchField(state.sourcesJson, { value -> vm.setSourcesJson(value) }, "sources json", Modifier.fillMaxWidth().height(220.dp), singleLine = false, maxLines = 12)
        Spacer(Modifier.height(Space.SM))
        BenchButton("SAVE SOURCES", { vm.saveSources() }, modifier = Modifier.fillMaxWidth(), primary = false)
        if (state.message.isNotBlank()) {
            Spacer(Modifier.height(Space.SM))
            Text(state.message, style = BenchSmall)
        }
        Spacer(Modifier.height(Space.XL))
        Text(
            "NO ROOT. FILES STAY IN APP STORAGE. POINT SOURCES AT ENDPOINTS YOU ARE AUTHORISED TO USE.",
            style = BenchLabel
        )
    }
}

@Composable
fun UpdateScreen(vm: MainViewModel) {
    val state = vm.uiState
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(Space.LG)) {
        BenchButton("CHECK", { vm.checkUpdate() }, enabled = !state.updateBusy)
        Spacer(Modifier.height(Space.SM))
        BenchButton("DOWNLOAD", { vm.downloadUpdate() }, enabled = !state.updateBusy && state.updateInfo != null)
        Spacer(Modifier.height(Space.SM))
        BenchButton("INSTALL", { vm.installUpdate() }, enabled = state.updateFile.isNotBlank() && !state.updateBusy, primary = false)
        Spacer(Modifier.height(Space.MD))
        if (state.updateBusy) {
            BenchMeter(state.updateProgress, Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.XS))
            Text("${state.updateProgress}%", style = BenchSmall)
        }
        if (state.updateMessage.isNotBlank()) {
            Text(state.updateMessage, style = BenchBody)
        }
        state.updateInfo?.let { info ->
            Spacer(Modifier.height(Space.MD))
            BenchCard(Modifier.fillMaxWidth()) {
                Text(info.name, style = BenchTitle)
                Spacer(Modifier.height(Space.XS))
                Text("VERSION ${info.version} · ${info.size / 1024 / 1024} MB", style = BenchLabel)
                Spacer(Modifier.height(Space.SM))
                Text("SHA-256", style = BenchLabel)
                Text(info.digest, style = BenchSmall)
                Spacer(Modifier.height(Space.SM))
                Text(info.notes, style = BenchBody)
            }
        }
    }
}
