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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.AnimatedConnectOrb
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.CyberTopAppBar
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.CyberStrings
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.NetworkEnvironmentInfo
import com.cybermux.core.model.NetworkTransportType
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.ProtocolDiscoveryState
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TunnelHealth
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    tunnelState: TunnelState,
    preferences: AppPreferences,
    ipIntelligence: IpIntelligence,
    networkEnv: NetworkEnvironmentInfo,
    isRefreshingIp: Boolean,
    pingResult: PingTestResult,
    activeSingBoxProfile: ProxyProfile?,
    singBoxProfileCount: Int,
    personalWorkers: List<PersonalWorkerConfig>,
    discoveryState: ProtocolDiscoveryState,
    rememberedWinnerLabel: String?,
    onOpenDrawer: () -> Unit,
    onToggleConnect: () -> Unit,
    onSelectEngine: (VpnEngineType) -> Unit,
    onRefreshIp: () -> Unit,
    onTestPing: () -> Unit,
    onNavigateCleanIp: () -> Unit,
    onNavigateProfiles: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateCloudflare: () -> Unit,
    onConnectPersonalWorker: (String) -> Unit,
    onRediscover: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(tunnelState) {
        if (tunnelState is TunnelState.Connected) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }

    val statusColor = when (tunnelState) {
        is TunnelState.Connected -> cyber.connected
        is TunnelState.Connecting, is TunnelState.Reconnecting, TunnelState.Disconnecting -> cyber.connecting
        is TunnelState.Error -> cyber.error
        TunnelState.Disconnected -> cyber.accentPrimary
    }
    val statusText = when (tunnelState) {
        is TunnelState.Connected -> strings.statusConnected
        is TunnelState.Connecting -> strings.statusConnecting
        is TunnelState.Reconnecting -> "${strings.statusReconnecting} (#${tunnelState.attempt})"
        TunnelState.Disconnecting -> strings.statusDisconnecting
        is TunnelState.Error -> strings.statusError
        TunnelState.Disconnected -> strings.statusDisconnected
    }

    val connected = tunnelState as? TunnelState.Connected
    val durationStr = if (connected != null) {
        formatDuration(((nowMs - connected.connectedAtEpochMs) / 1000L).coerceAtLeast(0L))
    } else {
        null
    }

    val tunnelWorkers = remember(personalWorkers) { personalWorkers.filter { it.isTunnelCapable } }
    val activePersonalWorker = remember(tunnelWorkers, preferences.activePersonalWorkerId) {
        tunnelWorkers.firstOrNull { it.id == preferences.activePersonalWorkerId } ?: tunnelWorkers.firstOrNull()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Compact Brand Top Bar with Hamburger Menu & Live Status Pill
        item(key = "top_bar") {
            CyberTopAppBar(
                onOpenDrawer = onOpenDrawer,
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusPill(text = statusText, color = statusColor)
                        IconButton(
                            onClick = onNavigateSettings,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = strings.navSettings,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            )
        }

        // 2. Hero Connect Control
        item(key = "connect_hero") {
            GlassCard(
                accentBorder = if (connected != null) cyber.connected.copy(alpha = 0.50f) else cyber.cardBorder,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedConnectOrb(
                        tunnelState = tunnelState,
                        onClick = onToggleConnect
                    )

                    when (tunnelState) {
                        is TunnelState.Connecting -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = tunnelState.detail.ifBlank { strings.connectingLabel },
                                style = MaterialTheme.typography.bodySmall,
                                color = cyber.connecting,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (discoveryState.isDiscovering && discoveryState.totalCount > 0) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = AppLocaleManager.ltrIsolate(
                                        "${discoveryState.phaseLabel} (${discoveryState.completedCount}/${discoveryState.totalCount})"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { tunnelState.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth(0.72f),
                                color = cyber.connecting
                            )
                        }
                        TunnelState.Disconnecting -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = strings.statusDisconnecting,
                                style = MaterialTheme.typography.bodySmall,
                                color = cyber.connecting
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(0.72f),
                                color = cyber.connecting
                            )
                        }
                        is TunnelState.Reconnecting -> {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${strings.statusReconnecting} (#${tunnelState.attempt}) • ${tunnelState.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = cyber.connecting,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(0.72f),
                                color = cyber.connecting
                            )
                        }
                        is TunnelState.Connected -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate(tunnelState.protocolLabel),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cyber.connected
                                )
                                if (durationStr != null) {
                                    Text(
                                        text = AppLocaleManager.ltrIsolate("• $durationStr"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (tunnelState.verifiedTraffic) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = cyber.connected.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, cyber.connected.copy(alpha = 0.35f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = CyberIcons.CheckCircle,
                                                contentDescription = null,
                                                tint = cyber.connected,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = strings.verifiedTrafficBadge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cyber.connected
                                            )
                                        }
                                    }
                                }
                                if (!tunnelState.isDeviceWideVpn) {
                                    StatusPill(text = "SOCKS5", color = cyber.connecting)
                                }
                                val (healthLabel, healthColor) = when (tunnelState.metrics.health) {
                                    TunnelHealth.EXCELLENT -> strings.healthExcellent to cyber.connected
                                    TunnelHealth.GOOD -> strings.healthGood to cyber.accentPrimary
                                    TunnelHealth.DEGRADED -> strings.healthDegraded to cyber.connecting
                                    TunnelHealth.VERIFYING -> strings.statusConnecting to cyber.connecting
                                }
                                StatusPill(text = healthLabel, color = healthColor)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "↓ ${formatRate(tunnelState.metrics.downloadBytesPerSec)}   ↑ ${formatRate(tunnelState.metrics.uploadBytesPerSec)}"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val dlKbps = tunnelState.metrics.measuredDownloadKbps
                            val ulKbps = tunnelState.metrics.measuredUploadKbps
                            if (dlKbps != null && dlKbps > 0) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = AppLocaleManager.ltrIsolate(
                                        buildString {
                                            append("Verified: ↓ $dlKbps KB/s")
                                            if (ulKbps != null && ulKbps > 0) append(" • ↑ $ulKbps KB/s")
                                        }
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cyber.accentPrimary
                                )
                            }
                        }
                        is TunnelState.Error -> {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cyber.error.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, cyber.error.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = cyber.error, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text(tunnelState.title, style = MaterialTheme.typography.titleSmall, color = cyber.error)
                                        Text(tunnelState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                        if (tunnelState.remediation.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(tunnelState.remediation, style = MaterialTheme.typography.labelSmall, color = cyber.accentPrimary)
                                        }
                                    }
                                }
                            }
                        }
                        TunnelState.Disconnected -> {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = engineLabel(preferences.selectedEngine, strings),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (preferences.selectedEngine == VpnEngineType.AUTO_BEST && !rememberedWinnerLabel.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = cyber.accentPrimary.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, cyber.accentPrimary.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "${strings.homeSmartMemoryBadge}: ${AppLocaleManager.ltrIsolate(rememberedWinnerLabel)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cyber.accentPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                    TextButton(
                                        onClick = onRediscover,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = strings.homeRediscoverAction,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cyber.accentPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Minimal Horizontal Connection Mode Strip (Smart Auto + real verified engines)
        item(key = "engine_strip") {
            val engineEntries = buildList {
                add(EnginePillMeta(VpnEngineType.AUTO_BEST, strings.engineAutoBest, CyberIcons.Bolt))
                add(EnginePillMeta(VpnEngineType.WARP_WIREGUARD, strings.engineWarpWireGuard, CyberIcons.Shield))
                add(EnginePillMeta(VpnEngineType.AETHER_MASQUE, strings.engineAetherMasque, CyberIcons.Hub))
                if (tunnelWorkers.isNotEmpty() || preferences.selectedEngine == VpnEngineType.PERSONAL_WORKER) {
                    add(EnginePillMeta(VpnEngineType.PERSONAL_WORKER, strings.enginePersonalWorker, CyberIcons.Cloud))
                }
                add(EnginePillMeta(VpnEngineType.SING_BOX, strings.engineSingBox, CyberIcons.Layers))
                add(EnginePillMeta(VpnEngineType.TOR, strings.engineTor, CyberIcons.Globe))
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = strings.quickEnginesTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    engineEntries.forEach { meta ->
                        val isSelected = preferences.selectedEngine == meta.type
                        val isRunning = connected?.engine == meta.type
                        CompactEnginePill(
                            meta = meta,
                            selected = isSelected,
                            isConnected = isRunning,
                            onClick = {
                                onSelectEngine(meta.type)
                                if (meta.type == VpnEngineType.SING_BOX && singBoxProfileCount == 0) {
                                    onNavigateProfiles()
                                } else if (meta.type == VpnEngineType.PERSONAL_WORKER && tunnelWorkers.isEmpty()) {
                                    onNavigateCloudflare()
                                }
                            }
                        )
                    }
                }
            }
        }

        // 4. Connection Information Card (Public IP, Verified Country Flag, ISP/ASN, Active Network)
        item(key = "connection_info") {
            val displayedIp = connected?.exitIp?.takeIf { it.isNotBlank() }
                ?: ipIntelligence.ip.takeIf { it.isNotBlank() }
                ?: strings.unknownValue
            val verifiedFlag = CountryFlagHelper.toFlagEmoji(ipIntelligence.countryCode)
            val countryDisplay = when {
                verifiedFlag.isNotBlank() && ipIntelligence.countryName.isNotBlank() ->
                    "$verifiedFlag ${ipIntelligence.countryName}"
                verifiedFlag.isNotBlank() -> "$verifiedFlag ${ipIntelligence.countryCode}"
                ipIntelligence.countryName.isNotBlank() -> ipIntelligence.countryName
                else -> strings.unknownValue
            }
            val ispLine = listOfNotNull(
                ipIntelligence.isp.takeIf { it.isNotBlank() },
                ipIntelligence.asn.takeIf { it.isNotBlank() }
            ).joinToString(" • ").ifBlank { strings.unknownValue }

            val (netIcon, netLabel) = when (networkEnv.transportType) {
                NetworkTransportType.WIFI -> CyberIcons.Wifi to strings.networkWifiLabel
                NetworkTransportType.CELLULAR -> CyberIcons.SignalCellular to strings.networkCellularLabel
                NetworkTransportType.ETHERNET -> CyberIcons.Hub to strings.networkEthernetLabel
                NetworkTransportType.OTHER -> CyberIcons.Globe to strings.networkWifiLabel
                NetworkTransportType.OFFLINE -> CyberIcons.Globe to strings.networkOfflineLabel
            }

            GlassCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.connectionInfoTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cyber.cardSecondary,
                            border = BorderStroke(1.dp, cyber.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(netIcon, contentDescription = null, tint = cyber.accentPrimary, modifier = Modifier.size(13.dp))
                                Text(
                                    text = netLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onRefreshIp,
                        enabled = !isRefreshingIp,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = strings.refreshIpAction,
                            tint = cyber.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (isRefreshingIp) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        color = cyber.accentPrimary
                    )
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.publicIpLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = AppLocaleManager.ltrIsolate(displayedIp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cyber.accentPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = strings.countryLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = countryDisplay,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = cyber.cardBorder)
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${strings.ispLabel}: ${AppLocaleManager.ltrIsolate(ispLine)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val displayLatency = pingResult.latencyMs ?: connected?.metrics?.latencyMs
                    if (displayLatency != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = AppLocaleManager.ltrIsolate("$displayLatency ms"),
                            style = MaterialTheme.typography.labelMedium,
                            color = latencyColor(displayLatency, cyber)
                        )
                    }
                }
            }
        }

        // 5. Compact Ping Test Row
        item(key = "ping_tester") {
            CompactPingBar(
                pingResult = pingResult,
                onTestPing = onTestPing
            )
        }

        // 6. Personal Cloudflare Worker Shortcut Card
        item(key = "personal_worker_shortcut") {
            PersonalWorkerShortcutCard(
                activeWorker = activePersonalWorker,
                isWorkerConnected = connected?.engine == VpnEngineType.PERSONAL_WORKER,
                onConnectWorker = onConnectPersonalWorker,
                onOpenManager = onNavigateCloudflare
            )
        }

        // 7. Active Profile / Clean Endpoint Compact Strip
        item(key = "profile_and_endpoint_strip") {
            val isProfileMode = preferences.selectedEngine == VpnEngineType.SING_BOX ||
                !connected?.activeProfileName.isNullOrBlank()
            val isWorkerMode = preferences.selectedEngine == VpnEngineType.PERSONAL_WORKER
            val labelText = when {
                isWorkerMode -> strings.homeWorkerShortcutTitle
                isProfileMode -> strings.activeProfileLabel
                else -> strings.scannedIpCompactLabel
            }
            val valueText = when {
                isWorkerMode -> activePersonalWorker?.workerHost ?: strings.homeWorkerCreateAction
                isProfileMode -> connected?.activeProfileName
                    ?: activeSingBoxProfile?.name
                    ?: strings.engineNeedsProfileBadge
                else -> connected?.endpointLabel
                    ?: preferences.selectedEndpointAddress.ifBlank { strings.notSelectedValue }
            }
            val actionLabel = when {
                isWorkerMode -> strings.homeWorkerManageAction
                isProfileMode -> strings.navProfiles
                else -> strings.navCleanIp
            }
            val actionClick = when {
                isWorkerMode -> onNavigateCloudflare
                isProfileMode -> onNavigateProfiles
                else -> onNavigateCleanIp
            }
            val stripIcon = when {
                isWorkerMode -> CyberIcons.Cloud
                isProfileMode -> CyberIcons.Profiles
                else -> CyberIcons.Radar
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = actionClick),
                shape = RoundedCornerShape(14.dp),
                color = cyber.cardSecondary,
                border = BorderStroke(1.dp, cyber.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = stripIcon,
                            contentDescription = null,
                            tint = cyber.accentPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = labelText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate(valueText),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(
                        onClick = actionClick,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = cyber.accentPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalWorkerShortcutCard(
    activeWorker: PersonalWorkerConfig?,
    isWorkerConnected: Boolean,
    onConnectWorker: (String) -> Unit,
    onOpenManager: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    GlassCard(
        accentBorder = if (isWorkerConnected) cyber.connected.copy(alpha = 0.55f) else cyber.cardBorder,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = CyberIcons.Cloud,
                    contentDescription = null,
                    tint = if (isWorkerConnected) cyber.connected else cyber.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeWorker?.displayName?.ifBlank { activeWorker.scriptName }
                            ?: strings.homeWorkerShortcutTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (activeWorker != null) {
                            AppLocaleManager.ltrIsolate(
                                buildString {
                                    append(activeWorker.workerHost)
                                    activeWorker.lastHealthLatencyMs?.let { append(" • ${it}ms") }
                                    if (activeWorker.lastHealthColo.isNotBlank()) append(" (${activeWorker.lastHealthColo})")
                                }
                            )
                        } else {
                            strings.enginePersonalWorkerSub
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (activeWorker != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onOpenManager,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(strings.homeWorkerManageAction, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                    Button(
                        onClick = { onConnectWorker(activeWorker.id) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isWorkerConnected) cyber.connected else cyber.accentPrimary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = if (isWorkerConnected) strings.statusConnected else strings.connectAction,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onOpenManager,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(strings.homeWorkerCreateAction, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

private data class EnginePillMeta(
    val type: VpnEngineType,
    val name: String,
    val icon: ImageVector
)

@Composable
private fun CompactEnginePill(
    meta: EnginePillMeta,
    selected: Boolean,
    isConnected: Boolean,
    onClick: () -> Unit
) {
    val cyber = LocalCyberColors.current
    val borderColor by animateColorAsState(
        targetValue = when {
            isConnected -> cyber.connected
            selected -> cyber.accentPrimary
            else -> cyber.cardBorder
        },
        animationSpec = tween(180),
        label = "pillBorder"
    )
    val bgColor = if (selected) {
        cyber.accentPrimary.copy(alpha = if (cyber.isDark) 0.16f else 0.14f)
    } else {
        cyber.cardSurface
    }

    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(if (selected || isConnected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = meta.icon,
                contentDescription = null,
                tint = if (isConnected) cyber.connected else if (selected) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = meta.name,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (isConnected) {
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
private fun CompactPingBar(
    pingResult: PingTestResult,
    onTestPing: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val isTesting = pingResult.status == PingTestStatus.TESTING

    GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = CyberIcons.Speed,
                    contentDescription = null,
                    tint = cyber.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    when (pingResult.status) {
                        PingTestStatus.IDLE -> {
                            Text(
                                text = strings.latencyLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = strings.pingIdleHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        PingTestStatus.TESTING -> {
                            Text(
                                text = strings.pingTestingLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = cyber.connecting
                            )
                            if (pingResult.targetLabel.isNotBlank()) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate(pingResult.targetLabel),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        PingTestStatus.SUCCESS -> {
                            val ms = pingResult.latencyMs ?: 0
                            Text(
                                text = AppLocaleManager.ltrIsolate("$ms ms"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = latencyColor(ms, cyber)
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "${pingResult.methodLabel} • ${pingResult.targetLabel}"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        PingTestStatus.FAILED -> {
                            Text(
                                text = strings.pingFailedLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = cyber.error
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    pingResult.errorMessage?.take(60) ?: pingResult.targetLabel
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Button(
                onClick = onTestPing,
                enabled = !isTesting,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = cyber.accentPrimary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = strings.testPingBtn,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

private fun latencyColor(ms: Int, cyber: com.cybermux.core.designsystem.CyberExtendedColors) = when {
    ms <= 120 -> cyber.connected
    ms <= 260 -> cyber.connecting
    else -> cyber.error
}

private fun engineLabel(engine: VpnEngineType, strings: CyberStrings): String =
    when (engine) {
        VpnEngineType.AUTO_BEST -> strings.engineAutoBest
        VpnEngineType.WARP_WIREGUARD -> strings.engineWarpWireGuard
        VpnEngineType.AETHER_MASQUE -> strings.engineAetherMasque
        VpnEngineType.PERSONAL_WORKER -> strings.enginePersonalWorker
        VpnEngineType.SING_BOX -> strings.engineSingBox
        VpnEngineType.TOR -> strings.engineTor
        VpnEngineType.PSIPHON -> strings.enginePsiphon
    }

private fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return "%02d:%02d:%02d".format(h, m, s)
}

private fun formatRate(bytesPerSec: Long): String = when {
    bytesPerSec >= 1_048_576L -> "%.1f MB/s".format(bytesPerSec / 1_048_576.0)
    bytesPerSec >= 1_024L -> "%.1f KB/s".format(bytesPerSec / 1_024.0)
    else -> "$bytesPerSec B/s"
}
