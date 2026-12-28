package com.cybermux.app.update

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.cybermux.app.BuildConfig
import com.cybermux.core.model.ChannelUpdatePolicy
import com.cybermux.core.model.ChannelUpdateSnapshot
import com.cybermux.core.model.DistributionChannel
import com.cybermux.core.model.UpdateFlowKind
import com.cybermux.core.model.UpdateInstallPhase
import com.google.android.gms.tasks.Task
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.ActivityResult
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google Play edition update controller backed exclusively by Google Play Core In-App Updates.
 *
 * Security & Google Play policy invariants:
 * - Never queries GitHub Releases, never downloads external APKs, never requests REQUEST_INSTALL_PACKAGES.
 * - Supports both Flexible (with download progress + completeUpdate restart) and Immediate flows.
 * - Recovers stalled Immediate updates and ready Flexible downloads in [onHostResume].
 * - Falls back gracefully to the official Google Play Store listing when Play Services is unavailable.
 */
class PlayStoreUpdateController(
    private val application: Application
) : AppUpdateController {

    override val channel: DistributionChannel = DistributionChannel.PLAY

    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(application)

    private val _snapshot = MutableStateFlow(
        ChannelUpdateSnapshot(
            channel = DistributionChannel.PLAY,
            installedVersionName = BuildConfig.VERSION_NAME,
            installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
            installedPackageId = application.packageName,
            playStoreUrl = BuildConfig.PLAY_STORE_URL,
            canOpenStoreFallback = true,
            statusMessage = "Managed by Google Play."
        )
    )
    override val snapshot: StateFlow<ChannelUpdateSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var latestPlayInfo: AppUpdateInfo? = null
    @Volatile
    private var listenerRegistered: Boolean = false

    private val installStateListener = InstallStateUpdatedListener { state ->
        when (state.installStatus()) {
            InstallStatus.PENDING -> {
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.DOWNLOADING,
                    statusMessage = "Waiting for Google Play to begin download…"
                )
            }
            InstallStatus.DOWNLOADING -> {
                val downloaded = state.bytesDownloaded()
                val total = state.totalBytesToDownload()
                val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else null
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.DOWNLOADING,
                    bytesDownloaded = downloaded,
                    totalBytes = total,
                    progressPercent = pct,
                    statusMessage = if (pct != null) "Downloading via Google Play ($pct%)…" else "Downloading via Google Play…",
                    errorMessage = null
                )
            }
            InstallStatus.DOWNLOADED -> {
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.READY_TO_INSTALL,
                    progressPercent = 100,
                    statusMessage = "Update downloaded by Google Play. Tap Restart to complete installation.",
                    errorMessage = null
                )
            }
            InstallStatus.INSTALLING -> {
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.INSTALLING,
                    statusMessage = "Installing update via Google Play…"
                )
            }
            InstallStatus.INSTALLED -> {
                unregisterListenerSafe()
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.UP_TO_DATE,
                    isUpdateAvailable = false,
                    progressPercent = 100,
                    statusMessage = "Update installed via Google Play."
                )
            }
            InstallStatus.CANCELED -> {
                unregisterListenerSafe()
                _snapshot.value = _snapshot.value.copy(
                    phase = if (_snapshot.value.isUpdateAvailable) UpdateInstallPhase.AVAILABLE else UpdateInstallPhase.IDLE,
                    progressPercent = null,
                    statusMessage = "Google Play update canceled."
                )
            }
            InstallStatus.FAILED -> {
                unregisterListenerSafe()
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.FAILED,
                    progressPercent = null,
                    errorMessage = "Google Play update failed (code ${state.installErrorCode()}). You can retry or open Google Play."
                )
            }
            else -> Unit
        }
    }

    override suspend fun checkForUpdates(userInitiated: Boolean) {
        val now = System.currentTimeMillis()
        _snapshot.value = _snapshot.value.copy(
            phase = UpdateInstallPhase.CHECKING,
            errorMessage = null,
            statusMessage = "Checking Google Play for updates…"
        )

        val result = runCatching { appUpdateManager.appUpdateInfo.awaitResult() }
        result.onSuccess { info ->
            latestPlayInfo = info
            val availability = info.updateAvailability()
            val installStatus = info.installStatus()

            if (installStatus == InstallStatus.DOWNLOADED) {
                _snapshot.value = _snapshot.value.copy(
                    lastCheckedEpochMs = now,
                    phase = UpdateInstallPhase.READY_TO_INSTALL,
                    flowKind = UpdateFlowKind.PLAY_FLEXIBLE,
                    isUpdateAvailable = true,
                    availableVersionCode = info.availableVersionCode().toLong(),
                    availableVersionName = "Build ${info.availableVersionCode()}",
                    progressPercent = 100,
                    statusMessage = "Update downloaded by Google Play. Restart to complete installation.",
                    errorMessage = null
                )
                return
            }

            if (availability == UpdateAvailability.UPDATE_AVAILABLE ||
                availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
            ) {
                val flow = ChannelUpdatePolicy.selectPlayUpdateFlow(
                    updatePriority = info.updatePriority(),
                    clientVersionStalenessDays = info.clientVersionStalenessDays(),
                    immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
                    flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                )
                val code = info.availableVersionCode().toLong()
                val flowLabel = if (flow == UpdateFlowKind.PLAY_IMMEDIATE) "Required Google Play update" else "Google Play update available"
                _snapshot.value = _snapshot.value.copy(
                    lastCheckedEpochMs = now,
                    phase = UpdateInstallPhase.AVAILABLE,
                    flowKind = flow,
                    isUpdateAvailable = flow != UpdateFlowKind.NONE,
                    availableVersionCode = code,
                    availableVersionName = "Version code $code",
                    releaseTag = "play-$code",
                    releaseNotes = "Update priority ${info.updatePriority()}/5 • Verified & delivered by Google Play.",
                    statusMessage = "$flowLabel (code $code).",
                    errorMessage = null
                )
            } else {
                _snapshot.value = _snapshot.value.copy(
                    lastCheckedEpochMs = now,
                    phase = UpdateInstallPhase.UP_TO_DATE,
                    flowKind = UpdateFlowKind.NONE,
                    isUpdateAvailable = false,
                    availableVersionCode = null,
                    availableVersionName = "",
                    statusMessage = "CyberMux is up to date on Google Play (v${BuildConfig.VERSION_NAME}).",
                    errorMessage = null
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "Google Play update check unavailable: ${err.javaClass.simpleName}")
            _snapshot.value = _snapshot.value.copy(
                lastCheckedEpochMs = now,
                phase = UpdateInstallPhase.UNAVAILABLE,
                flowKind = UpdateFlowKind.NONE,
                isUpdateAvailable = false,
                canOpenStoreFallback = true,
                statusMessage = "Google Play in-app updates are unavailable on this device or build.",
                errorMessage = if (userInitiated) {
                    "Google Play update service is unavailable right now. Open Google Play directly to check for updates."
                } else {
                    null
                }
            )
        }
    }

    override suspend fun startPrimaryUpdateAction(
        context: Context,
        playLauncher: ActivityResultLauncher<IntentSenderRequest>?
    ) {
        val current = _snapshot.value
        if (current.phase == UpdateInstallPhase.READY_TO_INSTALL) {
            completeFlexibleUpdate()
            return
        }

        if (playLauncher == null) {
            openOfficialChannelPage(context)
            return
        }

        val info = latestPlayInfo ?: runCatching { appUpdateManager.appUpdateInfo.awaitResult() }.getOrNull()
        if (info == null) {
            _snapshot.value = _snapshot.value.copy(
                phase = UpdateInstallPhase.UNAVAILABLE,
                errorMessage = "Google Play update info unavailable. Open Google Play directly."
            )
            return
        }

        val flow = ChannelUpdatePolicy.selectPlayUpdateFlow(
            updatePriority = info.updatePriority(),
            clientVersionStalenessDays = info.clientVersionStalenessDays(),
            immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
            flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
        )
        val appUpdateType = when (flow) {
            UpdateFlowKind.PLAY_IMMEDIATE -> AppUpdateType.IMMEDIATE
            UpdateFlowKind.PLAY_FLEXIBLE -> AppUpdateType.FLEXIBLE
            else -> {
                openOfficialChannelPage(context)
                return
            }
        }

        if (appUpdateType == AppUpdateType.FLEXIBLE) {
            registerListenerSafe()
        }

        val started = runCatching {
            appUpdateManager.startUpdateFlowForResult(
                info,
                playLauncher,
                AppUpdateOptions.newBuilder(appUpdateType).build()
            )
        }.getOrElse { err ->
            Log.w(TAG, "Failed to start Play update flow: ${err.javaClass.simpleName}")
            false
        }

        if (!started) {
            _snapshot.value = _snapshot.value.copy(
                phase = UpdateInstallPhase.FAILED,
                errorMessage = "Could not launch Google Play update prompt. Open Google Play directly to update."
            )
        }
    }

    override fun completeFlexibleUpdate() {
        runCatching {
            appUpdateManager.completeUpdate()
        }.onFailure { err ->
            _snapshot.value = _snapshot.value.copy(
                phase = UpdateInstallPhase.FAILED,
                errorMessage = "Could not complete update restart: ${err.message ?: "unknown error"}"
            )
        }
    }

    override fun onPlayUpdateActivityResult(resultCode: Int) {
        when (resultCode) {
            Activity.RESULT_OK -> {
                _snapshot.value = _snapshot.value.copy(
                    statusMessage = "Google Play update confirmed.",
                    errorMessage = null
                )
            }
            Activity.RESULT_CANCELED -> {
                _snapshot.value = _snapshot.value.copy(
                    phase = if (_snapshot.value.isUpdateAvailable) UpdateInstallPhase.AVAILABLE else UpdateInstallPhase.IDLE,
                    statusMessage = "Update postponed. You can update anytime from Settings > About."
                )
            }
            ActivityResult.RESULT_IN_APP_UPDATE_FAILED -> {
                _snapshot.value = _snapshot.value.copy(
                    phase = UpdateInstallPhase.FAILED,
                    errorMessage = "Google Play in-app update failed. Try again or open Google Play directly."
                )
            }
        }
    }

    override suspend fun onHostResume(playLauncher: ActivityResultLauncher<IntentSenderRequest>?) {
        val info = runCatching { appUpdateManager.appUpdateInfo.awaitResult() }.getOrNull() ?: return
        latestPlayInfo = info

        if (info.installStatus() == InstallStatus.DOWNLOADED) {
            _snapshot.value = _snapshot.value.copy(
                phase = UpdateInstallPhase.READY_TO_INSTALL,
                flowKind = UpdateFlowKind.PLAY_FLEXIBLE,
                isUpdateAvailable = true,
                progressPercent = 100,
                statusMessage = "Update downloaded by Google Play. Tap Restart to complete installation."
            )
            return
        }

        if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS &&
            playLauncher != null
        ) {
            runCatching {
                appUpdateManager.startUpdateFlowForResult(
                    info,
                    playLauncher,
                    AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                )
            }
        }
    }

    override fun openOfficialChannelPage(context: Context) {
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=${ChannelUpdatePolicy.PLAY_PACKAGE_ID}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(BuildConfig.PLAY_STORE_URL)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        runCatching { context.startActivity(marketIntent) }
            .onFailure { runCatching { context.startActivity(webIntent) } }
    }

    override fun openUnknownSourcesSettings(context: Context) {
        // Not applicable on Google Play channel; Play manages installation directly.
    }

    override fun cancelActiveDownload() {
        // Managed by Google Play.
    }

    override fun dispose() {
        unregisterListenerSafe()
    }

    private fun registerListenerSafe() {
        if (!listenerRegistered) {
            runCatching {
                appUpdateManager.registerListener(installStateListener)
                listenerRegistered = true
            }
        }
    }

    private fun unregisterListenerSafe() {
        if (listenerRegistered) {
            runCatching {
                appUpdateManager.unregisterListener(installStateListener)
                listenerRegistered = false
            }
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }

    companion object {
        private const val TAG = "PlayUpdateController"
    }
}
