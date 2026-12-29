package com.cybermux.feature.telegram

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.CyberStrings
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TelegramProxyKind
import java.text.DateFormat
import java.util.Date

private enum class TelegramFilterTab { ALL, MTPROTO, SOCKS5 }

/**
 * MuxVpn Telegram Proxy — Automatic Discovery Only.
 *
 * Design principles:
 * - Zero manual proxy address / port / secret entry in the user interface.
 * - Minimal workflow: START SCAN → AUTOMATIC DISCOVERY → LIVE VERIFICATION → CONNECT TO TELEGRAM.
 * - Only live, protocol-verified proxies (MTProto + SOCKS5) are shown in the usable list;
 *   unavailable or untested proxies are automatically removed and never labeled as working.
 * - Always displays a clear third-party proxy metadata/interference warning.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelegramProxyCenterScreen(
    proxies: List<TelegramProxyEndpoint>,
    isProbing: Boolean,
    feedback: String?,
    onImportLinks: (String) -> Unit = {},
    onProbeAll: () -> Unit,
    onProbeSingle: (TelegramProxyEndpoint) -> Unit,
    onToggleFavorite: (TelegramProxyEndpoint) -> Unit,
    onDelete: (TelegramProxyEndpoint) -> Unit,
    onPruneDead: () -> Unit,
    onOpenInTelegram: (String) -> Unit,
    onShareLink: (String) -> Unit,
    onBack: () -> Unit,
    onAutoScanPublicSources: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val clipboard = LocalClipboardManager.current
    var selectedTab by rememberSaveable { mutableStateOf(TelegramFilterTab.ALL) }

    // Strictly display ONLY verified, live MTProto / SOCKS5 proxies in the usable list!
    val verifiedOnly = remember(proxies) {
        proxies.filter {
            it.verifiedReachable &&
                (it.kind == TelegramProxyKind.MTPROTO || it.kind == TelegramProxyKind.SOCKS5)
        }
    }

    val filteredProxies = remember(verifiedOnly, selectedTab) {
        val base = when (selectedTab) {
            TelegramFilterTab.ALL -> verifiedOnly
            TelegramFilterTab.MTPROTO -> verifiedOnly.filter { it.kind == TelegramProxyKind.MTPROTO }
            TelegramFilterTab.SOCKS5 -> verifiedOnly.filter { it.kind == TelegramProxyKind.SOCKS5 }
        }
        base.sortedWith(
            compareByDescending<TelegramProxyEndpoint> { it.isFavorite }
                .thenBy { it.latencyMs ?: Int.MAX_VALUE }
        )
    }

    val bestAvailableId = remember(filteredProxies) {
        filteredProxies.minByOrNull { it.latencyMs ?: Int.MAX_VALUE }?.id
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
                IconButton(onClick = onBack, modifier = Modifier.testTag("telegram_back_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                }
                Column {
                    Text(strings.telegramCenterTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Automatic Proxy Discovery • Verified MTProto & SOCKS5",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Public Third-Party Proxy Warning & Cloudflare Distinction
        item(key = "security_warning") {
            GlassCard(accentBorder = cyber.connecting.copy(alpha = 0.50f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = cyber.connecting, modifier = Modifier.size(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = strings.telegramSecurityWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = strings.telegramCloudflareHonestNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Automatic Scan & Refresh Card (zero manual proxy host/port/secret entry!)
        item(key = "auto_discovery_card") {
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Automatic Proxy Discovery",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusPill(
                        text = if (isProbing) strings.pingTestingLabel else "${verifiedOnly.size} ${strings.badgeVerified}",
                        color = if (isProbing) cyber.connecting else if (verifiedOnly.isNotEmpty()) cyber.connected else cyber.accentPrimary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Fetches public MTProto & SOCKS5 proxies, validates every secret and protocol handshake live, removes dead servers, and ranks verified proxies by latency.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isProbing) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = cyber.accentPrimary)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAutoScanPublicSources,
                        enabled = !isProbing,
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 48.dp)
                            .testTag("telegram_auto_scan_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (verifiedOnly.isEmpty()) strings.scanStartBtn else "Refresh Scan",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = onProbeAll,
                        enabled = verifiedOnly.isNotEmpty() && !isProbing,
                        modifier = Modifier
                            .weight(0.75f)
                            .heightIn(min = 48.dp)
                            .testTag("telegram_probe_all_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Re-test", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                feedback?.takeIf { it.isNotBlank() }?.let { fb ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = fb,
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.accentPrimary
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val mtCount = verifiedOnly.count { it.kind == TelegramProxyKind.MTPROTO }
                    val socksCount = verifiedOnly.count { it.kind == TelegramProxyKind.SOCKS5 }
                    FilterChip(
                        selected = selectedTab == TelegramFilterTab.ALL,
                        onClick = { selectedTab = TelegramFilterTab.ALL },
                        label = { Text("${strings.profilesFilterAll} (${verifiedOnly.size})") }
                    )
                    FilterChip(
                        selected = selectedTab == TelegramFilterTab.MTPROTO,
                        onClick = { selectedTab = TelegramFilterTab.MTPROTO },
                        label = { Text("${strings.telegramKindMtproto} ($mtCount)") }
                    )
                    FilterChip(
                        selected = selectedTab == TelegramFilterTab.SOCKS5,
                        onClick = { selectedTab = TelegramFilterTab.SOCKS5 },
                        label = { Text("${strings.telegramKindSocks5} ($socksCount)") }
                    )
                }
            }
        }

        if (filteredProxies.isEmpty()) {
            item(key = "empty_state") {
                GlassCard {
                    Text(
                        text = if (isProbing) {
                            "Discovering and live-testing Telegram proxies…"
                        } else {
                            "No verified proxies yet. Tap START SCAN to automatically discover and verify live MTProto & SOCKS5 proxies. Untested or unreachable servers are never displayed."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredProxies, key = { it.id }) { proxy ->
                VerifiedTelegramProxyCard(
                    proxy = proxy,
                    isBestAvailable = proxy.id == bestAvailableId,
                    onProbeSingle = onProbeSingle,
                    onToggleFavorite = onToggleFavorite,
                    onOpenInTelegram = onOpenInTelegram,
                    onShareLink = onShareLink,
                    clipboard = clipboard,
                    copyLabel = strings.copyAction
                )
            }
        }
    }
}

@Composable
private fun VerifiedTelegramProxyCard(
    proxy: TelegramProxyEndpoint,
    isBestAvailable: Boolean,
    onProbeSingle: (TelegramProxyEndpoint) -> Unit,
    onToggleFavorite: (TelegramProxyEndpoint) -> Unit,
    onOpenInTelegram: (String) -> Unit,
    onShareLink: (String) -> Unit,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    copyLabel: String
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val kindLabel = when (proxy.kind) {
        TelegramProxyKind.MTPROTO -> strings.telegramKindMtproto
        TelegramProxyKind.SOCKS5 -> strings.telegramKindSocks5
        else -> proxy.kind.name
    }
    val flag = CountryFlagHelper.toFlagEmoji(proxy.verifiedCountryCode)
    val countryLabel = listOfNotNull(
        flag.takeIf { it.isNotBlank() },
        proxy.verifiedCountryName.takeIf { it.isNotBlank() } ?: proxy.verifiedCountryCode.takeIf { it.isNotBlank() }
    ).joinToString(" ")

    GlassCard(accentBorder = cyber.connected.copy(alpha = if (isBestAvailable) 0.70f else 0.42f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onToggleFavorite(proxy) }, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (proxy.isFavorite) Icons.Rounded.Star else CyberIcons.StarOutline,
                    contentDescription = "Favorite",
                    tint = if (proxy.isFavorite) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = AppLocaleManager.ltrIsolate("${proxy.server}:${proxy.port}"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    append(kindLabel)
                    if (proxy.secretVariant.isNotBlank()) append(" • ${proxy.secretVariant}")
                    if (countryLabel.isNotBlank()) append(" • $countryLabel")
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (proxy.lastCheckedEpochMs > 0L) {
                    val formattedTime = remember(proxy.lastCheckedEpochMs) {
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(proxy.lastCheckedEpochMs))
                    }
                    Text(
                        text = AppLocaleManager.ltrIsolate("Verified $formattedTime"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isBestAvailable) {
                    StatusPill(text = strings.telegramBestAvailableBadge, color = cyber.connected)
                }
                StatusPill(
                    text = proxy.latencyMs?.let { AppLocaleManager.ltrIsolate("${it} ms") } ?: strings.badgeVerified,
                    color = cyber.connected
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val deepLink = proxy.telegramAppDeepLink() ?: proxy.shareLink()
            Button(
                onClick = { onOpenInTelegram(deepLink) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(CyberIcons.TelegramPlane, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Connect to Telegram", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = { clipboard.setText(AnnotatedString(proxy.shareLink())) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(CyberIcons.Copy, contentDescription = copyLabel, modifier = Modifier.size(16.dp))
            }
            OutlinedButton(
                onClick = { onProbeSingle(proxy) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = strings.telegramProbeBtn, modifier = Modifier.size(16.dp))
            }
        }
        TextButton(
            onClick = { onShareLink(proxy.shareLink()) },
            modifier = Modifier.align(Alignment.End),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
        ) {
            Icon(CyberIcons.Share, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(strings.profilesShareBtn, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Small formatting helper kept for compatibility. */
object AppLocaleCompat {
    fun countSummary(verified: Int, total: Int, strings: CyberStrings): String =
        AppLocaleManager.ltrIsolate("$verified ${strings.badgeVerified}")
}
