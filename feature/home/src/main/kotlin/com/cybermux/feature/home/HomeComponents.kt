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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.ConnectionMode
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType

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
 * 6. Clean Active Engine Selection Panel:
 * Lists ONLY genuinely integrated and operational engines with icon, real availability status,
 * short description, selection indicator, and direct Configure button opening that engine's screen.
 */
@Composable
internal fun ActiveEngineSelectionPanel(
    preferences: AppPreferences,
    connectedEngine: VpnEngineType?,
    locked: Boolean,
    activePersonalWorker: PersonalWorkerConfig?,
    activeSingBoxProfile: ProxyProfile?,
    singBoxProfileCount: Int,
    rememberedWinnerLabel: String?,
    onSelectEngine: (VpnEngineType) -> Unit,
    onOpenEngineConfig: (VpnEngineType) -> Unit
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    data class EngineRowSpec(
        val type: VpnEngineType,
        val name: String,
        val subtitle: String,
        val icon: ImageVector,
        val badgeText: String,
        val badgeColor: Color
    )

    val engines = listOf(
        EngineRowSpec(
            type = VpnEngineType.AUTO_BEST,
            name = strings.engineAutoBest,
            subtitle = rememberedWinnerLabel?.let { "${strings.homeSmartMemoryBadge}: $it" } ?: strings.engineAutoBestSub,
            icon = CyberIcons.Bolt,
            badgeText = if (connectedEngine == VpnEngineType.AUTO_BEST) strings.statusConnected else strings.engineReadyBadge,
            badgeColor = if (connectedEngine == VpnEngineType.AUTO_BEST) cyber.connected else cyber.accentPrimary
        ),
        EngineRowSpec(
            type = VpnEngineType.SING_BOX,
            name = strings.engineSingBox,
            subtitle = activeSingBoxProfile?.let { "${it.name} (${it.protocol.name})" } ?: strings.engineSingBoxSub,
            icon = CyberIcons.Layers,
            badgeText = when {
                connectedEngine == VpnEngineType.SING_BOX -> strings.statusConnected
                singBoxProfileCount > 0 -> "$singBoxProfileCount"
                else -> strings.engineNeedsProfileBadge
            },
            badgeColor = when {
                connectedEngine == VpnEngineType.SING_BOX -> cyber.connected
                singBoxProfileCount > 0 -> cyber.accentPrimary
                else -> cyber.connecting
            }
        ),
        EngineRowSpec(
            type = VpnEngineType.AETHER_MASQUE,
            name = strings.engineAetherMasque,
            subtitle = "${preferences.selectedAetherMode.displayName} • ${strings.engineAetherSub}",
            icon = CyberIcons.Hub,
            badgeText = if (connectedEngine == VpnEngineType.AETHER_MASQUE) strings.statusConnected else strings.engineReadyBadge,
            badgeColor = if (connectedEngine == VpnEngineType.AETHER_MASQUE) cyber.connected else cyber.accentPrimary
        ),
        EngineRowSpec(
            type = VpnEngineType.WARP_WIREGUARD,
            name = strings.engineWarpWireGuard,
            subtitle = "${preferences.warpTransportMode.displayName} • ${preferences.selectedEndpointAddress.ifBlank { strings.notSelectedValue }}",
            icon = CyberIcons.Shield,
            badgeText = if (connectedEngine == VpnEngineType.WARP_WIREGUARD) strings.statusConnected else strings.engineReadyBadge,
            badgeColor = if (connectedEngine == VpnEngineType.WARP_WIREGUARD) cyber.connected else cyber.accentPrimary
        ),
        EngineRowSpec(
            type = VpnEngineType.PERSONAL_WORKER,
            name = strings.enginePersonalWorker,
            subtitle = activePersonalWorker?.displayName ?: strings.enginePersonalWorkerSub,
            icon = CyberIcons.Cloud,
            badgeText = when {
                connectedEngine == VpnEngineType.PERSONAL_WORKER -> strings.statusConnected
                activePersonalWorker != null -> strings.engineReadyBadge
                else -> strings.homeEngineNeedsSetupBadge
            },
            badgeColor = when {
                connectedEngine == VpnEngineType.PERSONAL_WORKER -> cyber.connected
                activePersonalWorker != null -> cyber.accentPrimary
                else -> cyber.connecting
            }
        ),
        EngineRowSpec(
            type = VpnEngineType.PSIPHON,
            name = strings.enginePsiphon,
            subtitle = "${preferences.psiphonTransportStrategy.displayName} • ${preferences.psiphonEgressRegion.ifBlank { strings.notSelectedValue }}",
            icon = CyberIcons.Shield,
            badgeText = when {
                connectedEngine == VpnEngineType.PSIPHON -> strings.statusConnected
                preferences.psiphonSponsorId.isNotBlank() -> strings.engineReadyBadge
                else -> strings.psiphonSponsorMissingBadge
            },
            badgeColor = when {
                connectedEngine == VpnEngineType.PSIPHON -> cyber.connected
                preferences.psiphonSponsorId.isNotBlank() -> cyber.accentPrimary
                else -> cyber.connecting
            }
        ),
        EngineRowSpec(
            type = VpnEngineType.TOR,
            name = strings.engineTor,
            subtitle = strings.engineTorSub,
            icon = CyberIcons.Globe,
            badgeText = if (connectedEngine == VpnEngineType.TOR) strings.statusConnected else strings.engineReadyBadge,
            badgeColor = if (connectedEngine == VpnEngineType.TOR) cyber.connected else cyber.accentPrimary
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
            val selected = preferences.selectedEngine == spec.type
            val running = connectedEngine == spec.type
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
                    .clickable(enabled = !locked) { onSelectEngine(spec.type) }
                    .testTag("home_engine_card_${spec.type.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                        onClick = { onOpenEngineConfig(spec.type) },
                        modifier = Modifier.testTag("home_engine_cfg_${spec.type.name.lowercase()}")
                    ) {
                        Icon(
                            imageVector = CyberIcons.Tune,
                            contentDescription = "${strings.homeConfigureAction} ${spec.name}",
                            tint = if (selected) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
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
