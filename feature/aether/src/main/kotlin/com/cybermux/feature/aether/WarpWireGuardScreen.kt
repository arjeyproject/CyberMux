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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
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
import com.cybermux.core.model.WarpTransportMode
import com.cybermux.core.model.WireGuardEndpointTestResult
import com.cybermux.core.model.WireGuardSmartScanReport
import kotlin.math.roundToInt

/**
 * Dedicated Settings > VPN Engines > WARP & WireGuard screen.
 * Clearly separates Cloudflare WARP (auto-enrolled + activated + Native WG / WARP Pro AmneziaWG / Direct TUN + .conf export)
 * from Custom WireGuard (`.conf`) profiles and Smart WireGuard Endpoint Scanner.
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
    warpTransportMode: WarpTransportMode = WarpTransportMode.NATIVE_SINGBOX,
    amneziaJc: Int = 4,
    amneziaJmin: Int = 20,
    amneziaJmax: Int = 80,
    onSelectWarpTransportMode: (WarpTransportMode) -> Unit = {},
    onUpdateAmneziaParams: (jc: Int, jmin: Int, jmax: Int) -> Unit = { _, _, _ -> },
    onExportWarpConf: ((String) -> Unit) -> Unit = {},
    wireGuardScanReport: WireGuardSmartScanReport? = null,
    onSmartScanWireGuardProfile: (ProxyProfile, alternateEndpointsRaw: String) -> Unit = { _, _ -> },
    onApplyVerifiedWireGuardEndpoint: (ProxyProfile, WireGuardEndpointTestResult) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val clipboard = LocalClipboardManager.current

    var showAddDialog by remember { mutableStateOf(false) }
    var smartScanTargetProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var alternateEndpointsInput by remember { mutableStateOf("") }

    if (showAddDialog) {
        var nameInput by remember { mutableStateOf("") }
        var confInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Import WireGuard / AmneziaWG .conf") },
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

    smartScanTargetProfile?.let { scanProfile ->
        AlertDialog(
            onDismissRequest = { smartScanTargetProfile = null },
            title = { Text("Smart WireGuard Endpoint Scan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tests ${scanProfile.host}:${scanProfile.port} (IPv4 & IPv6 DNS records) using this profile's real Curve25519 keys via cryptographic Noise_IKpsk2 handshake.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Note: A random Cloudflare Clean IP is NOT a WireGuard server. Only enter authorized alternate endpoints belonging to this same WireGuard peer.",
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.connecting
                    )
                    OutlinedTextField(
                        value = alternateEndpointsInput,
                        onValueChange = { alternateEndpointsInput = it },
                        minLines = 2,
                        maxLines = 4,
                        label = { Text("Optional alternate endpoints (host:port, comma/newline)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSmartScanWireGuardProfile(scanProfile, alternateEndpointsInput)
                        smartScanTargetProfile = null
                    }
                ) { Text(strings.scanStartBtn) }
            },
            dismissButton = {
                TextButton(onClick = { smartScanTargetProfile = null }) { Text(strings.cancelAction) }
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

        // Section 1: Cloudflare WARP Transport, AmneziaWG WARP Pro, MTU & Export
        item(key = "warp_settings") {
            GlassCard {
                Text(strings.warpTransportModeTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WarpTransportMode.entries.forEach { mode ->
                        FilterChip(
                            selected = warpTransportMode == mode,
                            onClick = { onSelectWarpTransportMode(mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = warpTransportMode.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (warpTransportMode == WarpTransportMode.WARP_PRO_AMNEZIA) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = cyber.cardBorder)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(strings.warpAmneziaTitle, style = MaterialTheme.typography.labelLarge, color = cyber.accentPrimary)
                    Text(
                        text = AppLocaleManager.ltrIsolate("Jc = $amneziaJc packets • Jmin = ${amneziaJmin}B • Jmax = ${amneziaJmax}B"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = amneziaJc.toFloat(),
                        onValueChange = { v -> onUpdateAmneziaParams(v.roundToInt(), amneziaJmin, amneziaJmax) },
                        valueRange = 1f..10f,
                        steps = 8
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = cyber.cardBorder)
                Spacer(modifier = Modifier.height(8.dp))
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
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        onExportWarpConf { confText ->
                            clipboard.setText(AnnotatedString(confText))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(CyberIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.warpExportConfBtn)
                }
            }
        }

        // Section 2: WARP & WireGuard Live Diagnostics Card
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
                    text = "Distinguishes: (1) Cloudflare IP candidates → (2) Reachable edge → (3) Noise_IKpsk2 WARP-compatible endpoint → (4) Established WARP tunnel with verified traffic.",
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

        // Section 3: Custom WireGuard / AmneziaWG .conf Profiles + Smart Endpoint Scanner
        item(key = "wg_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.warpCustomSectionTitle, style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { showAddDialog = true }, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.aetherImportProfileBtn)
                }
            }
        }

        // Smart WireGuard Endpoint Scan Report (when active or recently completed)
        wireGuardScanReport?.let { report ->
            item(key = "wg_smart_scan_report") {
                val targetProfile = wireGuardProfiles.firstOrNull { it.id == report.profileId }
                GlassCard(
                    accentBorder = when {
                        report.isScanning -> cyber.connecting.copy(alpha = 0.5f)
                        report.bestVerified != null -> cyber.connected.copy(alpha = 0.55f)
                        else -> cyber.error.copy(alpha = 0.45f)
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "WireGuard Smart Scan • ${report.profileName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = when {
                                report.isScanning -> "Scanning"
                                report.bestVerified != null -> "Authenticated"
                                else -> "No Handshake"
                            },
                            color = when {
                                report.isScanning -> cyber.connecting
                                report.bestVerified != null -> cyber.connected
                                else -> cyber.error
                            }
                        )
                    }
                    if (report.isScanning) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = cyber.accentPrimary)
                    }
                    report.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(err, style = MaterialTheme.typography.labelSmall, color = cyber.error)
                    }
                    report.results.forEach { res ->
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = cyber.cardBorder)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate(
                                        "${res.address} (${if (res.isIpv6) "IPv6" else "IPv4"})"
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = AppLocaleManager.ltrIsolate(
                                        "${res.verificationStage.displayName} • ${res.medianLatencyMs?.let { "${it}ms" } ?: "—"} • Loss ${res.packetLossPercent.toInt()}% • DNS ${res.dnsLatencyMs ?: 0}ms"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (res.handshakeVerified) cyber.connected else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = res.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (res.handshakeVerified && targetProfile != null) {
                                OutlinedButton(
                                    onClick = { onApplyVerifiedWireGuardEndpoint(targetProfile, res) },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Use", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        val wgOnly = wireGuardProfiles.filter { it.protocol == ProxyProtocol.WIREGUARD }
        if (wgOnly.isEmpty()) {
            item(key = "wg_empty") {
                GlassCard {
                    Text(
                        text = "No custom WireGuard .conf profiles saved. Standard Cloudflare WARP enrolls and activates automatically without importing a config.",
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                alternateEndpointsInput = ""
                                smartScanTargetProfile = profile
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(CyberIcons.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Smart Scan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = { onConnectWireGuardProfile(profile) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(strings.connectAction, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
