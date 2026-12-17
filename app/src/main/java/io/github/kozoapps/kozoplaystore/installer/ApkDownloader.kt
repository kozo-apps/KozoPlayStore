package io.github.kozoapps.kozoplaystore.installer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class DownloadProgress(
    val bytesDownloaded: Long,
    val totalBytes: Long,
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) {
            (bytesDownloaded.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            null
        }
}

sealed interface ApkDownloadResult {
    data class Success(val apkFile: File, val sha256: String) : ApkDownloadResult
    data class Sha256Mismatch(val expected: String, val actual: String) : ApkDownloadResult
    data class NetworkError(val message: String) : ApkDownloadResult
}

/**
 * Streams APK downloads into `cacheDir/apks/`, computes SHA-256 on the fly,
 * verifies against `meta.json.sha256` when present (deleting immediately on mismatch),
 * and cleans up stale APK files.
 */
class ApkDownloader(
    private val httpClient: OkHttpClient,
    private val cacheRootDir: File,
    private val userAgent: String = "KozoPlayStore",
) {
    val apksDir: File
        get() = File(cacheRootDir, "apks").apply { mkdirs() }

    suspend fun downloadAndVerify(
        downloadUrl: String,
        fileName: String,
        expectedSha256: String?,
        onProgress: (DownloadProgress) -> Unit = {},
    ): ApkDownloadResult = withContext(Dispatchers.IO) {
        val safeName = sanitizeFileName(fileName)
        val targetFile = File(apksDir, "${System.currentTimeMillis()}_$safeName")

        val request = Request.Builder()
            .url(downloadUrl)
            .header("User-Agent", userAgent)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext ApkDownloadResult.NetworkError(
                        "Download failed with HTTP ${response.code}"
                    )
                }
                val body = response.body
                    ?: return@withContext ApkDownloadResult.NetworkError("Empty download response body")

                val totalBytes = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var bytesReadTotal = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            bytesReadTotal += read
                            onProgress(DownloadProgress(bytesReadTotal, totalBytes))
                        }
                        output.flush()
                    }
                }

                val actualSha = digest.digest().joinToString("") { byte ->
                    "%02x".format(byte.toInt() and 0xFF)
                }

                if (!expectedSha256.isNullOrBlank()) {
                    val normalizedExpected = expectedSha256.trim().lowercase()
                    if (actualSha != normalizedExpected) {
                        // Security invariant: always delete corrupted/tampered APK immediately.
                        targetFile.delete()
                        return@withContext ApkDownloadResult.Sha256Mismatch(
                            expected = normalizedExpected,
                            actual = actualSha,
                        )
                    }
                }

                ApkDownloadResult.Success(apkFile = targetFile, sha256 = actualSha)
            }
        } catch (e: IOException) {
            targetFile.delete()
            ApkDownloadResult.NetworkError(e.message ?: "Network error while downloading APK")
        } catch (e: Exception) {
            targetFile.delete()
            throw e
        }
    }

    fun deleteApkFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    fun cleanupStaleApks(maxAgeMillis: Long = 0L) {
        val dir = File(cacheRootDir, "apks")
        if (!dir.isDirectory) return
        val cutoff = if (maxAgeMillis > 0L) System.currentTimeMillis() - maxAgeMillis else Long.MAX_VALUE
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (maxAgeMillis <= 0L || file.lastModified() < cutoff)) {
                runCatching { file.delete() }
            }
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "download.apk" }
        return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
    }
}
