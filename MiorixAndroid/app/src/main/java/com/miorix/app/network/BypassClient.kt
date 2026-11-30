package com.miorix.app.network

import com.miorix.app.data.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.Locale

private val json = Json { ignoreUnknownKeys = true }
private val BLOCK_STATUS = setOf(401, 403, 429, 503)
private val CHALLENGE_MARKERS = listOf(
    "cf-browser-verification", "<title>just a moment", "<title>attention required",
    "<title>403"
)
private const val DNS_TTL_MS = 300_000L
private const val MIRROR_COOLDOWN_MS = 60_000L

class BypassClient(private val config: AppConfig) {
    private val dohClient = OkHttpClient.Builder().build()
    private val dns = DohDns(
        listOf(config.dohProvider) + config.dohFallbacks.filter { it != config.dohProvider },
        dohClient
    )
    private val proxies = parseProxies()
    private val client = buildClient()
    private val agents = config.userAgents.ifEmpty { listOf("Mozilla/5.0 (Linux; Android 14)") }
    private val mirrorLock = Any()
    private val mirrorDown = mutableMapOf<String, Long>()

    var lastRoute: String = ""
        private set

    val dnsWarnings = mutableListOf<String>()
    val okHttpClient: OkHttpClient get() = client

    private fun parseProxies(): List<Proxy> {
        val result = mutableListOf<Proxy>()
        for (line in config.proxyList.lines()) {
            val parts = line.trim().split(":")
            if (parts.size < 2) continue
            val host = parts[0]
            val port = parts[1].toIntOrNull() ?: continue
            val type = if (parts.getOrNull(2).equals("SOCKS", true)) Proxy.Type.SOCKS else Proxy.Type.HTTP
            result.add(Proxy(type, InetSocketAddress(host, port)))
        }
        if (result.isEmpty() && config.proxyHost.isNotBlank() && config.proxyPort > 0) {
            val type = if (config.proxyType.equals("SOCKS", true)) Proxy.Type.SOCKS else Proxy.Type.HTTP
            result.add(Proxy(type, InetSocketAddress(config.proxyHost, config.proxyPort)))
        }
        return result
    }

    private inner class RotatingProxySelector(private val entries: List<Proxy>) : ProxySelector() {
        private var cursor = 0
        private val lock = Any()

        override fun select(uri: URI?): List<Proxy> = synchronized(lock) {
            val proxy = entries[cursor % entries.size]
            cursor = (cursor + 1) % entries.size
            listOf(proxy)
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
    }

    private fun buildClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .dns(dns)
            .followRedirects(true)
            .followSslRedirects(true)
        if (proxies.isNotEmpty()) {
            builder.proxySelector(RotatingProxySelector(proxies))
        }
        return builder.build()
    }

