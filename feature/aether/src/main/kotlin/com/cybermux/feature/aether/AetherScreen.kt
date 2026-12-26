package com.cybermux.feature.aether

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AetherOpenerMode
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.ConnectionMemoryRecord
import com.cybermux.core.model.DiscoveryCandidateStatus
import com.cybermux.core.model.ProtocolDiscoveryState
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.vpn.config.AetherCapabilityRegistry

/**
 * Dedicated Settings > VPN Engines > Aether Core page (CluvexStudio/Aether v2.5.0).
 * Exposes verified Aether Core options, automatic protocol discovery & ranking,
 * source-audited capability registry, and network-aware Smart Connect memory.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AetherScreen(
    tunnelState: TunnelState,
    selectedAetherMode: AetherProtocolMode,
    selectedScanMode: AetherScanMode,
    selectedOpener: AetherOpenerMode,
    fragmentH2Enabled: Boolean,
    discoveryState: ProtocolDiscoveryState,
    connectionMemory: List<ConnectionMemoryRecord>,
    engineLogs: List<String>,
    onSelectAetherMode: (AetherProtocolMode) -> Unit,
    onSelectScanMode: (AetherScanMode) -> Unit,
    onSelectOpener: (AetherOpenerMode) -> Unit,
    onToggleFragmentH2: (Boolean) -> Unit,
    onRunProtocolDiscovery: () -> Unit,
    onClearConnectionMemory: () -> Unit,
    onConnectAether: (mode: AetherProtocolMode, nat64: String, exitFilter: String) -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    var nat64Country by rememberSaveable { mutableStateOf("auto") }
    var exitFilter by rememberSaveable { mutableStateOf("") }

    val isAetherActive = (tunnelState as? TunnelState.Connected)?.engine == VpnEngineType.AETHER_MASQUE ||
        (tunnelState as? TunnelState.Connecting)?.engine == VpnEngineType.AETHER_MASQUE
    val anyVpnActive = tunnelState is TunnelState.Connected || tunnelState is TunnelState.Connecting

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
                Column {
                    Text(strings.aetherTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        strings.aetherSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "notice") {
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.35f)) {
                Text(
                    text = strings.aetherHonestNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Automatic Protocol Discovery & Real Traffic Ranking
        item(key = "discovery_card") {
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.50f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.aetherDiscoverBtn, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusPill(
                        text = if (discoveryState.isDiscovering) {
                            "${discoveryState.completedCount}/${discoveryState.totalCount}"
                        } else {
                            "v${AetherCapabilityRegistry.AETHER_VERSION}"
                        },
                        color = if (discoveryState.isDiscovering) cyber.connecting else cyber.accentPrimary
                    )
                }
                if (discoveryState.summaryMessage.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = discoveryState.summaryMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (discoveryState.isDiscovering) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (discoveryState.totalCount > 0) {
                                (discoveryState.completedCount.toFloat() / discoveryState.totalCount).coerceIn(0f, 1f)
                            } else 0f
                        },
                        modifier = Modifier.fillMaxWidth(),
                        color = cyber.connecting
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate(
                            "${strings.aetherDiscoveringLabel} ${discoveryState.currentCandidateLabel}"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.connecting
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onRunProtocolDiscovery,
                    enabled = !discoveryState.isDiscovering && !anyVpnActive,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(CyberIcons.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (discoveryState.isDiscovering) strings.aetherDiscoveringLabel else strings.aetherDiscoverBtn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (discoveryState.results.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = cyber.cardBorder)
                    Spacer(modifier = Modifier.height(8.dp))
                    discoveryState.results.forEachIndexed { idx, res ->
                        val pillColor = when (res.status) {
                            DiscoveryCandidateStatus.SUCCEEDED -> cyber.connected
                            DiscoveryCandidateStatus.TESTING -> cyber.connecting
                            DiscoveryCandidateStatus.FAILED -> cyber.error
                            DiscoveryCandidateStatus.SKIPPED_COOLDOWN -> cyber.connecting
                            DiscoveryCandidateStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate("#${idx + 1} ${res.protocolLabel}"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (res.candidateId == discoveryState.winnerId) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = AppLocaleManager.ltrIsolate(
                                        when (res.status) {
                                            DiscoveryCandidateStatus.SUCCEEDED -> buildString {
                                                append("Score ${res.totalScore.toInt()}")
                                                res.latencyMs?.let { append(" • ${it}ms") }
                                                res.downloadKbps?.let { append(" • ↓${it}KB/s") }
                                                res.exitIp?.let { append(" • $it") }
                                            }
                                            DiscoveryCandidateStatus.FAILED -> res.failureReason ?: "Failed"
                                            else -> res.transportLabel
                                        }
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(text = res.status.name, color = pillColor)
                        }
                        if (idx < discoveryState.results.lastIndex) {
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }
        }

        // Manual Aether Protocol / Scan / Opener Controls
        item(key = "aether_core_card") {
            GlassCard(accentBorder = if (isAetherActive) cyber.connected else cyber.cardBorder) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.aetherProtocolLabel, style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        text = if (isAetherActive) strings.statusConnected else "v2.5.0",
                        color = if (isAetherActive) cyber.connected else cyber.accentPrimary
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AetherProtocolMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedAetherMode == mode,
                            onClick = { onSelectAetherMode(mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = cyber.cardBorder)
                Spacer(modifier = Modifier.height(10.dp))

                Text(strings.aetherScanModeLabel, style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AetherScanMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedScanMode == mode,
                            onClick = { onSelectScanMode(mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(strings.aetherOpenerLabel, style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AetherOpenerMode.entries.forEach { opener ->
                        FilterChip(
                            selected = selectedOpener == opener,
                            onClick = { onSelectOpener(opener) },
                            label = { Text(opener.displayName) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.aetherFragmentLabel,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = fragmentH2Enabled,
                        onCheckedChange = onToggleFragmentH2
                    )
                }

                if (selectedAetherMode == AetherProtocolMode.GOOL_NAT64) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(strings.aetherNat64Label, style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("auto", "NL", "GB", "FI", "US", "off").forEach { region ->
                            FilterChip(
                                selected = nat64Country == region,
                                onClick = { nat64Country = region },
                                label = { Text(region) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = exitFilter,
                    onValueChange = { exitFilter = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.aetherExitFilterLabel) }
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (isAetherActive) {
                    Button(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.tapToDisconnect)
                    }
                } else {
                    Button(
                        onClick = { onConnectAether(selectedAetherMode, nat64Country, exitFilter) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.aetherConnectBtn)
                    }
                }
            }
        }

        // Network-Aware Smart Connect Memory
        item(key = "memory_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.aetherMemoryTitle, style = MaterialTheme.typography.titleMedium)
                if (connectionMemory.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearConnectionMemory,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.aetherClearMemoryBtn, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (connectionMemory.isEmpty()) {
            item(key = "memory_empty") {
                GlassCard {
                    Text(
                        text = "No saved Smart Connect winners yet. Connect via Smart Auto or tap Discover & Rank to learn the best protocol for your current network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(connectionMemory.take(8), key = { it.id }) { rec ->
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = AppLocaleManager.ltrIsolate(rec.protocolLabel),
                                style = MaterialTheme.typography.titleSmall,
                                color = cyber.accentPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "${rec.networkTransport} • ${rec.ispDisplay.ifBlank { rec.networkKey }}"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    buildString {
                                        append("Score ${rec.qualityScore.toInt()}")
                                        rec.lastLatencyMs?.let { append(" • ${it}ms") }
                                        rec.lastDownloadKbps?.let { append(" • ↓${it}KB/s") }
                                        append(" • OK:${rec.successCount} / Fail:${rec.consecutiveFailures}")
                                    }
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        StatusPill(
                            text = if (rec.consecutiveFailures == 0 && rec.successCount > 0) strings.badgeVerified else "Retry",
                            color = if (rec.consecutiveFailures == 0 && rec.successCount > 0) cyber.connected else cyber.connecting
                        )
                    }
                }
            }
        }

        // Source-Audited Aether v2.5.0 Capabilities Registry
        item(key = "capabilities_card") {
            GlassCard {
                Text(strings.aetherCapabilitiesTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                AetherCapabilityRegistry.capabilities.forEachIndexed { idx, cap ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = AppLocaleManager.ltrIsolate(cap.displayName),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate("${cap.carrierTransport} • DPI: ${cap.dpiResistanceGrade}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            text = if (cap.usesTcp443) "TCP 443" else "UDP",
                            color = if (cap.usesTcp443) cyber.accentPrimary else cyber.connected
                        )
                    }
                    if (idx < AetherCapabilityRegistry.capabilities.lastIndex) {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }

        if (engineLogs.isNotEmpty()) {
            item(key = "logs_card") {
                GlassCard {
                    Text(strings.aetherEngineLogsTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    engineLogs.takeLast(14).forEach { line ->
                        Text(
                            text = AppLocaleManager.ltrIsolate(line),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
