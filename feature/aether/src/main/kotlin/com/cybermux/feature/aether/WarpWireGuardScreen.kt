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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ProxyProtocol
import com.cybermux.core.model.WarpDiagnosticStatus
import com.cybermux.core.model.WarpDiagnosticsReport

/**
 * Dedicated Settings > VPN Engines > WARP & WireGuard page.
 * Controls MTU, selected clean WARP endpoint, cached WARP identity reset, and custom WireGuard .conf profiles.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WarpWireGuardScreen(
    mtu: Int,
    selectedEndpoint: String,
    wireGuardProfiles: List<ProxyProfile>,
    feedback: String?,
    diagnosticsReport: WarpDiagnosticsReport? = null,
    isRunningDiagnostics: Boolean = false,
    onRunDiagnostics: () -> Unit = {},
    onSelectMtu: (Int) -> Unit,
    onResetWarpIdentity: () -> Unit,
    onOpenCleanIpScanner: () -> Unit,
    onImportWireGuardConf: (name: String, rawConf: String) -> Unit,
    onConnectWireGuardProfile: (ProxyProfile) -> Unit,
    onTestProfile: (ProxyProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        var nameInput by remember { mutableStateOf("") }
        var confInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Import WireGuard .conf") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        label = { Text("Profile Name (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confInput,
                        onValueChange = { confInput = it },
                        minLines = 5,
                        maxLines = 9,
                        label = { Text("[Interface] ... [Peer] ...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = confInput.isNotBlank(),
                    onClick = {
                        onImportWireGuardConf(nameInput, confInput)
                        showAddDialog = false
                    }
                ) { Text(strings.saveAction) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(strings.cancelAction) }
            }
        )
    }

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
                    Text(strings.warpWgTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        strings.warpWgSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!feedback.isNullOrBlank()) {
            item(key = "fb") {
                GlassCard(accentBorder = cyber.accentPrimary) {
                    Text(feedback, style = MaterialTheme.typography.bodySmall, color = cyber.accentPrimary)
                }
            }
        }

        // WARP Endpoint & MTU Card
        item(key = "warp_settings") {
            GlassCard {
                Text(strings.warpMtuLabel, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1200, 1280, 1380, 1420).forEach { value ->
                        FilterChip(
                            selected = mtu == value,
                            onClick = { onSelectMtu(value) },
                            label = { Text("$value") }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "${strings.endpointLabel}: ${AppLocaleManager.ltrIsolate(selectedEndpoint.ifBlank { strings.notSelectedValue })}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenCleanIpScanner,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Radar, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(strings.navCleanIp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onResetWarpIdentity,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(strings.warpResetKeysBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // WARP & WireGuard Live Diagnostics Card
        item(key = "warp_diagnostics") {
            val statusColor = when (diagnosticsReport?.overallStatus) {
                WarpDiagnosticStatus.HEALTHY -> cyber.connected
                WarpDiagnosticStatus.DEGRADED -> cyber.connecting
                WarpDiagnosticStatus.BLOCKED, WarpDiagnosticStatus.OFFLINE -> cyber.error
                else -> cyber.accentPrimary
            }
            GlassCard(accentBorder = if (diagnosticsReport != null) statusColor.copy(alpha = 0.5f) else null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "WARP & WireGuard Diagnostics",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    diagnosticsReport?.let { rep ->
                        StatusPill(text = rep.overallStatus.name, color = statusColor)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Verifies cached WARP identity, real Noise_IKpsk2 handshake response, Cloudflare edge trace (warp=), and DoH reachability.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (isRunningDiagnostics) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Button(
                    onClick = onRunDiagnostics,
                    enabled = !isRunningDiagnostics,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("warp_run_diagnostics_btn"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(CyberIcons.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRunningDiagnostics) strings.pingTestingLabel else "Run WARP Diagnostics")
                }
                diagnosticsReport?.let { rep ->
                    Spacer(modifier = Modifier.height(10.dp))
                    rep.summaryLines().forEach { line ->
                        Text(
                            text = AppLocaleManager.ltrIsolate(line),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (rep.notes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        rep.notes.forEach { note ->
                            Text(
                                text = "• $note",
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.connecting
                            )
                        }
                    }
                }
            }
        }

        // Custom WireGuard .conf Profiles
        item(key = "wg_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("WireGuard (.conf)", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { showAddDialog = true }, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.aetherImportProfileBtn)
                }
            }
        }

        val wgOnly = wireGuardProfiles.filter { it.protocol == ProxyProtocol.WIREGUARD }
        if (wgOnly.isEmpty()) {
            item(key = "wg_empty") {
                GlassCard {
                    Text(
                        text = "No custom WireGuard .conf profiles saved. Standard Cloudflare WARP works automatically without importing a config.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(wgOnly, key = { it.id }) { profile ->
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "${profile.host}:${profile.port}" + (profile.lastLatencyMs?.let { " • ${it}ms" } ?: "")
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.accentPrimary
                            )
                        }
                        Row {
                            IconButton(onClick = { onTestProfile(profile) }) {
                                Icon(CyberIcons.Speed, contentDescription = strings.aetherTestBtn, tint = cyber.connecting, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { onDeleteProfile(profile.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.deleteAction, tint = cyber.error)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = { onConnectWireGuardProfile(profile) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.connectAction)
                    }
                }
            }
        }
    }
}