    inner class DohDns(private val providers: List<String>, private val http: OkHttpClient) : Dns {
        private val cache = mutableMapOf<String, Pair<Long, List<InetAddress>>>()
        private val lock = Any()

        override fun lookup(hostname: String): List<InetAddress> {
            val now = System.currentTimeMillis()
            val cached = synchronized(lock) {
                val entry = cache[hostname]
                if (entry != null && now - entry.first >= DNS_TTL_MS) {
                    cache.remove(hostname)
                }
                if (cache.size > 256) {
                    val cutoff = now - DNS_TTL_MS
                    cache.entries.removeIf { it.value.first < cutoff }
                }
                entry?.takeIf { now - it.first < DNS_TTL_MS }?.second
            }
            if (cached != null) return cached

            for (provider in providers) {
                val base = provider.toHttpUrlOrNull() ?: continue
                try {
                    val url = base.newBuilder()
                        .addQueryParameter("name", hostname)
                        .addQueryParameter("type", "A")
                        .build()
                    val request = Request.Builder().url(url).header("accept", "application/dns-json").build()
                    val records = http.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@use emptyList()
                        val answers = JSONObject(response.body?.string().orEmpty()).optJSONArray("Answer")
                        val found = mutableListOf<InetAddress>()
                        if (answers != null) {
                            for (i in 0 until answers.length()) {
                                val item = answers.getJSONObject(i)
                                if (item.optInt("type") == 1) {
                                    val data = item.optString("data")
                                    if (data.isNotBlank()) found.add(InetAddress.getByName(data))
                                }
                            }
                        }
                        found.toList()
                    }
                    if (records.isNotEmpty()) {
                        synchronized(lock) { cache[hostname] = now to records }
                        return records
                    }
                } catch (_: Exception) {
                    continue
                }
            }
            return Dns.SYSTEM.lookup(hostname)
        }
    }

    private fun headers(extra: Map<String, String>): Map<String, String> {
        val result = mutableMapOf(
            "User-Agent" to agents.random(),
            "Accept-Language" to "${config.language.lowercase(Locale.ROOT)},en;q=0.8",
            "Accept" to "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8"
        )
        result.putAll(extra)
        return result
    }

    private fun executeDirect(url: String, extra: Map<String, String>): Response {
        val builder = Request.Builder().url(url)
        headers(extra).forEach { (key, value) -> builder.header(key, value) }
        return client.newCall(builder.build()).execute()
    }

    private fun executeFlare(url: String, extra: Map<String, String>): Response? {
        val base = config.flaresolverrUrl.trim().trimEnd('/')
        if (base.isBlank()) return null
        val headerObject = JSONObject()
        headers(extra).forEach { (key, value) -> headerObject.put(key, value) }
        val payload = JSONObject()
            .put("cmd", "request.get")
            .put("url", url)
            .put("maxTimeout", 60000)
            .put("headers", headerObject)
        val body = payload.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$base/v1").post(body).build()
        dohClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val root = JSONObject(response.body?.string().orEmpty())
            if (root.optString("status") != "ok") return null
            val solution = root.optJSONObject("solution") ?: return null
            val contentType = solution.optString("contentType", "text/html")
            val content = solution.optString("response", "")
            return Response.Builder()
                .request(Request.Builder().url(url).build())
                .protocol(Protocol.HTTP_1_1)
                .code(solution.optInt("status", 200))
                .message("FlareSolverr")
                .body(content.toByteArray().toResponseBody(contentType.toMediaType()))
                .build()
        }
    }

    private fun mirrorEntry(url: String): Pair<String, String>? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        for ((original, replacement) in config.mirrors) {
            if (parsed.host == original || parsed.host.endsWith(".$original")) {
                val until = synchronized(mirrorLock) { mirrorDown[original] ?: 0L }
                if (System.currentTimeMillis() < until) continue
                return original to parsed.newBuilder().host(replacement).build().toString()
            }
        }
        return null
    }

    private fun challenged(response: Response): Boolean {
        if (response.code in BLOCK_STATUS) return true
        val head = response.peekBody(8000).string().lowercase(Locale.ROOT)
        return CHALLENGE_MARKERS.any { head.contains(it) }
    }

    private suspend fun backoff(attempt: Int, response: Response?) {
        val retryAfter = response?.header("Retry-After")?.toLongOrNull()
        val wait = if (retryAfter != null) retryAfter * 1000L
        else 300L * (attempt + 1) + (0..250).random()
        delay(wait.coerceAtMost(15_000L))
    }

    suspend fun request(url: String, extra: Map<String, String> = emptyMap()): Response =
        withContext(Dispatchers.IO) {
            val routes = mutableListOf<Pair<String, () -> Response?>>()
            routes.add("direct" to { executeDirect(url, extra) })
            val mirror = mirrorEntry(url)
            if (mirror != null) {
                routes.add("mirror" to { executeDirect(mirror.second, extra) })
            }
            if (config.flaresolverrUrl.isNotBlank()) {
                routes.add("flaresolverr" to { executeFlare(url, extra) })
            }
            var failure = "no route"
            for ((name, call) in routes) {
                for (attempt in 0 until 3) {
                    var response: Response? = null
                    try {
                        response = call()
                        if (response != null) {
                            if (response.isSuccessful && !challenged(response)) {
                                lastRoute = name
                                return@withContext response
                            }
                            failure = "HTTP ${response.code}"
                            val blocked = response.code in BLOCK_STATUS
                            response.close()
                            if (blocked) break
                        }
                    } catch (e: Exception) {
                        failure = e.message ?: e.toString()
                    }
                    backoff(attempt, response)
                }
                if (name == "mirror" && mirror != null) {
                    synchronized(mirrorLock) {
                        mirrorDown[mirror.first] = System.currentTimeMillis() + MIRROR_COOLDOWN_MS
                    }
                }
            }
            throw IOException("all routes failed for $url ($failure)")
        }

    suspend fun getText(url: String, extra: Map<String, String> = emptyMap()): String =
        request(url, extra).use { it.body?.string().orEmpty() }

    suspend fun getJson(url: String, extra: Map<String, String> = emptyMap()) =
        json.parseToJsonElement(getText(url, extra))

    suspend fun getBytes(url: String, extra: Map<String, String> = emptyMap()): ByteArray =
        request(url, extra).use { it.body?.bytes() ?: ByteArray(0) }
}
