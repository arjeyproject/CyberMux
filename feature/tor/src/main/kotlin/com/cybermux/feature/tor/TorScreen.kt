package com.cybermux.feature.tor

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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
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
import com.cybermux.core.model.AiConnectivityResult
import com.cybermux.core.model.AiProbeStatus
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.TorStatus

private val TOR_EXIT_COUNTRY_OPTIONS = listOf(
    "" to "Auto",
    "US" to "US",
    "DE" to "DE",
    "NL" to "NL",
    "CH" to "CH",
    "SE" to "SE",
    "GB" to "GB",
    "FR" to "FR",
    "CA" to "CA",
    "SG" to "SG",
    "JP" to "JP"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TorScreen(
    torStatus: TorStatus,
    vpnModeEnabled: Boolean,
    autoRetryEnabled: Boolean,
    selectedExitCountry: String,
    torAiResults: List<AiConnectivityResult>,
    isTestingTorAi: Boolean,
    onToggleVpnMode: (Boolean) -> Unit,
    onToggleAutoRetry: (Boolean) -> Unit,
    onSelectExitCountry: (String) -> Unit,
    onStartTor: () -> Unit,
    onStopTor: () -> Unit,
    onNewIdentity: () -> Unit,
    onVerifyExitIp: () -> Unit,
    onTestAiViaTor: () -> Unit,
    onBack: () -> Unit,
    upstreamProxyUrl: String = "",
    upstreamProxyEnabled: Boolean = false,
    upstreamFallbackToDirect: Boolean = true,
    upstreamProxyFeedback: String? = null,
    onSaveUpstreamProxy: (String) -> Unit = {},
    onToggleUpstreamProxyEnabled: (Boolean) -> Unit = {},
    onToggleUpstreamFallback: (Boolean) -> Unit = {},
    onTestUpstreamProxy: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val clipboard = LocalClipboardManager.current
    var proxyDraft by remember(upstreamProxyUrl) { mutableStateOf(upstreamProxyUrl) }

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
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (torStatus.controlPortConnected && torStatus.isRunning) {
                            StatusPill(text = "Ctrl ${torStatus.networkLiveness.ifBlank { "up" }}", color = cyber.accentPrimary)
                        }
                        if (torStatus.socksReachable && torStatus.isRunning) {
                            StatusPill(text = strings.torSocksReadyBadge, color = cyber.connected)
                        }
                        StatusPill(text = "${torStatus.bootstrapPercent}%", color = statusColor)
                    }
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

        // Verified Actual Exit IP, Real Country vs Requested Country & Verification Status Card
        if (!torStatus.exitIp.isNullOrBlank()) {
            item(key = "tor_exit_card") {
                val flag = CountryFlagHelper.toFlagEmoji(torStatus.exitCountryCode)
                val countryDisplay = listOfNotNull(
                    flag.takeIf { it.isNotBlank() },
                    torStatus.exitCountryName.takeIf { it.isNotBlank() }
                        ?: torStatus.exitCountryCode.takeIf { it.isNotBlank() }
                ).joinToString(" ").ifBlank { strings.unknownValue }
                val requestedDisplay = selectedExitCountry.takeIf { it.isNotBlank() }?.let {
                    "${CountryFlagHelper.toFlagEmoji(it)} $it"
                } ?: strings.notSelectedValue
                val (verLabel, verColor) = when (torStatus.exitVerificationStatus) {
                    com.cybermux.core.model.TorExitVerificationStatus.VERIFIED_MATCH -> "Exit Country Matched" to cyber.connected
                    com.cybermux.core.model.TorExitVerificationStatus.VERIFIED_DIFFERENT -> "Different Exit Country" to cyber.connecting
                    com.cybermux.core.model.TorExitVerificationStatus.VERIFIED_ANY -> "Tor Exit Verified" to cyber.connected
                    com.cybermux.core.model.TorExitVerificationStatus.FAILED -> "Exit Unconfirmed" to cyber.error
                    com.cybermux.core.model.TorExitVerificationStatus.UNVERIFIED,
                    com.cybermux.core.model.TorExitVerificationStatus.NOT_CHECKED -> "Pending Check" to MaterialTheme.colorScheme.onSurfaceVariant
                }

                GlassCard(accentBorder = verColor.copy(alpha = 0.55f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.torActualExitLabel, style = MaterialTheme.typography.titleSmall)
                        StatusPill(text = verLabel, color = verColor)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate(torStatus.exitIp ?: ""),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cyber.accentPrimary
                    )
                    Text(
                        text = "${strings.torVerifiedExitCountryLabel}: $countryDisplay",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${strings.torRequestedCountryLabel}: $requestedDisplay",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (torStatus.exitIsp.isNotBlank()) {
                        Text(
                            text = "${strings.ispLabel}: ${AppLocaleManager.ltrIsolate(torStatus.exitIsp)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Mode & Local SOCKS5 Proxy Details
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
                if (!vpnModeEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = strings.torProxyWarning,
                        style = MaterialTheme.typography.bodySmall,
                        color = cyber.connecting
                    )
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
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { clipboard.setText(AnnotatedString("socks5h://127.0.0.1:${torStatus.socksPort}")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(CyberIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(AppLocaleManager.ltrIsolate("${strings.copyAction}: socks5h://127.0.0.1:${torStatus.socksPort}"))
                }
            }
        }

        // Optional Upstream Proxy (SOCKS5 / HTTP CONNECT) with enable/disable, fallback switch & real protocol test
        item(key = "tor_upstream_proxy") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.torUpstreamProxyTitle, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (torStatus.usedUpstreamProxy) {
                            StatusPill(text = "Active", color = cyber.connected)
                        }
                        Switch(
                            checked = upstreamProxyEnabled,
                            onCheckedChange = onToggleUpstreamProxyEnabled
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = proxyDraft,
                    onValueChange = { proxyDraft = it.trim() },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(strings.torUpstreamProxyHint, style = MaterialTheme.typography.bodySmall) },
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSaveUpstreamProxy(proxyDraft) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(strings.saveAction, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onTestUpstreamProxy(proxyDraft) },
                        enabled = proxyDraft.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(strings.torTestProxyBtn, maxLines = 1)
                    }
                    if (upstreamProxyUrl.isNotBlank() || proxyDraft.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                proxyDraft = ""
                                onSaveUpstreamProxy("")
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(strings.homeClearLogsBtn, maxLines = 1)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Fallback to Direct Tor if proxy fails",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = upstreamFallbackToDirect,
                        onCheckedChange = onToggleUpstreamFallback
                    )
                }
                upstreamProxyFeedback?.let { fb ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(fb, style = MaterialTheme.typography.labelSmall, color = cyber.accentPrimary)
                }
                torStatus.upstreamFallbackNotice?.let { notice ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(notice, style = MaterialTheme.typography.labelSmall, color = cyber.connecting)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.torUpstreamProxyNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Soft Exit Country Preference (via bundled GeoIP)
        item(key = "tor_exit_country") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.torExitCountryTitle, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (torStatus.geoIpLoaded) {
                        StatusPill(text = "GeoIP", color = cyber.connected)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TOR_EXIT_COUNTRY_OPTIONS.forEach { (code, label) ->
                        val flag = if (code.isNotBlank()) CountryFlagHelper.toFlagEmoji(code) else ""
                        FilterChip(
                            selected = selectedExitCountry.equals(code, ignoreCase = true),
                            onClick = { onSelectExitCountry(code) },
                            label = { Text(if (flag.isNotBlank()) "$flag $label" else label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.torExitCountryNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // AI Service Reachability via Tor SOCKS5
        item(key = "tor_ai_test") {
            GlassCard {
                Text(strings.diagAiSectionTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onTestAiViaTor,
                    enabled = torStatus.isRunning && torStatus.socksReachable && !isTestingTorAi,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(CyberIcons.Sparkle, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isTestingTorAi) strings.pingTestingLabel else strings.torTestAiBtn)
                }
                if (torAiResults.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = cyber.cardBorder)
                    Spacer(modifier = Modifier.height(8.dp))
                    torAiResults.forEachIndexed { idx, res ->
                        val statusColor = when (res.status) {
                            AiProbeStatus.REACHABLE -> cyber.connected
                            AiProbeStatus.CHALLENGED_OR_BLOCKED, AiProbeStatus.TESTING -> cyber.connecting
                            AiProbeStatus.UNTESTED -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> cyber.error
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(res.target.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(
                                    text = AppLocaleManager.ltrIsolate(
                                        buildString {
                                            res.httpStatusCode?.let { append("HTTP $it") }
                                            res.tcpTlsLatencyMs?.let {
                                                if (isNotEmpty()) append(" • ")
                                                append("${it}ms")
                                            }
                                            if (res.diagnosticDetail.isNotBlank()) {
                                                if (isNotEmpty()) append(" • ")
                                                append(res.diagnosticDetail)
                                            }
                                        }.ifBlank { res.status.name }
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(text = res.status.name, color = statusColor)
                        }
                        if (idx < torAiResults.lastIndex) {
                            Spacer(modifier = Modifier.height(6.dp))
                        }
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
