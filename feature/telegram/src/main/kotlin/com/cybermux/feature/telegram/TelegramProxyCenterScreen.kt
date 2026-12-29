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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TelegramProxyKind
import java.text.DateFormat
import java.util.Date

private enum class TelegramFilterTab { ALL, MTPROTO, SOCKS5, HTTP_HTTPS, WEB }

/**
 * MuxVpn v2.5.0 Telegram Proxy Center:
 * Cleanly separates MTProto (standard/dd/ee Fake-TLS), SOCKS5, HTTP/HTTPS Proxy, and Telegram Web
 * with real protocol-matched probes, Auto Scan from public HTTPS feeds, Best Available ranking,
 * and direct `tg://proxy` / `tg://socks` Telegram handoff.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TelegramProxyCenterScreen(
    proxies: List<TelegramProxyEndpoint>,
    isProbing: Boolean,
    feedback: String?,
    onImportLinks: (String) -> Unit,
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
    var importText by remember { mutableStateOf("") }
    var selectedTab by rememberSaveable { mutableStateOf(TelegramFilterTab.ALL) }

    val filteredProxies = remember(proxies, selectedTab) {
        val base = when (selectedTab) {
            TelegramFilterTab.ALL -> proxies
            TelegramFilterTab.MTPROTO -> proxies.filter { it.kind == TelegramProxyKind.MTPROTO }
            TelegramFilterTab.SOCKS5 -> proxies.filter { it.kind == TelegramProxyKind.SOCKS5 }
            TelegramFilterTab.HTTP_HTTPS -> proxies.filter { it.kind == TelegramProxyKind.HTTP_HTTPS }
            TelegramFilterTab.WEB -> proxies.filter { it.kind == TelegramProxyKind.WEB }
        }
        base.sortedWith(
            compareByDescending<TelegramProxyEndpoint> { it.isFavorite }
                .thenByDescending { it.verifiedReachable }
                .thenBy { it.latencyMs ?: Int.MAX_VALUE }
        )
    }

    val bestAvailableId = remember(filteredProxies) {
        filteredProxies
            .filter { it.verifiedReachable }
            .minByOrNull { it.latencyMs ?: Int.MAX_VALUE }
            ?.id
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
                        strings.telegramCenterSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "security_and_coexistence") {
            GlassCard(accentBorder = cyber.connecting.copy(alpha = 0.45f)) {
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
                            text = strings.telegramCoexistenceNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.accentPrimary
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

        item(key = "import_card") {
            GlassCard {
                Text(strings.telegramImportHeader, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("telegram_import_input"),
                    minLines = 3,
                    maxLines = 6,
                    placeholder = {
                        Text(
                            strings.telegramImportHint,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (importText.isNotBlank()) {
                                onImportLinks(importText)
                                importText = ""
                            }
                        },
                        enabled = importText.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("telegram_import_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.TelegramPlane, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.telegramImportBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onAutoScanPublicSources,
                        enabled = !isProbing,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("telegram_auto_scan_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Radar, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(strings.telegramAutoScanBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                feedback?.let { fb ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = fb,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "actions_and_tabs") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppLocaleCompat.countSummary(
                            proxies.count { it.verifiedReachable },
                            proxies.size,
                            strings
                        ),
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (isProbing) {
                        StatusPill(text = strings.pingTestingLabel, color = cyber.connecting)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val mtCount = proxies.count { it.kind == TelegramProxyKind.MTPROTO }
                    val socksCount = proxies.count { it.kind == TelegramProxyKind.SOCKS5 }
                    val httpCount = proxies.count { it.kind == TelegramProxyKind.HTTP_HTTPS }
                    val webCount = proxies.count { it.kind == TelegramProxyKind.WEB }
                    FilterChip(
                        selected = selectedTab == TelegramFilterTab.ALL,
                        onClick = { selectedTab = TelegramFilterTab.ALL },
                        label = { Text("${strings.profilesFilterAll} (${proxies.size})") }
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
                    FilterChip(
                        selected = selectedTab == TelegramFilterTab.HTTP_HTTPS,
                        onClick = { selectedTab = TelegramFilterTab.HTTP_HTTPS },
                        label = { Text("${strings.telegramKindHttp} ($httpCount)") }
                    )
                    FilterChip(
                        selected = selectedTab == TelegramFilterTab.WEB,
                        onClick = { selectedTab = TelegramFilterTab.WEB },
                        label = { Text("${strings.telegramKindWeb} ($webCount)") }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onProbeAll,
                        enabled = proxies.isNotEmpty() && !isProbing,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("telegram_probe_all_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.telegramProbeAllBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onPruneDead,
                        enabled = proxies.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("telegram_prune_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.telegramPruneBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (filteredProxies.isEmpty()) {
            item(key = "empty_state") {
                GlassCard {
                    Text(
                        text = strings.telegramEmptyState,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredProxies, key = { it.id }) { proxy ->
                ProxyCard(
                    proxy = proxy,
                    isBestAvailable = proxy.id == bestAvailableId,
                    onProbeSingle = onProbeSingle,
                    onToggleFavorite = onToggleFavorite,
                    onDelete = onDelete,
                    onOpenInTelegram = onOpenInTelegram,
                    onShareLink = onShareLink,
                    clipboard = clipboard,
                    copyLabel = strings.copyAction
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProxyCard(
    proxy: TelegramProxyEndpoint,
    isBestAvailable: Boolean,
    onProbeSingle: (TelegramProxyEndpoint) -> Unit,
    onToggleFavorite: (TelegramProxyEndpoint) -> Unit,
    onDelete: (TelegramProxyEndpoint) -> Unit,
    onOpenInTelegram: (String) -> Unit,
    onShareLink: (String) -> Unit,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    copyLabel: String
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val title = proxy.displayName.ifBlank { "${proxy.server}:${proxy.port}" }
    val kindLabel = when (proxy.kind) {
        TelegramProxyKind.MTPROTO -> strings.telegramKindMtproto
        TelegramProxyKind.SOCKS5 -> strings.telegramKindSocks5
        TelegramProxyKind.HTTP_HTTPS -> strings.telegramKindHttp
        TelegramProxyKind.WEB -> strings.telegramKindWeb
    }
    val accent = when {
        proxy.verifiedReachable -> cyber.connected
        proxy.consecutiveFailures > 0 -> cyber.error
        else -> cyber.accentPrimary
    }

    GlassCard(accentBorder = accent.copy(alpha = if (isBestAvailable) 0.70f else 0.45f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onToggleFavorite(proxy) }) {
                Icon(
                    imageVector = if (proxy.isFavorite) Icons.Rounded.Star else CyberIcons.StarOutline,
                    contentDescription = "Favorite",
                    tint = if (proxy.isFavorite) cyber.accentPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitleLine = buildString {
                    append(proxy.sourceLabel.take(24).ifBlank { kindLabel })
                    if (proxy.secretVariant.isNotBlank()) append(" • ${proxy.secretVariant}")
                    if (proxy.fakeTlsSni.isNotBlank()) append(" (${proxy.fakeTlsSni})")
                }
                Text(
                    text = subtitleLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isBestAvailable) {
                    StatusPill(text = strings.telegramBestAvailableBadge, color = cyber.connected)
                }
                StatusPill(text = kindLabel, color = accent)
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
                    text = AppLocaleManager.ltrIsolate("${proxy.server}:${proxy.port}"),
                    style = MaterialTheme.typography.bodySmall,
                    color = cyber.accentPrimary
                )
                if (proxy.lastCheckedEpochMs > 0L) {
                    val formattedTime = remember(proxy.lastCheckedEpochMs) {
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(proxy.lastCheckedEpochMs))
                    }
                    Text(
                        text = AppLocaleManager.ltrIsolate(formattedTime),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            when {
                proxy.verifiedReachable -> StatusPill(
                    text = proxy.latencyMs?.let { AppLocaleManager.ltrIsolate("${strings.badgeVerified} • ${it}ms") }
                        ?: strings.badgeVerified,
                    color = cyber.connected
                )
                proxy.consecutiveFailures > 0 -> StatusPill(text = strings.badgeUnavailable, color = cyber.error)
                else -> StatusPill(text = strings.badgeUntested, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        proxy.lastError?.let { err ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = AppLocaleManager.ltrIsolate(err.take(120)),
                style = MaterialTheme.typography.labelSmall,
                color = cyber.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val deepLink = proxy.telegramAppDeepLink()
            if (deepLink != null) {
                TextButton(onClick = { onOpenInTelegram(deepLink) }) {
                    Icon(CyberIcons.TelegramPlane, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.telegramOpenInTelegramBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            } else if (proxy.kind == TelegramProxyKind.WEB) {
                TextButton(onClick = { onOpenInTelegram(proxy.shareLink()) }) {
                    Icon(CyberIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.aiOpenServiceBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            TextButton(onClick = { clipboard.setText(AnnotatedString(proxy.shareLink())) }) {
                Icon(CyberIcons.Copy, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(copyLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            TextButton(onClick = { onProbeSingle(proxy) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(strings.telegramProbeBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            TextButton(onClick = { onShareLink(proxy.shareLink()) }) {
                Icon(CyberIcons.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(strings.profilesShareBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            TextButton(onClick = { onDelete(proxy) }) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(15.dp), tint = cyber.error)
                Spacer(modifier = Modifier.width(4.dp))
                Text(strings.deleteAction, style = MaterialTheme.typography.labelSmall, color = cyber.error, maxLines = 1)
            }
        }
    }
}

/** Small formatting helper kept package-private so the screen stays declarative. */
object AppLocaleCompat {
    fun countSummary(verified: Int, total: Int, strings: CyberStrings): String =
        AppLocaleManager.ltrIsolate(
            if (total == 0) "0 / 0 ${strings.badgeVerified}" else "$verified / $total ${strings.badgeVerified}"
        )
}
