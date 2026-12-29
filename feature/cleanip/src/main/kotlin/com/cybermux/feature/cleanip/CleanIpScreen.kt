package com.cybermux.feature.cleanip

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.EndpointScanMode
import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.NetworkEnvironmentInfo
import com.cybermux.core.model.NetworkTransportType
import com.cybermux.core.model.ScanProgress
import com.cybermux.core.model.ScanSessionSummary
import com.cybermux.core.model.ScannedEndpoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CleanIpScreen(
    scanProgress: ScanProgress,
    ipIntelligence: IpIntelligence,
    networkEnv: NetworkEnvironmentInfo,
    activeIspFingerprint: String,
    allEndpoints: List<ScannedEndpoint>,
    recommendedForIsp: List<ScannedEndpoint>,
    favorites: List<ScannedEndpoint>,
    scanHistory: List<ScanSessionSummary>,
    selectedEndpointAddress: String,
    onStartQuickScan: (EndpointScanMode) -> Unit,
    onStartDeepScan: (EndpointScanMode) -> Unit,
    onStopScan: () -> Unit,
    onToggleFavorite: (ScannedEndpoint) -> Unit,
    onPingEndpoint: (ScannedEndpoint) -> Unit,
    onUseAndConnect: (ScannedEndpoint) -> Unit,
    onUseForPersonalWorker: (ScannedEndpoint) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }
    var selectedScanMode by rememberSaveable { mutableStateOf(EndpointScanMode.COMBINED) }
    var selectedCategoryFilter by rememberSaveable { mutableStateOf<com.cybermux.core.model.ScanResultCategory?>(null) }

    val filteredAllEndpoints = remember(allEndpoints, selectedCategoryFilter) {
        if (selectedCategoryFilter == null) allEndpoints
        else allEndpoints.filter { it.category == selectedCategoryFilter }
    }
    val filteredRecommended = remember(recommendedForIsp, selectedCategoryFilter) {
        if (selectedCategoryFilter == null) recommendedForIsp
        else recommendedForIsp.filter { it.category == selectedCategoryFilter }
    }

    val sections = listOf(
        strings.tabBestEndpoint,
        strings.tabRecommendedIsp,
        strings.tabAllEndpoints,
        strings.tabFavorites,
        strings.tabRecentResults,
        strings.tabScanHistory
    )

    val bestEndpoint = filteredRecommended.firstOrNull()
        ?: filteredAllEndpoints.firstOrNull { it.status == EndpointStatus.VERIFIED }
    val recentResults = filteredAllEndpoints.sortedByDescending { it.lastTestedEpochMs }.take(30)
    val latestTimestamp = scanHistory.firstOrNull()?.completedAtEpochMs
        ?: recentResults.firstOrNull()?.lastTestedEpochMs

    val (netIcon, netLabel) = when (networkEnv.transportType) {
        NetworkTransportType.WIFI -> CyberIcons.Wifi to strings.networkWifiLabel
        NetworkTransportType.CELLULAR -> CyberIcons.SignalCellular to strings.networkCellularLabel
        NetworkTransportType.ETHERNET -> CyberIcons.Hub to strings.networkEthernetLabel
        NetworkTransportType.OTHER -> CyberIcons.Globe to strings.networkWifiLabel
        NetworkTransportType.OFFLINE -> CyberIcons.Globe to strings.networkOfflineLabel
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Header with Back navigation
        item(key = "top_bar") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.scannerTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        strings.scannerSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Network Environment, Scan Mode & Start/Stop Scan Controls
        item(key = "controls") {
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.35f)) {
                val flag = CountryFlagHelper.toFlagEmoji(ipIntelligence.countryCode)
                val countryText = listOfNotNull(
                    flag.takeIf { it.isNotBlank() },
                    ipIntelligence.countryName.takeIf { it.isNotBlank() } ?: ipIntelligence.countryCode.takeIf { it.isNotBlank() }
                ).joinToString(" ")
                val ispDisplay = listOfNotNull(
                    ipIntelligence.isp.takeIf { it.isNotBlank() },
                    ipIntelligence.asn.takeIf { it.isNotBlank() }
                ).joinToString(" • ").ifBlank { activeIspFingerprint }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = cyber.cardSecondary,
                        border = BorderStroke(1.dp, cyber.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(netIcon, contentDescription = null, tint = cyber.accentPrimary, modifier = Modifier.size(14.dp))
                            Text(netLabel, style = MaterialTheme.typography.labelSmall, color = cyber.accentPrimary)
                        }
                    }
                    if (countryText.isNotBlank()) {
                        Text(countryText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${strings.ispLabel}: ${AppLocaleManager.ltrIsolate(ispDisplay)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (latestTimestamp != null && latestTimestamp > 0L) {
                    Text(
                        text = "${strings.lastScanTimeLabel}: ${AppLocaleManager.ltrIsolate(formatTimestamp(latestTimestamp))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                // Scan Mode Selector (WARP UDP / WARP IPv6 / CF Edge TLS / Combined)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        EndpointScanMode.WARP_UDP to strings.scanModeWarp,
                        EndpointScanMode.IPV6_WARP to strings.scanModeIpv6Warp,
                        EndpointScanMode.CLOUDFLARE_EDGE_TLS to strings.scanModeCfEdge,
                        EndpointScanMode.COMBINED to strings.scanModeCombined
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = selectedScanMode == mode,
                            onClick = { selectedScanMode = mode },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.ispAwareNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Categories are strictly separated: Clean IP Candidates (TLS+HTTPS) ≠ WARP-Compatible Endpoints (Noise_IKpsk2 UDP) ≠ WireGuard Servers ≠ Telegram Proxies.",
                    style = MaterialTheme.typography.labelSmall,
                    color = cyber.connecting
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (scanProgress.isScanning) {
                    LinearProgressIndicator(
                        progress = { scanProgress.fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = cyber.accentPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate(
                            "${scanProgress.statusMessage} • ${scanProgress.currentCandidate}"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.connecting
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onStopScan,
                        colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.scanStopBtn, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onStartQuickScan(selectedScanMode) },
                            modifier = Modifier.weight(1.2f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(CyberIcons.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.scanStartBtn, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { onStartDeepScan(selectedScanMode) },
                            modifier = Modifier.weight(0.8f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(strings.scanDeepBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Strict Category Separation Filter Row
        item(key = "category_tabs") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedCategoryFilter == null,
                        onClick = { selectedCategoryFilter = null },
                        label = { Text("All Categories") }
                    )
                }
                items(
                    listOf(
                        com.cybermux.core.model.ScanResultCategory.CLEAN_IP_CANDIDATE,
                        com.cybermux.core.model.ScanResultCategory.WARP_COMPATIBLE_ENDPOINT,
                        com.cybermux.core.model.ScanResultCategory.WIREGUARD_SERVER_ENDPOINT
                    )
                ) { cat ->
                    FilterChip(
                        selected = selectedCategoryFilter == cat,
                        onClick = { selectedCategoryFilter = cat },
                        label = { Text(cat.displayName) }
                    )
                }
            }
        }

        // Best Endpoint Highlight
        if (bestEndpoint != null) {
            item(key = "best_highlight") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = strings.tabBestEndpoint,
                        style = MaterialTheme.typography.titleSmall,
                        color = cyber.connected
                    )
                    EndpointRowCard(
                        endpoint = bestEndpoint,
                        isSelected = bestEndpoint.address == selectedEndpointAddress,
                        onToggleFavorite = { onToggleFavorite(bestEndpoint) },
                        onPing = { onPingEndpoint(bestEndpoint) },
                        onUseAndConnect = { onUseAndConnect(bestEndpoint) },
                        onUseForWorker = { onUseForPersonalWorker(bestEndpoint) }
                    )
                }
            }
        }

        // Section Filter Tabs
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
            0 -> {
                val topList = filteredAllEndpoints
                    .filter { it.status == EndpointStatus.VERIFIED || it.status == EndpointStatus.DEGRADED }
                    .take(25)
                if (topList.isEmpty()) {
                    item(key = "empty_best") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(topList, key = { "top_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onPing = { onPingEndpoint(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) },
                            onUseForWorker = { onUseForPersonalWorker(ep) }
                        )
                    }
                }
            }
            1 -> {
                if (filteredRecommended.isEmpty()) {
                    item(key = "empty_isp") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(filteredRecommended, key = { "isp_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onPing = { onPingEndpoint(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) },
                            onUseForWorker = { onUseForPersonalWorker(ep) }
                        )
                    }
                }
            }
            2 -> {
                if (filteredAllEndpoints.isEmpty()) {
                    item(key = "empty_all") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(filteredAllEndpoints, key = { "all_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onPing = { onPingEndpoint(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) },
                            onUseForWorker = { onUseForPersonalWorker(ep) }
                        )
                    }
                }
            }
            3 -> {
                if (favorites.isEmpty()) {
                    item(key = "empty_fav") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(favorites, key = { "fav_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onPing = { onPingEndpoint(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) },
                            onUseForWorker = { onUseForPersonalWorker(ep) }
                        )
                    }
                }
            }
            4 -> {
                if (recentResults.isEmpty()) {
                    item(key = "empty_recent") { EmptyScannerCard(strings.noEndpointsYet) }
                } else {
                    items(recentResults, key = { "rec_${it.id}" }) { ep ->
                        EndpointRowCard(
                            endpoint = ep,
                            isSelected = ep.address == selectedEndpointAddress,
                            onToggleFavorite = { onToggleFavorite(ep) },
                            onPing = { onPingEndpoint(ep) },
                            onUseAndConnect = { onUseAndConnect(ep) },
                            onUseForWorker = { onUseForPersonalWorker(ep) }
                        )
                    }
                }
            }
            5 -> {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EndpointRowCard(
    endpoint: ScannedEndpoint,
    isSelected: Boolean,
    onToggleFavorite: () -> Unit,
    onPing: () -> Unit,
    onUseAndConnect: () -> Unit,
    onUseForWorker: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val (badgeText, badgeColor) = when (endpoint.status) {
        EndpointStatus.VERIFIED -> strings.badgeVerified to cyber.connected
        EndpointStatus.DEGRADED -> strings.badgeDegraded to cyber.connecting
        EndpointStatus.UNAVAILABLE -> strings.badgeUnavailable to cyber.error
        EndpointStatus.UNTESTED -> strings.badgeUntested to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val isEdgeTls = endpoint.protocol.equals("CF-Edge-TLS", ignoreCase = true) ||
        endpoint.compatibleProtocols.any { it.contains("Worker", ignoreCase = true) }

    GlassCard(
        accentBorder = if (isSelected) cyber.connected else badgeColor.copy(alpha = 0.28f),
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = AppLocaleManager.ltrIsolate(endpoint.address),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = AppLocaleManager.ltrIsolate(
                        buildString {
                            append("${endpoint.category.displayName} • ${endpoint.asn}")
                            if (endpoint.colo.isNotBlank()) append(" • ${endpoint.colo}")
                            append(" • ${endpoint.verificationStage.displayName}")
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StatusPill(text = badgeText, color = badgeColor)
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (endpoint.isFavorite) Icons.Rounded.Star else CyberIcons.StarOutline,
                    contentDescription = strings.tabFavorites,
                    tint = if (endpoint.isFavorite) cyber.connecting else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        if (endpoint.qualityBadges.isNotEmpty()) {
            Spacer(modifier = Modifier.height(5.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                endpoint.qualityBadges.take(4).forEach { badge ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = cyber.cardSecondary,
                        border = BorderStroke(1.dp, cyber.cardBorder)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.accentPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        val metricsLine = buildString {
            append(endpoint.medianLatencyMs?.let { "${it}ms" } ?: "—")
            if (endpoint.tcpConnectMs != null && endpoint.tlsHandshakeMs != null) {
                append(" (TCP ${endpoint.tcpConnectMs} / TLS ${endpoint.tlsHandshakeMs})")
            }
            endpoint.downloadKbps?.takeIf { it > 0 }?.let { append(" • ↓${it}KB/s") }
            append(" • ${strings.packetLossLabel}: ${endpoint.packetLossPercent.toInt()}%")
            append(" • ${strings.qualityScoreLabel}: ${endpoint.qualityScore}")
        }
        Text(
            text = AppLocaleManager.ltrIsolate(metricsLine),
            style = MaterialTheme.typography.labelSmall,
            color = cyber.accentPrimary
        )

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onPing,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(strings.aetherTestBtn, style = MaterialTheme.typography.labelSmall)
            }
            if (isEdgeTls && (endpoint.status == EndpointStatus.VERIFIED || endpoint.status == EndpointStatus.DEGRADED)) {
                Button(
                    onClick = onUseForWorker,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(CyberIcons.Cloud, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.useForWorkerBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            } else if (endpoint.status == EndpointStatus.VERIFIED || endpoint.status == EndpointStatus.DEGRADED) {
                Button(
                    onClick = onUseAndConnect,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(CyberIcons.Bolt, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(strings.connectAction, style = MaterialTheme.typography.labelSmall, maxLines = 1)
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
    GlassCard(contentPadding = PaddingValues(12.dp)) {
        Text(
            text = AppLocaleManager.ltrIsolate(formatTimestamp(session.completedAtEpochMs)),
            style = MaterialTheme.typography.titleSmall,
            color = cyber.accentPrimary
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

private fun formatTimestamp(epochMs: Long): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    return fmt.format(Date(epochMs))
}
