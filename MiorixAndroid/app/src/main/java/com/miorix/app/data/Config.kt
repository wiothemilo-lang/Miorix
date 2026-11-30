package com.miorix.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

@Serializable
data class AppConfig(
    val dohProvider: String = "https://cloudflare-dns.com/dns-query",
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val proxyType: String = "HTTP",
    val flaresolverrUrl: String = "",
    val proxyList: String = "",
    val dohFallbacks: List<String> = listOf(
        "https://dns.google/dns-query",
        "https://dns.cloudflare.com/dns-query"
    ),
    val mirrors: Map<String, String> = emptyMap(),
    val language: String = "en",
    val dataSaver: Boolean = false,
    val stealthMode: Boolean = false,
    val concurrency: Int = 4,
    val userAgents: List<String> = listOf(
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"
    )
)

@Serializable
data class SelectorGroup(
    val path: String = "",
    val item: String = "",
    val title: String = "",
    val link: String = "",
    val cover: String = "",
    val author: String = "",
    val numberAttr: String = "",
    val imageAttr: String = "",
    val series: SeriesSelectors = SeriesSelectors()
)

@Serializable
data class SeriesSelectors(
    val title: String = "h1",
    val cover: String = ""
)

@Serializable
data class SourceDefinition(
    val id: String,
    val name: String,
    val baseUrl: String,
    val search: SelectorGroup = SelectorGroup(),
    val chapters: SelectorGroup = SelectorGroup(),
    val pages: SelectorGroup = SelectorGroup()
)

class ConfigStore(private val context: Context) {
    private val file = File(context.filesDir, "config.json")

    fun load(): AppConfig = try {
        if (file.isFile) json.decodeFromString<AppConfig>(file.readText()) else AppConfig()
    } catch (_: Exception) {
        AppConfig()
    }

    fun save(config: AppConfig) {
        file.writeText(json.encodeToString(AppConfig.serializer(), config))
    }
}

class SourceStore(private val context: Context) {
    private val file = File(context.filesDir, "sources.json")

    fun load(): Map<String, SourceDefinition> = try {
        if (file.isFile) {
            json.decodeFromString<Map<String, SourceDefinition>>(file.readText())
        } else {
            emptyMap()
        }
    } catch (_: Exception) {
        emptyMap()
    }

    fun save(rawJson: String) {
        val parsed = json.decodeFromString<Map<String, SourceDefinition>>(rawJson)
        require(parsed.values.all { it.id.isNotBlank() && it.baseUrl.isNotBlank() }) {
            "every source needs id and baseUrl"
        }
        val ids = parsed.values.map { it.id }
        require(ids.size == ids.toSet().size) { "duplicate source id" }
        file.writeText(
            json.encodeToString(
                MapSerializer(String.serializer(), SourceDefinition.serializer()),
                parsed
            )
        )
    }

    fun raw(): String = if (file.isFile) file.readText() else "{}"
}
