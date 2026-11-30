package com.miorix.app.data

import com.miorix.app.network.BypassClient
import com.miorix.app.network.MangaSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class ChapterDownloader(
    private val root: File,
    private val client: BypassClient,
    private val store: LibraryStore
) {
    private val signatures = mapOf(
        "jpg" to byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte()),
        "png" to byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a),
        "gif" to "GIF8".toByteArray()
    )

    private fun safe(value: String): String =
        value.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1f]"), "_")
            .replace(Regex("\\s+"), " ").trim().trim('.').take(100)
            .ifEmpty { "untitled" }

    private fun extension(data: ByteArray): String? {
        for ((ext, sig) in signatures) {
            if (data.size >= sig.size && sig.indices.all { data[it] == sig[it] }) return ext
        }
        if (data.size >= 12 && data.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) &&
            data.copyOfRange(8, 12).contentEquals("WEBP".toByteArray())
        ) return "webp"
        return null
    }

    suspend fun download(
        source: MangaSource,
        series: SearchHit,
        chapter: ChapterInfo,
        dataSaver: Boolean,
        concurrency: Int
    ): File = withContext(Dispatchers.IO) {
        store.upsertSeries(series)
        store.upsertChapters(series.id, listOf(chapter))
        val pages = source.pages(chapter.id, dataSaver)
        require(pages.isNotEmpty()) { "no pages for ${chapter.id}" }
        val label = String.format(Locale.ROOT, "%09.3f", chapter.number)
        val key = Integer.toHexString(chapter.id.hashCode())
        val folder = File(root, "chapters/${safe(series.title)}/${label}_${safe(chapter.title)}_$key")
        if (!folder.isDirectory && !folder.mkdirs()) {
            throw IllegalStateException("cannot create ${folder.path}")
        }
        // A retry must not leave pages from an earlier, larger download behind.
        folder.listFiles()?.forEach { it.delete() }
        val parallel = concurrency.coerceIn(1, 16)
        val saved = pages.chunked(parallel).flatMap { batch ->
            batch.map { page ->
                async {
                    val bytes = client.getBytes(page.url, page.headers)
                    val ext = extension(bytes) ?: throw IllegalArgumentException("page ${page.index} is not an image")
                    val target = File(folder, String.format("%04d.%s", page.index, ext))
                    target.writeBytes(bytes)
                    target
                }
            }.awaitAll()
        }.sortedBy { it.name }
        store.markDownloaded(chapter.id, folder.absolutePath, saved.size)
        folder
    }
}
