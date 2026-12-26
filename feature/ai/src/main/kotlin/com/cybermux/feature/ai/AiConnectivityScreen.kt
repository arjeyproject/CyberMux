package com.cybermux.feature.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AiConnectivityResult
import com.cybermux.core.model.AiProbeStatus
import com.cybermux.core.model.AiServiceTarget

@Composable
fun AiConnectivityScreen(
    results: List<AiConnectivityResult>,
    isTestingAll: Boolean,
    observedPublicIp: String,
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "top_bar") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                }
                Column {
                    Text(strings.aiTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        strings.aiSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "disclaimer") {
            GlassCard(accentBorder = cyber.accentIndigo.copy(alpha = 0.45f)) {
                Text(
                    text = "${strings.publicIpLabel}: ${AppLocaleManager.ltrIsolate(observedPublicIp.ifBlank { strings.unknownValue })}",
                    style = MaterialTheme.typography.titleSmall,
                    color = cyber.accentCyan
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.aiHonestDisclaimer,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (isTestingAll) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Button(
                    onClick = onRunAllTests,
                    enabled = !isTestingAll,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.aiRunAllTestsBtn)
                }
            }
        }

        items(results, key = { it.target.id }) { res ->
            val (pillText, pillColor) = when (res.status) {
                AiProbeStatus.REACHABLE -> "REACHABLE" to cyber.connected
                AiProbeStatus.CHALLENGED_OR_BLOCKED -> "CHALLENGED" to cyber.connecting
                AiProbeStatus.TESTING -> "TESTING…" to cyber.accentCyan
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
                            color = cyber.accentCyan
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
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.aetherTestBtn)
                    }
                    OutlinedButton(
                        onClick = { onOpenService(res.target.openUrl) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.aiOpenServiceBtn)
                    }
                }
            }
        }
    }
}
