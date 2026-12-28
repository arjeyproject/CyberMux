package com.cybermux.core.network

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun compareSemVer_handlesMajorMinorPatchDebugAndPrerelease() {
        assertTrue(AppUpdateChecker.compareSemVer("v2.4.0", "2.3.0") > 0)
        assertTrue(AppUpdateChecker.compareSemVer("v2.4.0", "2.3.0-debug") > 0)
        assertTrue(AppUpdateChecker.compareSemVer("v3.0.0", "2.9.9") > 0)
        assertEquals(0, AppUpdateChecker.compareSemVer("v2.4.0", "2.4.0"))
        assertEquals(0, AppUpdateChecker.compareSemVer("v2.4.0", "2.4.0-debug"))
        assertTrue(AppUpdateChecker.compareSemVer("v2.3.9", "2.4.0") < 0)
        assertTrue(AppUpdateChecker.compareSemVer("v2.4.0", "2.4.0-rc1") > 0)
        assertTrue(AppUpdateChecker.compareSemVer("v2.4.0-beta1", "2.4.0") < 0)
    }

    @Test
    fun selectBestApkAsset_matchesPreferredAbiThenCompatibleUniversalOnly() {
        val assets = listOf(
            AppUpdateChecker.ReleaseAsset(
                name = "CyberMux-v2.4.0-armeabi-v7a-release.apk",
                sizeBytes = 25_000_000L,
                downloadUrl = "https://github.com/arjeyproject/CyberMux/releases/download/v2.4.0/CyberMux-v2.4.0-armeabi-v7a-release.apk"
            ),
            AppUpdateChecker.ReleaseAsset(
                name = "CyberMux-v2.4.0-arm64-v8a-release.apk",
                sizeBytes = 28_000_000L,
                downloadUrl = "https://github.com/arjeyproject/CyberMux/releases/download/v2.4.0/CyberMux-v2.4.0-arm64-v8a-release.apk"
            ),
            AppUpdateChecker.ReleaseAsset(
                name = "CyberMux-v2.4.0-universal-release.apk",
                sizeBytes = 64_000_000L,
                downloadUrl = "https://github.com/arjeyproject/CyberMux/releases/download/v2.4.0/CyberMux-v2.4.0-universal-release.apk"
            ),
            AppUpdateChecker.ReleaseAsset(
                name = "SHA256SUMS.txt",
                sizeBytes = 512L,
                downloadUrl = "https://github.com/arjeyproject/CyberMux/releases/download/v2.4.0/SHA256SUMS.txt"
            )
        )

        val (arm64, arm64Abi) = AppUpdateChecker.selectBestApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("CyberMux-v2.4.0-arm64-v8a-release.apk", arm64?.name)
        assertEquals("arm64-v8a", arm64Abi)

        // Compatible ABI (x86_64 is inside universal APK) falls back to universal when no x86_64 split is listed
        val (x86Fallback, x86Abi) = AppUpdateChecker.selectBestApkAsset(assets, listOf("x86_64"))
        assertEquals("CyberMux-v2.4.0-universal-release.apk", x86Fallback?.name)
        assertEquals("universal", x86Abi)

        // Incompatible ABI (riscv64 is NOT bundled in universal APK) must NOT select an incompatible APK
        val (incompat, incompatAbi) = AppUpdateChecker.selectBestApkAsset(assets, listOf("riscv64"))
        assertNull(incompat)
        assertEquals("", incompatAbi)
    }

    @Test
    fun parseReleaseJson_extractsSha256AndRejectsDraftOrUntrustedHosts() {
        val sampleDigest = "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2"
        val json = """
            {
              "tag_name": "v2.5.0",
              "draft": false,
              "published_at": "2026-12-29T10:00:00Z",
              "html_url": "https://github.com/arjeyproject/CyberMux/releases/tag/v2.5.0",
              "body": "Highlights:\n- Faster MASQUE reconnect\n$sampleDigest  CyberMux-v2.5.0-arm64-v8a-release.apk",
              "assets": [
                {
                  "name": "CyberMux-v2.5.0-arm64-v8a-release.apk",
                  "size": 30000000,
                  "browser_download_url": "https://github.com/arjeyproject/CyberMux/releases/download/v2.5.0/CyberMux-v2.5.0-arm64-v8a-release.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateChecker.parseReleaseJson(json, listOf("arm64-v8a"))
        assertNotNull(parsed)
        assertEquals("v2.5.0", parsed!!.tagName)
        assertEquals("2.5.0", parsed.versionName)
        assertEquals("arm64-v8a", parsed.matchedAbi)
        assertEquals(sampleDigest, parsed.sha256Digest)
        assertEquals(30_000_000L, parsed.matchedAssetSizeBytes)

        // Draft releases must be ignored
        val draftJson = """{"tag_name":"v9.9.9","draft":true,"assets":[]}"""
        assertNull(AppUpdateChecker.parseReleaseJson(draftJson, listOf("arm64-v8a")))

        // Untrusted URLs must be rejected
        assertFalse(AppUpdateChecker.isTrustedReleaseUrl("http://github.com/arjeyproject/CyberMux/releases"))
        assertFalse(AppUpdateChecker.isTrustedReleaseUrl("https://evil.example.com/app.apk"))
        assertTrue(AppUpdateChecker.isTrustedReleaseUrl("https://github.com/arjeyproject/CyberMux/releases/latest"))
    }

    @Test
    fun checkLatestRelease_handlesRateLimitMissingAssetsAndCaching() = runTest {
        val server = MockWebServer()
        val okJson = """
            {
              "tag_name": "v2.5.0",
              "draft": false,
              "published_at": "2026-12-29T10:00:00Z",
              "html_url": "https://github.com/arjeyproject/CyberMux/releases/tag/v2.5.0",
              "body": "Release notes",
              "assets": [
                {
                  "name": "CyberMux-2.5.0-direct-arm64-v8a-release.apk",
                  "size": 28000000,
                  "browser_download_url": "https://github.com/arjeyproject/CyberMux/releases/download/v2.5.0/CyberMux-2.5.0-direct-arm64-v8a-release.apk"
                }
              ]
            }
        """.trimIndent()
        val missingAssetsJson = """
            {
              "tag_name": "v2.6.0",
              "draft": false,
              "published_at": "2026-12-30T10:00:00Z",
              "html_url": "https://github.com/arjeyproject/CyberMux/releases/tag/v2.6.0",
              "body": "No APK attached yet",
              "assets": []
            }
        """.trimIndent()

        // 1. Rate-limited response (HTTP 403 with X-RateLimit-Remaining: 0)
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .addHeader("X-RateLimit-Remaining", "0")
                .addHeader("X-RateLimit-Reset", ((System.currentTimeMillis() / 1000L) + 600L).toString())
        )
        // 2. Valid release response (cached on subsequent non-forced call)
        server.enqueue(MockResponse().setResponseCode(200).setBody(okJson))
        // 3. Forced refresh returns release with missing APK assets
        server.enqueue(MockResponse().setResponseCode(200).setBody(missingAssetsJson))
        server.start()

        try {
            val checker = AppUpdateChecker(
                httpClient = OkHttpClient(),
                latestReleaseApiUrl = server.url("/releases/latest").toString()
            )

            val rateLimited = checker.checkLatestRelease("2.4.0", listOf("arm64-v8a"), forceRefresh = true)
            assertFalse(rateLimited.isUpdateAvailable)
            assertTrue(rateLimited.errorMessage.orEmpty().contains("rate limit", ignoreCase = true))

            val firstOk = checker.checkLatestRelease("2.4.0", listOf("arm64-v8a"), forceRefresh = false)
            assertTrue(firstOk.isUpdateAvailable)
            assertEquals("v2.5.0", firstOk.release?.tagName)
            assertEquals(2, server.requestCount)

            // Cached hit does NOT issue a 3rd HTTP request
            val cachedOk = checker.checkLatestRelease("2.4.0", listOf("arm64-v8a"), forceRefresh = false)
            assertTrue(cachedOk.isUpdateAvailable)
            assertEquals(2, server.requestCount)

            // Forced refresh bypasses cache and surfaces missing compatible asset error
            val missingAssets = checker.checkLatestRelease("2.4.0", listOf("arm64-v8a"), forceRefresh = true)
            assertFalse(missingAssets.isUpdateAvailable)
            assertTrue(missingAssets.errorMessage.orEmpty().contains("no compatible APK asset", ignoreCase = true))
            assertEquals(3, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
