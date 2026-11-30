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

enum class InstallResult { LAUNCHED, PERMISSION_NEEDED, FAILED }

class UpdateManager(private val context: Context, private val client: BypassClient) {
    private val endpoint = "https://api.github.com/repos/wiothemilo-lang/Miorix/releases/latest"
    private val cacheDir = File(context.cacheDir, "updates").apply { mkdirs() }
    var lastError: String? = null
        private set

    suspend fun check(): UpdateInfo = withContext(Dispatchers.IO) {
        val root = client.getJson(endpoint).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.content?.trim().orEmpty()
        val version = tag.removePrefix("v")
        require(version.isNotBlank()) { "release tag missing" }
        val assets = root["assets"]?.jsonArray
            ?: throw IllegalArgumentException("release has no assets")
        val expectedName = "Miorix-v${version}.apk"
        val node = assets.firstOrNull {
            it.jsonObject["name"]?.jsonPrimitive?.content == expectedName
        }?.jsonObject ?: throw IllegalArgumentException("release has no $expectedName asset")
        val url = node["browser_download_url"]?.jsonPrimitive?.content.orEmpty()
        val digest = node["digest"]?.jsonPrimitive?.content.orEmpty()
        require(url.isNotBlank()) { "release asset has no download url" }
        require(digest.removePrefix("sha256:").isNotBlank()) { "release asset has no checksum" }
        UpdateInfo(
            version = version,
            name = root["name"]?.jsonPrimitive?.content ?: tag,
            notes = root["body"]?.jsonPrimitive?.content.orEmpty(),
            url = url,
            digest = digest,
            size = node["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        )
    }

    fun isNewer(info: UpdateInfo): Boolean = compare(info.version, BuildConfig.VERSION_NAME) > 0

    private fun splitVersion(value: String): Pair<List<Int>, String?> {
        val clean = value.trim().removePrefix("v")
        val cut = clean.indexOf('-')
        val numeric = if (cut >= 0) clean.substring(0, cut) else clean
        val qualifier = if (cut >= 0) clean.substring(cut + 1) else null
        return numeric.split('.').map { it.toIntOrNull() ?: 0 } to qualifier
    }

    private fun compare(left: String, right: String): Int {
        val (a, qualifierA) = splitVersion(left)
        val (b, qualifierB) = splitVersion(right)
        for (index in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(index) { 0 } - b.getOrElse(index) { 0 }
            if (diff != 0) return diff
        }
        if (qualifierA == null && qualifierB == null) return 0
        if (qualifierA == null) return 1
        if (qualifierB == null) return -1
        return qualifierA.compareTo(qualifierB)
    }

    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val target = File(cacheDir, "Miorix-${info.version}.apk")
            val partial = File(cacheDir, "${target.name}.part")
            try {
                onProgress(0)
                client.request(info.url).use { response ->
                    require(response.isSuccessful) { "download failed: HTTP ${response.code}" }
                    val stream = response.body?.byteStream()
                        ?: throw IllegalArgumentException("empty download response")
                    val headerLength = response.body?.contentLength()?.takeIf { it > 0 } ?: 0L
                    val total = if (headerLength > 0) headerLength else info.size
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
                onProgress(100)
                target
            } catch (error: Exception) {
                partial.delete()
                lastError = error.message ?: "download failed"
                throw error
            }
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

    fun install(file: File): InstallResult {
        lastError = null
        return try {
            val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)
            if (!context.packageManager.canRequestPackageInstalls()) {
                val settings = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                )
                settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settings)
                InstallResult.PERMISSION_NEEDED
            } else {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                InstallResult.LAUNCHED
            }
        } catch (error: Exception) {
            lastError = error.message ?: "install failed"
            InstallResult.FAILED
        }
    }
}
