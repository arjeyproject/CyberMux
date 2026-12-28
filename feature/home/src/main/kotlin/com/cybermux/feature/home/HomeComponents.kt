package com.cybermux.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberExtendedColors
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.CyberMuxLogoMark
import com.cybermux.core.designsystem.CyberMuxWordmark
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.CyberStrings
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.ConnectionMode
import com.cybermux.core.model.NetworkEnvironmentInfo
import com.cybermux.core.model.NetworkTransportType
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType

/** A. Compact top header: drawer + brand left, 2 circular icon buttons right (48.dp touch targets). */
@Composable
internal fun HomeTopHeader(
    onOpenDrawer: () -> Unit,
    onNavigateProfiles: () -> Unit,
    onNavigateSettings: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.testTag("home_drawer_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = strings.drawerMenuDesc,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(24.dp)
                )
            }
            CyberMuxLogoMark(size = 28.dp)
            Spacer(modifier = Modifier.width(4.dp))
            CyberMuxWordmark()
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            HeaderCircularAction(
                icon = CyberIcons.Profiles,
                contentDescription = strings.navProfiles,
                onClick = onNavigateProfiles,
                cyber = cyber,
                tag = "home_top_profiles_btn"
            )
            HeaderCircularAction(
                icon = Icons.Rounded.Settings,
                contentDescription = strings.navSettings,
                onClick = onNavigateSettings,
                cyber = cyber,
                tag = "home_top_settings_btn"
            )
        }
    }
}

