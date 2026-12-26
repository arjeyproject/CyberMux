package com.cybermux.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.CyberMuxLogoMark
import com.cybermux.core.designsystem.CyberMuxWordmark
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings

@Composable
fun AboutScreen(
    appVersionName: String,
    onOpenYouTubeSubscribe: () -> Unit,
    onOpenYouTubeChannel: () -> Unit,
    onOpenTelegramChannel: () -> Unit,
    onOpenAdminConsole: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    var showLicensesDialog by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text(strings.settingsLicenses) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("CyberMux — GNU AGPLv3", style = MaterialTheme.typography.titleSmall, color = cyber.accentPrimary)
                    Text("• Internal WireGuard Noise_IKpsk2 Scanner Core (MIT — full notices in THIRD_PARTY_NOTICES.md)", style = MaterialTheme.typography.bodySmall)
                    Text("• CluvexStudio Aether Core v2.5.0 (GNU AGPLv3) — MASQUE H3/H2, WARP, Gool, MiM", style = MaterialTheme.typography.bodySmall)
                    Text("• SagerNet sing-box v1.14.11 (GPLv3) — Universal proxy engine (independent, non-affiliated)", style = MaterialTheme.typography.bodySmall)
                    Text("• heiher hev-socks5-tunnel v2.21.0 (MIT) — Native Android TUN-to-SOCKS5 bridge", style = MaterialTheme.typography.bodySmall)
                    Text("• Guardian Project tor-android 0.4.9.5 (BSD-3-Clause) — Official Tor Android binary", style = MaterialTheme.typography.bodySmall)
                    Text("• ZXing Core (Apache 2.0) — On-device QR image decoding without camera permission", style = MaterialTheme.typography.bodySmall)
                    Text("• BouncyCastle (MIT), OkHttp (Apache 2.0), Jetpack Compose & AndroidX (Apache 2.0)", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text(strings.closeAction) }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                }
                Text(strings.aboutTitle, style = MaterialTheme.typography.headlineSmall)
            }
        }

        // Brand Identity Hero Card (7 taps on version opens Owner Admin Console)
        item(key = "brand_card") {
            GlassCard(
                modifier = Modifier.clickable {
                    versionTapCount++
                    if (versionTapCount >= 7) {
                        versionTapCount = 0
                        onOpenAdminConsole()
                    }
                },
                accentBorder = cyber.accentPrimary.copy(alpha = 0.4f),
                contentPadding = PaddingValues(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CyberMuxLogoMark(size = 54.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        CyberMuxWordmark()
                        Text(
                            text = strings.aboutSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = cyber.accentPrimary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, cyber.accentPrimary.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "${strings.settingsVersionTapHint} ${AppLocaleManager.ltrIsolate("v$appVersionName")} • GNU AGPLv3",
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.accentPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        // Official Community & Social Channels (YouTube @CyberMux & Telegram @Cyber_Mux)
        item(key = "community_header") {
            Text(
                text = strings.aboutCommunityTitle.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = cyber.accentPrimary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        item(key = "youtube_social") {
            GlassCard(accentBorder = cyber.youtubeAccent.copy(alpha = 0.4f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = cyber.youtubeAccent.copy(alpha = 0.14f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = CyberIcons.YouTubePlay,
                                contentDescription = "YouTube",
                                tint = cyber.youtubeAccent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.youtubeTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = strings.youtubeSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenYouTubeSubscribe,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cyber.youtubeAccent,
                            contentColor = Color.White
                        )
                    ) {
                        Text(strings.youtubeSubscribeBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onOpenYouTubeChannel,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.youtubeOpenChannelBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.youtubeDisclaimer,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "telegram_social") {
            GlassCard(accentBorder = cyber.telegramAccent.copy(alpha = 0.4f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = cyber.telegramAccent.copy(alpha = 0.14f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = CyberIcons.TelegramPlane,
                                contentDescription = "Telegram",
                                tint = cyber.telegramAccent,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.aboutTelegramTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = strings.aboutTelegramSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onOpenTelegramChannel,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cyber.telegramAccent,
                        contentColor = Color.White
                    )
                ) {
                    Icon(CyberIcons.TelegramPlane, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("${strings.aboutOpenTelegramBtn} (@Cyber_Mux)")
                }
            }
        }

        // Developer & Privacy Information
        item(key = "developer_card") {
            GlassCard {
                Text(strings.aboutDeveloperTitle, style = MaterialTheme.typography.titleSmall, color = cyber.accentPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.aboutDeveloperBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(strings.aboutPrivacyTitle, style = MaterialTheme.typography.titleSmall, color = cyber.connected)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.aboutPrivacyBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Open-Source Licenses Button
        item(key = "licenses_btn") {
            OutlinedButton(
                onClick = { showLicensesDialog = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(CyberIcons.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.settingsLicenses)
            }
        }
    }
}
