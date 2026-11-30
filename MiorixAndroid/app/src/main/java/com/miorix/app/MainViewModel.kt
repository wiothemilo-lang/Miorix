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
import com.miorix.app.network.SourceRegistry
import kotlinx.coroutines.launch
import java.io.File

enum class Screen { SEARCH, LIBRARY, SETTINGS, DETAIL, READER }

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
    val sourcesJson: String = "{}"
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val filesDir = app.filesDir
    private val configStore = ConfigStore(app)
    private val sourceStore = SourceStore(app)
    private val libraryStore = LibraryStore(app)
    private var config = configStore.load()
    private var client = BypassClient(config)
    private var registry = SourceRegistry(client, config, sourceStore.load())
    private val downloader = ChapterDownloader(
        File(filesDir, "downloads").apply { mkdirs() },
        client,
        libraryStore
    )

    var uiState by androidx.compose.runtime.mutableStateOf(UiState())
        private set

    init {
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
    }

    fun setTab(screen: Screen) = update { copy(screen = screen, message = "") }

    fun setQuery(value: String) = update { copy(query = value) }

    fun setSource(id: String) = update { copy(sourceId = id) }

    fun setConfigField(transform: (AppConfig) -> AppConfig) = update {
        copy(config = transform(config))
    }

    fun setSourcesJson(value: String) = update { copy(sourcesJson = value) }

    fun search() = viewModelScope.launch {
        update { copy(busy = true, message = "") }
        try {
            val found = registry.find(uiState.sourceId).search(uiState.query)
            update { copy(results = found, busy = false, message = "${found.size} result(s)") }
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
        } catch (e: Exception) {
            update { copy(busy = false, message = e.message ?: "download failed") }
        }
    }

    fun downloadAll() = viewModelScope.launch {
        val hit = uiState.selected ?: return@launch
        val source = registry.find(hit.source)
        var count = 0
        update { copy(busy = true, message = "") }
        for (chapter in uiState.chapters) {
            val stored = libraryStore.chapter(chapter.id)?.second
            if (stored?.downloaded == true) continue
            try {
                downloader.download(source, hit, chapter, config.dataSaver, config.concurrency)
                count++
            } catch (e: Exception) {
                update { copy(message = e.message ?: "chapter failed") }
            }
        }
        update { copy(busy = false, message = "$count chapter(s) saved", library = libraryStore.load()) }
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
        copy(
            screen = if (screen == Screen.READER) Screen.LIBRARY else Screen.SEARCH,
            message = ""
        )
    }

    fun saveSettings() = viewModelScope.launch {
        configStore.save(uiState.config)
        rebuild(uiState.config)
        update {
            copy(
                message = "settings saved",
                sourceNames = registry.all.map { it.id to it.name },
                library = libraryStore.load()
            )
        }
    }

    fun saveSources() = viewModelScope.launch {
        try {
            sourceStore.save(uiState.sourcesJson)
            rebuild(config)
            update {
                copy(
                    message = "sources saved",
                    sourcesJson = sourceStore.raw(),
                    sourceNames = registry.all.map { it.id to it.name }
                )
            }
        } catch (e: Exception) {
            update { copy(message = e.message ?: "invalid source json") }
        }
    }
}