@Composable
private fun HeaderCircularAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    cyber: CyberExtendedColors,
    tag: String
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag)
    ) {
        Surface(
            shape = CircleShape,
            color = cyber.cardSurface,
            border = BorderStroke(1.dp, cyber.cardBorder),
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/** D. Single compact rounded statistics card showing Ping, Download, Upload, and real Link Speed. */
@Composable
internal fun NetworkStatsCard(
    tunnelState: TunnelState,
    pingResult: PingTestResult,
    networkEnv: NetworkEnvironmentInfo
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val connected = tunnelState as? TunnelState.Connected

    val latencyMs = pingResult.latencyMs ?: connected?.metrics?.latencyMs
    val pingText = when {
        pingResult.status == PingTestStatus.TESTING -> "…"
        latencyMs != null -> AppLocaleManager.ltrIsolate("$latencyMs ms")
        else -> "N/A"
    }
    val pingColor = when {
        pingResult.status == PingTestStatus.TESTING -> cyber.connecting
        latencyMs != null -> latencyColor(latencyMs, cyber)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val downloadText = when {
        connected == null -> "N/A"
        connected.metrics.downloadBytesPerSec > 0L -> AppLocaleManager.ltrIsolate(formatRate(connected.metrics.downloadBytesPerSec))
        (connected.metrics.measuredDownloadKbps ?: 0) > 0 -> AppLocaleManager.ltrIsolate("${connected.metrics.measuredDownloadKbps} KB/s")
        else -> AppLocaleManager.ltrIsolate("0 B/s")
    }
    val uploadText = when {
        connected == null -> "N/A"
        connected.metrics.uploadBytesPerSec > 0L -> AppLocaleManager.ltrIsolate(formatRate(connected.metrics.uploadBytesPerSec))
        (connected.metrics.measuredUploadKbps ?: 0) > 0 -> AppLocaleManager.ltrIsolate("${connected.metrics.measuredUploadKbps} KB/s")
        else -> AppLocaleManager.ltrIsolate("0 B/s")
    }

    val transportShort = when (networkEnv.transportType) {
        NetworkTransportType.WIFI -> strings.networkWifiLabel
        NetworkTransportType.CELLULAR -> strings.networkCellularLabel
        NetworkTransportType.ETHERNET -> strings.networkEthernetLabel
        NetworkTransportType.OTHER -> "Net"
        NetworkTransportType.OFFLINE -> strings.networkOfflineLabel
    }
    val linkKbps = networkEnv.linkDownstreamKbps
    val linkSpeedText = when {
        networkEnv.transportType == NetworkTransportType.OFFLINE -> strings.networkOfflineLabel
        linkKbps != null && linkKbps > 0 ->
            AppLocaleManager.ltrIsolate(formatLinkSpeedKbps(linkKbps))
        else -> "N/A"
    }

    GlassCard(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        modifier = Modifier.testTag("home_network_stats_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatTile(
                label = strings.latencyLabel,
                value = pingText,
                valueColor = pingColor,
                modifier = Modifier.weight(1f)
            )
            VerticalStatDivider(cyber.cardBorder)
            StatTile(
                label = strings.downloadLabel,
                value = downloadText,
                valueColor = if (connected != null) cyber.connected else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            VerticalStatDivider(cyber.cardBorder)
            StatTile(
                label = strings.uploadLabel,
                value = uploadText,
                valueColor = if (connected != null) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            VerticalStatDivider(cyber.cardBorder)
            StatTile(
                label = "${strings.homeLinkSpeedLabel} ($transportShort)",
                value = linkSpeedText,
                valueColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1.1f)
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VerticalStatDivider(color: Color) {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(color)
    )
}

/** E. Row of 3 compact 48.dp action buttons: Test, Stop, New Scan. */
@Composable
internal fun ConnectionActionRow(
    isTunnelActive: Boolean,
    isTestingPing: Boolean,
    onTest: () -> Unit,
    onStop: () -> Unit,
    onNewScan: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onTest,
            enabled = !isTestingPing,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("home_action_test_btn")
        ) {
            if (isTestingPing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = cyber.accentPrimary
                )
            } else {
                Icon(CyberIcons.Speed, contentDescription = null, modifier = Modifier.size(17.dp))
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(strings.homeActionTest, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        OutlinedButton(
            onClick = onStop,
            enabled = isTunnelActive,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            border = BorderStroke(
                1.dp,
                if (isTunnelActive) cyber.error.copy(alpha = 0.65f) else cyber.cardBorder
            ),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("home_action_stop_btn")
        ) {
            Icon(
                imageVector = CyberIcons.Power,
                contentDescription = null,
                tint = if (isTunnelActive) cyber.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = strings.homeActionStop,
                color = if (isTunnelActive) cyber.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Button(
            onClick = onNewScan,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = cyber.accentPrimary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("home_action_new_scan_btn")
        ) {
            Icon(CyberIcons.Radar, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = strings.homeActionNewScan,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** F. Connection Mode segmented control: VPN vs Proxy Only (locked while connected). */
@Composable
internal fun ConnectionModeSelector(
    mode: ConnectionMode,
    locked: Boolean,
    activeSocksPort: Int?,
    onSelectMode: (ConnectionMode) -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cyber.cardSurface,
            border = BorderStroke(1.dp, cyber.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (locked) 0.65f else 1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SegmentedOptionButton(
                    label = strings.homeModeVpn,
                    icon = CyberIcons.Shield,
                    selected = mode == ConnectionMode.VPN,
                    enabled = !locked,
                    onClick = { onSelectMode(ConnectionMode.VPN) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_mode_vpn_btn")
                )
                SegmentedOptionButton(
                    label = strings.homeModeProxyOnly,
                    icon = CyberIcons.Hub,
                    selected = mode == ConnectionMode.PROXY_ONLY,
                    enabled = !locked,
                    onClick = { onSelectMode(ConnectionMode.PROXY_ONLY) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_mode_proxy_btn")
                )
            }
        }

        if (mode == ConnectionMode.PROXY_ONLY) {
            val portSuffix = activeSocksPort?.let { " • 127.0.0.1:$it" }.orEmpty()
            Text(
                text = strings.homeProxyOnlyNote + if (portSuffix.isNotBlank()) " ${AppLocaleManager.ltrIsolate(portSuffix)}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
internal fun SegmentedOptionButton(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cyber = LocalCyberColors.current
    val bg by animateColorAsState(
        targetValue = if (selected) cyber.accentPrimary else Color.Transparent,
        animationSpec = tween(180),
        label = "segBg"
    )
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(11.dp),
        color = bg,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** G. VPN Engine selector (primary 3-way Aether | Psiphon | Tor + secondary pills + inline quick config). */
@Composable
internal fun EngineSelectorPanel(
    preferences: AppPreferences,
    connectedEngine: VpnEngineType?,
    locked: Boolean,
    activePersonalWorker: PersonalWorkerConfig?,
    activeSingBoxProfile: ProxyProfile?,
    singBoxProfileCount: Int,
    rememberedWinnerLabel: String?,
    onSelectEngine: (VpnEngineType) -> Unit,
    onSelectAetherMode: (AetherProtocolMode) -> Unit,
    onSelectPsiphonRegion: (String) -> Unit,
    onSelectTorCountry: (String) -> Unit,
    onOpenAether: () -> Unit,
    onOpenPsiphon: () -> Unit,
    onOpenTor: () -> Unit,
    onOpenCloudflare: () -> Unit,
    onConnectPersonalWorker: (String) -> Unit,
    onOpenCleanIp: () -> Unit,
    onOpenProfiles: () -> Unit,
    onRediscover: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Primary 3-way segmented engine control: Aether | Psiphon | Tor
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cyber.cardSurface,
            border = BorderStroke(1.dp, cyber.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (locked) 0.65f else 1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SegmentedOptionButton(
                    label = strings.navAether,
                    icon = CyberIcons.Hub,
                    selected = preferences.selectedEngine == VpnEngineType.AETHER_MASQUE,
                    enabled = !locked,
                    onClick = { onSelectEngine(VpnEngineType.AETHER_MASQUE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_engine_aether_btn")
                )
                SegmentedOptionButton(
                    label = strings.enginePsiphon,
                    icon = CyberIcons.Shield,
                    selected = preferences.selectedEngine == VpnEngineType.PSIPHON,
                    enabled = !locked,
                    onClick = { onSelectEngine(VpnEngineType.PSIPHON) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_engine_psiphon_btn")
                )
                SegmentedOptionButton(
                    label = strings.navTor,
                    icon = CyberIcons.Globe,
                    selected = preferences.selectedEngine == VpnEngineType.TOR,
                    enabled = !locked,
                    onClick = { onSelectEngine(VpnEngineType.TOR) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_engine_tor_btn")
                )
            }
        }

        // Secondary compact engine pills: Smart Auto, WARP, Worker, sing-box
        val secondaryEngines = listOf(
            Triple(VpnEngineType.AUTO_BEST, strings.engineAutoBest, CyberIcons.Bolt),
            Triple(VpnEngineType.WARP_WIREGUARD, strings.engineWarpWireGuard, CyberIcons.Shield),
            Triple(VpnEngineType.PERSONAL_WORKER, strings.enginePersonalWorker, CyberIcons.Cloud),
            Triple(VpnEngineType.SING_BOX, strings.engineSingBox, CyberIcons.Layers)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .alpha(if (locked) 0.65f else 1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            secondaryEngines.forEach { (type, label, icon) ->
                val selected = preferences.selectedEngine == type
                val running = connectedEngine == type
                SecondaryEnginePill(
                    label = label,
                    icon = icon,
                    selected = selected,
                    isRunning = running,
                    enabled = !locked,
                    onClick = { onSelectEngine(type) }
                )
            }
        }

        // Contextual inline engine options
        InlineEngineQuickOptions(
            preferences = preferences,
            locked = locked,
            activePersonalWorker = activePersonalWorker,
            isWorkerConnected = connectedEngine == VpnEngineType.PERSONAL_WORKER,
            activeSingBoxProfile = activeSingBoxProfile,
            singBoxProfileCount = singBoxProfileCount,
            rememberedWinnerLabel = rememberedWinnerLabel,
            onSelectAetherMode = onSelectAetherMode,
            onSelectPsiphonRegion = onSelectPsiphonRegion,
            onSelectTorCountry = onSelectTorCountry,
            onOpenAether = onOpenAether,
            onOpenPsiphon = onOpenPsiphon,
            onOpenTor = onOpenTor,
            onOpenCloudflare = onOpenCloudflare,
            onConnectPersonalWorker = onConnectPersonalWorker,
            onOpenCleanIp = onOpenCleanIp,
            onOpenProfiles = onOpenProfiles,
            onRediscover = onRediscover
        )
    }
}

@Composable
private fun SecondaryEnginePill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    isRunning: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val cyber = LocalCyberColors.current
    val borderColor = when {
        isRunning -> cyber.connected
        selected -> cyber.accentPrimary
        else -> cyber.cardBorder
    }
    val bgColor = if (selected) {
        cyber.accentPrimary.copy(alpha = if (cyber.isDark) 0.16f else 0.14f)
    } else {
        cyber.cardSurface
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (selected || isRunning) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isRunning) cyber.connected else if (selected) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(cyber.connected)
                )
            }
        }
    }
}

@Composable
private fun InlineEngineQuickOptions(
    preferences: AppPreferences,
    locked: Boolean,
    activePersonalWorker: PersonalWorkerConfig?,
    isWorkerConnected: Boolean,
    activeSingBoxProfile: ProxyProfile?,
    singBoxProfileCount: Int,
    rememberedWinnerLabel: String?,
    onSelectAetherMode: (AetherProtocolMode) -> Unit,
    onSelectPsiphonRegion: (String) -> Unit,
    onSelectTorCountry: (String) -> Unit,
    onOpenAether: () -> Unit,
    onOpenPsiphon: () -> Unit,
    onOpenTor: () -> Unit,
    onOpenCloudflare: () -> Unit,
    onConnectPersonalWorker: (String) -> Unit,
    onOpenCleanIp: () -> Unit,
    onOpenProfiles: () -> Unit,
    onRediscover: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    when (preferences.selectedEngine) {
        VpnEngineType.AETHER_MASQUE -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .alpha(if (locked) 0.65f else 1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AetherProtocolMode.entries.forEach { mode ->
                    QuickOptionChip(
                        label = aetherShortLabel(mode),
                        selected = preferences.selectedAetherMode == mode,
                        enabled = !locked,
                        onClick = { onSelectAetherMode(mode) }
                    )
                }
                TextButton(
                    onClick = onOpenAether,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(strings.navSettings, style = MaterialTheme.typography.labelMedium, color = cyber.accentPrimary)
                }
            }
        }
        VpnEngineType.PSIPHON -> {
            val regions = listOf("" to "Auto", "US" to "US", "DE" to "DE", "NL" to "NL", "GB" to "GB", "SG" to "SG")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .alpha(if (locked) 0.65f else 1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    regions.forEach { (code, label) ->
                        QuickOptionChip(
                            label = label,
                            selected = preferences.psiphonEgressRegion.equals(code, ignoreCase = true),
                            enabled = !locked,
                            onClick = { onSelectPsiphonRegion(code) }
                        )
                    }
                    TextButton(
                        onClick = onOpenPsiphon,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (preferences.psiphonSponsorId.isBlank()) strings.psiphonSponsorMissingBadge else strings.navSettings,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (preferences.psiphonSponsorId.isBlank()) cyber.connecting else cyber.accentPrimary
                        )
                    }
                }
            }
        }
        VpnEngineType.TOR -> {
            val exits = listOf("" to "Auto", "DE" to "DE", "NL" to "NL", "CH" to "CH", "SE" to "SE", "US" to "US")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .alpha(if (locked) 0.65f else 1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                exits.forEach { (code, label) ->
                    QuickOptionChip(
                        label = label,
                        selected = preferences.torExitCountryCode.equals(code, ignoreCase = true),
                        enabled = !locked,
                        onClick = { onSelectTorCountry(code) }
                    )
                }
                TextButton(
                    onClick = onOpenTor,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(strings.navSettings, style = MaterialTheme.typography.labelMedium, color = cyber.accentPrimary)
                }
            }
        }
        VpnEngineType.PERSONAL_WORKER -> {
            GlassCard(
                accentBorder = if (isWorkerConnected) cyber.connected.copy(alpha = 0.55f) else cyber.cardBorder,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activePersonalWorker?.displayName?.ifBlank { activePersonalWorker.scriptName }
                                ?: strings.homeWorkerShortcutTitle,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activePersonalWorker?.let { w ->
                                AppLocaleManager.ltrIsolate(
                                    buildString {
                                        append(w.workerHost)
                                        w.lastHealthLatencyMs?.let { append(" • ${it}ms") }
                                    }
                                )
                            } ?: strings.enginePersonalWorkerSub,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (activePersonalWorker != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = onOpenCloudflare,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(strings.homeWorkerManageAction, style = MaterialTheme.typography.labelSmall)
                            }
                            if (!isWorkerConnected && !locked) {
                                Button(
                                    onClick = { onConnectPersonalWorker(activePersonalWorker.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(strings.connectAction, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = onOpenCloudflare,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(strings.homeWorkerCreateAction, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        VpnEngineType.WARP_WIREGUARD -> {
            QuickShortcutRow(
                icon = CyberIcons.Radar,
                title = strings.scannedIpCompactLabel,
                value = preferences.selectedEndpointAddress.ifBlank { strings.notSelectedValue },
                actionLabel = strings.navCleanIp,
                onAction = onOpenCleanIp
            )
        }
        VpnEngineType.SING_BOX -> {
            QuickShortcutRow(
                icon = CyberIcons.Profiles,
                title = strings.activeProfileLabel,
                value = activeSingBoxProfile?.name
                    ?: if (singBoxProfileCount == 0) strings.engineNeedsProfileBadge else strings.notSelectedValue,
                actionLabel = strings.navProfiles,
                onAction = onOpenProfiles
            )
        }
        VpnEngineType.AUTO_BEST -> {
            if (!rememberedWinnerLabel.isNullOrBlank()) {
                QuickShortcutRow(
                    icon = CyberIcons.Bolt,
                    title = strings.homeSmartMemoryBadge,
                    value = rememberedWinnerLabel,
                    actionLabel = strings.homeRediscoverAction,
                    onAction = onRediscover
                )
            }
        }
    }
}

@Composable
private fun QuickOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val cyber = LocalCyberColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) cyber.accentPrimary.copy(alpha = 0.18f) else cyber.cardSecondary,
        border = BorderStroke(1.dp, if (selected) cyber.accentPrimary else cyber.cardBorder),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickShortcutRow(
    icon: ImageVector,
    title: String,
    value: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val cyber = LocalCyberColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cyber.cardSecondary,
        border = BorderStroke(1.dp, cyber.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onAction)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(icon, contentDescription = null, tint = cyber.accentPrimary, modifier = Modifier.size(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = AppLocaleManager.ltrIsolate(value),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TextButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium, color = cyber.accentPrimary)
            }
        }
    }
}

/** H. Selected Configuration summary card with lock indicator when connected. */
@Composable
internal fun SelectedConfigCard(
    preferences: AppPreferences,
    tunnelState: TunnelState,
    activePersonalWorker: PersonalWorkerConfig?,
    activeSingBoxProfile: ProxyProfile?
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val connected = tunnelState as? TunnelState.Connected
    val isLocked = tunnelState is TunnelState.Connected ||
        tunnelState is TunnelState.Connecting ||
        tunnelState is TunnelState.Reconnecting ||
        tunnelState is TunnelState.Disconnecting

    val modeLabel = if (connected != null) {
        if (connected.isDeviceWideVpn) strings.homeModeVpn else strings.homeModeProxyOnly
    } else if (preferences.connectionMode == ConnectionMode.VPN) {
        strings.homeModeVpn
    } else {
        strings.homeModeProxyOnly
    }

    val effectiveEngine = connected?.engine ?: preferences.selectedEngine
    val engineName = engineLabel(effectiveEngine, strings)
    val detailLabel = connected?.protocolLabel?.takeIf { it.isNotBlank() } ?: when (effectiveEngine) {
        VpnEngineType.AETHER_MASQUE -> preferences.selectedAetherMode.displayName
        VpnEngineType.PSIPHON -> if (preferences.psiphonEgressRegion.isBlank()) "Auto Region" else "Region ${preferences.psiphonEgressRegion}"
        VpnEngineType.TOR -> if (preferences.torExitCountryCode.isBlank()) "Auto Exit" else "Exit ${preferences.torExitCountryCode}"
        VpnEngineType.PERSONAL_WORKER -> activePersonalWorker?.workerHost ?: strings.homeWorkerCreateAction
        VpnEngineType.SING_BOX -> activeSingBoxProfile?.name ?: strings.engineNeedsProfileBadge
        VpnEngineType.WARP_WIREGUARD -> preferences.selectedEndpointAddress.ifBlank { "Auto Clean IP" }
        VpnEngineType.AUTO_BEST -> "Smart Auto"
    }

    val summary = buildString {
        append(modeLabel)
        append(" · ")
        append(engineName)
        append(" · ")
        append(detailLabel)
        if (connected != null && !connected.isDeviceWideVpn && connected.localSocksPort != null) {
            append(" (127.0.0.1:${connected.localSocksPort})")
        }
    }

    GlassCard(
        accentBorder = if (isLocked) cyber.accentPrimary.copy(alpha = 0.35f) else cyber.cardBorder,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier.testTag("home_selected_config_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isLocked) CyberIcons.Lock else CyberIcons.Shield,
                contentDescription = null,
                tint = if (isLocked) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.homeSelectedConfigTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = AppLocaleManager.ltrIsolate(summary),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isLocked) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = strings.homeDisconnectToChange,
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.accentPrimary
                    )
                }
            }
        }
    }
}

/** I. Compact real-time Connection Activity / Logs panel showing timestamped, redacted events. */
@Composable
internal fun ConnectionActivityCard(
    logs: List<String>,
    onClearLogs: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val recentLogs = logs.takeLast(8).asReversed()

    GlassCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier.testTag("home_activity_logs_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.homeActivityLogsTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (recentLogs.isNotEmpty()) {
                IconButton(
                    onClick = onClearLogs,
                    modifier = Modifier.testTag("home_clear_logs_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = strings.deleteAction,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (recentLogs.isEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = strings.homeActivityEmpty,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            HorizontalDivider(color = cyber.cardBorder, modifier = Modifier.padding(vertical = 4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                recentLogs.forEach { entry ->
                    val lineColor = when {
                        entry.contains("failed", ignoreCase = true) || entry.contains("error", ignoreCase = true) -> cyber.error
                        entry.contains("verified", ignoreCase = true) || entry.contains("successfully", ignoreCase = true) -> cyber.connected
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = AppLocaleManager.ltrIsolate(entry),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = lineColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

internal fun engineLabel(type: VpnEngineType, strings: CyberStrings): String = when (type) {
    VpnEngineType.AUTO_BEST -> strings.engineAutoBest
    VpnEngineType.WARP_WIREGUARD -> strings.engineWarpWireGuard
    VpnEngineType.AETHER_MASQUE -> strings.engineAetherMasque
    VpnEngineType.PERSONAL_WORKER -> strings.enginePersonalWorker
    VpnEngineType.SING_BOX -> strings.engineSingBox
    VpnEngineType.TOR -> strings.engineTor
    VpnEngineType.PSIPHON -> strings.enginePsiphon
}

internal fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

internal fun formatRate(bytesPerSec: Long): String = when {
    bytesPerSec >= 1_048_576L -> "%.1f MB/s".format(bytesPerSec / 1_048_576.0)
    bytesPerSec >= 1_024L -> "%.1f KB/s".format(bytesPerSec / 1_024.0)
    else -> "$bytesPerSec B/s"
}

internal fun formatLinkSpeedKbps(kbps: Int): String = when {
    kbps >= 1_000_000 -> "%.1f Gbps".format(kbps / 1_000_000.0)
    kbps >= 1_000 -> "${kbps / 1_000} Mbps"
    else -> "$kbps Kbps"
}

internal fun latencyColor(ms: Int, cyber: CyberExtendedColors): Color = when {
    ms <= 120 -> cyber.connected
    ms <= 280 -> cyber.accentPrimary
    ms <= 500 -> cyber.connecting
    else -> cyber.error
}

internal fun aetherShortLabel(mode: AetherProtocolMode): String = when (mode) {
    AetherProtocolMode.MASQUE_H3 -> "MASQUE H3"
    AetherProtocolMode.MASQUE_H2 -> "MASQUE H2"
    AetherProtocolMode.WIREGUARD_WARP -> "WARP WG"
    AetherProtocolMode.GOOL_NAT64 -> "Gool NAT64"
    AetherProtocolMode.GOOL_CLASSIC -> "Gool Classic"
    AetherProtocolMode.MIM_H3 -> "MiM H3"
    AetherProtocolMode.MIM_H2 -> "MiM H2"
}

