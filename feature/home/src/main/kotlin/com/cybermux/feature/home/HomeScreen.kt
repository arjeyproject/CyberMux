package com.cybermux.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.AnimatedConnectOrb
import com.cybermux.core.designsystem.CyberMuxLogoMark
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.MetricTile
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.designsystem.YouTubeChannelCard
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    tunnelState: TunnelState,
    preferences: AppPreferences,
    ipIntelligence: IpIntelligence,
    isRefreshingIp: Boolean,
    onToggleConnect: () -> Unit,
    onSelectEngine: (VpnEngineType) -> Unit,
    onRefreshIp: () -> Unit,
    onOpenAiDiagnostics: () -> Unit,
    onNavigateCleanIp: () -> Unit,
    onOpenYouTubeSubscribe: () -> Unit,
    onOpenYouTubeChannel: () -> Unit,
    onDismissOnboarding: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    // Live 1-second connection duration ticker only when Connected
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
        is TunnelState.Connecting, is TunnelState.Reconnecting -> cyber.connecting
        is TunnelState.Error -> cyber.error
        TunnelState.Disconnected -> cyber.disconnected
    }
    val statusText = when (tunnelState) {
        is TunnelState.Connected -> strings.statusConnected
        is TunnelState.Connecting -> strings.statusConnecting
        is TunnelState.Reconnecting -> "${strings.statusReconnecting} (#${tunnelState.attempt})"
        is TunnelState.Error -> strings.statusError
        TunnelState.Disconnected -> strings.statusDisconnected
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Brand Header
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CyberMuxLogoMark(size = 42.dp)
                    Column {
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = strings.tagline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(text = statusText, color = statusColor)
            }
        }

        // Transparent optional first-launch welcome banner
        if (!preferences.onboardingDismissed) {
            item(key = "onboarding") {
                GlassCard(accentBorder = cyber.accentCyan.copy(alpha = 0.5f)) {
                    Text(
                        text = strings.onboardingWelcomeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = cyber.accentCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = strings.onboardingWelcomeBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onDismissOnboarding, modifier = Modifier.weight(1f)) {
                            Text(strings.onboardingContinueBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = onOpenYouTubeSubscribe) {
                            Text(strings.youtubeSubscribeBtn)
                        }
                    }
                }
            }
        }

        // Hero Connect Orb Card
        item(key = "orb_hero") {
            GlassCard(
                accentBorder = statusColor.copy(alpha = 0.35f),
                contentPadding = PaddingValues(vertical = 20.dp, horizontal = 16.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedConnectOrb(
                        tunnelState = tunnelState,
                        onClick = onToggleConnect
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    when (tunnelState) {
                        is TunnelState.Connecting -> {
                            Text(
                                text = tunnelState.detail.ifBlank { strings.connectingLabel },
                                style = MaterialTheme.typography.bodySmall,
                                color = cyber.connecting
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { tunnelState.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth(0.75f),
                                color = cyber.connecting
                            )
                        }
                        is TunnelState.Connected -> {
                            Text(
                                text = AppLocaleManager.ltrIsolate(tunnelState.protocolLabel),
                                style = MaterialTheme.typography.titleSmall,
                                color = cyber.connected
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    buildString {
                                        append(tunnelState.endpointLabel)
                                        if (!tunnelState.colo.isNullOrBlank()) append(" • ${tunnelState.colo}")
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is TunnelState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cyber.error.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, cyber.error.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = cyber.error)
                                    Column {
                                        Text(tunnelState.title, style = MaterialTheme.typography.titleSmall, color = cyber.error)
                                        Text(tunnelState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                        if (tunnelState.remediation.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(tunnelState.remediation, style = MaterialTheme.typography.labelSmall, color = cyber.accentCyan)
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            Text(
                                text = "${strings.engineMethodLabel}: ${engineLabel(preferences.selectedEngine, strings)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Live Telemetry Strip: Speed, Latency, Duration
        item(key = "telemetry") {
            val connected = tunnelState as? TunnelState.Connected
            val durationStr = if (connected != null) {
                formatDuration(((nowMs - connected.connectedAtEpochMs) / 1000L).coerceAtLeast(0L))
            } else {
                "00:00:00"
            }
            val upStr = formatRate(connected?.metrics?.uploadBytesPerSec ?: 0L)
            val downStr = formatRate(connected?.metrics?.downloadBytesPerSec ?: 0L)
            val latStr = connected?.metrics?.latencyMs?.let { "${it} ms" } ?: "—"

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    label = strings.downloadLabel,
                    value = AppLocaleManager.ltrIsolate(downStr),
                    accent = cyber.connected,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = strings.uploadLabel,
                    value = AppLocaleManager.ltrIsolate(upStr),
                    accent = cyber.accentCyan,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = strings.latencyLabel,
                    value = AppLocaleManager.ltrIsolate(latStr),
                    accent = cyber.connecting,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = strings.durationLabel,
                    value = AppLocaleManager.ltrIsolate(durationStr),
                    accent = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Public IP, ISP/ASN, and Endpoint Card
        item(key = "network_identity") {
            val connected = tunnelState as? TunnelState.Connected
            val displayedIp = connected?.exitIp?.takeIf { it.isNotBlank() }
                ?: ipIntelligence.ip.takeIf { it.isNotBlank() }
                ?: strings.unknownValue
            val ispLine = listOfNotNull(
                ipIntelligence.isp.takeIf { it.isNotBlank() },
                ipIntelligence.asn.takeIf { it.isNotBlank() },
                ipIntelligence.countryCode.takeIf { it.isNotBlank() }
            ).joinToString(" • ").ifBlank { strings.unknownValue }
            val endpointDisplay = connected?.endpointLabel
                ?: preferences.selectedEndpointAddress.ifBlank { strings.notSelectedValue }

            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Public, contentDescription = null, tint = cyber.accentCyan, modifier = Modifier.size(20.dp))
                        Text(strings.publicIpLabel, style = MaterialTheme.typography.titleSmall)
                    }
                    IconButton(onClick = onRefreshIp, enabled = !isRefreshingIp) {
                        Icon(Icons.Rounded.Refresh, contentDescription = strings.refreshIpAction, tint = cyber.accentCyan)
                    }
                }
                if (isRefreshingIp) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                }
                Text(
                    text = AppLocaleManager.ltrIsolate(displayedIp),
                    style = MaterialTheme.typography.headlineSmall,
                    color = cyber.accentCyan
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${strings.ispLabel}: ${AppLocaleManager.ltrIsolate(ispLine)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateCleanIp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${strings.endpointLabel}: ${AppLocaleManager.ltrIsolate(endpointDisplay)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = strings.navCleanIp,
                        style = MaterialTheme.typography.labelMedium,
                        color = cyber.accentCyan
                    )
                }
            }
        }

        // Quick Engine Selector
        item(key = "quick_engines") {
            GlassCard {
                Text(
                    text = strings.quickEnginesTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VpnEngineType.entries.forEach { engine ->
                        val icon = when (engine) {
                            VpnEngineType.AUTO_BEST -> Icons.Rounded.Bolt
                            VpnEngineType.WARP_WIREGUARD -> Icons.Rounded.Shield
                            VpnEngineType.AETHER_MASQUE -> Icons.Rounded.Hub
                            VpnEngineType.SING_BOX -> Icons.Rounded.Security
                            VpnEngineType.TOR -> Icons.Rounded.Public
                        }
                        FilterChip(
                            selected = preferences.selectedEngine == engine,
                            onClick = { onSelectEngine(engine) },
                            label = { Text(engineLabel(engine, strings)) },
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }

        // AI Connectivity Quick Launcher
        item(key = "ai_quick") {
            GlassCard(
                modifier = Modifier.clickable(onClick = onOpenAiDiagnostics),
                accentBorder = cyber.accentIndigo.copy(alpha = 0.45f)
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
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = cyber.accentIndigo)
                        Column {
                            Text(strings.openAiDiagnosticsAction, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = strings.aiSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = onOpenAiDiagnostics) {
                        Text(strings.aetherTestBtn)
                    }
                }
            }
        }

        // Official YouTube @CyberMux Card
        item(key = "youtube_card") {
            YouTubeChannelCard(
                onSubscribeClick = onOpenYouTubeSubscribe,
                onOpenChannelClick = onOpenYouTubeChannel
            )
        }
    }
}

private fun engineLabel(engine: VpnEngineType, strings: com.cybermux.core.localization.CyberStrings): String =
    when (engine) {
        VpnEngineType.AUTO_BEST -> strings.engineAutoBest
        VpnEngineType.WARP_WIREGUARD -> strings.engineWarpWireGuard
        VpnEngineType.AETHER_MASQUE -> strings.engineAetherMasque
        VpnEngineType.SING_BOX -> strings.engineSingBox
        VpnEngineType.TOR -> strings.engineTor
    }

private fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return "%02d:%02d:%02d".format(h, m, s)
}

private fun formatRate(bytesPerSec: Long): String = when {
    bytesPerSec >= 1_048_576L -> "%.1f MB/s".format(bytesPerSec / 1_048_576.0)
    bytesPerSec >= 1_024L -> "%.0f KB/s".format(bytesPerSec / 1_024.0)
    else -> "$bytesPerSec B/s"
}
