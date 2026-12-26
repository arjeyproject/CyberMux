package com.cybermux.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberMuxLogoMark
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.YouTubeChannelCard
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AppLanguage
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.AppThemeMode
import com.cybermux.core.model.DnsPreset
import com.cybermux.core.model.SplitTunnelMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    appVersionName: String,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTheme: (AppThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleIpv6: (Boolean) -> Unit,
    onSelectDnsPreset: (DnsPreset) -> Unit,
    onSaveCustomDns: (String, String) -> Unit,
    onSelectSplitTunnelMode: (SplitTunnelMode) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleMinimalLogs: (Boolean) -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onClearVaultSecrets: () -> Unit,
    onOpenYouTubeSubscribe: () -> Unit,
    onOpenYouTubeChannel: () -> Unit,
    onOpenAdminConsole: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    var customDns1 by remember(preferences.customDnsPrimary) { mutableStateOf(preferences.customDnsPrimary) }
    var customDns2 by remember(preferences.customDnsSecondary) { mutableStateOf(preferences.customDnsSecondary) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var aboutTapCount by remember { mutableIntStateOf(0) }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text(strings.settingsLicenses) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("CyberMux — GNU AGPLv3", style = MaterialTheme.typography.titleSmall, color = cyber.accentCyan)
                    Text("• Internal WireGuard Noise_IKpsk2 Scanner Core (MIT — full notices in THIRD_PARTY_NOTICES.md)", style = MaterialTheme.typography.bodySmall)
                    Text("• CluvexStudio Aether Core v2.5.0 (GNU AGPLv3) — MASQUE H3/H2, WARP, Gool, MiM", style = MaterialTheme.typography.bodySmall)
                    Text("• SagerNet sing-box v1.14.11 (GPLv3) — Universal proxy engine (independent, non-affiliated)", style = MaterialTheme.typography.bodySmall)
                    Text("• heiher hev-socks5-tunnel v2.21.0 (MIT) — Native Android TUN-to-SOCKS5 bridge", style = MaterialTheme.typography.bodySmall)
                    Text("• WireGuard Android Tunnel (Apache 2.0) — Official WireGuard config support", style = MaterialTheme.typography.bodySmall)
                    Text("• Guardian Project tor-android 0.4.9.5 (BSD-3-Clause) — Official Tor Android binary", style = MaterialTheme.typography.bodySmall)
                    Text("• BouncyCastle (MIT), OkHttp (Apache 2.0), Jetpack Compose & AndroidX (Apache 2.0)", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text(strings.closeAction) }
            }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text(strings.settingsClearSecrets) },
            text = { Text("This permanently deletes your encrypted Cloudflare API token, cached WARP keys, and Admin session from Android Keystore.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                    onClick = {
                        onClearVaultSecrets()
                        showWipeConfirm = false
                    }
                ) { Text(strings.deleteAction) }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text(strings.cancelAction) }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "title") {
            Text(strings.settingsTitle, style = MaterialTheme.typography.headlineSmall)
        }

        // Language & Theme Personalization
        item(key = "appearance") {
            GlassCard {
                Text(strings.settingsLanguage, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = preferences.language == lang,
                            onClick = { onSelectLanguage(lang) },
                            label = { Text(lang.nativeName) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(strings.settingsTheme, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AppThemeMode.DARK to strings.settingsThemeDark,
                        AppThemeMode.LIGHT to strings.settingsThemeLight,
                        AppThemeMode.SYSTEM to strings.settingsThemeSystem
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onSelectTheme(mode) },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                SettingToggleRow(
                    label = strings.settingsDynamicColor,
                    checked = preferences.dynamicColor,
                    onCheckedChange = onToggleDynamicColor
                )
            }
        }

        // Connection, DNS, Split Tunnel & Kill Switch
        item(key = "connection") {
            GlassCard {
                SettingToggleRow(
                    label = strings.settingsAutoReconnect,
                    checked = preferences.autoReconnect,
                    onCheckedChange = onToggleAutoReconnect
                )
                SettingToggleRow(
                    label = strings.settingsIpv6,
                    checked = preferences.enableIpv6,
                    onCheckedChange = onToggleIpv6
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(strings.settingsDns, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DnsPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = preferences.dnsPreset == preset,
                            onClick = { onSelectDnsPreset(preset) },
                            label = { Text(preset.displayName) }
                        )
                    }
                }
                if (preferences.dnsPreset == DnsPreset.CUSTOM) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customDns1,
                            onValueChange = { customDns1 = it },
                            label = { Text("Primary DNS") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customDns2,
                            onValueChange = { customDns2 = it },
                            label = { Text("Secondary DNS") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(onClick = { onSaveCustomDns(customDns1, customDns2) }) {
                        Text(strings.saveAction)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(strings.settingsSplitTunnel, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SplitTunnelMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.splitTunnelMode == mode,
                            onClick = { onSelectSplitTunnelMode(mode) },
                            label = { Text(mode.name.replace('_', ' ')) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenSystemVpnSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("  ${strings.settingsKillSwitchAction}")
                }
            }
        }

        // Notifications & Privacy
        item(key = "privacy") {
            GlassCard {
                SettingToggleRow(
                    label = strings.settingsNotifications,
                    checked = preferences.notificationsEnabled,
                    onCheckedChange = onToggleNotifications
                )
                SettingToggleRow(
                    label = strings.settingsPrivacyLogs,
                    checked = preferences.privacyMinimalLogs,
                    onCheckedChange = onToggleMinimalLogs
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showWipeConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = cyber.error)
                    Text("  ${strings.settingsClearSecrets}", color = cyber.error)
                }
            }
        }

        // YouTube Card
        item(key = "youtube") {
            YouTubeChannelCard(
                onSubscribeClick = onOpenYouTubeSubscribe,
                onOpenChannelClick = onOpenYouTubeChannel
            )
        }

        // About & Open-Source Licenses (7 taps on version opens hidden owner Admin auth screen)
        item(key = "about") {
            GlassCard(
                modifier = Modifier.clickable {
                    aboutTapCount++
                    if (aboutTapCount >= 7) {
                        aboutTapCount = 0
                        onOpenAdminConsole()
                    }
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CyberMuxLogoMark(size = 44.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.settingsAbout, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${strings.settingsVersionTapHint}: ${AppLocaleManager.ltrIsolate(appVersionName)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.accentCyan
                        )
                        Text(
                            text = "youtube.com/@CyberMux • GNU AGPLv3",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showLicensesDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null)
                    Text("  ${strings.settingsLicenses}")
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
