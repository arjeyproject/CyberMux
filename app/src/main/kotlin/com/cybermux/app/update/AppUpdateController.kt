package com.cybermux.app.update

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.cybermux.core.model.ChannelUpdateSnapshot
import com.cybermux.core.model.DistributionChannel
import kotlinx.coroutines.flow.StateFlow

/**
 * Channel-isolated contract for checking, downloading, verifying, and completing app updates.
 *
 * Implementations live in strictly separate compile-time source sets:
 * - `app/src/play/kotlin`   -> [PlayStoreUpdateController] (Google Play Core In-App Updates ONLY)
 * - `app/src/direct/kotlin` -> [DirectGithubUpdateController] (Official GitHub Releases ONLY)
 */
interface AppUpdateController {
    val channel: DistributionChannel
    val snapshot: StateFlow<ChannelUpdateSnapshot>

    /** Checks the active channel's official update source. */
    suspend fun checkForUpdates(userInitiated: Boolean)

    /**
     * Triggers the channel's primary update action:
     * - PLAY: starts Google Play Flexible or Immediate in-app update flow via [playLauncher],
     *   or completes a downloaded Flexible update.
     * - DIRECT: downloads and cryptographically verifies the matched ABI APK from GitHub Releases.
     */
    suspend fun startPrimaryUpdateAction(
        context: Context,
        playLauncher: ActivityResultLauncher<IntentSenderRequest>? = null
    )

    /** Completes a staged Play Flexible update (triggers Play-managed restart/install). */
    fun completeFlexibleUpdate()

    /** Handles Activity result callback from Google Play's in-app update flow. */
    fun onPlayUpdateActivityResult(resultCode: Int)

    /**
     * Called when the host Activity resumes to recover stalled Play Immediate updates
     * or surface a completed Flexible download.
     */
    suspend fun onHostResume(playLauncher: ActivityResultLauncher<IntentSenderRequest>?)

    /** Opens the active channel's official store/release listing (Play Store for PLAY, GitHub for DIRECT). */
    fun openOfficialChannelPage(context: Context)

    /** Direct channel only: opens Android's Unknown App Sources settings page for this app. */
    fun openUnknownSourcesSettings(context: Context)

    /** Cancels an active download if supported and cleans up temporary files. */
    fun cancelActiveDownload()

    /** Releases listeners when the ViewModel/application clears. */
    fun dispose()
}
