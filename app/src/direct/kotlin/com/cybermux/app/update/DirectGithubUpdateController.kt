package com.cybermux.app.update

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.cybermux.app.BuildConfig
import com.cybermux.core.model.ChannelUpdatePolicy
import com.cybermux.core.model.ChannelUpdateSnapshot
import com.cybermux.core.model.DistributionChannel
import com.cybermux.core.model.UpdateFlowKind
import com.cybermux.core.model.UpdateInstallPhase
import com.cybermux.core.network.ApkPackageVerifier
import com.cybermux.core.network.AppUpdateChecker
import com.cybermux.core.network.DirectApkDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

/**
 * Direct APK edition update controller backed exclusively by official CyberMux GitHub Releases.
 *
 * Security & policy invariants:
 * - Strictly isolated to the Direct channel (`com.cybermux.vpn.direct`); never prompts Play builds
 *   and refuses any APK whose package ID does not match the active Direct build.
 * - Downloads matched ABI APKs from trusted HTTPS GitHub Release hosts with live progress and retry.
 * - Cryptographically verifies SHA-256 checksum, package ID, anti-downgrade versionCode, native
 *   ABI compatibility, and signing certificate against the independently pinned build-time trust
 *   anchor (`BuildConfig.TRUSTED_DIRECT_CERT_SHA256`), immediately deleting any rejected APK.
 * - Never declares REQUEST_INSTALL_PACKAGES or attempts silent installation; checks unknown-sources
 *   readiness and uses explicit user-confirmed browser/release handoff.
 */
