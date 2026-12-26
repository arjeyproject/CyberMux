package com.cybermux.feature.cleanip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.ScanProgress
import com.cybermux.core.model.ScanSessionSummary
import com.cybermux.core.model.ScannedEndpoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CleanIpScreen(
    scanProgress: ScanProgress,
    ipIntelligence: IpIntelligence,
    activeIspFingerprint: String,
    allEndpoints: List<ScannedEndpoint>,
    recommendedForIsp: List<ScannedEndpoint>,
    favorites: List<ScannedEndpoint>,
    scanHistory: List<ScanSessionSummary>,
    selectedEndpointAddress: String,
    onStartQuickScan: () -> Unit,
    onStartDeepScan: () -> Unit,
    onStopScan: () -> Unit,
    onToggleFavorite: (ScannedEndpoint) -> Unit,
    onUseAndConnect: (ScannedEndpoint) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }

    val sections = listOf(
        strings.tabScanEndpoints,
        strings.tabBestEndpoint,
        strings.tabRecommendedIsp,
        strings.tabAllEndpoints,
        strings.tabFavorites,
        strings.tabRecentResults,
        strings.tabScanHistory
    )

    val bestEndpoint = recommendedForIsp.firstOrNull()
        ?: allEndpoints.firstOrNull { it.status == EndpointStatus.VERIFIED }
    val recentResults = allEndpoints.sortedByDescending { it.lastTestedEpochMs }.take(25)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "title") {
            Column {
                Text(strings.scannerTitle, style = MaterialTheme.typography.headlineSmall)
                Text(
                    strings.scannerSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ISP-aware Context & Scan Controls
        item(key = "controls") {
            GlassCard(accentBorder = cyber.accentCyan.copy(alpha = 0.4f)) {
                val ispDisplay = listOfNotNull(
                    ipIntelligence.isp.takeIf { it.isNotBlank() },
                    ipIntelligence.asn.takeIf { it.isNotBlank() },
                    ipIntelligence.countryCode.takeIf { it.isNotBlank() }
                ).joinToString(" • ").ifBlank { activeIspFingerprint }

                Text(
                    text = "${strings.ispLabel}: ${AppLocaleManager.ltrIsolate(ispDisplay)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = cyber.accentCyan
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.ispAwareNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (scanProgress.isScanning) {
                    LinearProgressIndicator(
                        progress = { scanProgress.fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = cyber.accentCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate(
                            "${scanProgress.statusMessage} • ${scanProgress.currentCandidate}"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.connecting
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onStopScan,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.scanStopBtn)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(onClick = onStartQuickScan, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Radar, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.scanQuickBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = onStartDeepScan, modifier = Modifier.weight(1f)) {
                            Text(strings.scanDeepBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // All 7 Clean IP Sections
        item(key = "section_tabs") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sections.indices.toList()) { idx ->
                    FilterChip(
                        selected = selectedSection == idx,
                        onClick = { selectedSection = idx },
                        label = { Text(sections[idx]) }
                    )
                }
            }
        }

        when (selectedSection) {
            0, 1 -> {
                // Scan Endpoints / Best Endpoint view
                if (bestEndpoint != null) {
                    item(key = "best_header") {
                        Text(strings.tabBestEndpoint, style = MaterialTheme.typography.titleMedium, color = cyber.connected)
                    }
                    item(key = "best_card") {
                        EndpointRowCard(
                            endpoint = bestEndpoint,
                            isSelected = bestEndpoint.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(bestEndpoint) },
                            onUseAndConnect = { onUseAndConnect(bestEndpoint) }
                        )
                    }
                }
                val topList = if (selectedSection == 0) {
                    allEndpoints.filter { it.status == EndpointStatus.VERIFIED || it.status == EndpointStatus.DEGRADED }.take(20)
                } else {
                    allEndpoints.filter { it.status == EndpointStatus.VERIFIED }.take(5)
                }
                if (topList.isEmpty()) {
                    item(key = "empty_best") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(topList, key = { "top_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) }
                        )
                    }
                }
            }
            2 -> {
                if (recommendedForIsp.isEmpty()) {
                    item(key = "empty_isp") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(recommendedForIsp, key = { "isp_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) }
                        )
                    }
                }
            }
            3 -> {
                if (allEndpoints.isEmpty()) {
                    item(key = "empty_all") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(allEndpoints, key = { "all_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) }
                        )
                    }
                }
            }
            4 -> {
                if (favorites.isEmpty()) {
                    item(key = "empty_fav") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(favorites, key = { "fav_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) }
                        )
                    }
                }
            }
            5 -> {
                if (recentResults.isEmpty()) {
                    item(key = "empty_recent") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(recentResults, key = { "rec_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) }
                        )
                    }
                }
            }
            6 -> {
                if (scanHistory.isEmpty()) {
                    item(key = "empty_hist") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(scanHistory, key = { it.id }) { session ->
                        ScanSessionCard(session)
                    }
                }
            }
        }
    }
}

@Composable
private fun EndpointRowCard(
    endpoint: ScannedEndpoint,
    isSelected: Boolean,
    onToggleFavorite: () -> Unit,
    onUseAndConnect: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val (badgeText, badgeColor) = when (endpoint.status) {
        EndpointStatus.VERIFIED -> strings.badgeVerified to cyber.connected
        EndpointStatus.DEGRADED -> strings.badgeDegraded to cyber.connecting
        EndpointStatus.UNAVAILABLE -> strings.badgeUnavailable to cyber.error
        EndpointStatus.UNTESTED -> strings.badgeUntested to MaterialTheme.colorScheme.onSurfaceVariant
    }

    GlassCard(
        accentBorder = if (isSelected) cyber.connected else badgeColor.copy(alpha = 0.25f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = AppLocaleManager.ltrIsolate(endpoint.address),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = AppLocaleManager.ltrIsolate(
                        "${endpoint.protocol} • ${endpoint.asn} ${endpoint.isp} • ${endpoint.reputationGrade.name}"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StatusPill(text = badgeText, color = badgeColor)
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (endpoint.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = strings.tabFavorites,
                    tint = if (endpoint.isFavorite) cyber.connecting else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val metricsLine = buildString {
                append("${strings.latencyLabel}: ${endpoint.medianLatencyMs?.let { "${it}ms" } ?: "—"}")
                append("  •  ${strings.packetLossLabel}: ${endpoint.packetLossPercent.toInt()}%")
                append("  •  ${strings.qualityScoreLabel}: ${endpoint.qualityScore}/100")
            }
            Text(
                text = AppLocaleManager.ltrIsolate(metricsLine),
                style = MaterialTheme.typography.labelSmall,
                color = cyber.accentCyan,
                modifier = Modifier.weight(1f)
            )
            if (endpoint.status == EndpointStatus.VERIFIED || endpoint.status == EndpointStatus.DEGRADED) {
                Button(
                    onClick = onUseAndConnect,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.useAndConnectBtn, maxLines = 1)
                }
            }
        }
        endpoint.errorReason?.takeIf { it.isNotBlank() }?.let { reason ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ScanSessionCard(session: ScanSessionSummary) {
    val cyber = LocalCyberColors.current
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    GlassCard {
        Text(
            text = AppLocaleManager.ltrIsolate(fmt.format(Date(session.completedAtEpochMs))),
            style = MaterialTheme.typography.titleSmall,
            color = cyber.accentCyan
        )
        Text(
            text = AppLocaleManager.ltrIsolate(
                "ISP: ${session.ispDisplayName} • Tested: ${session.totalTested} • Verified: ${session.verifiedCount}"
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        session.bestEndpointAddress?.let { best ->
            Text(
                text = AppLocaleManager.ltrIsolate(
                    "Best: $best (${session.bestLatencyMs ?: "—"} ms • score ${session.bestScore ?: 0.0})"
                ),
                style = MaterialTheme.typography.labelMedium,
                color = cyber.connected
            )
        }
    }
}

@Composable
private fun EmptyScannerCard(message: String) {
    GlassCard {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
