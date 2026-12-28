package com.cybermux.feature.settings

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.CyberTopAppBar
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.SettingsNavRow
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AppLanguage
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.AppThemeMode
import com.cybermux.core.model.DistributionChannel
import com.cybermux.core.model.DnsPreset
import com.cybermux.core.model.SplitTunnelMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    appVersionName: String,
    distributionChannel: DistributionChannel = DistributionChannel.PLAY,
    singBoxProfileCount: Int,
    wireGuardProfileCount: Int,
    psiphonSponsorConfigured: Boolean = false,
    telegramProxyCount: Int = 0,
    updateStatusMessage: String?,
    updateAvailableTag: String? = null,
    updateReadyToInstall: Boolean = false,
    isCheckingUpdates: Boolean,
    settingsFeedback: String?,
    onOpenDrawer: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTheme: (AppThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleAutoConnectLaunch: (Boolean) -> Unit,
    onToggleAutoScanNetwork: (Boolean) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleRememberWinners: (Boolean) -> Unit,
    onSelectConnectionTimeoutSec: (Int) -> Unit,
    onToggleIpv6: (Boolean) -> Unit,
    onSelectDnsPreset: (DnsPreset) -> Unit,
    onSaveCustomDns: (String, String) -> Unit,
    onSelectSplitTunnelMode: (SplitTunnelMode) -> Unit,
    onSaveScannerConfig: (timeoutMs: Int, concurrency: Int, probes: Int) -> Unit,
    onToggleMinimalLogs: (Boolean) -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onOpenAetherSettings: () -> Unit,
    onOpenSingBoxImporter: () -> Unit,
    onOpenWarpWgSettings: () -> Unit,
    onOpenTorSettings: () -> Unit,
    onOpenPsiphonSettings: () -> Unit = {},
    onOpenTelegramProxyCenter: () -> Unit = {},
    onOpenCleanIpScanner: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenCloudflareManager: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenAbout: () -> Unit,
    onClearCache: () -> Unit,
    onClearConnectionMemory: () -> Unit,
    onResetPreferences: () -> Unit,
    onClearVaultSecrets: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    var expandDns by rememberSaveable { mutableStateOf(false) }
    var expandScannerPrefs by rememberSaveable { mutableStateOf(false) }
    var expandConnectionPrefs by rememberSaveable { mutableStateOf(false) }

    var customDns1 by remember(preferences.customDnsPrimary) { mutableStateOf(preferences.customDnsPrimary) }
    var customDns2 by remember(preferences.customDnsSecondary) { mutableStateOf(preferences.customDnsSecondary) }

    var showResetConfirm by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(strings.settingsResetPreferences) },
            text = { Text("Reset theme, DNS, scanner, and connection preferences to defaults? Your saved VPN profiles will stay intact.") },
            confirmButton = {
                Button(
                    onClick = {
                        onResetPreferences()
                        showResetConfirm = false
                    }
                ) { Text(strings.settingsResetPreferences) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text(strings.cancelAction) }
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "top_bar") {
            CyberTopAppBar(
                onOpenDrawer = onOpenDrawer,
                title = strings.settingsTitle
            )
        }

        if (!settingsFeedback.isNullOrBlank()) {
            item(key = "feedback") {
                GlassCard(accentBorder = cyber.connected.copy(alpha = 0.5f), contentPadding = PaddingValues(12.dp)) {
                    Text(settingsFeedback, style = MaterialTheme.typography.bodySmall, color = cyber.connected)
                }
            }
        }

        // ============================================================ 1. GENERAL
        item(key = "section_general_label") {
            SectionGroupHeader(strings.settingsSectionGeneral)
        }
        item(key = "section_general_card") {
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

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = cyber.cardBorder)
                Spacer(modifier = Modifier.height(10.dp))

                Text(strings.settingsTheme, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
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

                Spacer(modifier = Modifier.height(6.dp))
                SettingToggleRow(
                    label = strings.settingsDynamicColor,
                    checked = preferences.dynamicColor,
                    onCheckedChange = onToggleDynamicColor
                )
                SettingToggleRow(
                    label = strings.settingsNotifications,
                    checked = preferences.notificationsEnabled,
                    onCheckedChange = onToggleNotifications
                )
                SettingToggleRow(
                    label = strings.settingsAutoConnectLaunch,
                    checked = preferences.autoConnectOnLaunch,
                    onCheckedChange = onToggleAutoConnectLaunch
                )
                SettingToggleRow(
                    label = strings.settingsAutoScanNetwork,
                    checked = preferences.autoScanOnNetworkChange,
                    onCheckedChange = onToggleAutoScanNetwork
                )
                SettingToggleRow(
                    label = strings.settingsRememberWinners,
                    checked = preferences.smartConnectRememberWinners,
                    onCheckedChange = onToggleRememberWinners
                )

                HorizontalDivider(color = cyber.cardBorder, modifier = Modifier.padding(vertical = 4.dp))

                ExpandableRowHeader(
                    title = "${strings.settingsAutoReconnect} • ${preferences.connectionTimeoutSec}s",
                    expanded = expandConnectionPrefs,
                    onToggle = { expandConnectionPrefs = !expandConnectionPrefs }
                )
                AnimatedVisibility(visible = expandConnectionPrefs) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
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
                        Text(
                            text = strings.settingsConnectionTimeout,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(20, 35, 50, 60).forEach { sec ->
                                FilterChip(
                                    selected = preferences.connectionTimeoutSec == sec,
                                    onClick = { onSelectConnectionTimeoutSec(sec) },
                                    label = { Text("${sec}s") }
                                )
                            }
                        }
                        Text(
                            text = strings.settingsSplitTunnel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SplitTunnelMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = preferences.splitTunnelMode == mode,
                                    onClick = { onSelectSplitTunnelMode(mode) },
                                    label = { Text(mode.name.replace('_', ' ')) }
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenSystemVpnSettings,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(CyberIcons.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.settingsKillSwitchAction)
                        }
                    }
                }
            }
        }

        // ============================================================ 2. VPN ENGINES
        item(key = "section_engines_label") {
            SectionGroupHeader(strings.settingsSectionEngines)
        }
        item(key = "section_engines_card") {
            GlassCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                SettingsNavRow(
                    icon = CyberIcons.Layers,
                    title = strings.singboxTitle,
                    subtitle = strings.singboxSubtitle,
                    badge = if (singBoxProfileCount > 0) "$singBoxProfileCount" else null,
                    onClick = onOpenSingBoxImporter
                )
                HorizontalDivider(color = cyber.cardBorder)
                SettingsNavRow(
                    icon = CyberIcons.Hub,
                    title = strings.aetherTitle,
                    subtitle = "${preferences.selectedAetherMode.displayName} • ${preferences.aetherScanMode.displayName}",
                    badge = "v2.5.0",
                    onClick = onOpenAetherSettings
                )
                HorizontalDivider(color = cyber.cardBorder)
                SettingsNavRow(
                    icon = CyberIcons.Shield,
                    title = strings.warpWgTitle,
                    subtitle = strings.warpWgSubtitle,
                    badge = if (wireGuardProfileCount > 0) "$wireGuardProfileCount" else "MTU ${preferences.mtu}",
                    onClick = onOpenWarpWgSettings
                )
                HorizontalDivider(color = cyber.cardBorder)
                SettingsNavRow(
                    icon = CyberIcons.Globe,
                    title = strings.torTitle,
                    subtitle = strings.torSubtitle,
                    badge = if (preferences.torVpnMode) "VPN" else "SOCKS5",
                    onClick = onOpenTorSettings
                )
                HorizontalDivider(color = cyber.cardBorder)
                SettingsNavRow(
                    icon = CyberIcons.Shield,
                    title = strings.psiphonTitle,
                    subtitle = strings.psiphonSubtitle,
                    badge = if (psiphonSponsorConfigured) strings.engineReadyBadge else strings.psiphonSponsorMissingBadge,
                    onClick = onOpenPsiphonSettings
                )
            }
        }

        // ============================================================ 3. ADVANCED NETWORK & CLOUDFLARE
        item(key = "section_advanced_label") {
            SectionGroupHeader(strings.settingsSectionAdvanced)
        }
        item(key = "section_advanced_card") {
            GlassCard {
                ExpandableRowHeader(
                    title = "${strings.settingsDns} (${preferences.dnsPreset.displayName})",
                    expanded = expandDns,
                    onToggle = { expandDns = !expandDns }
                )
                AnimatedVisibility(visible = expandDns) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)) {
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
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = customDns1,
                                    onValueChange = { customDns1 = it },
                                    label = { Text("Primary") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = customDns2,
                                    onValueChange = { customDns2 = it },
                                    label = { Text("Secondary") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Button(onClick = { onSaveCustomDns(customDns1, customDns2) }, shape = RoundedCornerShape(10.dp)) {
                                Text(strings.saveAction)
                            }
                        }
                    }
                }

                HorizontalDivider(color = cyber.cardBorder, modifier = Modifier.padding(vertical = 4.dp))

                ExpandableRowHeader(
                    title = "${strings.scanTimeoutLabel}: ${preferences.scannerTimeoutMs}ms • ${preferences.scannerConcurrency}x",
                    expanded = expandScannerPrefs,
                    onToggle = { expandScannerPrefs = !expandScannerPrefs }
                )
                AnimatedVisibility(visible = expandScannerPrefs) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)) {
                        Text(strings.scanTimeoutLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(800, 1200, 1800, 2500).forEach { timeout ->
                                FilterChip(
                                    selected = preferences.scannerTimeoutMs == timeout,
                                    onClick = { onSaveScannerConfig(timeout, preferences.scannerConcurrency, preferences.scannerProbesPerEndpoint) },
                                    label = { Text("${timeout}ms") }
                                )
                            }
                        }
                        Text(strings.scanConcurrencyLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(10, 16, 20, 32).forEach { conc ->
                                FilterChip(
                                    selected = preferences.scannerConcurrency == conc,
                                    onClick = { onSaveScannerConfig(preferences.scannerTimeoutMs, conc, preferences.scannerProbesPerEndpoint) },
                                    label = { Text("${conc} parallel") }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = cyber.cardBorder, modifier = Modifier.padding(vertical = 4.dp))

                SettingsNavRow(
                    icon = CyberIcons.Radar,
                    title = strings.scannerTitle,
                    subtitle = strings.scannerSubtitle,
                    onClick = onOpenCleanIpScanner
                )
                HorizontalDivider(color = cyber.cardBorder)
                SettingsNavRow(
                    icon = CyberIcons.Sparkle,
                    title = strings.openAiDiagnosticsAction,
                    subtitle = strings.aiSubtitle,
                    onClick = onOpenDiagnostics
                )
                HorizontalDivider(color = cyber.cardBorder)
                SettingsNavRow(
                    icon = CyberIcons.Cloud,
                    title = strings.cfTitle,
                    subtitle = preferences.connectedWorkerUrl.ifBlank { strings.cfSubtitle },
                    badge = if (preferences.connectedWorkerUrl.isNotBlank()) "LIVE" else null,
                    onClick = onOpenCloudflareManager
                )
                HorizontalDivider(color = cyber.cardBorder)
                SettingsNavRow(
                    icon = CyberIcons.TelegramPlane,
                    title = strings.telegramCenterTitle,
                    subtitle = strings.telegramCenterSubtitle,
                    badge = if (telegramProxyCount > 0) "$telegramProxyCount" else null,
                    onClick = onOpenTelegramProxyCenter
                )
                HorizontalDivider(color = cyber.cardBorder, modifier = Modifier.padding(vertical = 4.dp))
                SettingToggleRow(
                    label = strings.settingsPrivacyLogs,
                    checked = preferences.privacyMinimalLogs,
                    onCheckedChange = onToggleMinimalLogs
                )
            }
        }

        // ============================================================ 4. APPLICATION
        item(key = "section_app_label") {
            SectionGroupHeader(strings.settingsSectionApplication)
        }
        item(key = "section_app_card") {
            GlassCard {
                SettingsNavRow(
                    icon = CyberIcons.Help,
                    title = strings.helpTitle,
                    subtitle = strings.helpSubtitle,
                    onClick = onOpenHelp
                )
                HorizontalDivider(color = cyber.cardBorder)
                SettingsNavRow(
                    icon = CyberIcons.Info,
                    title = strings.settingsAbout,
                    subtitle = "${strings.appName} v$appVersionName • @CyberMux",
                    onClick = onOpenAbout
                )

                HorizontalDivider(color = cyber.cardBorder, modifier = Modifier.padding(vertical = 8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.appName, style = MaterialTheme.typography.titleSmall)
                        val channelName = if (distributionChannel.isPlay) strings.updateChannelPlay else strings.updateChannelDirect
                        Text(
                            text = "${strings.settingsVersionTapHint}: ${AppLocaleManager.ltrIsolate("v$appVersionName")} • $channelName",
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.accentPrimary
                        )
                    }
                    OutlinedButton(
                        onClick = onCheckForUpdates,
                        enabled = !isCheckingUpdates,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.settingsCheckUpdates, style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (!updateStatusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = updateStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!updateAvailableTag.isNullOrBlank() || updateReadyToInstall) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!updateAvailableTag.isNullOrBlank() || updateReadyToInstall) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onOpenUpdateDialog,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        val actionLabel = when {
                            updateReadyToInstall && distributionChannel.isPlay -> strings.updateRestartToInstallBtn
                            distributionChannel.isPlay -> strings.updateViaPlayBtn
                            else -> "${strings.updateNowBtn} (${updateAvailableTag.orEmpty()})"
                        }
                        Text(actionLabel)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = cyber.cardBorder)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onClearCache,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(strings.settingsClearCache, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showResetConfirm = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(strings.settingsResetPreferences, maxLines = 1)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onClearConnectionMemory,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(CyberIcons.Radar, contentDescription = null, tint = cyber.accentPrimary, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.settingsClearConnectionMemory)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showWipeConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = cyber.error, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.settingsClearSecrets, color = cyber.error)
                }
            }
        }
    }
}

@Composable
private fun SectionGroupHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = LocalCyberColors.current.accentPrimary,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
    )
}

@Composable
private fun ExpandableRowHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (expanded) "▲" else "▼",
            style = MaterialTheme.typography.labelSmall,
            color = LocalCyberColors.current.accentPrimary
        )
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
