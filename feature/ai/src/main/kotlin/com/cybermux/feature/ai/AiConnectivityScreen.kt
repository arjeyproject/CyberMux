package com.cybermux.feature.ai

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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.MetricTile
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AiConnectivityResult
import com.cybermux.core.model.AiProbeStatus
import com.cybermux.core.model.AiServiceTarget
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.NetworkDiagnosticsReport
import com.cybermux.core.model.ReputationGrade

@Composable
fun AiConnectivityScreen(
    ipIntelligence: IpIntelligence,
    diagnosticsReport: NetworkDiagnosticsReport,
    results: List<AiConnectivityResult>,
    isTestingAll: Boolean,
    observedPublicIp: String,
    onRefreshIp: () -> Unit,
    onRunFullDiagnostics: () -> Unit,
    onRunAllTests: () -> Unit,
    onTestSingle: (AiServiceTarget) -> Unit,
    onOpenService: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "top_bar") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.aiTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        strings.aiSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 1. Public IP & Multi-Signal Reputation Intelligence Card
        item(key = "ip_intelligence_card") {
            val flag = CountryFlagHelper.toFlagEmoji(ipIntelligence.countryCode)
            val repColor = when (ipIntelligence.reputationGrade) {
                ReputationGrade.CLEAN_VERIFIED -> cyber.connected
                ReputationGrade.GOOD -> cyber.accentPrimary
                ReputationGrade.CAUTION -> cyber.connecting
                ReputationGrade.POOR -> cyber.error
                ReputationGrade.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.diagIpIntelTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = onRefreshIp, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = strings.refreshIpAction, tint = cyber.accentPrimary, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = AppLocaleManager.ltrIsolate(observedPublicIp.ifBlank { strings.unknownValue }),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = cyber.accentPrimary
                        )
                        Text(
                            text = "$flag ${ipIntelligence.countryName.ifBlank { strings.unknownValue }} • ${ipIntelligence.isp.ifBlank { strings.unknownValue }} ${ipIntelligence.asn}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(
                        text = ipIntelligence.reputationGrade.name.replace('_', ' '),
                        color = repColor
                    )
                }
                if (ipIntelligence.signals.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    ipIntelligence.signals.take(3).forEach { sig ->
                        Text("• $sig", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // 2. Full Network Diagnostics Suite (IPv4/IPv6 Dual-Stack, DNS/DoH Leak, 5-Sample Stability & Jitter)
        item(key = "network_diagnostics_suite") {
            GlassCard(accentBorder = cyber.accentSecondary.copy(alpha = 0.45f)) {
                Text(strings.drawerDiagnostics, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.aiHonestDisclaimer,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (diagnosticsReport.isRunning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Button(
                    onClick = onRunFullDiagnostics,
                    enabled = !diagnosticsReport.isRunning,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(CyberIcons.HeartPulse, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.diagRunFullSuiteBtn, fontWeight = FontWeight.Bold)
                }

                // Dual-Stack Result
                diagnosticsReport.dualStack?.let { ds ->
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = cyber.cardBorder)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(strings.diagDualStackTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = "IPv4",
                            value = if (ds.ipv4Reachable) "${ds.ipv4LatencyMs ?: 0} ms" else "Unavailable",
                            accent = if (ds.ipv4Reachable) cyber.connected else cyber.error,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "IPv6",
                            value = if (ds.ipv6Reachable) "${ds.ipv6LatencyMs ?: 0} ms" else "Unavailable",
                            accent = if (ds.ipv6Reachable) cyber.connected else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (ds.ipv4Address.isNotBlank() || ds.ipv6Address.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = AppLocaleManager.ltrIsolate(
                                listOfNotNull(
                                    ds.ipv4Address.takeIf { it.isNotBlank() }?.let { "v4: $it" },
                                    ds.ipv6Address.takeIf { it.isNotBlank() }?.let { "v6: $it" }
                                ).joinToString(" • ")
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // DNS & DoH Diagnostic Result
                diagnosticsReport.dnsCheck?.let { dns ->
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = cyber.cardBorder)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.diagDnsLeakTitle, style = MaterialTheme.typography.titleSmall)
                        StatusPill(
                            text = if (dns.dohReachable) "DoH OK" else "DoH Fail",
                            color = if (dns.dohReachable) cyber.connected else cyber.error
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate(
                            "System DNS: ${dns.systemDnsLatencyMs?.let { "${it}ms" } ?: "fail"} • DoH: ${dns.dohLatencyMs?.let { "${it}ms" } ?: "fail"}"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.accentPrimary
                    )
                    if (dns.summary.isNotBlank()) {
                        Text(
                            text = dns.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (dns.leakWarning.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "⚠ ${dns.leakWarning}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.connecting
                        )
                    }
                }

                // 5-Sample Connection Stability & Jitter Result
                diagnosticsReport.stability?.let { st ->
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = cyber.cardBorder)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.diagStabilityTitle, style = MaterialTheme.typography.titleSmall)
                        StatusPill(
                            text = st.gradeLabel,
                            color = when (st.gradeLabel) {
                                "Excellent", "Good" -> cyber.connected
                                "Degraded" -> cyber.connecting
                                else -> cyber.error
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = "Median RTT",
                            value = st.medianLatencyMs?.let { "$it ms" } ?: "—",
                            accent = cyber.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "Jitter",
                            value = st.jitterMs?.let { "$it ms" } ?: "—",
                            accent = cyber.connecting,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = strings.packetLossLabel,
                            value = "${st.packetLossPercent.toInt()}%",
                            accent = if (st.packetLossPercent == 0.0) cyber.connected else cyber.error,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 3. AI & HTTPS Service Reachability Section
        item(key = "ai_section_header") {
            GlassCard {
                Text(strings.diagAiSectionTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                if (isTestingAll) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(8.dp))
                }
                OutlinedButton(
                    onClick = onRunAllTests,
                    enabled = !isTestingAll,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(CyberIcons.Sparkle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.aiRunAllTestsBtn)
                }
            }
        }

        items(results, key = { it.target.id }) { res ->
            val (pillText, pillColor) = when (res.status) {
                AiProbeStatus.REACHABLE -> "REACHABLE" to cyber.connected
                AiProbeStatus.CHALLENGED_OR_BLOCKED -> "CHALLENGED" to cyber.connecting
                AiProbeStatus.TESTING -> "TESTING…" to cyber.accentPrimary
                AiProbeStatus.UNTESTED -> strings.badgeUntested to MaterialTheme.colorScheme.onSurfaceVariant
                AiProbeStatus.DNS_FAILED -> "DNS FAIL" to cyber.error
                AiProbeStatus.TLS_FAILED -> "TLS FAIL" to cyber.error
                AiProbeStatus.TIMEOUT -> "TIMEOUT" to cyber.error
                AiProbeStatus.ERROR -> "ERROR" to cyber.error
            }
            GlassCard(accentBorder = pillColor.copy(alpha = 0.35f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(res.target.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            AppLocaleManager.ltrIsolate("${res.target.category} • ${res.target.host}"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(text = pillText, color = pillColor)
                }
                if (res.status != AiProbeStatus.UNTESTED) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val timing = buildString {
                        res.dnsLatencyMs?.let { append("${strings.aiDnsLabel}: ${it}ms  ") }
                        res.tcpTlsLatencyMs?.let { append("${strings.aiHttpsLabel}: ${it}ms  ") }
                        res.httpStatusCode?.let { append("HTTP $it") }
                    }
                    if (timing.isNotBlank()) {
                        Text(
                            text = AppLocaleManager.ltrIsolate(timing),
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.accentPrimary
                        )
                    }
                    if (res.diagnosticDetail.isNotBlank()) {
                        Text(
                            text = res.diagnosticDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onTestSingle(res.target) },
                        enabled = res.status != AiProbeStatus.TESTING,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.aetherTestBtn)
                    }
                    OutlinedButton(
                        onClick = { onOpenService(res.target.openUrl) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(CyberIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.aiOpenServiceBtn)
                    }
                }
            }
        }
    }
}
