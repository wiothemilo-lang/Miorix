package com.miorix.app.network

import com.miorix.app.data.AppConfig
import com.miorix.app.data.ChapterInfo
import com.miorix.app.data.PageInfo
import com.miorix.app.data.SearchHit
import com.miorix.app.data.SourceDefinition
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder

interface MangaSource {
    val id: String
    val name: String
    suspend fun search(query: String, limit: Int = 20): List<SearchHit>
    suspend fun series(seriesId: String): SearchHit
    suspend fun chapters(seriesId: String, language: String): List<ChapterInfo>
    suspend fun pages(chapterId: String, dataSaver: Boolean): List<PageInfo>
}

class MangaDexSource(
    private val client: BypassClient,
    private val config: AppConfig
) : MangaSource {
    override val id = "mangadex"
    override val name = "MangaDex"
    private val api = "https://api.mangadex.org"
    private val covers = "https://uploads.mangadex.org/covers"

    private fun apiUrl(vararg segments: String): HttpUrl.Builder {
        val builder = HttpUrl.Builder().scheme("https").host("api.mangadex.org")
        segments.forEach { builder.addPathSegment(it) }
        return builder
    }

    override suspend fun search(query: String, limit: Int): List<SearchHit> {
        val url = apiUrl("manga")
            .addQueryParameter("title", query)
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("includes[]", "cover_art")
            .addQueryParameter("includes[]", "author")
            .addQueryParameter("order[relevance]", "desc")
            .build()
        val root = client.getJson(url.toString()).jsonObject
        val items = root["data"]?.jsonArray ?: JsonArray(emptyList<JsonElement>())
        return items.map { hit(it.jsonObject) }
    }

    private fun hit(item: JsonObject): SearchHit {
        val mangaId = item["id"]?.jsonPrimitive?.content.orEmpty()
        val attrs = item["attributes"]?.jsonObject ?: JsonObject(emptyMap<String, JsonElement>())
        val titles = attrs["title"]?.jsonObject ?: JsonObject(emptyMap<String, JsonElement>())
        val title = titles["en"]?.jsonPrimitive?.content
            ?: titles.values.firstOrNull()?.jsonPrimitive?.content
            ?: "Untitled"
        val descriptions = attrs["description"]?.jsonObject ?: JsonObject(emptyMap<String, JsonElement>())
        val summary = descriptions["en"]?.jsonPrimitive?.content
            ?: descriptions.values.firstOrNull()?.jsonPrimitive?.content
            ?: ""
        var cover = ""
        var author = ""
        val relationships = item["relationships"]?.jsonArray ?: JsonArray(emptyList<JsonElement>())
        for (rel in relationships) {
            val obj = rel.jsonObject
            val relAttrs = obj["attributes"]?.jsonObject ?: JsonObject(emptyMap<String, JsonElement>())
            when (obj["type"]?.jsonPrimitive?.content) {
                "cover_art" -> {
                    val file = relAttrs["fileName"]?.jsonPrimitive?.content.orEmpty()
                    if (file.isNotBlank()) cover = "$covers/$mangaId/$file.256.jpg"
                }
                "author" -> if (author.isBlank()) {
                    author = relAttrs["name"]?.jsonPrimitive?.content.orEmpty()
                }
            }
        }
        return SearchHit(mangaId, title, id, author, cover, summary.take(600))
    }

    override suspend fun series(seriesId: String): SearchHit {
        val url = apiUrl("manga", seriesId)
            .addQueryParameter("includes[]", "cover_art")
            .addQueryParameter("includes[]", "author")
            .build()
        return hit(client.getJson(url.toString()).jsonObject["data"]?.jsonObject ?: JsonObject(emptyMap<String, JsonElement>()))
    }

    override suspend fun chapters(seriesId: String, language: String): List<ChapterInfo> {
        val result = mutableListOf<ChapterInfo>()
        var offset = 0
        while (true) {
            val url = apiUrl("manga", seriesId, "feed")
                .addQueryParameter("translatedLanguage[]", language)
                .addQueryParameter("order[chapter]", "asc")
                .addQueryParameter("limit", "500")
                .addQueryParameter("offset", offset.toString())
                .addQueryParameter("includes[]", "scanlation_group")
                .build()
            val root = client.getJson(url.toString()).jsonObject
            val items = root["data"]?.jsonArray ?: JsonArray(emptyList<JsonElement>())
            for (element in items) {
                val item = element.jsonObject
                val attrs = item["attributes"]?.jsonObject ?: JsonObject(emptyMap<String, JsonElement>())
                val chapterId = item["id"]?.jsonPrimitive?.content.orEmpty()
                val rawNumber = attrs["chapter"]?.jsonPrimitive?.content.orEmpty()
                val number = rawNumber.toFloatOrNull() ?: 0f
                val title = attrs["title"]?.jsonPrimitive?.content
                    ?: "Chapter ${rawNumber.ifBlank { "?" }}"
                var group = ""
                val rels = item["relationships"]?.jsonArray ?: JsonArray(emptyList<JsonElement>())
                for (rel in rels) {
                    val obj = rel.jsonObject
                    if (obj["type"]?.jsonPrimitive?.content == "scanlation_group") {
                        val relAttrs = obj["attributes"]?.jsonObject
                            ?: JsonObject(emptyMap<String, JsonElement>())
                        group = relAttrs["name"]?.jsonPrimitive?.content.orEmpty()
                        break
                    }
                }
                result.add(
                    ChapterInfo(
                        id = chapterId,
                        seriesId = seriesId,
                        title = title,
                        number = number,
                        language = attrs["translatedLanguage"]?.jsonPrimitive?.content ?: language,
                        group = group
                    )
                )
            }
            offset += items.size
            val total = root["total"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            if (items.isEmpty() || offset >= total) break
        }
        return result
    }

    override suspend fun pages(chapterId: String, dataSaver: Boolean): List<PageInfo> {
        val root = client.getJson("$api/at-home/server/$chapterId").jsonObject
        val base = root["baseUrl"]?.jsonPrimitive?.content?.trimEnd('/').orEmpty()
        val chapter = root["chapter"]?.jsonObject ?: JsonObject(emptyMap<String, JsonElement>())
        val hash = chapter["hash"]?.jsonPrimitive?.content.orEmpty()
        val key = if (dataSaver) "dataSaver" else "data"
        val mode = if (dataSaver) "data-saver" else "data"
        val files = chapter[key]?.jsonArray ?: JsonArray(emptyList<JsonElement>())
        return files.mapIndexed { index, element ->
            val name = element.jsonPrimitive.content
            PageInfo(index, "$base/$mode/$hash/$name")
        }
    }
}

class HtmlSource(
    private val client: BypassClient,
    private val def: SourceDefinition
) : MangaSource {
    override val id = def.id
    override val name = def.name

    private fun absolute(href: String, base: String): String =
        if (href.isBlank()) "" else URI(base).resolve(href).toString()

    private fun text(node: Element?, selector: String): String {
        if (node == null) return ""
        return if (selector.isBlank()) node.text().trim()
        else node.selectFirst(selector)?.text()?.trim().orEmpty()
    }

    private fun attr(node: Element?, selector: String, name: String): String {
        if (node == null || name.isBlank()) return ""
        val target = if (selector.isBlank()) node else node.selectFirst(selector) ?: return ""
        return target.attr(name).trim()
    }

    private suspend fun document(url: String) = Jsoup.parse(client.getText(url))

    override suspend fun search(query: String, limit: Int): List<SearchHit> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val path = def.search.path.replace("{q}", encoded)
        val url = URI(def.baseUrl).resolve(path).toString()
        val doc = document(url)
        return doc.select(def.search.item).take(limit).mapNotNull { node ->
            val href = attr(node, def.search.link, "href")
            if (href.isBlank()) return@mapNotNull null
            val cover = attr(node, def.search.cover, "src")
            SearchHit(
                id = absolute(href, url),
                title = text(node, def.search.title),
                source = id,
                author = text(node, def.search.author),
                cover = if (cover.isBlank()) "" else absolute(cover, url)
            )
        }
    }

    override suspend fun series(seriesId: String): SearchHit {
        val doc = document(seriesId)
        val cover = attr(doc, def.chapters.series.cover, "src")
        val title = text(doc, def.chapters.series.title).ifBlank {
            seriesId.trimEnd('/').substringAfterLast('/')
        }
        return SearchHit(
            id = seriesId,
            title = title,
            source = id,
            cover = if (cover.isBlank()) "" else absolute(cover, seriesId)
        )
    }

    override suspend fun chapters(seriesId: String, language: String): List<ChapterInfo> {
        val doc = document(seriesId)
        return doc.select(def.chapters.item).mapIndexed { index, node ->
            val href = attr(node, def.chapters.link, "href")
            val label = text(node, def.chapters.title)
            val raw = attr(node, "", def.chapters.numberAttr).ifBlank { label }
            val digits = raw.filter { it.isDigit() || it == '.' }.trim('.')
            val number = digits.toFloatOrNull() ?: (index + 1).toFloat()
            ChapterInfo(
                id = absolute(href, seriesId),
                seriesId = seriesId,
                title = label.ifBlank { "Chapter ${number.toInt()}" },
                number = number,
                language = language
            )
        }.filter { it.id.isNotBlank() }
    }

    override suspend fun pages(chapterId: String, dataSaver: Boolean): List<PageInfo> {
        val doc = document(chapterId)
        val candidates = listOf(def.pages.imageAttr, "data-src", "data-original", "src")
            .filter { it.isNotBlank() }
            .distinct()
        return doc.select(def.pages.item).mapIndexedNotNull { index, node ->
            var url = ""
            for (candidate in candidates) {
                val value = attr(node, "", candidate)
                if (value.isNotBlank()) {
                    url = absolute(value, chapterId)
                    break
                }
            }
            if (url.isBlank()) null else PageInfo(index, url, mapOf("Referer" to chapterId))
        }
    }
}

class SourceRegistry(
    client: BypassClient,
    config: AppConfig,
    definitions: Map<String, SourceDefinition>
) {
    val all: List<MangaSource> = buildList {
        add(MangaDexSource(client, config))
        definitions.values.forEach { add(HtmlSource(client, it)) }
    }

    fun find(id: String): MangaSource = all.firstOrNull { it.id == id }
        ?: throw IllegalArgumentException("unknown source: $id")
}
