package com.cybermux.core.model

import kotlinx.serialization.Serializable

/**
 * Compile-time distribution channel for CyberMux.
 *
 * The active channel is strictly bound at build time via BuildConfig.DISTRIBUTION_CHANNEL
 * and is never remotely supplied or user-editable at runtime.
 */
@Serializable
enum class DistributionChannel(
    val id: String,
    val expectedBasePackageId: String
) {
    PLAY(
        id = "PLAY",
        expectedBasePackageId = "com.cybermux.vpn"
    ),
    DIRECT(
        id = "DIRECT",
        expectedBasePackageId = "com.cybermux.vpn.direct"
    );

    val isPlay: Boolean get() = this == PLAY
    val isDirect: Boolean get() = this == DIRECT

    companion object {
        fun fromBuildConfig(raw: String?): DistributionChannel =
            when (raw?.trim()?.uppercase()) {
                "DIRECT" -> DIRECT
                else -> PLAY
            }
    }
}

@Serializable
enum class UpdateFlowKind {
    NONE,
    PLAY_FLEXIBLE,
    PLAY_IMMEDIATE,
    DIRECT_GITHUB_APK
}

@Serializable
enum class UpdateInstallPhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    INSTALLING,
    FAILED,
    UNAVAILABLE
}

/**
 * Unified, channel-isolated snapshot of application update state rendered in Settings,
 * About > Updates, and the update dialog.
 */
@Serializable
data class ChannelUpdateSnapshot(
    val channel: DistributionChannel = DistributionChannel.PLAY,
    val installedVersionName: String = "",
    val installedVersionCode: Long = 0L,
    val installedPackageId: String = "",
    val lastCheckedEpochMs: Long = 0L,
    val phase: UpdateInstallPhase = UpdateInstallPhase.IDLE,
    val flowKind: UpdateFlowKind = UpdateFlowKind.NONE,
    val isUpdateAvailable: Boolean = false,
    val availableVersionName: String = "",
    val availableVersionCode: Long? = null,
    val releaseTag: String = "",
    val releaseDateIso: String = "",
    val releaseNotes: String = "",
    val matchedAbi: String = "",
    val apkAssetName: String = "",
    val apkSizeBytes: Long? = null,
    val expectedSha256: String = "",
    val verifiedSha256: String = "",
    val installedSigningSha256: String = "",
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val progressPercent: Int? = null,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val requiresUnknownSourcesPermission: Boolean = false,
    val verifiedApkPath: String = "",
    val releasePageUrl: String = "",
    val downloadUrl: String = "",
    val playStoreUrl: String = "",
    val canOpenStoreFallback: Boolean = false,
    val isPromptDismissed: Boolean = false
) {
    val isChecking: Boolean get() = phase == UpdateInstallPhase.CHECKING
    val isBusy: Boolean
        get() = phase == UpdateInstallPhase.CHECKING ||
            phase == UpdateInstallPhase.DOWNLOADING ||
            phase == UpdateInstallPhase.VERIFYING ||
            phase == UpdateInstallPhase.INSTALLING
}

/**
 * Pure policy rules enforcing strict channel isolation, Play flow selection, and
 * cross-channel package boundary protection.
 */
object ChannelUpdatePolicy {
    const val PLAY_PACKAGE_ID = "com.cybermux.vpn"
    const val DIRECT_PACKAGE_ID = "com.cybermux.vpn.direct"
    const val PLAY_STORE_LISTING_URL = "https://play.google.com/store/apps/details?id=$PLAY_PACKAGE_ID"
    const val GITHUB_RELEASES_URL = "https://github.com/arjeyproject/CyberMux/releases"

    const val IMMEDIATE_PRIORITY_THRESHOLD = 4
    const val IMMEDIATE_STALENESS_DAYS_THRESHOLD = 7

    /** Returns true only when [sourceChannel] matches the build's compiled [activeChannel]. */
    fun isUpdateSourceAllowed(
        activeChannel: DistributionChannel,
        sourceChannel: DistributionChannel
    ): Boolean = activeChannel == sourceChannel

    /** Returns the expected package ID for [channel] (accounting for debug suffix). */
    fun expectedPackageId(channel: DistributionChannel, isDebugBuild: Boolean): String =
        if (isDebugBuild) "${channel.expectedBasePackageId}.debug" else channel.expectedBasePackageId

    /**
     * Validates that a target package identity does not cross distribution channels.
     * Prevents a Direct APK from overwriting a Google Play installation and vice versa.
     */
    fun isPackageIdentityCompatible(
        activeChannel: DistributionChannel,
        targetPackageId: String,
        isDebugBuild: Boolean = false
    ): Boolean {
        val clean = targetPackageId.trim()
        if (clean.isEmpty()) return false
        return clean == expectedPackageId(activeChannel, isDebugBuild)
    }

    /**
     * Selects the appropriate Google Play In-App Update flow.
     * - Immediate when priority >= 4 or update staleness >= 7 days (and immediate is allowed).
     * - Flexible for standard updates when flexible is allowed.
     * - Falls back to whichever flow Google Play permits if only one is allowed.
     */
    fun selectPlayUpdateFlow(
        updatePriority: Int,
        clientVersionStalenessDays: Int?,
        immediateAllowed: Boolean,
        flexibleAllowed: Boolean
    ): UpdateFlowKind {
        val critical = updatePriority >= IMMEDIATE_PRIORITY_THRESHOLD ||
            (clientVersionStalenessDays != null && clientVersionStalenessDays >= IMMEDIATE_STALENESS_DAYS_THRESHOLD)
        return when {
            critical && immediateAllowed -> UpdateFlowKind.PLAY_IMMEDIATE
            flexibleAllowed -> UpdateFlowKind.PLAY_FLEXIBLE
            immediateAllowed -> UpdateFlowKind.PLAY_IMMEDIATE
            else -> UpdateFlowKind.NONE
        }
    }

    /** Formats a user-readable byte size (e.g. "24.8 MB"). */
    fun formatByteSize(bytes: Long?): String {
        if (bytes == null || bytes <= 0L) return ""
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> "%.1f MB".format(mb)
            kb >= 1.0 -> "%.0f KB".format(kb)
            else -> "$bytes B"
        }
    }
}
