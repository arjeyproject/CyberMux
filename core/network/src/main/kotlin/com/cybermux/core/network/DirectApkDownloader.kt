package com.cybermux.core.network

import com.cybermux.core.security.SecretRedactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

/**
 * Streaming HTTPS downloader for Direct channel APK releases.
 *
 * Security & reliability guarantees:
 * - Enforces trusted GitHub Release HTTPS hosts on both initial request and final redirected URL.
 * - Enforces a maximum APK payload cap (250 MB) to prevent storage exhaustion.
 * - Streams to a temporary `.part` file and atomically renames on completion.
 * - Cleans up partial/temp files immediately on error, size overflow, or cancellation.
 * - Supports bounded retry with backoff and live byte/percentage progress callbacks.
 */
class DirectApkDownloader(
    private val httpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxSizeBytes: Long = DEFAULT_MAX_APK_BYTES,
    private val urlValidator: (String) -> Boolean = { AppUpdateChecker.isTrustedReleaseUrl(it) }
) {

    sealed class DownloadResult {
        data class Success(val file: File, val bytesWritten: Long) : DownloadResult()
        data class Failure(val message: String, val attempts: Int) : DownloadResult()
    }

    suspend fun downloadApk(
        downloadUrl: String,
        targetDir: File,
        fileName: String,
        expectedSizeBytes: Long? = null,
        maxAttempts: Int = 2,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): DownloadResult = withContext(ioDispatcher) {
        if (!urlValidator(downloadUrl)) {
            return@withContext DownloadResult.Failure(
                message = "Refusing download from untrusted host.",
                attempts = 0
            )
        }
        val safeName = fileName.trim().ifBlank { "cybermux-update.apk" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }

        targetDir.mkdirs()
        val finalFile = File(targetDir, safeName)
        val partFile = File(targetDir, "$safeName.part")

        var lastError = "Download failed."
        val attemptsAllowed = maxAttempts.coerceIn(1, 3)

        for (attempt in 1..attemptsAllowed) {
            coroutineContext.ensureActive()
            runCatching { partFile.delete() }

            try {
                val req = Request.Builder()
                    .url(downloadUrl)
                    .header("User-Agent", "CyberMux-DirectUpdater")
                    .get()
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    val finalUrl = resp.request.url.toString()
                    if (!urlValidator(finalUrl)) {
                        throw SecurityException("Redirected download host is not trusted.")
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Server returned HTTP ${resp.code}.")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty download body.")
                    val contentLength = body.contentLength().takeIf { it > 0L } ?: (expectedSizeBytes ?: -1L)
                    if (contentLength > maxSizeBytes) {
                        throw IllegalStateException("APK size exceeds maximum allowed limit.")
                    }

                    var totalRead = 0L
                    val buffer = ByteArray(16 * 1024)
                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                totalRead += read
                                if (totalRead > maxSizeBytes) {
                                    throw IllegalStateException("APK download exceeded maximum allowed size.")
                                }
                                output.write(buffer, 0, read)
                                onProgress(totalRead, contentLength)
                            }
                            output.fd.sync()
                        }
                    }

                    if (totalRead <= 0L) {
                        throw IllegalStateException("Downloaded APK is empty.")
                    }
                    if (expectedSizeBytes != null && expectedSizeBytes > 0L && totalRead != expectedSizeBytes) {
                        throw IllegalStateException("Incomplete download ($totalRead of $expectedSizeBytes bytes).")
                    }
                    if (finalFile.exists()) {
                        finalFile.delete()
                    }
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    return@withContext DownloadResult.Success(file = finalFile, bytesWritten = totalRead)
                }
            } catch (cancelled: CancellationException) {
                runCatching { partFile.delete() }
                throw cancelled
            } catch (t: Throwable) {
                runCatching { partFile.delete() }
                lastError = SecretRedactor.redact(t.message ?: t.javaClass.simpleName)
                if (attempt < attemptsAllowed) {
                    delay(600L * attempt)
                }
            }
        }

        DownloadResult.Failure(message = lastError, attempts = attemptsAllowed)
    }

    companion object {
        const val DEFAULT_MAX_APK_BYTES: Long = 250L * 1024L * 1024L
    }
}
