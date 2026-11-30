package com.miorix.app.data

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File

private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

class LibraryStore(context: Context) {
    private val file = File(context.filesDir, "library.json")
    private val lock = Any()

    fun load(): LibraryData = synchronized(lock) {
        try {
            if (file.isFile) json.decodeFromString<LibraryData>(file.readText())
            else LibraryData()
        } catch (_: Exception) {
            LibraryData()
        }
    }

    private fun save(data: LibraryData) {
        file.writeText(json.encodeToString(LibraryData.serializer(), data))
    }

    fun upsertSeries(hit: SearchHit) = synchronized(lock) {
        val data = loadUnsafe()
        if (data.series.none { it.id == hit.id }) {
            data.series.add(
                StoredSeries(
                    id = hit.id,
                    source = hit.source,
                    title = hit.title,
                    author = hit.author,
                    cover = hit.cover
                )
            )
            save(data)
        }
    }

    fun upsertChapters(seriesId: String, chapters: List<ChapterInfo>) = synchronized(lock) {
        val data = loadUnsafe()
        val series = data.series.firstOrNull { it.id == seriesId } ?: return@synchronized
        for (chapter in chapters) {
            if (series.chapters.none { it.id == chapter.id }) {
                series.chapters.add(
                    StoredChapter(
                        id = chapter.id,
                        title = chapter.title,
                        number = chapter.number
                    )
                )
            }
        }
        series.chapters.sortBy { it.number }
        save(data)
    }

    fun markDownloaded(chapterId: String, path: String, pageCount: Int) = synchronized(lock) {
        val data = loadUnsafe()
        data.series.forEach { series ->
            series.chapters.firstOrNull { it.id == chapterId }?.let {
                it.downloaded = true
                it.path = path
                it.pageCount = pageCount
            }
        }
        save(data)
    }

    fun markRead(chapterId: String, read: Boolean = true) = synchronized(lock) {
        val data = loadUnsafe()
        data.series.forEach { series ->
            series.chapters.firstOrNull { it.id == chapterId }?.read = read
        }
        save(data)
    }

    fun chapter(chapterId: String): Pair<StoredSeries, StoredChapter>? = synchronized(lock) {
        val data = loadUnsafe()
        for (series in data.series) {
            val chapter = series.chapters.firstOrNull { it.id == chapterId }
            if (chapter != null) return@synchronized series to chapter
        }
        null
    }

    private fun loadUnsafe(): LibraryData = try {
        if (file.isFile) json.decodeFromString<LibraryData>(file.readText())
        else LibraryData()
    } catch (_: Exception) {
        LibraryData()
    }
}
