package com.cybermux.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.ChannelUpdatePolicy
import com.cybermux.core.model.ChannelUpdateSnapshot
import com.cybermux.core.model.UpdateInstallPhase

/**
 * Strictly channel-isolated update dialog.
 * - PLAY builds show ONLY Google Play update controls (Flexible/Immediate + Restart + Play Store fallback).
 * - DIRECT builds show ONLY official GitHub Releases controls (Download & Verify, SHA-256, ABI, Release page).
 */
@Composable
fun AppUpdateDialog(
    snapshot: ChannelUpdateSnapshot,
    onPrimaryAction: () -> Unit,
    onCompleteFlexibleUpdate: () -> Unit,
    onOpenOfficialChannelPage: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onCancelDownload: () -> Unit,
    onRemindLater: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    val channelLabel = if (snapshot.channel.isPlay) strings.updateChannelPlay else strings.updateChannelDirect

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = strings.updateAvailableTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(
                        text = channelLabel,
                        color = if (snapshot.channel.isPlay) cyber.connected else cyber.accentPrimary
                    )
                    if (snapshot.availableVersionName.isNotBlank()) {
                        StatusPill(
                            text = AppLocaleManager.ltrIsolate(snapshot.releaseTag.ifBlank { snapshot.availableVersionName }),
                            color = cyber.accentPrimary
                        )
                    }
                    if (snapshot.channel.isDirect && snapshot.matchedAbi.isNotBlank()) {
                        StatusPill(
                            text = AppLocaleManager.ltrIsolate(snapshot.matchedAbi),
                            color = cyber.connected
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val metaLine = buildString {
                    append("Installed: v${snapshot.installedVersionName}")
                    if (snapshot.releaseDateIso.isNotBlank()) {
                        append("  •  ${snapshot.releaseDateIso.take(10)}")
                    }
                    val sizeLabel = ChannelUpdatePolicy.formatByteSize(snapshot.apkSizeBytes)
                    if (sizeLabel.isNotBlank()) {
                        append("  •  $sizeLabel")
                    }
                }
                Text(
                    text = AppLocaleManager.ltrIsolate(metaLine),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (snapshot.channel.isDirect && snapshot.apkAssetName.isNotBlank()) {
                    Text(
                        text = AppLocaleManager.ltrIsolate("APK: ${snapshot.apkAssetName}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.accentPrimary
                    )
                }

                if (snapshot.phase == UpdateInstallPhase.DOWNLOADING || snapshot.phase == UpdateInstallPhase.VERIFYING) {
                    val pct = snapshot.progressPercent
                    if (pct != null && snapshot.phase == UpdateInstallPhase.DOWNLOADING) {
                        LinearProgressIndicator(
                            progress = { (pct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = cyber.accentPrimary
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = cyber.accentPrimary
                        )
                    }
                }

                val statusText = snapshot.errorMessage ?: snapshot.statusMessage
                if (statusText.isNotBlank()) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!snapshot.errorMessage.isNullOrBlank()) cyber.error else MaterialTheme.colorScheme.onSurface
                    )
                }

                if (snapshot.releaseNotes.isNotBlank()) {
                    HorizontalDivider(color = cyber.cardBorder)
                    Text(
                        text = snapshot.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (snapshot.channel.isDirect && (snapshot.expectedSha256.isNotBlank() || snapshot.installedSigningSha256.isNotBlank())) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cyber.cardSecondary,
                        border = BorderStroke(1.dp, cyber.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val sha = snapshot.verifiedSha256.ifBlank { snapshot.expectedSha256 }
                            if (sha.isNotBlank()) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate("APK SHA-256: $sha"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = if (snapshot.verifiedSha256.isNotBlank()) cyber.connected else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (snapshot.installedSigningSha256.isNotBlank()) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate("Installed cert: ${snapshot.installedSigningSha256.take(35)}…"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (snapshot.channel.isDirect && snapshot.requiresUnknownSourcesPermission) {
                    Text(
                        text = strings.updateUnknownSourcesHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = onOpenUnknownSourcesSettings,
                        modifier = Modifier.testTag("update_unknown_sources_btn")
                    ) {
                        Text(strings.updateUnknownSourcesBtn)
                    }
                }

                Text(
                    text = if (snapshot.channel.isPlay) strings.updatePlayIsolationNote else strings.updateDirectSecurityNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                TextButton(
                    onClick = onOpenOfficialChannelPage,
                    modifier = Modifier.testTag("update_open_channel_page_btn")
                ) {
                    Text(if (snapshot.channel.isPlay) strings.updateOpenPlayStoreBtn else strings.updateOpenGithubReleaseBtn)
                }
            }
        },
        confirmButton = {
            when {
                snapshot.channel.isPlay && snapshot.phase == UpdateInstallPhase.READY_TO_INSTALL -> {
                    Button(
                        onClick = onCompleteFlexibleUpdate,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.connected),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("update_restart_install_btn")
                    ) {
                        Text(strings.updateRestartToInstallBtn, fontWeight = FontWeight.Bold)
                    }
                }
                snapshot.channel.isDirect && snapshot.phase == UpdateInstallPhase.DOWNLOADING -> {
                    Button(
                        onClick = onCancelDownload,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("update_cancel_download_btn")
                    ) {
                        Text(strings.cancelAction, fontWeight = FontWeight.Bold)
                    }
                }
                snapshot.channel.isDirect && snapshot.phase == UpdateInstallPhase.READY_TO_INSTALL -> {
                    Button(
                        onClick = onOpenOfficialChannelPage,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.connected),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("update_open_verified_release_btn")
                    ) {
                        Text(strings.updateOpenGithubReleaseBtn, fontWeight = FontWeight.Bold)
                    }
                }
                else -> {
                    Button(
                        onClick = onPrimaryAction,
                        enabled = !snapshot.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.accentPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("update_now_btn")
                    ) {
                        val label = if (snapshot.channel.isPlay) strings.updateViaPlayBtn else strings.updateDownloadVerifyBtn
                        Text(label, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onRemindLater,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("update_remind_later_btn")
            ) {
                Text(strings.updateRemindLaterBtn)
            }
        }
    )
}
