package com.cybermux.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberExtendedColors
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.CyberMuxLogoMark
import com.cybermux.core.designsystem.CyberMuxWordmark
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.CyberStrings
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.ConnectionMode
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.EngineAvailabilityStatus
import com.cybermux.core.model.EngineDescriptor
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.model.WarpTransportMode

internal data class TopNavChipItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val selected: Boolean,
    val onClick: () -> Unit
)

/**
 * 1. Top Navigation: MuxVpn brand bar + ONE compact horizontal scrollable navigation row.
 * Zero multi-row navigation cards and zero duplicated navigation shortcuts.
 */
@Composable
internal fun HomeTopHeaderAndSingleRowNav(
    onOpenDrawer: () -> Unit,
    onNavigateProfiles: () -> Unit,
    onNavigateCleanIp: () -> Unit,
    onNavigateCloudflare: () -> Unit,
    onNavigateTelegram: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateAbout: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onOpenDrawer,
                    modifier = Modifier.testTag("home_drawer_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = strings.drawerMenuDesc,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(24.dp)
                    )
                }
                CyberMuxLogoMark(size = 28.dp)
                CyberMuxWordmark()
            }
            IconButton(
                onClick = onNavigateSettings,
                modifier = Modifier.testTag("home_top_settings_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = strings.navSettings,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        val navItems = listOf(
            TopNavChipItem("home", strings.navHome, Icons.Rounded.Home, selected = true, onClick = {}),
            TopNavChipItem("profiles", strings.navProfiles, CyberIcons.Profiles, selected = false, onClick = onNavigateProfiles),
            TopNavChipItem("cleanip", strings.navCleanIp, CyberIcons.Radar, selected = false, onClick = onNavigateCleanIp),
            TopNavChipItem("worker", strings.navCloudflare, CyberIcons.Cloud, selected = false, onClick = onNavigateCloudflare),
            TopNavChipItem("telegram", strings.homeNavTelegram, CyberIcons.TelegramPlane, selected = false, onClick = onNavigateTelegram),
            TopNavChipItem("settings", strings.navSettings, Icons.Rounded.Settings, selected = false, onClick = onNavigateSettings),
            TopNavChipItem("about", strings.navAbout, Icons.Rounded.Info, selected = false, onClick = onNavigateAbout)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("home_single_row_nav"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            navItems.forEach { item ->
                val bg = if (item.selected) {
                    cyber.accentPrimary
                } else {
                    cyber.cardSurface
                }
                val fg = if (item.selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                val border = if (item.selected) cyber.accentPrimary else cyber.cardBorder

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = bg,
                    border = BorderStroke(1.dp, border),
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = item.onClick)
                        .testTag("home_nav_${item.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Medium,
                            color = fg,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 3. Real Public IP Card placed directly below the Connect button:
 * Displays genuine public IPv4 & IPv6 egress independently, verified country flag/location,
 * optional Previous -> New transition badge, and a refresh action.
 */
@Composable
internal fun PublicIpDisplayCard(
    tunnelState: TunnelState,
    ipIntelligence: IpIntelligence,
    isRefreshingIp: Boolean,
    onRefreshIp: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val connected = tunnelState as? TunnelState.Connected

    val primaryIp = connected?.exitIp?.takeIf { it.isNotBlank() }
        ?: ipIntelligence.ipv4.takeIf { it.isNotBlank() }
        ?: ipIntelligence.ip.takeIf { it.isNotBlank() }
        ?: strings.unknownValue
    val ipv6Display = ipIntelligence.ipv6.takeIf { it.isNotBlank() && it != primaryIp }.orEmpty()
    val flag = CountryFlagHelper.toFlagEmoji(ipIntelligence.countryCode)
    val locationLabel = buildString {
        if (flag.isNotBlank()) append("$flag ")
        val place = listOf(ipIntelligence.city, ipIntelligence.countryName.ifBlank { ipIntelligence.countryCode })
            .filter { it.isNotBlank() }
            .joinToString(", ")
        append(place.ifBlank { strings.unknownValue })
    }
    val previousIp = ipIntelligence.previousIp.takeIf { it.isNotBlank() && it != primaryIp }.orEmpty()

    GlassCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier.testTag("home_public_ip_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = CyberIcons.Globe,
                        contentDescription = null,
                        tint = if (connected != null) cyber.connected else cyber.accentPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = AppLocaleManager.ltrIsolate(primaryIp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = locationLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (ipv6Display.isNotBlank()) {
                    Text(
                        text = AppLocaleManager.ltrIsolate("IPv6: $ipv6Display"),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (previousIp.isNotBlank() && connected != null) {
                    Text(
                        text = "${strings.homePreviousIpLabel}: ${AppLocaleManager.ltrIsolate(previousIp)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.connected,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onRefreshIp,
                enabled = !isRefreshingIp,
                modifier = Modifier.testTag("home_refresh_ip_btn")
            ) {
                if (isRefreshingIp) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = cyber.accentPrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = strings.refreshIpAction,
                        tint = cyber.accentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * 4. Single Compact 4-Metric Network Statistics Panel:
 * Download speed, Upload speed, Ping/latency (tappable to test ping), and Connection duration.
 * Clearly distinguishes unavailable ("—") from 0 B/s.
 */
@Composable
internal fun NetworkStatsCard(
    tunnelState: TunnelState,
    pingResult: PingTestResult,
    durationStr: String?,
    onTestPing: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val connected = tunnelState as? TunnelState.Connected

    val latencyMs = pingResult.latencyMs ?: connected?.metrics?.latencyMs
    val pingText = when {
        pingResult.status == PingTestStatus.TESTING -> "…"
        latencyMs != null -> AppLocaleManager.ltrIsolate("$latencyMs ms")
        else -> "N/A"
    }
    val pingColor = when {
        pingResult.status == PingTestStatus.TESTING -> cyber.connecting
        latencyMs != null -> latencyColor(latencyMs, cyber)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val downloadText = when {
        connected == null -> "N/A"
        connected.metrics.downloadBytesPerSec > 0L -> AppLocaleManager.ltrIsolate(formatRate(connected.metrics.downloadBytesPerSec))
        (connected.metrics.measuredDownloadKbps ?: 0) > 0 -> AppLocaleManager.ltrIsolate("${connected.metrics.measuredDownloadKbps} KB/s")
        else -> AppLocaleManager.ltrIsolate("0 B/s")
    }
    val uploadText = when {
        connected == null -> "N/A"
        connected.metrics.uploadBytesPerSec > 0L -> AppLocaleManager.ltrIsolate(formatRate(connected.metrics.uploadBytesPerSec))
        (connected.metrics.measuredUploadKbps ?: 0) > 0 -> AppLocaleManager.ltrIsolate("${connected.metrics.measuredUploadKbps} KB/s")
        else -> AppLocaleManager.ltrIsolate("0 B/s")
    }
    val durationText = durationStr?.let { AppLocaleManager.ltrIsolate(it) } ?: "N/A"

    GlassCard(
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
        modifier = Modifier.testTag("home_network_stats_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatTile(
                label = strings.downloadLabel,
                value = downloadText,
                valueColor = if (connected != null) cyber.connected else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            VerticalStatDivider(cyber.cardBorder)
            StatTile(
                label = strings.uploadLabel,
                value = uploadText,
                valueColor = if (connected != null) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            VerticalStatDivider(cyber.cardBorder)
            StatTile(
                label = strings.latencyLabel,
                value = pingText,
                valueColor = pingColor,
                onClick = if (pingResult.status != PingTestStatus.TESTING) onTestPing else null,
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_ping_stat_tile")
            )
            VerticalStatDivider(cyber.cardBorder)
            StatTile(
                label = strings.durationLabel,
                value = durationText,
                valueColor = if (connected != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VerticalStatDivider(color: Color) {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(color)
    )
}

/**
 * 5. VPN Mode vs Proxy-only Mode Selector with an expandable Info icon & beginner explanation.
 */
@Composable
internal fun ConnectionModeSelector(
    mode: ConnectionMode,
    locked: Boolean,
    activeSocksPort: Int?,
    onSelectMode: (ConnectionMode) -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    var showModeInfo by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cyber.cardSurface,
                border = BorderStroke(1.dp, cyber.cardBorder),
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (locked) 0.65f else 1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SegmentedOptionButton(
                        label = strings.homeModeVpn,
                        icon = CyberIcons.Shield,
                        selected = mode == ConnectionMode.VPN,
                        enabled = !locked,
                        onClick = { onSelectMode(ConnectionMode.VPN) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_mode_vpn_btn")
                    )
                    SegmentedOptionButton(
                        label = strings.homeModeProxyOnly,
                        icon = CyberIcons.Hub,
                        selected = mode == ConnectionMode.PROXY_ONLY,
                        enabled = !locked,
                        onClick = { onSelectMode(ConnectionMode.PROXY_ONLY) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_mode_proxy_btn")
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (showModeInfo) cyber.accentPrimary.copy(alpha = 0.16f) else cyber.cardSurface,
                border = BorderStroke(1.dp, if (showModeInfo) cyber.accentPrimary else cyber.cardBorder),
                modifier = Modifier.size(48.dp)
            ) {
                IconButton(
                    onClick = { showModeInfo = !showModeInfo },
                    modifier = Modifier.testTag("home_mode_info_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = strings.homeModeInfoTitle,
                        tint = if (showModeInfo) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (mode == ConnectionMode.PROXY_ONLY && activeSocksPort != null) {
            Text(
                text = AppLocaleManager.ltrIsolate("SOCKS5 • 127.0.0.1:$activeSocksPort"),
                style = MaterialTheme.typography.labelSmall,
                color = cyber.connecting,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        AnimatedVisibility(
            visible = showModeInfo,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cyber.cardSecondary,
                border = BorderStroke(1.dp, cyber.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = strings.homeModeVpnExplain,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HorizontalDivider(color = cyber.cardBorder)
                    Text(
                        text = strings.homeModeProxyExplain,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun SegmentedOptionButton(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cyber = LocalCyberColors.current
    val bg by animateColorAsState(
        targetValue = if (selected) cyber.accentPrimary else Color.Transparent,
        animationSpec = tween(180),
        label = "segBg"
    )
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(11.dp),
        color = bg,
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 6. Clean Vertical Expandable Engine List + Multi-Hop Chain Mode:
 * Lists ONLY genuinely integrated engines powered by [EngineRegistry], each with Icon, Name,
 * real availability badge, and an Expand/Collapse chevron revealing ONLY that engine's relevant
 * beginner-friendly settings inline (advanced details remain collapsed/in dedicated screens).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActiveEngineSelectionPanel(
    preferences: AppPreferences,
    connectedEngine: VpnEngineType?,
    locked: Boolean,
    engineDescriptors: List<EngineDescriptor> = emptyList(),
    activePersonalWorker: PersonalWorkerConfig?,
    activeSingBoxProfile: ProxyProfile?,
    singBoxProfileCount: Int,
    rememberedWinnerLabel: String?,
    onSelectEngine: (VpnEngineType) -> Unit,
    onSelectAetherMode: (AetherProtocolMode) -> Unit = {},
    onSelectWarpTransportMode: (WarpTransportMode) -> Unit = {},
    onSelectTorCountry: (String) -> Unit = {},
    onRediscover: () -> Unit = {},
    onNavigateCleanIp: () -> Unit = {},
    onToggleChainMode: (Boolean) -> Unit = {},
    onSelectChainPair: (hop1: VpnEngineType, hop2: VpnEngineType) -> Unit = { _, _ -> },
    onOpenEngineConfig: (VpnEngineType) -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    var expandedEngine by rememberSaveable { mutableStateOf<VpnEngineType?>(null) }
    var chainExpanded by rememberSaveable { mutableStateOf(preferences.chainEnabled) }
    val descriptorByType = engineDescriptors.associateBy { it.engineType }

    data class EngineRowSpec(
        val type: VpnEngineType,
        val name: String,
        val subtitle: String,
        val icon: ImageVector,
        val badgeText: String,
        val badgeColor: Color,
        val registryNote: String
    )

    fun badgeFromRegistry(
        type: VpnEngineType,
        fallbackText: String,
        fallbackColor: Color
    ): Pair<String, Color> {
        if (connectedEngine == type && !preferences.chainEnabled) return strings.statusConnected to cyber.connected
        val desc = descriptorByType[type] ?: return fallbackText to fallbackColor
        if (desc.isConnected && !preferences.chainEnabled) return strings.statusConnected to cyber.connected
        return when (desc.availability) {
            EngineAvailabilityStatus.READY -> strings.engineReadyBadge to cyber.accentPrimary
            EngineAvailabilityStatus.NEEDS_CONFIGURATION -> strings.homeEngineNeedsSetupBadge to cyber.connecting
            EngineAvailabilityStatus.BLOCKED_BY_PROVIDER -> "Provider Pending" to cyber.connecting
            EngineAvailabilityStatus.NATIVE_LIB_MISSING,
            EngineAvailabilityStatus.UNSUPPORTED -> strings.badgeUnavailable to cyber.error
        }
    }

    val engines = listOf(
        EngineRowSpec(
            type = VpnEngineType.AUTO_BEST,
            name = strings.engineAutoBest,
            subtitle = rememberedWinnerLabel?.let { "${strings.homeSmartMemoryBadge}: $it" } ?: strings.engineAutoBestSub,
            icon = CyberIcons.Bolt,
            badgeText = badgeFromRegistry(VpnEngineType.AUTO_BEST, strings.engineReadyBadge, cyber.accentPrimary).first,
            badgeColor = badgeFromRegistry(VpnEngineType.AUTO_BEST, strings.engineReadyBadge, cyber.accentPrimary).second,
            registryNote = descriptorByType[VpnEngineType.AUTO_BEST]?.diagnosticsSummary.orEmpty()
        ),
        EngineRowSpec(
            type = VpnEngineType.WARP_WIREGUARD,
            name = strings.engineWarpWireGuard,
            subtitle = "${preferences.warpTransportMode.displayName} • ${preferences.selectedEndpointAddress.ifBlank { strings.notSelectedValue }}",
            icon = CyberIcons.Shield,
            badgeText = badgeFromRegistry(VpnEngineType.WARP_WIREGUARD, strings.engineReadyBadge, cyber.accentPrimary).first,
            badgeColor = badgeFromRegistry(VpnEngineType.WARP_WIREGUARD, strings.engineReadyBadge, cyber.accentPrimary).second,
            registryNote = descriptorByType[VpnEngineType.WARP_WIREGUARD]?.diagnosticsSummary.orEmpty()
        ),
        EngineRowSpec(
            type = VpnEngineType.AETHER_MASQUE,
            name = strings.engineAetherMasque,
            subtitle = "${preferences.selectedAetherMode.displayName} • ${strings.engineAetherSub}",
            icon = CyberIcons.Hub,
            badgeText = badgeFromRegistry(VpnEngineType.AETHER_MASQUE, strings.engineReadyBadge, cyber.accentPrimary).first,
            badgeColor = badgeFromRegistry(VpnEngineType.AETHER_MASQUE, strings.engineReadyBadge, cyber.accentPrimary).second,
            registryNote = descriptorByType[VpnEngineType.AETHER_MASQUE]?.diagnosticsSummary.orEmpty()
        ),
        EngineRowSpec(
            type = VpnEngineType.PERSONAL_WORKER,
            name = strings.enginePersonalWorker,
            subtitle = activePersonalWorker?.displayName ?: strings.enginePersonalWorkerSub,
            icon = CyberIcons.Cloud,
            badgeText = badgeFromRegistry(
                VpnEngineType.PERSONAL_WORKER,
                if (activePersonalWorker != null) strings.engineReadyBadge else strings.homeEngineNeedsSetupBadge,
                if (activePersonalWorker != null) cyber.accentPrimary else cyber.connecting
            ).first,
            badgeColor = badgeFromRegistry(
                VpnEngineType.PERSONAL_WORKER,
                if (activePersonalWorker != null) strings.engineReadyBadge else strings.homeEngineNeedsSetupBadge,
                if (activePersonalWorker != null) cyber.accentPrimary else cyber.connecting
            ).second,
            registryNote = descriptorByType[VpnEngineType.PERSONAL_WORKER]?.diagnosticsSummary.orEmpty()
        ),
        EngineRowSpec(
            type = VpnEngineType.SING_BOX,
            name = strings.engineSingBox,
            subtitle = activeSingBoxProfile?.let { "${it.name} (${it.protocol.name})" } ?: strings.engineSingBoxSub,
            icon = CyberIcons.Layers,
            badgeText = badgeFromRegistry(
                VpnEngineType.SING_BOX,
                if (singBoxProfileCount > 0) "$singBoxProfileCount" else strings.engineNeedsProfileBadge,
                if (singBoxProfileCount > 0) cyber.accentPrimary else cyber.connecting
            ).first,
            badgeColor = badgeFromRegistry(
                VpnEngineType.SING_BOX,
                if (singBoxProfileCount > 0) "$singBoxProfileCount" else strings.engineNeedsProfileBadge,
                if (singBoxProfileCount > 0) cyber.accentPrimary else cyber.connecting
            ).second,
            registryNote = descriptorByType[VpnEngineType.SING_BOX]?.diagnosticsSummary.orEmpty()
        ),
        EngineRowSpec(
            type = VpnEngineType.TOR,
            name = strings.engineTor,
            subtitle = preferences.torExitCountryCode.takeIf { it.isNotBlank() }?.let {
                "Exit pref: ${CountryFlagHelper.toFlagEmoji(it)} $it • ${strings.engineTorSub}"
            } ?: strings.engineTorSub,
            icon = CyberIcons.Globe,
            badgeText = badgeFromRegistry(VpnEngineType.TOR, strings.engineReadyBadge, cyber.accentPrimary).first,
            badgeColor = badgeFromRegistry(VpnEngineType.TOR, strings.engineReadyBadge, cyber.accentPrimary).second,
            registryNote = descriptorByType[VpnEngineType.TOR]?.diagnosticsSummary.orEmpty()
        ),
        EngineRowSpec(
            type = VpnEngineType.PSIPHON,
            name = strings.enginePsiphon,
            subtitle = "${preferences.psiphonTransportStrategy.displayName} • ${preferences.psiphonEgressRegion.ifBlank { "Auto" }}",
            icon = CyberIcons.Shield,
            badgeText = badgeFromRegistry(VpnEngineType.PSIPHON, "Provider Pending", cyber.connecting).first,
            badgeColor = badgeFromRegistry(VpnEngineType.PSIPHON, "Provider Pending", cyber.connecting).second,
            registryNote = descriptorByType[VpnEngineType.PSIPHON]?.diagnosticsSummary.orEmpty()
        )
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.homeEnginesSectionTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (locked) {
                Text(
                    text = strings.homeDisconnectToChange,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        engines.forEach { spec ->
            val selected = !preferences.chainEnabled && preferences.selectedEngine == spec.type
            val running = !preferences.chainEnabled && connectedEngine == spec.type
            val isExpanded = expandedEngine == spec.type
            val border = when {
                running -> cyber.connected
                selected -> cyber.accentPrimary
                else -> cyber.cardBorder
            }
            val bg = if (selected) {
                cyber.accentPrimary.copy(alpha = if (cyber.isDark) 0.14f else 0.11f)
            } else {
                cyber.cardSurface
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = bg,
                border = BorderStroke(if (selected || running) 1.5.dp else 1.dp, border),
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (locked && !selected && !running) 0.65f else 1f)
                    .clip(RoundedCornerShape(14.dp))
                    .testTag("home_engine_card_${spec.type.name.lowercase()}")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !locked) { onSelectEngine(spec.type) }
                            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = (if (running) cyber.connected else if (selected) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                                .copy(alpha = 0.14f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = spec.icon,
                                    contentDescription = null,
                                    tint = if (running) cyber.connected else if (selected) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = spec.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = spec.badgeColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = spec.badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = spec.badgeColor,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = spec.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = { expandedEngine = if (isExpanded) null else spec.type },
                            modifier = Modifier.testTag("home_engine_cfg_${spec.type.name.lowercase()}")
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "${strings.homeConfigureAction} ${spec.name}",
                                tint = if (selected || isExpanded) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(color = cyber.cardBorder)
                            if (spec.registryNote.isNotBlank()) {
                                Text(
                                    text = spec.registryNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            when (spec.type) {
                                VpnEngineType.AUTO_BEST -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = onRediscover,
                                            enabled = !locked,
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Rediscover", style = MaterialTheme.typography.labelSmall)
                                        }
                                        OutlinedButton(
                                            onClick = { onOpenEngineConfig(spec.type) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Protocol Options", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                VpnEngineType.WARP_WIREGUARD -> {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        WarpTransportMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = preferences.warpTransportMode == mode,
                                                onClick = { if (!locked) onSelectWarpTransportMode(mode) },
                                                label = { Text(mode.displayName, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = onNavigateCleanIp,
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Scan Clean IP", style = MaterialTheme.typography.labelSmall)
                                        }
                                        OutlinedButton(
                                            onClick = { onOpenEngineConfig(spec.type) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("WireGuard & WARP", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                VpnEngineType.AETHER_MASQUE -> {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        AetherProtocolMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = preferences.selectedAetherMode == mode,
                                                onClick = { if (!locked) onSelectAetherMode(mode) },
                                                label = { Text(mode.displayName, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenEngineConfig(spec.type) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Open Aether Settings", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                VpnEngineType.TOR -> {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("" to "Auto", "US" to "US", "DE" to "DE", "NL" to "NL", "CH" to "CH").forEach { (cc, lbl) ->
                                            val flag = if (cc.isNotBlank()) "${CountryFlagHelper.toFlagEmoji(cc)} " else ""
                                            FilterChip(
                                                selected = preferences.torExitCountryCode.equals(cc, ignoreCase = true),
                                                onClick = { if (!locked) onSelectTorCountry(cc) },
                                                label = { Text("$flag$lbl", style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenEngineConfig(spec.type) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Tor Upstream Proxy & Circuits", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                else -> {
                                    OutlinedButton(
                                        onClick = { onOpenEngineConfig(spec.type) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("${strings.homeConfigureAction} ${spec.name}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Coordinated Multi-Hop Engine Chain Mode Card (single Android VpnService owner)
        val chainBorder = if (preferences.chainEnabled) cyber.accentPrimary else cyber.cardBorder
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (preferences.chainEnabled) cyber.accentPrimary.copy(alpha = if (cyber.isDark) 0.14f else 0.11f) else cyber.cardSurface,
            border = BorderStroke(if (preferences.chainEnabled) 1.5.dp else 1.dp, chainBorder),
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (locked && !preferences.chainEnabled) 0.65f else 1f)
                .clip(RoundedCornerShape(14.dp))
                .testTag("home_engine_chain_card")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { chainExpanded = !chainExpanded }
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = (if (preferences.chainEnabled) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.14f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = CyberIcons.Hub,
                                contentDescription = null,
                                tint = if (preferences.chainEnabled) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Multi-Hop Chain Mode",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (preferences.chainEnabled) FontWeight.Bold else FontWeight.SemiBold
                        )
                        Text(
                            text = "${engineLabel(preferences.chainHop1, strings)} → ${engineLabel(preferences.chainHop2, strings)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = preferences.chainEnabled,
                        enabled = !locked,
                        onCheckedChange = { enabled ->
                            onToggleChainMode(enabled)
                            if (enabled) chainExpanded = true
                        }
                    )
                }

                AnimatedVisibility(visible = chainExpanded) {
                    val verifiedPairs = listOf(
                        VpnEngineType.WARP_WIREGUARD to VpnEngineType.TOR,
                        VpnEngineType.AETHER_MASQUE to VpnEngineType.TOR,
                        VpnEngineType.WARP_WIREGUARD to VpnEngineType.PERSONAL_WORKER,
                        VpnEngineType.WARP_WIREGUARD to VpnEngineType.SING_BOX,
                        VpnEngineType.WARP_WIREGUARD to VpnEngineType.PSIPHON,
                        VpnEngineType.PERSONAL_WORKER to VpnEngineType.TOR,
                        VpnEngineType.SING_BOX to VpnEngineType.TOR,
                        VpnEngineType.PSIPHON to VpnEngineType.TOR
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HorizontalDivider(color = cyber.cardBorder)
                        Text(
                            text = "Verified two-hop chains under one VpnService (Hop 2 routes strictly over Hop 1's local SOCKS5; incompatible chains like Psiphon→WARP or Psiphon→Psiphon are blocked).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            verifiedPairs.forEach { (h1, h2) ->
                                val isSel = preferences.chainHop1 == h1 && preferences.chainHop2 == h2
                                FilterChip(
                                    selected = isSel,
                                    onClick = {
                                        if (!locked) {
                                            onSelectChainPair(h1, h2)
                                            if (!preferences.chainEnabled) onToggleChainMode(true)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = "${shortEngineTag(h1)} → ${shortEngineTag(h2)}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun shortEngineTag(engine: VpnEngineType): String = when (engine) {
    VpnEngineType.WARP_WIREGUARD -> "WARP"
    VpnEngineType.AETHER_MASQUE -> "Aether"
    VpnEngineType.TOR -> "Tor"
    VpnEngineType.PSIPHON -> "Psiphon"
    VpnEngineType.PERSONAL_WORKER -> "Worker"
    VpnEngineType.SING_BOX -> "sing-box"
    VpnEngineType.AUTO_BEST -> "Auto"
}

/**
 * 7. Collapsed-by-Default Live Execution Logs Panel with timestamped secret-redacted entries,
 * Copy, and Clear actions.
 */
@Composable
internal fun LiveExecutionLogsPanel(
    logs: List<String>,
    onClearLogs: () -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val clipboard = LocalClipboardManager.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val recent = logs.takeLast(14).reversed()

    GlassCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier.testTag("home_activity_logs_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 2.dp)
                .testTag("home_logs_toggle_row"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = strings.homeLiveLogsTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (logs.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = cyber.accentPrimary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${logs.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.accentPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (expanded && logs.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(logs.joinToString("\n")))
                        },
                        modifier = Modifier.testTag("home_copy_logs_btn")
                    ) {
                        Icon(
                            imageVector = CyberIcons.Copy,
                            contentDescription = strings.homeCopyLogsBtn,
                            tint = cyber.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClearLogs,
                        modifier = Modifier.testTag("home_clear_logs_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = strings.homeClearLogsBtn,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                HorizontalDivider(color = cyber.cardBorder)
                Spacer(modifier = Modifier.height(4.dp))
                if (recent.isEmpty()) {
                    Text(
                        text = strings.homeActivityEmpty,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    recent.forEach { entry ->
                        val isErr = entry.contains("fail", ignoreCase = true) ||
                            entry.contains("error", ignoreCase = true)
                        val isOk = entry.contains("connected successfully", ignoreCase = true) ||
                            entry.contains("verified", ignoreCase = true)
                        val color = when {
                            isErr -> cyber.error
                            isOk -> cyber.connected
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = AppLocaleManager.ltrIsolate(entry),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = color,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

internal fun engineLabel(engine: VpnEngineType, strings: CyberStrings): String = when (engine) {
    VpnEngineType.AUTO_BEST -> strings.engineAutoBest
    VpnEngineType.WARP_WIREGUARD -> strings.engineWarpWireGuard
    VpnEngineType.AETHER_MASQUE -> strings.engineAetherMasque
    VpnEngineType.PERSONAL_WORKER -> strings.enginePersonalWorker
    VpnEngineType.SING_BOX -> strings.engineSingBox
    VpnEngineType.TOR -> strings.engineTor
    VpnEngineType.PSIPHON -> strings.enginePsiphon
}

internal fun latencyColor(ms: Int, cyber: CyberExtendedColors): Color = when {
    ms <= 120 -> cyber.connected
    ms <= 260 -> cyber.connecting
    else -> cyber.error
}

internal fun formatRate(bytesPerSec: Long): String = when {
    bytesPerSec >= 1_048_576L -> "%.1f MB/s".format(bytesPerSec / 1_048_576.0)
    bytesPerSec >= 1024L -> "%.1f KB/s".format(bytesPerSec / 1024.0)
    else -> "$bytesPerSec B/s"
}

internal fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
