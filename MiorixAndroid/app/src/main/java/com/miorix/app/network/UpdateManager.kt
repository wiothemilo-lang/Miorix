package com.miorix.app.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.miorix.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.MessageDigest

data class UpdateInfo(
    val version: String,
    val name: String,
    val notes: String,
    val url: String,
    val digest: String,
    val size: Long
)

class UpdateManager(private val context: Context, private val client: BypassClient) {
    private val endpoint = "https://api.github.com/repos/wiothemilo-lang/Miorix/releases/latest"
    private val cacheDir = File(context.cacheDir, "updates").apply { mkdirs() }

    suspend fun check(): UpdateInfo = withContext(Dispatchers.IO) {
        val root = client.getJson(endpoint).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.content?.trim().orEmpty()
        val version = tag.removePrefix("v")
        require(version.isNotBlank()) { "release tag missing" }
        val assets = root["assets"]?.jsonArray
            ?: throw IllegalArgumentException("release has no assets")
        val node = assets.firstOrNull {
            it.jsonObject["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true
        }?.jsonObject ?: throw IllegalArgumentException("release has no apk asset")
        UpdateInfo(
            version = version,
            name = root["name"]?.jsonPrimitive?.content ?: tag,
            notes = root["body"]?.jsonPrimitive?.content.orEmpty(),
            url = node["browser_download_url"]?.jsonPrimitive?.content.orEmpty(),
            digest = node["digest"]?.jsonPrimitive?.content.orEmpty(),
            size = node["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        )
    }

    fun isNewer(info: UpdateInfo): Boolean = compare(info.version, BuildConfig.VERSION_NAME) > 0

    private fun compare(left: String, right: String): Int {
        val a = left.split('.').mapNotNull { it.toIntOrNull() }
        val b = right.split('.').mapNotNull { it.toIntOrNull() }
        for (index in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(index) { 0 } - b.getOrElse(index) { 0 }
            if (diff != 0) return diff
        }
        return 0
    }

    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            require(info.url.isNotBlank()) { "asset url missing" }
            val target = File(cacheDir, "Miorix-${info.version}.apk")
            val partial = File(cacheDir, "${target.name}.part")
            client.request(info.url).use { response ->
                require(response.isSuccessful) { "download failed: HTTP ${response.code}" }
                val stream = response.body?.byteStream()
                    ?: throw IllegalArgumentException("empty download response")
                val total = response.body?.contentLength()?.takeIf { it > 0 } ?: info.size
                var read = 0L
                var lastReported = -1
                stream.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count <= 0) break
                            output.write(buffer, 0, count)
                            read += count
                            if (total > 0) {
                                val percent = ((read * 100) / total).toInt().coerceAtMost(100)
                                if (percent >= lastReported + 5 || percent == 100) {
                                    lastReported = percent
                                    onProgress(percent)
                                }
                            }
                        }
                    }
                }
            }
            val expected = info.digest.removePrefix("sha256:").trim()
            require(expected.isNotBlank()) { "release asset has no checksum" }
            val actual = sha256(partial)
            require(actual.equals(expected, ignoreCase = true)) {
                "checksum mismatch: expected $expected got $actual"
            }
            if (target.exists() && !target.delete()) {
                throw IllegalStateException("cannot replace cached update")
            }
            if (!partial.renameTo(target)) {
                throw IllegalStateException("cannot finalise downloaded apk")
            }
            target
        }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count <= 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        if (!context.packageManager.canRequestPackageInstalls()) {
            val settings = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
            settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settings)
            return
        }
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
