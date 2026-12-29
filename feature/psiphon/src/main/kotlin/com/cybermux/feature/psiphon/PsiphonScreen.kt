package com.cybermux.feature.psiphon

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.PsiphonConfigSource
import com.cybermux.core.model.PsiphonStatus
import com.cybermux.core.model.PsiphonTransportStrategy
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType

/**
 * Official Psiphon-Labs `psiphon-tunnel-core` v2.0.44 configuration screen.
 *
 * Strict UX & Compliance Guarantees:
 * - Zero manual Sponsor ID, PropagationChannelId, or activation code text fields for end users.
 * - Default mode is Automatic; Advanced Settings stays collapsed by default.
 * - Only advertises egress regions confirmed by the engine (or Auto when unprovisioned).
 * - Honestly discloses `BLOCKED BY PROVIDER` when Psiphon Forge partner provisioning has not yet
 *   been embedded into the build.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PsiphonScreen(
    psiphonStatus: PsiphonStatus,
    egressRegion: String,
    tunnelState: TunnelState,
    onSelectEgressRegion: (String) -> Unit,
    onConnectPsiphon: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
    configSource: PsiphonConfigSource = psiphonStatus.configSource,
    hasAuthorizedPartnerConfig: Boolean = configSource != PsiphonConfigSource.UNCONFIGURED,
    transportStrategy: PsiphonTransportStrategy = PsiphonTransportStrategy.AUTO,
    upstreamProxyUrl: String = "",
    recentLogs: List<String> = emptyList(),
    onSelectTransportStrategy: (PsiphonTransportStrategy) -> Unit = {},
    onUpstreamProxyChange: (String) -> Unit = {},
    onImportOfficialConfigJson: (String) -> Unit = {},
    onClearImportedConfig: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val context = LocalContext.current
    val connectedViaPsiphon = (tunnelState as? TunnelState.Connected)?.engine == VpnEngineType.PSIPHON ||
        (tunnelState as? TunnelState.Connecting)?.engine == VpnEngineType.PSIPHON
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var importFeedback by remember { mutableStateOf<String?>(null) }

    val configFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read psiphon_config.json")
            }.onSuccess { raw ->
                importFeedback = null
                onImportOfficialConfigJson(raw)
            }.onFailure { err ->
                importFeedback = err.message ?: "Failed to read file"
            }
        }
    }

    // Only show "Auto" + regions actually reported by the running/authorized Psiphon engine.
    val regionList = remember(psiphonStatus.availableRegions) {
        listOf("" to "Auto") + psiphonStatus.availableRegions.distinct().take(18).map { it to it }
    }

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
                    Text(strings.psiphonTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Native psiphon-tunnel-core v2.0.44 • Automatic Transport",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!hasAuthorizedPartnerConfig) {
            item(key = "provider_blocked_banner") {
                GlassCard(accentBorder = cyber.connecting.copy(alpha = 0.55f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = cyber.connecting, modifier = Modifier.size(20.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Psiphon Partner Authorization Pending",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = cyber.connecting
                            )
                            Text(
                                text = "The native Psiphon engine is fully integrated, but connecting to Psiphon's public network requires Psiphon Forge partner credentials embedded at build time. MuxVpn never fabricates Sponsor IDs or asks users to type technical codes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Use Smart Connect, Cloudflare WARP, Aether MASQUE, Tor, or My Worker for immediate one-tap access.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.accentPrimary
                            )
                        }
                    }
                }
            }
        }

        // Status, Verified Exit & One-Tap Connect/Disconnect
        item(key = "status_card") {
            val statusColor = when {
                connectedViaPsiphon && psiphonStatus.connected -> cyber.connected
                psiphonStatus.isRunning || connectedViaPsiphon -> cyber.connecting
                psiphonStatus.lastError != null -> cyber.error
                !hasAuthorizedPartnerConfig -> cyber.connecting
                else -> cyber.accentPrimary
            }
            val authBadgeText = when (configSource) {
                PsiphonConfigSource.BUILD_EMBEDDED -> "Partner Ready"
                PsiphonConfigSource.IMPORTED_PARTNER_JSON -> "Partner Bundle"
                PsiphonConfigSource.UNCONFIGURED -> "Provider Pending"
            }
            GlassCard(accentBorder = statusColor.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.psiphonStatusPhaseLabel, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (psiphonStatus.socksReady || connectedViaPsiphon) {
                            StatusPill(text = strings.torSocksReadyBadge, color = cyber.connected)
                        }
                        StatusPill(
                            text = authBadgeText,
                            color = if (hasAuthorizedPartnerConfig) cyber.connected else cyber.connecting
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = when {
                        psiphonStatus.lastError != null -> psiphonStatus.lastError!!
                        psiphonStatus.phase.isNotBlank() -> psiphonStatus.phase
                        connectedViaPsiphon -> strings.statusConnected
                        !hasAuthorizedPartnerConfig -> "Ready for activation once Psiphon Forge partner bundle is embedded."
                        else -> strings.statusDisconnected
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (psiphonStatus.socksPort > 0 && (psiphonStatus.socksReady || connectedViaPsiphon)) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val httpPart = if (psiphonStatus.httpPort > 0) " • HTTP :${psiphonStatus.httpPort}" else ""
                    Text(
                        text = AppLocaleManager.ltrIsolate(
                            "SOCKS5: 127.0.0.1:${psiphonStatus.socksPort}$httpPart • ${transportStrategy.displayName}"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.accentPrimary
                    )
                }
                if (psiphonStatus.connectedRegion.isNotBlank()) {
                    val regFlag = CountryFlagHelper.toFlagEmoji(psiphonStatus.connectedRegion)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate("Server Region: $regFlag ${psiphonStatus.connectedRegion}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.connected
                    )
                }
                psiphonStatus.exitIp?.takeIf { it.isNotBlank() }?.let { exitIp ->
                    val flag = CountryFlagHelper.toFlagEmoji(psiphonStatus.exitCountryCode)
                    val countryDisplay = listOf(flag, psiphonStatus.exitCountryName.ifBlank { psiphonStatus.exitCountryCode })
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate(
                            buildString {
                                append("Exit: $exitIp")
                                if (countryDisplay.isNotBlank()) append(" • $countryDisplay")
                                if (psiphonStatus.exitIsp.isNotBlank()) append(" (${psiphonStatus.exitIsp})")
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = cyber.connected
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (connectedViaPsiphon) {
                    Button(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("psiphon_disconnect_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.psiphonStopBtn)
                    }
                } else {
                    Button(
                        onClick = onConnectPsiphon,
                        enabled = hasAuthorizedPartnerConfig,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("psiphon_connect_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.psiphonConnectBtn)
                    }
                }
            }
        }

        // Egress Country Selection (Auto default + engine-confirmed regions only)
        item(key = "region_card") {
            GlassCard {
                Text(strings.psiphonRegionTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    regionList.forEach { (code, label) ->
                        val flag = if (code.isNotBlank()) CountryFlagHelper.toFlagEmoji(code) else ""
                        FilterChip(
                            selected = egressRegion.equals(code, ignoreCase = true),
                            onClick = { onSelectEgressRegion(code) },
                            label = { Text(if (flag.isNotBlank()) "$flag $label" else label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (psiphonStatus.availableRegions.isEmpty()) {
                        "Automatic server selection is active. Additional regions populate dynamically once confirmed by the Psiphon engine."
                    } else {
                        strings.psiphonRegionNote
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Collapsed-by-default Advanced Settings (Transport strategy, Upstream proxy, Partner JSON loader)
        item(key = "advanced_card") {
            GlassCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.psiphonAdvancedTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = if (showAdvanced) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(color = cyber.cardBorder)

                        Text(strings.psiphonTransportLabel, style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PsiphonTransportStrategy.entries.forEach { strategy ->
                                FilterChip(
                                    selected = transportStrategy == strategy,
                                    onClick = { onSelectTransportStrategy(strategy) },
                                    label = { Text(strategy.displayName) }
                                )
                            }
                        }
                        Text(
                            text = transportStrategy.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        HorizontalDivider(color = cyber.cardBorder)

                        OutlinedTextField(
                            value = upstreamProxyUrl,
                            onValueChange = onUpstreamProxyChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(strings.psiphonUpstreamProxyLabel) },
                            placeholder = { Text("socks5://host:port or http://host:port", style = MaterialTheme.typography.bodySmall) },
                            shape = RoundedCornerShape(12.dp)
                        )

                        HorizontalDivider(color = cyber.cardBorder)

                        Text(
                            text = "Partner / Self-Hosted psiphond Diagnostics",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "For authorized Psiphon Forge partners or operators running their own psiphond test server. End users never need this.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { configFilePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(CyberIcons.FileOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Load Partner JSON")
                            }
                            if (configSource == PsiphonConfigSource.IMPORTED_PARTNER_JSON) {
                                OutlinedButton(
                                    onClick = onClearImportedConfig,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(strings.homeClearLogsBtn)
                                }
                            }
                        }
                        importFeedback?.let { err ->
                            Text(err, style = MaterialTheme.typography.labelSmall, color = cyber.error)
                        }
                    }
                }
            }
        }

        // Real-Time Psiphon Logs
        val psiphonLogs = recentLogs.filter { it.contains("Psiphon", ignoreCase = true) }.takeLast(8)
        if (psiphonLogs.isNotEmpty()) {
            item(key = "psiphon_logs") {
                GlassCard {
                    Text(strings.homeLiveLogsTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    psiphonLogs.reversed().forEach { line ->
                        Text(
                            text = AppLocaleManager.ltrIsolate(line),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
