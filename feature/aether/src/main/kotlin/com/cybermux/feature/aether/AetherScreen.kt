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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType

/**
 * Dedicated Settings > VPN Engines > Aether Core page (CluvexStudio/Aether v2.5.0).
 * Exposes only real, verified Aether Core options: MASQUE H3/H2, TLS Fragmentation,
 * Edge Scan Mode (Turbo/Balanced/Verified), WireGuard WARP, Gool NAT64, MiM, and exit filter.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AetherScreen(
    tunnelState: TunnelState,
    selectedAetherMode: AetherProtocolMode,
    selectedScanMode: AetherScanMode,
    fragmentH2Enabled: Boolean,
    engineLogs: List<String>,
    onSelectAetherMode: (AetherProtocolMode) -> Unit,
    onSelectScanMode: (AetherScanMode) -> Unit,
    onToggleFragmentH2: (Boolean) -> Unit,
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 40.dp),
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
