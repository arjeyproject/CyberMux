package com.cybermux.feature.psiphon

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
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.PsiphonStatus
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType

private val PSIPHON_EGRESS_REGION_OPTIONS = listOf(
    "" to "Auto",
    "US" to "US",
    "NL" to "NL",
    "DE" to "DE",
    "GB" to "GB",
    "SG" to "SG",
    "CA" to "CA",
    "JP" to "JP",
    "TR" to "TR",
    "FR" to "FR"
)

/**
 * Psiphon engine screen for the official psiphon-tunnel-core v2.0.44 library.
 * Psiphon requires a Sponsor ID (obtained per Psiphon's client-embedder terms);
 * until the user configures one, the engine stays honestly disabled-with-reason
 * instead of pretending to be available.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PsiphonScreen(
    psiphonStatus: PsiphonStatus,
    sponsorId: String,
    egressRegion: String,
    tunnelState: TunnelState,
    onSponsorIdChange: (String) -> Unit,
    onSelectEgressRegion: (String) -> Unit,
    onConnectPsiphon: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val connectedViaPsiphon = (tunnelState as? TunnelState.Connected)?.engine == VpnEngineType.PSIPHON ||
        (tunnelState as? TunnelState.Connecting)?.engine == VpnEngineType.PSIPHON
    val sponsorMissing = sponsorId.isBlank()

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
                        strings.psiphonSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "psiphon_warning") {
            GlassCard(accentBorder = cyber.connecting.copy(alpha = 0.45f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = cyber.connecting, modifier = Modifier.size(20.dp))
                    Text(
                        text = strings.psiphonLimitationsWarning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "status_card") {
            val statusColor = when {
                connectedViaPsiphon && psiphonStatus.connected -> cyber.connected
                psiphonStatus.isRunning || connectedViaPsiphon -> cyber.connecting
                psiphonStatus.lastError != null -> cyber.error
                else -> cyber.accentPrimary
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
                        if (sponsorMissing) {
                            StatusPill(text = strings.psiphonSponsorMissingBadge, color = cyber.connecting)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = when {
                        psiphonStatus.lastError != null -> psiphonStatus.lastError!!
                        psiphonStatus.phase.isNotBlank() -> psiphonStatus.phase
                        connectedViaPsiphon -> strings.statusConnected
                        else -> strings.statusDisconnected
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (psiphonStatus.socksPort > 0 && (psiphonStatus.socksReady || connectedViaPsiphon)) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate("SOCKS5: 127.0.0.1:${psiphonStatus.socksPort}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.accentPrimary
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
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.psiphonStopBtn)
                    }
                } else {
                    Button(
                        onClick = onConnectPsiphon,
                        enabled = !sponsorMissing,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.psiphonConnectBtn)
                    }
                    if (sponsorMissing) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.psiphonSponsorHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.connecting
                        )
                    }
                }
            }
        }

        item(key = "sponsor_card") {
            GlassCard {
                Text(strings.psiphonSponsorLabel, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = sponsorId,
                    onValueChange = onSponsorIdChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Sponsor ID", style = MaterialTheme.typography.bodySmall) },
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.psiphonSponsorHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "region_card") {
            GlassCard {
                Text(strings.psiphonRegionTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PSIPHON_EGRESS_REGION_OPTIONS.forEach { (code, label) ->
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
                    text = strings.psiphonRegionNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
