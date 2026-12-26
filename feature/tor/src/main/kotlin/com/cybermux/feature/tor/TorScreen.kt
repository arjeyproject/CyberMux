package com.cybermux.feature.tor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.TorStatus

@Composable
fun TorScreen(
    torStatus: TorStatus,
    vpnModeEnabled: Boolean,
    autoRetryEnabled: Boolean,
    onToggleVpnMode: (Boolean) -> Unit,
    onToggleAutoRetry: (Boolean) -> Unit,
    onStartTor: () -> Unit,
    onStopTor: () -> Unit,
    onNewIdentity: () -> Unit,
    onVerifyExitIp: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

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
                    Text(strings.torTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        strings.torSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Honest Tor Limitations & Privacy Disclosure
        item(key = "tor_warning") {
            GlassCard(accentBorder = cyber.connecting.copy(alpha = 0.45f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = cyber.connecting, modifier = Modifier.size(20.dp))
                    Text(
                        text = strings.torLimitationsWarning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Bootstrap Progress & Action Controls
        item(key = "tor_status_card") {
            val statusColor = when {
                torStatus.bootstrapPercent >= 100 && torStatus.isRunning -> cyber.connected
                torStatus.isRunning -> cyber.connecting
                torStatus.lastError != null -> cyber.error
                else -> cyber.accentPrimary
            }

            GlassCard(accentBorder = statusColor.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.torBootstrapLabel, style = MaterialTheme.typography.titleMedium)
                    StatusPill(text = "${torStatus.bootstrapPercent}%", color = statusColor)
                }
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { torStatus.bootstrapPercent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = statusColor
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (torStatus.bootstrapSummary.isNotBlank()) {
                        AppLocaleManager.ltrIsolate("${torStatus.bootstrapTag}: ${torStatus.bootstrapSummary}")
                    } else if (torStatus.isRunning) {
                        strings.connectingLabel
                    } else {
                        strings.statusDisconnected
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                torStatus.lastError?.let { err ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = cyber.error)
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (torStatus.isRunning) {
                    Button(
                        onClick = onStopTor,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.torStopBtn)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onNewIdentity,
                            enabled = torStatus.bootstrapPercent >= 100,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.torNewIdentityBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onVerifyExitIp,
                            enabled = torStatus.bootstrapPercent >= 100,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(CyberIcons.Globe, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.torCheckExitIpBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    Button(
                        onClick = onStartTor,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.torStartBtn)
                    }
                }
            }
        }

        // Mode & Proxy Details
        item(key = "tor_options") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (vpnModeEnabled) strings.torModeVpnLabel else strings.torModeProxyLabel,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = AppLocaleManager.ltrIsolate("SOCKS5: 127.0.0.1:${torStatus.socksPort} • DNS: 127.0.0.1:${torStatus.dnsPort}"),
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.accentPrimary
                        )
                    }
                    Switch(checked = vpnModeEnabled, onCheckedChange = onToggleVpnMode)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.settingsAutoReconnect, style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = autoRetryEnabled, onCheckedChange = onToggleAutoRetry)
                }

                torStatus.exitIp?.let { ip ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            CyberIcons.Shield,
                            contentDescription = null,
                            tint = if (torStatus.isTorExitConfirmed) cyber.connected else cyber.connecting,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = AppLocaleManager.ltrIsolate(
                                "Exit IP: $ip (${if (torStatus.isTorExitConfirmed) "Tor Verified" else "Proxy Checked"})"
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (torStatus.isTorExitConfirmed) cyber.connected else cyber.connecting
                        )
                    }
                }
            }
        }

        // Active Tor Circuits
        item(key = "circuits_header") {
            Text(strings.torCircuitsTitle, style = MaterialTheme.typography.titleMedium)
        }
        if (torStatus.circuits.isEmpty()) {
            item(key = "no_circuits") {
                GlassCard {
                    Text(
                        text = if (torStatus.isRunning) "Waiting for active BUILT circuits…" else "Start Tor to inspect live 3-hop circuits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(torStatus.circuits.take(10), key = { it.id }) { circuit ->
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = AppLocaleManager.ltrIsolate("Circuit #${circuit.id} (${circuit.purpose})"),
                            style = MaterialTheme.typography.titleSmall,
                            color = cyber.accentPrimary
                        )
                        StatusPill(
                            text = circuit.status,
                            color = if (circuit.status == "BUILT") cyber.connected else cyber.connecting
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate(circuit.pathHops.joinToString(" → ")),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