class DirectGithubUpdateController(
    private val application: Application,
    httpClient: OkHttpClient
) : AppUpdateController {

    override val channel: DistributionChannel = DistributionChannel.DIRECT

    private val checker = AppUpdateChecker(httpClient)
    private val downloader = DirectApkDownloader(httpClient)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeDownloadJob: Job? = null

    private val _snapshot = MutableStateFlow(
        ChannelUpdateSnapshot(
            channel = DistributionChannel.DIRECT,
            installedVersionName = BuildConfig.VERSION_NAME,
            installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
            installedPackageId = application.packageName,
            releasePageUrl = AppUpdateChecker.OFFICIAL_RELEASES_PAGE_URL,
            statusMessage = "Managed by official CyberMux GitHub Releases."
        )
    )
    override val snapshot: StateFlow<ChannelUpdateSnapshot> = _snapshot.asStateFlow()

    override suspend fun checkForUpdates(userInitiated: Boolean) {
        _snapshot.value = _snapshot.value.copy(
            phase = UpdateInstallPhase.CHECKING,
            errorMessage = null,
            statusMessage = "Checking official CyberMux GitHub Releases…"
        )

        val installedCert = withContext(Dispatchers.IO) {
            AppUpdateChecker.installedSigningCertSha256(application)
        }
        val result = checker.checkLatestRelease(
            currentVersionName = BuildConfig.VERSION_NAME,
            supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
            installedSigningSha256 = installedCert,
            forceRefresh = userInitiated
        )

        val release = result.release
        val unknownSourcesNeeded = !canRequestPackageInstallsSafe()
        when {
            !result.errorMessage.isNullOrBlank() -> {
                _snapshot.value = _snapshot.value.copy(
                    lastCheckedEpochMs = result.checkedAtEpochMs,
                    phase = UpdateInstallPhase.FAILED,
                    flowKind = UpdateFlowKind.DIRECT_GITHUB_APK,
                    isUpdateAvailable = false,
                    installedSigningSha256 = installedCert,
                    requiresUnknownSourcesPermission = unknownSourcesNeeded,
                    releasePageUrl = release?.releasePageUrl ?: AppUpdateChecker.OFFICIAL_RELEASES_PAGE_URL,
                    statusMessage = "GitHub release check failed.",
                    errorMessage = result.errorMessage
                )
            }
            result.isUpdateAvailable && release != null -> {
                _snapshot.value = _snapshot.value.copy(
                    lastCheckedEpochMs = result.checkedAtEpochMs,
                    phase = UpdateInstallPhase.AVAILABLE,
                    flowKind = UpdateFlowKind.DIRECT_GITHUB_APK,
                    isUpdateAvailable = true,
                    availableVersionName = release.versionName,
                    releaseTag = release.tagName,
                    releaseDateIso = release.publishedAtIso,
                    releaseNotes = release.releaseNotes,
                    matchedAbi = release.matchedAbi,
                    apkAssetName = release.matchedAssetName,
                    apkSizeBytes = release.matchedAssetSizeBytes,
                    expectedSha256 = release.sha256Digest,
                    installedSigningSha256 = installedCert,
                    requiresUnknownSourcesPermission = unknownSourcesNeeded,
                    releasePageUrl = release.releasePageUrl,
                    downloadUrl = release.downloadUrl,
                    statusMessage = result.statusMessage.orEmpty(),
                    errorMessage = null
                )
            }
            else -> {
                _snapshot.value = _snapshot.value.copy(
                    lastCheckedEpochMs = result.checkedAtEpochMs,
                    phase = UpdateInstallPhase.UP_TO_DATE,
                    flowKind = UpdateFlowKind.NONE,
                    isUpdateAvailable = false,
                    availableVersionName = release?.versionName.orEmpty(),
                    releaseTag = release?.tagName.orEmpty(),
                    releaseDateIso = release?.publishedAtIso.orEmpty(),
                    installedSigningSha256 = installedCert,
                    releasePageUrl = release?.releasePageUrl ?: AppUpdateChecker.OFFICIAL_RELEASES_PAGE_URL,
                    statusMessage = result.statusMessage.orEmpty(),
                    errorMessage = null
                )
            }
        }
    }

    override suspend fun startPrimaryUpdateAction(
        context: Context,
        playLauncher: ActivityResultLauncher<IntentSenderRequest>?
    ) {
        val current = _snapshot.value
        if (current.phase == UpdateInstallPhase.READY_TO_INSTALL) {
            openOfficialChannelPage(context)
            return
        }

        val url = current.downloadUrl
        if (!AppUpdateChecker.isTrustedReleaseUrl(url) || !url.endsWith(".apk", ignoreCase = true)) {
            openOfficialChannelPage(context)
            return
        }

        // Pin trust anchor: release builds MUST use the independently pinned build-time certificate SHA-256
        // (fails closed if unconfigured). Debug builds may fall back to the locally installed signing cert.
        val pinnedCert = if (BuildConfig.DEBUG) {
            BuildConfig.TRUSTED_DIRECT_CERT_SHA256.ifBlank {
                ApkPackageVerifier.normalizeHexFingerprint(current.installedSigningSha256)
            }
        } else {
            BuildConfig.TRUSTED_DIRECT_CERT_SHA256
        }

        val updatesDir = File(application.cacheDir, "verified_updates")
        _snapshot.value = _snapshot.value.copy(
            phase = UpdateInstallPhase.DOWNLOADING,
            bytesDownloaded = 0L,
            totalBytes = current.apkSizeBytes ?: 0L,
            progressPercent = 0,
            errorMessage = null,
            statusMessage = "Downloading ${current.apkAssetName.ifBlank { "update APK" }}…"
        )

        val dlResult = try {
            downloader.downloadApk(
                downloadUrl = url,
                targetDir = updatesDir,
                fileName = current.apkAssetName.ifBlank { "cybermux-direct-${current.releaseTag}.apk" },
                expectedSizeBytes = current.apkSizeBytes,
                maxAttempts = 2,
                onProgress = { read, total ->
                    val pct = if (total > 0L) ((read * 100L) / total).toInt().coerceIn(0, 100) else null
                    _snapshot.value = _snapshot.value.copy(
                        phase = UpdateInstallPhase.DOWNLOADING,
                        bytesDownloaded = read,
                        totalBytes = if (total > 0L) total else current.apkSizeBytes ?: 0L,
                        progressPercent = pct,
                        statusMessage = if (pct != null) "Downloading verified APK ($pct%)…" else "Downloading verified APK…"
                    )
                }
            )
        } catch (cancelled: CancellationException) {
            _snapshot.value = _snapshot.value.copy(
                phase = UpdateInstallPhase.AVAILABLE,
                progressPercent = null,
                statusMessage = "Download canceled."
            )
            throw cancelled
        }

        val downloadedFile = when (dlResult) {
            is DirectApkDownloader.DownloadResult.Failure -> {
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.FAILED,
                    progressPercent = null,
                    statusMessage = "APK download failed.",
                    errorMessage = "Download failed after ${dlResult.attempts} attempt(s): ${dlResult.message}"
                )
                return
            }
            is DirectApkDownloader.DownloadResult.Success -> dlResult.file
        }

        _snapshot.value = _snapshot.value.copy(
            phase = UpdateInstallPhase.VERIFYING,
            progressPercent = 100,
            statusMessage = "Verifying SHA-256, package ID, ABI, and signing certificate…"
        )

        val expectedPkg = ChannelUpdatePolicy.expectedPackageId(
            channel = DistributionChannel.DIRECT,
            isDebugBuild = BuildConfig.DEBUG
        )

        val verification = withContext(Dispatchers.IO) {
            ApkPackageVerifier.verifyDownloadedApk(
                context = application,
                apkFile = downloadedFile,
                expectedSha256 = current.expectedSha256,
                expectedPackageId = expectedPkg,
                installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
                trustedCertSha256 = pinnedCert,
                deviceSupportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
            )
        }

        when (verification) {
            is ApkPackageVerifier.VerificationResult.Rejected -> {
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.FAILED,
                    verifiedApkPath = "",
                    verifiedSha256 = "",
                    progressPercent = null,
                    statusMessage = "Update rejected for your security.",
                    errorMessage = "${verification.message} The unverified file was deleted."
                )
            }
            is ApkPackageVerifier.VerificationResult.Verified -> {
                val unknownSourcesNeeded = !canRequestPackageInstallsSafe()
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.READY_TO_INSTALL,
                    verifiedApkPath = verification.apkPath,
                    verifiedSha256 = verification.sha256Hex,
                    availableVersionCode = verification.versionCode,
                    requiresUnknownSourcesPermission = unknownSourcesNeeded,
                    progressPercent = 100,
                    errorMessage = null,
                    statusMessage = "Verified SHA-256, package ID (${verification.packageName}), ABI, and CyberMux signing certificate. Open the official release to confirm installation."
                )
            }
        }
    }

    override fun completeFlexibleUpdate() {
        // Not applicable on Direct channel.
    }

    override fun onPlayUpdateActivityResult(resultCode: Int) {
        // Not applicable on Direct channel.
    }

    override suspend fun onHostResume(playLauncher: ActivityResultLauncher<IntentSenderRequest>?) {
        val unknownSourcesNeeded = !canRequestPackageInstallsSafe()
        if (_snapshot.value.requiresUnknownSourcesPermission != unknownSourcesNeeded) {
            _snapshot.value = _snapshot.value.copy(
                requiresUnknownSourcesPermission = unknownSourcesNeeded
            )
        }
    }

    override fun openOfficialChannelPage(context: Context) {
        val target = _snapshot.value.downloadUrl
            .takeIf { AppUpdateChecker.isTrustedReleaseUrl(it) }
            ?: _snapshot.value.releasePageUrl.takeIf { AppUpdateChecker.isTrustedReleaseUrl(it) }
            ?: AppUpdateChecker.OFFICIAL_RELEASES_PAGE_URL

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    override fun openUnknownSourcesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    override fun cancelActiveDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        runCatching {
            File(application.cacheDir, "verified_updates").listFiles()?.forEach { file ->
                if (file.name.endsWith(".part")) file.delete()
            }
        }
        if (_snapshot.value.phase == UpdateInstallPhase.DOWNLOADING) {
            _snapshot.value = _snapshot.value.copy(
                phase = UpdateInstallPhase.AVAILABLE,
                progressPercent = null,
                statusMessage = "Download canceled."
            )
        }
    }

    override fun dispose() {
        cancelActiveDownload()
    }

    private fun canRequestPackageInstallsSafe(): Boolean = runCatching {
        application.packageManager.canRequestPackageInstalls()
    }.getOrDefault(false)
}
