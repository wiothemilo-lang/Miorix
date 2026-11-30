package com.miorix.app.network

import com.miorix.app.data.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.HttpUrl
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
import java.util.Locale

private val json = Json { ignoreUnknownKeys = true }
private val BLOCK_STATUS = setOf(401, 403, 429, 503)
private val CHALLENGE_MARKERS = listOf(
    "cf-browser-verification", "just a moment", "attention required",
    "captcha", "access denied", "<title>403"
)

class BypassClient(private val config: AppConfig) {
    private val dohClient = OkHttpClient.Builder().build()
    private val dns = DohDns(config.dohProvider, dohClient)
    private val client = buildClient()
    private val agents = config.userAgents.ifEmpty { listOf("Mozilla/5.0 (Linux; Android 14)") }
    var lastRoute: String = ""
        private set

    val dnsWarnings = mutableListOf<String>()

    private fun buildClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .dns(dns)
            .followRedirects(true)
            .followSslRedirects(true)
        if (config.proxyHost.isNotBlank() && config.proxyPort > 0) {
            val type = if (config.proxyType.equals("SOCKS", true)) Proxy.Type.SOCKS else Proxy.Type.HTTP
            builder.proxy(Proxy(type, InetSocketAddress(config.proxyHost, config.proxyPort)))
        }
        return builder.build()
    }

    inner class DohDns(private val provider: String, private val http: OkHttpClient) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val base = provider.toHttpUrlOrNull() ?: return Dns.SYSTEM.lookup(hostname)
            return try {
                val url = base.newBuilder()
                    .addQueryParameter("name", hostname)
                    .addQueryParameter("type", "A")
                    .build()
                val request = Request.Builder().url(url).header("accept", "application/dns-json").build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return Dns.SYSTEM.lookup(hostname)
                    val answers = JSONObject(response.body?.string().orEmpty()).optJSONArray("Answer")
                    val records = mutableListOf<InetAddress>()
                    if (answers != null) {
                        for (i in 0 until answers.length()) {
                            val item = answers.getJSONObject(i)
                            if (item.optInt("type") == 1) {
                                val data = item.optString("data")
                                if (data.isNotBlank()) records.add(InetAddress.getByName(data))
                            }
                        }
                    }
                    if (records.isEmpty()) Dns.SYSTEM.lookup(hostname) else records
                }
            } catch (_: Exception) {
                Dns.SYSTEM.lookup(hostname)
            }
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
        val payload = JSONObject()
            .put("cmd", "request.get")
            .put("url", url)
            .put("maxTimeout", 60000)
            .put("headers", JSONObject(headers(extra)))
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

    private fun mirrorFor(url: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        for ((original, replacement) in config.mirrors) {
            if (parsed.host == original || parsed.host.endsWith(".$original")) {
                return parsed.newBuilder().host(replacement).build().toString()
            }
        }
        return null
    }

    private fun challenged(response: Response): Boolean {
        if (response.code in BLOCK_STATUS) return true
        val head = response.peekBody(8000).string().lowercase(Locale.ROOT)
        return CHALLENGE_MARKERS.any { head.contains(it) }
    }

    suspend fun request(url: String, extra: Map<String, String> = emptyMap()): Response =
        withContext(Dispatchers.IO) {
            val routes = mutableListOf<Pair<String, () -> Response?>>()
            routes.add("direct" to { executeDirect(url, extra) })
            if (config.flaresolverrUrl.isNotBlank()) {
                routes.add("flaresolverr" to { executeFlare(url, extra) })
            }
            mirrorFor(url)?.let { mirrored ->
                routes.add("mirror" to { executeDirect(mirrored, extra) })
            }
            var failure = "no route"
            routeLoop@ for ((name, call) in routes) {
                for (attempt in 0 until 3) {
                    try {
                        val response = call()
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
                    delay(300L * (attempt + 1))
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
