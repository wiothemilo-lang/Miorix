package com.miorix.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.miorix.app.data.AppConfig
import com.miorix.app.data.ChapterDownloader
import com.miorix.app.data.ChapterInfo
import com.miorix.app.data.ConfigStore
import com.miorix.app.data.LibraryData
import com.miorix.app.data.LibraryStore
import com.miorix.app.data.SearchHit
import com.miorix.app.data.SourceStore
import com.miorix.app.network.BypassClient
import com.miorix.app.network.InstallResult
import com.miorix.app.network.SourceRegistry
import com.miorix.app.network.UpdateInfo
import com.miorix.app.network.UpdateManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

enum class Screen { SEARCH, LIBRARY, SETTINGS, DETAIL, READER, UPDATE }

data class UiState(
    val screen: Screen = Screen.SEARCH,
    val query: String = "",
    val results: List<SearchHit> = emptyList(),
    val sourceId: String = "mangadex",
    val sourceNames: List<Pair<String, String>> = emptyList(),
    val selected: SearchHit? = null,
    val chapters: List<ChapterInfo> = emptyList(),
    val readerPath: String = "",
    val readerTitle: String = "",
    val busy: Boolean = false,
    val message: String = "",
    val library: LibraryData = LibraryData(),
    val config: AppConfig = AppConfig(),
    val sourcesJson: String = "{}",
    val updateInfo: UpdateInfo? = null,
    val updateIsNewer: Boolean = false,
    val updateBusy: Boolean = false,
    val updateProgress: Int = 0,
    val updateMessage: String = "",
    val updateFile: String = ""
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val application = app
    private val filesDir = app.filesDir
    private val configStore = ConfigStore(app)
    private val sourceStore = SourceStore(app)
    private val libraryStore = LibraryStore(app)
    private var config = configStore.load()
    private var client = BypassClient(config)
    private var registry = SourceRegistry(client, config, sourceStore.load())
    private val downloadRoot = File(filesDir, "downloads").apply { mkdirs() }
    private var downloader = ChapterDownloader(downloadRoot, client, libraryStore)
    private var updater = UpdateManager(app, client)

    var uiState by androidx.compose.runtime.mutableStateOf(UiState())
        private set

    init {
        StealthManager.apply(application, config.stealthMode)
        uiState = uiState.copy(
            library = libraryStore.load(),
            config = config,
            sourcesJson = sourceStore.raw(),
            sourceNames = registry.all.map { it.id to it.name }
        )
    }

    private fun update(block: UiState.() -> UiState) {
        uiState = uiState.block()
    }

    private fun rebuild(next: AppConfig) {
        config = next
        client = BypassClient(config)
        registry = SourceRegistry(client, config, sourceStore.load())
        downloader = ChapterDownloader(downloadRoot, client, libraryStore)
        updater = UpdateManager(application, client)
    }

    fun setTab(screen: Screen) = update { copy(screen = screen, message = "") }

    fun setQuery(value: String) = update { copy(query = value) }

    fun setSource(id: String) = update { copy(sourceId = id) }

    fun setConfigField(transform: (AppConfig) -> AppConfig) = update {
        copy(config = transform(config))
    }

    fun setSourcesJson(value: String) = update { copy(sourcesJson = value) }

    fun setStealth(value: Boolean) {
        val next = config.copy(stealthMode = value)
        config = next
        configStore.save(next)
        StealthManager.apply(application, value)
        update { copy(config = next, message = if (value) "stealth on" else "stealth off") }
    }

    fun openUpdate() = update { copy(screen = Screen.UPDATE, message = "") }

    fun checkUpdate() = viewModelScope.launch {
        update { copy(updateBusy = true, updateMessage = "", updateProgress = 0) }
        try {
            val info = updater.check()
            val newer = updater.isNewer(info)
            update {
                copy(
                    updateInfo = info,
                    updateIsNewer = newer,
                    updateBusy = false,
                    updateMessage = if (newer) "update available: ${info.version}" else "already current: ${info.version}"
                )
            }
        } catch (e: Exception) {
            update { copy(updateBusy = false, updateMessage = e.message ?: "update check failed") }
        }
    }

    fun downloadUpdate() = viewModelScope.launch {
        val info = uiState.updateInfo ?: return@launch
        update { copy(updateBusy = true, updateMessage = "", updateProgress = 0) }
        try {
            val file = updater.download(info) { percent ->
                update { copy(updateProgress = percent) }
            }
            update {
                copy(
                    updateBusy = false,
                    updateProgress = 100,
                    updateFile = file.absolutePath,
                    updateMessage = "verified ${file.name}"
                )
            }
        } catch (e: Exception) {
            update { copy(updateBusy = false, updateMessage = e.message ?: "download failed") }
        }
    }

    fun installUpdate() {
        val path = uiState.updateFile
        if (path.isBlank()) {
            update { copy(updateMessage = "download first") }
            return
        }
        val result = updater.install(File(path))
        val message = when (result) {
            InstallResult.LAUNCHED -> "installer opened"
            InstallResult.PERMISSION_NEEDED -> "allow unknown sources, then install again"
            InstallResult.FAILED -> updater.lastError ?: "install failed"
        }
        update { copy(updateMessage = message) }
    }

    fun search() = viewModelScope.launch {
        update { copy(busy = true, message = "") }
        try {
            val found = registry.find(uiState.sourceId).search(uiState.query).distinctBy { it.id }
            update { copy(results = found, busy = false, message = "${found.size} result(s)") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            update { copy(busy = false, message = e.message ?: "search failed") }
        }
    }

    fun openSeries(hit: SearchHit) = viewModelScope.launch {
        update { copy(busy = true, message = "") }
        try {
            val source = registry.find(hit.source)
            val chapters = source.chapters(hit.id, config.language)
            libraryStore.upsertSeries(hit)
            libraryStore.upsertChapters(hit.id, chapters)
            update {
                copy(
                    selected = hit,
                    chapters = chapters,
                    busy = false,
                    screen = Screen.DETAIL,
                    library = libraryStore.load()
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            update { copy(busy = false, message = e.message ?: "chapter load failed") }
        }
    }

    fun download(chapter: ChapterInfo) = viewModelScope.launch {
        val hit = uiState.selected ?: return@launch
        update { copy(busy = true, message = "") }
        try {
            val source = registry.find(hit.source)
            val folder = downloader.download(source, hit, chapter, config.dataSaver, config.concurrency)
            update {
                copy(
                    busy = false,
                    message = "saved ${folder.name}",
                    library = libraryStore.load()
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            update { copy(busy = false, message = e.message ?: "download failed") }
        }
    }

    fun downloadAll() = viewModelScope.launch {
        val hit = uiState.selected ?: return@launch
        update { copy(busy = true, message = "") }
        var count = 0
        val failures = mutableListOf<String>()
        try {
            val source = registry.find(hit.source)
            for (chapter in uiState.chapters) {
                val stored = libraryStore.chapter(chapter.id)?.second
                if (stored?.downloaded == true) continue
                try {
                    downloader.download(source, hit, chapter, config.dataSaver, config.concurrency)
                    count++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures.add(e.message ?: "chapter failed")
                }
            }
            val suffix = if (failures.isEmpty()) "" else " · ${failures.size} failed: ${failures.first()}"
            update { copy(busy = false, message = "$count chapter(s) saved$suffix", library = libraryStore.load()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            update { copy(busy = false, message = e.message ?: "download all failed") }
        }
    }

    fun readChapter(chapterId: String) {
        val entry = libraryStore.chapter(chapterId) ?: return
        if (!entry.second.downloaded) {
            update { copy(message = "chapter is not downloaded") }
            return
        }
        libraryStore.markRead(chapterId)
        update {
            copy(
                screen = Screen.READER,
                readerPath = entry.second.path,
                readerTitle = entry.first.title,
                library = libraryStore.load()
            )
        }
    }

    fun back() = update {
        val destination = when (screen) {
            Screen.READER -> Screen.LIBRARY
            Screen.UPDATE -> Screen.SETTINGS
            else -> Screen.SEARCH
        }
        copy(screen = destination, message = "")
    }

    fun saveSettings() = viewModelScope.launch {
        try {
            configStore.save(uiState.config)
            rebuild(uiState.config)
            val names = registry.all.map { it.id to it.name }
            val current = uiState.sourceId
            update {
                copy(
                    message = "settings saved",
                    sourceNames = names,
                    sourceId = validSourceId(names, current),
                    library = libraryStore.load()
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            update { copy(message = e.message ?: "settings save failed") }
        }
    }

    fun saveSources() = viewModelScope.launch {
        try {
            sourceStore.save(uiState.sourcesJson)
            rebuild(uiState.config)
            val names = registry.all.map { it.id to it.name }
            val current = uiState.sourceId
            update {
                copy(
                    message = "sources saved",
                    sourcesJson = sourceStore.raw(),
                    sourceNames = names,
                    sourceId = validSourceId(names, current)
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            update { copy(message = e.message ?: "invalid source json") }
        }
    }

    private fun validSourceId(names: List<Pair<String, String>>, current: String): String =
        current.takeIf { id -> names.any { it.first == id } } ?: names.firstOrNull()?.first ?: "mangadex"
}
