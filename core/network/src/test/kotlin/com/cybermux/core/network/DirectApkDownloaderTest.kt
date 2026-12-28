package com.cybermux.core.network

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DirectApkDownloaderTest {

    @Test
    fun `downloads APK with progress callbacks and cleans up temp files`() = runTest {
        val server = MockWebServer()
        val payload = ByteArray(64 * 1024) { (it % 251).toByte() }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(payload))
        )
        server.start()
        val tempDir = Files.createTempDirectory("cybermux-dl-ok").toFile()
        try {
            val downloader = DirectApkDownloader(
                httpClient = OkHttpClient(),
                urlValidator = { true }
            )
            var lastBytesRead = 0L
            val result = downloader.downloadApk(
                downloadUrl = server.url("/CyberMux-2.5.0-direct-arm64-v8a-release.apk").toString(),
                targetDir = tempDir,
                fileName = "CyberMux-2.5.0-direct-arm64-v8a-release.apk",
                expectedSizeBytes = payload.size.toLong(),
                onProgress = { read, _ -> lastBytesRead = read }
            )
            assertTrue(result is DirectApkDownloader.DownloadResult.Success)
            val success = result as DirectApkDownloader.DownloadResult.Success
            assertEquals(payload.size.toLong(), success.bytesWritten)
            assertEquals(payload.size.toLong(), lastBytesRead)
            assertTrue(success.file.exists())
            assertFalse(File(tempDir, "${success.file.name}.part").exists())
        } finally {
            server.shutdown()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `retries transient server failure and succeeds on second attempt`() = runTest {
        val server = MockWebServer()
        val payload = "verified-apk-bytes".toByteArray()
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
        server.start()
        val tempDir = Files.createTempDirectory("cybermux-dl-retry").toFile()
        try {
            val downloader = DirectApkDownloader(
                httpClient = OkHttpClient(),
                urlValidator = { true }
            )
            val result = downloader.downloadApk(
                downloadUrl = server.url("/retry.apk").toString(),
                targetDir = tempDir,
                fileName = "retry.apk",
                maxAttempts = 2
            )
            assertTrue(result is DirectApkDownloader.DownloadResult.Success)
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `rejects untrusted host immediately without network call`() = runTest {
        val tempDir = Files.createTempDirectory("cybermux-dl-untrusted").toFile()
        try {
            val downloader = DirectApkDownloader(httpClient = OkHttpClient())
            val result = downloader.downloadApk(
                downloadUrl = "https://evil.example.com/cybermux.apk",
                targetDir = tempDir,
                fileName = "cybermux.apk"
            )
            assertTrue(result is DirectApkDownloader.DownloadResult.Failure)
            assertEquals(0, (result as DirectApkDownloader.DownloadResult.Failure).attempts)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `cleans up partial file when download is truncated`() = runTest {
        val server = MockWebServer()
        val partialPayload = "short".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(partialPayload)))
        server.start()
        val tempDir = Files.createTempDirectory("cybermux-dl-trunc").toFile()
        try {
            val downloader = DirectApkDownloader(
                httpClient = OkHttpClient(),
                urlValidator = { true }
            )
            val result = downloader.downloadApk(
                downloadUrl = server.url("/trunc.apk").toString(),
                targetDir = tempDir,
                fileName = "trunc.apk",
                expectedSizeBytes = 10_000L,
                maxAttempts = 1
            )
            assertTrue(result is DirectApkDownloader.DownloadResult.Failure)
            assertEquals(0, tempDir.listFiles()?.size ?: 0)
        } finally {
            server.shutdown()
            tempDir.deleteRecursively()
        }
    }
}
