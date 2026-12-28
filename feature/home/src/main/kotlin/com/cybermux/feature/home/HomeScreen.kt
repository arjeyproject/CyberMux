package com.cybermux.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.AnimatedConnectOrb
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.ConnectionMode
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.NetworkEnvironmentInfo
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.ProtocolDiscoveryState
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TunnelHealth
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import kotlinx.coroutines.delay

/**
 * Modern CyberMux Home Dashboard (v2.4.0):
 * A. Compact Top Header (Drawer + Logo/Wordmark + 2 circular buttons: Profiles & Settings)
 * B. Centered AnimatedConnectOrb
 * C. Connection Status, Active Engine/Protocol, Verified Badge & Compact IP/Country Pill
 * D. Single 4-Metric Network Statistics Card (Ping, Download, Upload, Link Speed)
 * E. 3-Button Action Row (Test, Stop, New Scan)
 * F. Connection Mode Segmented Control (VPN vs Proxy Only)
 * G. VPN Engine Selector (Aether | Psiphon | Tor + Smart Auto, WARP, Worker, sing-box + inline quick config)
 * H. Selected Configuration Card with lock indicator while active
 * I. Compact Connection Activity / Logs panel
 */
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
    engineLogs: List<String>,
    onOpenDrawer: () -> Unit,
    onToggleConnect: () -> Unit,
    onStopAction: () -> Unit,
    onSelectConnectionMode: (ConnectionMode) -> Unit,
    onSelectEngine: (VpnEngineType) -> Unit,
    onSelectAetherMode: (AetherProtocolMode) -> Unit,
    onSelectPsiphonRegion: (String) -> Unit,
    onSelectTorCountry: (String) -> Unit,
    onRefreshIp: () -> Unit,
    onTestPing: () -> Unit,
    onNewScan: () -> Unit,
    onClearLogs: () -> Unit,
    onNavigateCleanIp: () -> Unit,
    onNavigateProfiles: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateCloudflare: () -> Unit,
    onNavigateAether: () -> Unit,
    onNavigatePsiphon: () -> Unit,
    onNavigateTor: () -> Unit,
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

    val connected = tunnelState as? TunnelState.Connected
    val isTunnelActive = tunnelState is TunnelState.Connected ||
        tunnelState is TunnelState.Connecting ||
        tunnelState is TunnelState.Reconnecting ||
        tunnelState is TunnelState.Disconnecting

    val statusColor = when (tunnelState) {
        is TunnelState.Connected -> cyber.connected
        is TunnelState.Connecting, is TunnelState.Reconnecting, TunnelState.Disconnecting -> cyber.connecting
        is TunnelState.Error -> cyber.error
        TunnelState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusText = when (tunnelState) {
        is TunnelState.Connected -> strings.statusConnected
        is TunnelState.Connecting -> strings.statusConnecting
        is TunnelState.Reconnecting -> "${strings.statusReconnecting} (#${tunnelState.attempt})"
        TunnelState.Disconnecting -> strings.statusDisconnecting
        is TunnelState.Error -> strings.statusError
        TunnelState.Disconnected -> strings.statusDisconnected
    }

    val durationStr = connected?.let {
        formatDuration(((nowMs - it.connectedAtEpochMs) / 1000L).coerceAtLeast(0L))
    }

    val tunnelWorkers = remember(personalWorkers) { personalWorkers.filter { it.isTunnelCapable } }
    val activePersonalWorker = remember(tunnelWorkers, preferences.activePersonalWorkerId) {
        tunnelWorkers.firstOrNull { it.id == preferences.activePersonalWorkerId } ?: tunnelWorkers.firstOrNull()
    }

    val displayedIp = connected?.exitIp?.takeIf { it.isNotBlank() }
        ?: ipIntelligence.ip.takeIf { it.isNotBlank() }
        ?: strings.unknownValue
    val flag = CountryFlagHelper.toFlagEmoji(ipIntelligence.countryCode)
    val locationShort = when {
        flag.isNotBlank() && ipIntelligence.countryCode.isNotBlank() -> "$flag ${ipIntelligence.countryCode}"
        ipIntelligence.countryName.isNotBlank() -> ipIntelligence.countryName
        else -> ""
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // A. Compact Top Header
        item(key = "header") {
            HomeTopHeader(
                onOpenDrawer = onOpenDrawer,
                onNavigateProfiles = onNavigateProfiles,
                onNavigateSettings = onNavigateSettings
            )
        }

        // B + C. Centered Main Connection Orb & Direct Status Block
        item(key = "hero_orb_status") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedConnectOrb(
                    tunnelState = tunnelState,
                    onClick = onToggleConnect,
                    modifier = Modifier.testTag("home_connect_orb")
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Colored status dot + status text + duration
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (tunnelState is TunnelState.Disconnected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            statusColor
                        }
                    )
                    if (durationStr != null) {
                        Text(
                            text = AppLocaleManager.ltrIsolate("• $durationStr"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Active protocol / connecting detail / badges
                Spacer(modifier = Modifier.height(4.dp))
                when (tunnelState) {
                    is TunnelState.Connected -> {
                        Text(
                            text = AppLocaleManager.ltrIsolate(tunnelState.protocolLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (tunnelState.verifiedTraffic) {
                                StatusPill(text = strings.verifiedTrafficBadge, color = cyber.connected)
                            }
                            if (!tunnelState.isDeviceWideVpn) {
                                val portLabel = tunnelState.localSocksPort?.let { "SOCKS5 :$it" } ?: "SOCKS5"
                                StatusPill(text = portLabel, color = cyber.connecting)
                            }
                            val (healthLabel, healthColor) = when (tunnelState.metrics.health) {
                                TunnelHealth.EXCELLENT -> strings.healthExcellent to cyber.connected
                                TunnelHealth.GOOD -> strings.healthGood to cyber.accentPrimary
                                TunnelHealth.DEGRADED -> strings.healthDegraded to cyber.connecting
                                TunnelHealth.VERIFYING -> strings.statusConnecting to cyber.connecting
                            }
                            StatusPill(text = healthLabel, color = healthColor)
                        }
                    }
                    is TunnelState.Connecting -> {
                        Text(
                            text = tunnelState.detail.ifBlank { strings.connectingLabel },
                            style = MaterialTheme.typography.bodySmall,
                            color = cyber.connecting,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (discoveryState.isDiscovering && discoveryState.totalCount > 0) {
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "${discoveryState.phaseLabel} (${discoveryState.completedCount}/${discoveryState.totalCount})"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { tunnelState.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth(0.72f),
                            color = cyber.connecting
                        )
                    }
                    is TunnelState.Reconnecting -> {
                        Text(
                            text = tunnelState.reason.ifBlank { strings.statusReconnecting },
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
                    TunnelState.Disconnecting -> {
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(0.60f),
                            color = cyber.connecting
                        )
                    }
                    is TunnelState.Error -> {
                        Spacer(modifier = Modifier.height(4.dp))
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
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = cyber.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(tunnelState.title, style = MaterialTheme.typography.titleSmall, color = cyber.error)
                                    Text(tunnelState.message, style = MaterialTheme.typography.bodySmall)
                                    if (tunnelState.remediation.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = tunnelState.remediation,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cyber.accentPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    TunnelState.Disconnected -> {
                        Text(
                            text = engineLabel(preferences.selectedEngine, strings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Compact public IP & country pill with 48.dp refresh action
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = cyber.cardSurface,
                    border = BorderStroke(1.dp, cyber.cardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = CyberIcons.Globe,
                            contentDescription = null,
                            tint = cyber.accentPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = AppLocaleManager.ltrIsolate(
                                if (locationShort.isNotBlank()) "$displayedIp  •  $locationShort" else displayedIp
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = onRefreshIp,
                            enabled = !isRefreshingIp,
                            modifier = Modifier.testTag("home_refresh_ip_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = strings.refreshIpAction,
                                tint = cyber.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // D. Single Compact Network Statistics Panel
        item(key = "network_stats") {
            NetworkStatsCard(
                tunnelState = tunnelState,
                pingResult = pingResult,
                networkEnv = networkEnv
            )
        }

        // E. 3-Button Connection Actions Row (Test, Stop, New Scan)
        item(key = "action_buttons") {
            ConnectionActionRow(
                isTunnelActive = isTunnelActive,
                isTestingPing = pingResult.status == PingTestStatus.TESTING,
                onTest = onTestPing,
                onStop = onStopAction,
                onNewScan = onNewScan
            )
        }

        // F. Connection Mode Selector (VPN vs Proxy Only)
        item(key = "connection_mode") {
            ConnectionModeSelector(
                mode = preferences.connectionMode,
                locked = isTunnelActive,
                activeSocksPort = connected?.localSocksPort,
                onSelectMode = onSelectConnectionMode
            )
        }

        // G. VPN Engine Selector (Aether | Psiphon | Tor + secondary engines + inline quick controls)
        item(key = "engine_selector") {
            EngineSelectorPanel(
                preferences = preferences,
                connectedEngine = connected?.engine,
                locked = isTunnelActive,
                activePersonalWorker = activePersonalWorker,
                activeSingBoxProfile = activeSingBoxProfile,
                singBoxProfileCount = singBoxProfileCount,
                rememberedWinnerLabel = rememberedWinnerLabel,
                onSelectEngine = onSelectEngine,
                onSelectAetherMode = onSelectAetherMode,
                onSelectPsiphonRegion = onSelectPsiphonRegion,
                onSelectTorCountry = onSelectTorCountry,
                onOpenAether = onNavigateAether,
                onOpenPsiphon = onNavigatePsiphon,
                onOpenTor = onNavigateTor,
                onOpenCloudflare = onNavigateCloudflare,
                onConnectPersonalWorker = onConnectPersonalWorker,
                onOpenCleanIp = onNavigateCleanIp,
                onOpenProfiles = onNavigateProfiles,
                onRediscover = onRediscover
            )
        }

        // H. Selected Configuration Card with lock message while active
        item(key = "selected_config") {
            SelectedConfigCard(
                preferences = preferences,
                tunnelState = tunnelState,
                activePersonalWorker = activePersonalWorker,
                activeSingBoxProfile = activeSingBoxProfile
            )
        }

        // I. Compact Connection Activity / Logs Panel
        item(key = "activity_logs") {
            ConnectionActivityCard(
                logs = engineLogs,
                onClearLogs = onClearLogs
            )
        }
    }
}
