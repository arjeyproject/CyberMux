package com.cybermux.feature.cloudflare

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.CloudflarePermissionProfile
import com.cybermux.core.model.CloudflareWorkerDetails
import com.cybermux.core.model.CloudflareWorkerRoute
import com.cybermux.core.model.CloudflareWorkerTailInfo
import com.cybermux.core.model.CloudflareZoneSummary
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Generates an authentic QR code bitmap for a VLESS or Trojan share URI using ZXing.
 * Pure local rendering — credentials never leave the device.
 */
fun generateQrCodeBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
    if (content.isBlank()) return@runCatching null
    val hints = mapOf(
        EncodeHintType.MARGIN to 2,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val width = matrix.width
    val height = matrix.height
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        val offset = y * width
        for (x in 0 until width) {
            pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
        }
    }
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, width, 0, 0, width, height)
    }
}.getOrNull()

@Composable
fun WorkerQrModalDialog(
    title: String,
    protocolBadge: String,
    uri: String,
    onCopyUri: () -> Unit,
    onImportToSingBox: () -> Unit,
    onDismiss: () -> Unit
) {
    val cyber = LocalCyberColors.current
    val strings = LocalCyberStrings.current
    val qrBitmap = remember(uri) { generateQrCodeBitmap(uri, sizePx = 560) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                StatusPill(text = protocolBadge, color = cyber.accentPrimary)
            }
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .background(Color.White, RoundedCornerShape(14.dp))
                            .padding(10.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR code for $protocolBadge config",
                            modifier = Modifier.size(220.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Unable to generate QR code for this configuration.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cyber.error
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = cyber.cardSecondary,
                    border = BorderStroke(1.dp, cyber.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = AppLocaleManager.ltrIsolate(uri.take(96) + if (uri.length > 96) "…" else ""),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "Generated locally on your device. Compatible with MuxVpn sing-box, v2rayNG, Nekobox, and Hiddify.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onCopyUri) {
                    Icon(CyberIcons.Copy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.copyAction)
                }
                Button(onClick = {
                    onImportToSingBox()
                    onDismiss()
                }) {
                    Text("Import sing-box")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.closeAction) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudflarePermissionProfileGuide(
    selectedProfile: CloudflarePermissionProfile,
    onSelectProfile: (CloudflarePermissionProfile) -> Unit
) {
    val cyber = LocalCyberColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Least-Privilege Scoped API Token Profile",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = cyber.accentPrimary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CloudflarePermissionProfile.entries.forEach { profile ->
                FilterChip(
                    selected = selectedProfile == profile,
                    onClick = { onSelectProfile(profile) },
                    label = { Text(profile.titleEn, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = cyber.cardSecondary,
            border = BorderStroke(1.dp, cyber.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                selectedProfile.permissions.forEach { item ->
                    Text(
                        text = AppLocaleManager.ltrIsolate("• ${item.scope}"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "  ${item.purposeEn}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Never grant Global API Key, Billing, DNS Edit (unless Custom Domains), or unrelated permissions. Direct Scoped Token auth keeps credentials 100% on-device (no OAuth proxy server sees your account).",
                    style = MaterialTheme.typography.labelSmall,
                    color = cyber.connecting
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkerDashboardManagementDialog(
    scriptName: String,
    workerUrl: String?,
    isLoading: Boolean,
    details: CloudflareWorkerDetails?,
    zones: List<CloudflareZoneSummary>,
    routes: List<CloudflareWorkerRoute>,
    tailInfo: CloudflareWorkerTailInfo?,
    diagnosticsJson: String?,
    wsProbeStatus: String?,
    onRefreshDetails: () -> Unit,
    onSetPlainTextVar: (key: String, value: String) -> Unit,
    onSetSecret: (key: String, value: String) -> Unit,
    onDeleteSecret: (key: String) -> Unit,
    onAttachDomain: (zoneId: String, hostname: String) -> Unit,
    onDeleteDomain: (domainId: String) -> Unit,
    onLoadZoneRoutes: (zoneId: String) -> Unit,
    onCreateZoneRoute: (zoneId: String, pattern: String) -> Unit,
    onDeleteZoneRoute: (zoneId: String, routeId: String) -> Unit,
    onStartTail: () -> Unit,
    onFetchDiagnostics: () -> Unit,
    onTestWebSocket101: () -> Unit,
    onDismiss: () -> Unit
) {
    val cyber = LocalCyberColors.current
    val strings = LocalCyberStrings.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var envKey by remember { mutableStateOf("") }
    var envVal by remember { mutableStateOf("") }
    var secretKey by remember { mutableStateOf("") }
    var secretVal by remember { mutableStateOf("") }
    var selectedZoneId by remember(zones) { mutableStateOf(zones.firstOrNull()?.id.orEmpty()) }
    var domainHostInput by remember { mutableStateOf("") }
    var routePatternInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = scriptName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Cloudflare Worker Dashboard",
                        style = MaterialTheme.typography.labelSmall,
                        color = cyber.accentPrimary
                    )
                }
                IconButton(onClick = onRefreshDetails, enabled = !isLoading) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Vars", "Secrets", "Domains/Routes", "Tail/Diag").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                when (selectedTab) {
                    0 -> {
                        Text(
                            text = AppLocaleManager.ltrIsolate(
                                "Compat: ${details?.compatibilityDate?.ifBlank { "—" } ?: "—"} • Model: ${details?.usageModel?.ifBlank { "standard" } ?: "—"}"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val nonSecretBindings = details?.let { it.plainTextVars + it.otherBindings }.orEmpty()
                        if (nonSecretBindings.isEmpty()) {
                            Text("No plain-text environment variables or bindings found.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            nonSecretBindings.forEach { b ->
                                Text(
                                    text = AppLocaleManager.ltrIsolate("• ${b.name} (${b.type}) = ${b.textValue.take(40)}"),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        HorizontalDivider(color = cyber.cardBorder)
                        Text("Add / Update Plain-Text Variable", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = envKey,
                            onValueChange = { envKey = it.trim() },
                            singleLine = true,
                            label = { Text("Variable Name (e.g. PROXY_IP)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = envVal,
                            onValueChange = { envVal = it },
                            singleLine = true,
                            label = { Text("Value") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onSetPlainTextVar(envKey, envVal)
                                envKey = ""
                                envVal = ""
                            },
                            enabled = !isLoading && envKey.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Variable")
                        }
                    }

                    1 -> {
                        Text(
                            text = "Cloudflare never exposes secret values after creation. Only secret names are listed below.",
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.connecting
                        )
                        val secrets = details?.secretNames.orEmpty()
                        if (secrets.isEmpty()) {
                            Text("No Worker secrets configured.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            secrets.forEach { name ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = AppLocaleManager.ltrIsolate("$name = ••••••"),
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onDeleteSecret(name) }, enabled = !isLoading) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete secret", tint = cyber.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = cyber.cardBorder)
                        Text("Set Encrypted Worker Secret", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = secretKey,
                            onValueChange = { secretKey = it.trim() },
                            singleLine = true,
                            label = { Text("Secret Name (e.g. AUTH_SECRET)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = secretVal,
                            onValueChange = { secretVal = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            label = { Text("Secret Value (masked)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onSetSecret(secretKey, secretVal)
                                secretKey = ""
                                secretVal = ""
                            },
                            enabled = !isLoading && secretKey.isNotBlank() && secretVal.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Put Worker Secret")
                        }
                    }

                    2 -> {
                        Text("Attached Custom Domains", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        val domains = details?.customDomains.orEmpty()
                        if (domains.isEmpty()) {
                            Text("No custom domains attached to $scriptName.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            domains.forEach { d ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = AppLocaleManager.ltrIsolate(d.hostname),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cyber.connected,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onDeleteDomain(d.id) }, enabled = !isLoading) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Detach domain", tint = cyber.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = cyber.cardBorder)
                        if (zones.isEmpty()) {
                            Text(
                                text = "No Cloudflare Zones accessible. Use the Advanced Token Profile (Zone:Read, Workers Routes:Edit) to attach custom domains or routes.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.connecting
                            )
                        } else {
                            Text("Select Zone", style = MaterialTheme.typography.labelSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                zones.forEach { z ->
                                    FilterChip(
                                        selected = selectedZoneId == z.id,
                                        onClick = {
                                            selectedZoneId = z.id
                                            onLoadZoneRoutes(z.id)
                                        },
                                        label = { Text(z.name, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = domainHostInput,
                                onValueChange = { domainHostInput = it.trim().lowercase() },
                                singleLine = true,
                                label = { Text("Custom Domain (e.g. edge.example.com)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    onAttachDomain(selectedZoneId, domainHostInput)
                                    domainHostInput = ""
                                },
                                enabled = !isLoading && selectedZoneId.isNotBlank() && domainHostInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Attach Custom Domain")
                            }

                            HorizontalDivider(color = cyber.cardBorder)
                            Text("Zone Worker Routes", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            routes.forEach { r ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(AppLocaleManager.ltrIsolate(r.pattern), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                                        Text("→ ${r.script.ifBlank { "(none)" }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { onDeleteZoneRoute(r.zoneId, r.id) }, enabled = !isLoading) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete route", tint = cyber.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = routePatternInput,
                                onValueChange = { routePatternInput = it.trim() },
                                singleLine = true,
                                label = { Text("Route Pattern (e.g. sub.example.com/*)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    onCreateZoneRoute(selectedZoneId, routePatternInput)
                                    routePatternInput = ""
                                },
                                enabled = !isLoading && selectedZoneId.isNotBlank() && routePatternInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Add Zone Route")
                            }
                        }
                    }

                    3 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = onFetchDiagnostics,
                                enabled = !isLoading && !workerUrl.isNullOrBlank(),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("/diagnostics", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = onTestWebSocket101,
                                enabled = !isLoading && !workerUrl.isNullOrBlank(),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("WS 101 Probe", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Button(
                            onClick = onStartTail,
                            enabled = !isLoading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Start Workers Tail Session")
                        }
                        wsProbeStatus?.takeIf { it.isNotBlank() }?.let { status ->
                            Text(
                                text = AppLocaleManager.ltrIsolate(status),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (status.contains("101")) cyber.connected else cyber.error
                            )
                        }
                        tailInfo?.let { t ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = cyber.cardSecondary,
                                border = BorderStroke(1.dp, cyber.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("Tail Session Active", style = MaterialTheme.typography.labelMedium, color = cyber.connected)
                                    Text(AppLocaleManager.ltrIsolate("ID: ${t.id}"), style = MaterialTheme.typography.labelSmall)
                                    if (t.expiresAt.isNotBlank()) {
                                        Text(AppLocaleManager.ltrIsolate("Expires: ${t.expiresAt}"), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        diagnosticsJson?.takeIf { it.isNotBlank() }?.let { raw ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = cyber.cardSecondary,
                                border = BorderStroke(1.dp, cyber.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate(raw.take(700)),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.closeAction) }
        }
    )
}
