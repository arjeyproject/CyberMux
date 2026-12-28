package com.cybermux.core.network

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.cybermux.core.model.AppReleaseInfo
import com.cybermux.core.model.AppUpdateState
import com.cybermux.core.security.SecretRedactor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.security.MessageDigest
import kotlin.math.max

/**
 * Official GitHub Releases update checker for the CyberMux Direct APK channel.
 *
 * - Queries only the official CyberMux repository (`arjeyproject/CyberMux`) over HTTPS.
 * - Compares versions using Semantic Versioning (never downgrading).
 * - Matches APK assets to device CPU ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`), selecting a
 *   universal APK only when the device actually supports at least one bundled ABI.
 * - Caches release metadata briefly to respect GitHub API rate limits and handles 403/429
 *   rate-limit responses gracefully.
 */
class AppUpdateChecker(
    private val httpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val latestReleaseApiUrl: String = DEFAULT_LATEST_RELEASE_API_URL,
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {

    data class ReleaseAsset(
        val name: String,
        val sizeBytes: Long?,
        val downloadUrl: String,
        val sha256Digest: String = ""
    )

    private data class CachedCheck(
        val key: String,
        val state: AppUpdateState,
        val cachedAtEpochMs: Long
    )

    @Volatile
    private var cachedCheck: CachedCheck? = null

    fun clearCache() {
        cachedCheck = null
    }

    suspend fun checkLatestRelease(
        currentVersionName: String,
        supportedAbis: List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty(),
        installedSigningSha256: String = "",
        forceRefresh: Boolean = false
    ): AppUpdateState = withContext(ioDispatcher) {
        val now = clockMs()
        val cacheKey = "${normalizeVersion(currentVersionName)}|${supportedAbis.joinToString(",")}"
        val existing = cachedCheck
        if (!forceRefresh && existing != null && existing.key == cacheKey && (now - existing.cachedAtEpochMs) < cacheTtlMs) {
            return@withContext existing.state
        }

        runCatching {
            val req = Request.Builder()
                .url(latestReleaseApiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "CyberMux/$currentVersionName")
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 403 || resp.code == 429) {
                    val remaining = resp.header("X-RateLimit-Remaining")
                    val resetEpochSec = resp.header("X-RateLimit-Reset")?.toLongOrNull()
                    val isRateLimited = resp.code == 429 || remaining == "0"
                    if (isRateLimited) {
                        val waitMin = resetEpochSec?.let {
                            max(1L, ((it * 1000L) - now + 59_999L) / 60_000L)
                        }
                        val waitText = if (waitMin != null) " Try again in about $waitMin min." else " Please try again later."
                        return@withContext AppUpdateState(
                            isChecking = false,
                            isUpdateAvailable = false,
                            currentVersion = currentVersionName,
                            checkedAtEpochMs = now,
                            errorMessage = "GitHub API rate limit reached (HTTP ${resp.code}).$waitText"
                        )
                    }
                }

                if (!resp.isSuccessful) {
                    return@withContext AppUpdateState(
                        isChecking = false,
                        isUpdateAvailable = false,
                        currentVersion = currentVersionName,
                        checkedAtEpochMs = now,
                        errorMessage = "GitHub Releases returned HTTP ${resp.code}."
                    )
                }

                val body = resp.body?.string().orEmpty()
                val release = parseReleaseJson(
                    jsonBody = body,
                    supportedAbis = supportedAbis,
                    installedSigningSha256 = installedSigningSha256
                ) ?: return@withContext AppUpdateState(
                    isChecking = false,
                    isUpdateAvailable = false,
                    currentVersion = currentVersionName,
                    checkedAtEpochMs = now,
                    errorMessage = "Official release metadata could not be parsed."
                )

                val newer = compareSemVer(release.versionName, currentVersionName) > 0
                val hasCompatibleAsset = release.matchedAssetName.isNotBlank() &&
                    isTrustedReleaseUrl(release.downloadUrl) &&
                    release.downloadUrl.endsWith(".apk", ignoreCase = true)

                val state = when {
                    !newer -> AppUpdateState(
                        isChecking = false,
                        isUpdateAvailable = false,
                        currentVersion = currentVersionName,
                        release = release,
                        checkedAtEpochMs = now,
                        statusMessage = "You are up to date (v${normalizeVersion(currentVersionName)})."
                    )
                    !hasCompatibleAsset -> AppUpdateState(
                        isChecking = false,
                        isUpdateAvailable = false,
                        currentVersion = currentVersionName,
                        release = release,
                        checkedAtEpochMs = now,
                        errorMessage = "Release ${release.tagName} has no compatible APK asset for this device ABI (${supportedAbis.joinToString(", ").ifBlank { "unknown" }})."
                    )
                    else -> AppUpdateState(
                        isChecking = false,
                        isUpdateAvailable = true,
                        currentVersion = currentVersionName,
                        release = release,
                        checkedAtEpochMs = now,
                        statusMessage = "Update available: ${release.tagName} (installed v${normalizeVersion(currentVersionName)})"
                    )
                }

                cachedCheck = CachedCheck(key = cacheKey, state = state, cachedAtEpochMs = now)
                state
            }
        }.getOrElse { err ->
            AppUpdateState(
                isChecking = false,
                isUpdateAvailable = false,
                currentVersion = currentVersionName,
                checkedAtEpochMs = now,
                errorMessage = "Update check failed: ${SecretRedactor.redact(err.message ?: err.javaClass.simpleName)}"
            )
        }
    }

    companion object {
        const val DEFAULT_LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/arjeyproject/CyberMux/releases/latest"
        const val OFFICIAL_RELEASES_PAGE_URL =
            "https://github.com/arjeyproject/CyberMux/releases"
        const val DEFAULT_CACHE_TTL_MS = 15 * 60_000L

        /** ABIs actually packaged in CyberMux universal APKs (32-bit x86 is explicitly excluded). */
        val UNIVERSAL_SUPPORTED_ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86_64")

        private val KNOWN_ABI_TOKENS = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86", "riscv64")

        private val ALLOWED_HOSTS = setOf(
            "github.com",
            "api.github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )

        private val SHA256_HEX_REGEX = Regex("(?i)\\b([a-f0-9]{64})\\b")

        fun isTrustedReleaseUrl(url: String): Boolean {
            if (url.isBlank()) return false
            val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host?.lowercase().orEmpty()
            return scheme == "https" && (host in ALLOWED_HOSTS || host.endsWith(".githubusercontent.com"))
        }

        fun normalizeVersion(raw: String): String {
            val trimmed = raw.trim().removePrefix("v").removePrefix("V")
            return trimmed.substringBefore("-debug").trim()
        }

        /**
         * Compares two semantic version strings (e.g., "v2.4.0" vs "2.3.0-debug").
         * Returns > 0 if [remote] is newer than [local], 0 if equal, < 0 if older.
         */
        fun compareSemVer(remote: String, local: String): Int {
            val rNorm = normalizeVersion(remote)
            val lNorm = normalizeVersion(local)
            val rCore = rNorm.substringBefore('-')
            val lCore = lNorm.substringBefore('-')
            val rPre = rNorm.substringAfter('-', "")
            val lPre = lNorm.substringAfter('-', "")

            val rParts = rCore.split('.').map { it.toIntOrNull() ?: 0 }
            val lParts = lCore.split('.').map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(rParts.size, lParts.size, 3)
            for (i in 0 until maxLen) {
                val rv = rParts.getOrElse(i) { 0 }
                val lv = lParts.getOrElse(i) { 0 }
                if (rv != lv) return rv.compareTo(lv)
            }
            // Same numeric core: stable release (empty pre-release) > pre-release
            return when {
                rPre.isEmpty() && lPre.isNotEmpty() -> 1
                rPre.isNotEmpty() && lPre.isEmpty() -> -1
                else -> rPre.compareTo(lPre)
            }
        }

        fun parseReleaseJson(
            jsonBody: String,
            supportedAbis: List<String>,
            installedSigningSha256: String = ""
        ): AppReleaseInfo? {
            val root = runCatching { CyberHttpFactory.json.parseToJsonElement(jsonBody).jsonObject }.getOrNull()
                ?: return null
            if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) return null

            val tagName = root.str("tag_name") ?: return null
            val versionName = normalizeVersion(tagName)
            val publishedAt = root.str("published_at").orEmpty()
            val bodyNotes = root.str("body").orEmpty().trim()
            val htmlUrl = root.str("html_url")
                ?.takeIf { isTrustedReleaseUrl(it) }
                ?: OFFICIAL_RELEASES_PAGE_URL

            val assets = parseAssets(root["assets"]?.let { runCatching { it.jsonArray }.getOrNull() })
            val (matchedAsset, matchedAbi) = selectBestApkAsset(assets, supportedAbis)

            val safeDownloadUrl = matchedAsset?.downloadUrl
                ?.takeIf { isTrustedReleaseUrl(it) }
                ?: htmlUrl

            val sha256 = matchedAsset?.sha256Digest?.takeIf { it.isNotBlank() }
                ?: extractSha256FromNotes(bodyNotes, matchedAsset?.name.orEmpty())

            return AppReleaseInfo(
                tagName = tagName,
                versionName = versionName,
                publishedAtIso = publishedAt,
                releaseNotes = bodyNotes.take(2_500),
                releasePageUrl = htmlUrl,
                matchedAssetName = matchedAsset?.name.orEmpty(),
                matchedAssetSizeBytes = matchedAsset?.sizeBytes,
                matchedAbi = matchedAbi,
                downloadUrl = safeDownloadUrl,
                sha256Digest = sha256,
                installedSigningSha256 = installedSigningSha256
            )
        }

        /**
         * Selects the best compatible APK asset for [supportedAbis]:
         * 1. Exact ABI match in device preference order (e.g. arm64-v8a -> armeabi-v7a -> x86_64).
         * 2. Universal APK ONLY when the device supports at least one ABI bundled in universal builds.
         * 3. Unlabeled generic APK ONLY if it does not name an incompatible ABI.
         * Never selects an APK built for an incompatible CPU ABI.
         */
        fun selectBestApkAsset(
            assets: List<ReleaseAsset>,
            supportedAbis: List<String>
        ): Pair<ReleaseAsset?, String> {
            val apkAssets = assets.filter {
                it.name.endsWith(".apk", ignoreCase = true) &&
                    !it.name.contains("unsigned", ignoreCase = true)
            }
            if (apkAssets.isEmpty()) return null to ""

            val normalizedDeviceAbis = supportedAbis
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }

            // 1. Prefer exact device ABI in Android preference order
            for (abi in normalizedDeviceAbis) {
                val match = apkAssets.firstOrNull { assetMatchesAbiToken(it.name, abi) }
                if (match != null) return match to abi
            }

            // 2. Fallback to universal APK ONLY when compatible with device ABIs
            val universalCompatible = normalizedDeviceAbis.isEmpty() ||
                normalizedDeviceAbis.any { it in UNIVERSAL_SUPPORTED_ABIS }
            if (universalCompatible) {
                val universal = apkAssets.firstOrNull { it.name.lowercase().contains("universal") }
                if (universal != null) return universal to "universal"
            }

            // 3. Generic APK with no ABI token (reject APKs explicitly labeled for a different ABI)
            val generic = apkAssets.firstOrNull { asset ->
                KNOWN_ABI_TOKENS.none { token -> assetMatchesAbiToken(asset.name, token) }
            }
            if (generic != null && universalCompatible) {
                return generic to "universal"
            }

            return null to ""
        }

        private fun assetMatchesAbiToken(assetName: String, abi: String): Boolean {
            val lower = assetName.lowercase()
            if (abi == "x86") {
                // Avoid matching "x86_64" when checking for 32-bit "x86"
                return lower.contains("-x86-") || lower.contains("_x86_") ||
                    lower.contains("-x86.") || lower.contains("_x86.")
            }
            return lower.contains(abi)
        }

        fun extractSha256FromNotes(notes: String, assetName: String): String {
            if (notes.isBlank()) return ""
            if (assetName.isNotBlank()) {
                val matchingLine = notes.lineSequence()
                    .firstOrNull { it.contains(assetName, ignoreCase = true) }
                if (matchingLine != null) {
                    val found = SHA256_HEX_REGEX.find(matchingLine)?.groupValues?.getOrNull(1)
                    if (!found.isNullOrBlank()) return found.lowercase()
                }
            }
            return ""
        }

        @Suppress("DEPRECATION")
        fun installedSigningCertSha256(context: Context): String = runCatching {
            val pm = context.packageManager
            val sig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()
                    ?: pkgInfo.signingInfo?.signingCertificateHistory?.firstOrNull()
            } else {
                val legacyInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                legacyInfo.signatures?.firstOrNull()
            }
            sig ?: return@runCatching ""
            val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
            digest.joinToString(":") { "%02X".format(it) }
        }.getOrDefault("")

        private fun parseAssets(array: JsonArray?): List<ReleaseAsset> {
            if (array == null) return emptyList()
            return array.mapNotNull { el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val url = obj.str("browser_download_url").orEmpty()
                val size = obj["size"]?.jsonPrimitive?.longOrNull
                val rawDigest = obj.str("digest").orEmpty()
                val sha256 = rawDigest.removePrefix("sha256:").takeIf {
                    it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
                }?.lowercase().orEmpty()
                ReleaseAsset(name = name, sizeBytes = size, downloadUrl = url, sha256Digest = sha256)
            }
        }

        private fun JsonObject.str(key: String): String? =
            this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
    }
}
