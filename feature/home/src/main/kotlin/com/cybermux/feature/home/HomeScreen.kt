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
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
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
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.ConnectionMode
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.NetworkEnvironmentInfo
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.ProtocolDiscoveryState
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TunnelHealth
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import kotlinx.coroutines.delay

/**
 * MuxVpn v2.5.0 Redesigned Home Dashboard:
 * 1. Top Navigation: MuxVpn brand + ONE horizontal scrollable navigation row (no multi-row clutter).
 * 2. Large Circular Connect Button (distinguishes VPN vs Proxy-only, debounces transitions).
 * 3. Real Public IP Display directly below Connect button (independent IPv4/IPv6 + country flag + prev->new).
 * 4. Single Compact 4-Metric Network Statistics Panel (Download, Upload, Ping [tappable], Duration).
 * 5. VPN Mode vs Proxy-only Mode Selector with expandable beginner explanation.
 * 6. Active Engine Selection (only genuinely integrated engines with real status & direct Config button).
 * 7. Collapsed-by-Default Live Execution Logs Panel with Copy and Clear actions.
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
    onNavigateTelegram: () -> Unit = {},
    onNavigateAbout: () -> Unit = {},
    onNavigateWarp: () -> Unit = onNavigateCleanIp,
    engineDescriptors: List<com.cybermux.core.model.EngineDescriptor> = emptyList(),
    onToggleChainMode: (Boolean) -> Unit = {},
    onSelectChainPair: (hop1: VpnEngineType, hop2: VpnEngineType) -> Unit = { _, _ -> },
    onSelectWarpTransportMode: (com.cybermux.core.model.WarpTransportMode) -> Unit = {},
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top Navigation (Brand + Single Horizontal Scrollable Nav Row)
        item(key = "top_nav") {
            HomeTopHeaderAndSingleRowNav(
                onOpenDrawer = onOpenDrawer,
                onNavigateProfiles = onNavigateProfiles,
                onNavigateCleanIp = onNavigateCleanIp,
                onNavigateCloudflare = onNavigateCloudflare,
                onNavigateTelegram = onNavigateTelegram,
                onNavigateSettings = onNavigateSettings,
                onNavigateAbout = onNavigateAbout
            )
        }

        // 2. Central Large Circular Connect Button + Real Status Block
        item(key = "connect_orb") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedConnectOrb(
                    tunnelState = tunnelState,
                    connectionMode = preferences.connectionMode,
                    onClick = onToggleConnect,
                    modifier = Modifier.testTag("home_connect_orb")
                )

                Spacer(modifier = Modifier.height(6.dp))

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
                }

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
                        val subtitle = if (preferences.chainEnabled) {
                            "Chain: ${engineLabel(preferences.chainHop1, strings)} → ${engineLabel(preferences.chainHop2, strings)}"
                        } else {
                            engineLabel(preferences.selectedEngine, strings)
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 3. Real Public IP Display directly below Connect button
        item(key = "public_ip") {
            PublicIpDisplayCard(
                tunnelState = tunnelState,
                ipIntelligence = ipIntelligence,
                isRefreshingIp = isRefreshingIp,
                onRefreshIp = onRefreshIp
            )
        }

        // 4. Single Compact 4-Metric Network Statistics Panel (Download, Upload, Ping, Duration)
        item(key = "network_stats") {
            NetworkStatsCard(
                tunnelState = tunnelState,
                pingResult = pingResult,
                durationStr = durationStr,
                onTestPing = onTestPing
            )
        }

        // 5. VPN Mode vs Proxy-only Mode Selector + Info Explainer
        item(key = "connection_mode") {
            ConnectionModeSelector(
                mode = preferences.connectionMode,
                locked = isTunnelActive,
                activeSocksPort = connected?.localSocksPort,
                onSelectMode = onSelectConnectionMode
            )
        }

        // 6. Clean Vertical Expandable Engine List + Multi-Hop Chain Mode (powered by EngineRegistry)
        item(key = "engine_selection") {
            ActiveEngineSelectionPanel(
                preferences = preferences,
                connectedEngine = connected?.engine,
                locked = isTunnelActive,
                engineDescriptors = engineDescriptors,
                activePersonalWorker = activePersonalWorker,
                activeSingBoxProfile = activeSingBoxProfile,
                singBoxProfileCount = singBoxProfileCount,
                rememberedWinnerLabel = rememberedWinnerLabel,
                onSelectEngine = { engine ->
                    if (preferences.chainEnabled) onToggleChainMode(false)
                    onSelectEngine(engine)
                },
                onSelectAetherMode = onSelectAetherMode,
                onSelectWarpTransportMode = onSelectWarpTransportMode,
                onSelectTorCountry = onSelectTorCountry,
                onRediscover = onRediscover,
                onNavigateCleanIp = onNavigateCleanIp,
                onToggleChainMode = onToggleChainMode,
                onSelectChainPair = onSelectChainPair,
                onOpenEngineConfig = { engine ->
                    when (engine) {
                        VpnEngineType.AUTO_BEST -> onNavigateAether()
                        VpnEngineType.SING_BOX -> onNavigateProfiles()
                        VpnEngineType.AETHER_MASQUE -> onNavigateAether()
                        VpnEngineType.WARP_WIREGUARD -> onNavigateWarp()
                        VpnEngineType.PERSONAL_WORKER -> onNavigateCloudflare()
                        VpnEngineType.PSIPHON -> onNavigatePsiphon()
                        VpnEngineType.TOR -> onNavigateTor()
                    }
                }
            )
        }

        // 7. Collapsed-by-Default Live Execution Logs Panel (Copy + Clear)
        item(key = "live_logs") {
            LiveExecutionLogsPanel(
                logs = engineLogs,
                onClearLogs = onClearLogs
            )
        }
    }
}
