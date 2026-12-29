package com.cybermux.feature.cloudflare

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AppLanguage
import com.cybermux.core.model.CloudflareAccountInfo
import com.cybermux.core.model.CloudflareDiagnosticReport
import com.cybermux.core.model.CloudflareWorkerSummary
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.WorkerDeploymentRecord
import com.cybermux.core.model.WorkerTemplateKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CloudflareUiState(
    val isLoading: Boolean = false,
    val account: CloudflareAccountInfo? = null,
    val workers: List<CloudflareWorkerSummary> = emptyList(),
    val personalWorkers: List<PersonalWorkerConfig> = emptyList(),
    val activePersonalWorkerId: String = "",
    val deploymentHistory: List<WorkerDeploymentRecord> = emptyList(),
    val bestScannedEdgeIp: String = "",
    val activeWorkerName: String = "",
    val activeWorkerUrl: String = "",
    val usageSnapshot: com.cybermux.core.model.CloudflareUsageSnapshot? = null,
    val selectedWorkerDetails: com.cybermux.core.model.CloudflareWorkerDetails? = null,
    val accountZones: List<com.cybermux.core.model.CloudflareZoneSummary> = emptyList(),
    val zoneRoutes: List<com.cybermux.core.model.CloudflareWorkerRoute> = emptyList(),
    val activeTailInfo: com.cybermux.core.model.CloudflareWorkerTailInfo? = null,
    val diagnosticsJson: String? = null,
    val wsProbeStatus: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val analyzedDiagnostic: CloudflareDiagnosticReport? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudflareScreen(
    state: CloudflareUiState,
    onOpenTokenPage: () -> Unit,
    onConnectToken: (String) -> Unit,
    onDisconnectToken: () -> Unit,
    onRefreshWorkers: () -> Unit,
    onCreateMyWorker: (
        name: String,
        template: WorkerTemplateKind,
        wsPath: String,
        cleanEdgeIp: String,
        proxyFallback: String,
        dohUpstream: String,
        enableTlsFragment: Boolean
    ) -> Unit,
    onUpdateWorker: (CloudflareWorkerSummary, WorkerTemplateKind) -> Unit,
    onConnectExistingWorker: (String, String) -> Unit,
    onDeleteWorker: (String) -> Unit,
    onTestWorkerHealth: (CloudflareWorkerSummary) -> Unit,
    onConnectPersonalWorker: (String) -> Unit,
    onTestPersonalWorkerHealth: (PersonalWorkerConfig) -> Unit,
    onRedeployPersonalWorker: (PersonalWorkerConfig) -> Unit,
    onDeletePersonalWorker: (PersonalWorkerConfig) -> Unit,
    onUpdatePersonalWorkerCleanEdgeIp: (String, String) -> Unit,
    onAnalyzeErrorCode: (String) -> Unit,
    onBack: () -> Unit,
    onTogglePersonalWorkerTrojan: (String, Boolean) -> Unit = { _, _ -> },
    onUpdatePersonalWorkerCustomDomain: (String, String) -> Unit = { _, _ -> },
    onCopyPersonalWorkerUri: (PersonalWorkerConfig, Boolean) -> String? = { _, _ -> null },
    onExportPersonalWorkerJson: (PersonalWorkerConfig) -> String = { "" },
    onImportPersonalWorkerToSingBox: (PersonalWorkerConfig, Boolean) -> Unit = { _, _ -> },
    onRegeneratePersonalWorkerCredentials: (PersonalWorkerConfig) -> Unit = {},
    onOpenWorkerDashboard: (scriptName: String, workerUrl: String?, wsPath: String, cleanEdgeIp: String) -> Unit = { _, _, _, _ -> },
    onSetWorkerPlainTextVar: (scriptName: String, key: String, value: String) -> Unit = { _, _, _ -> },
    onSetWorkerSecret: (scriptName: String, key: String, value: String) -> Unit = { _, _, _ -> },
    onDeleteWorkerSecret: (scriptName: String, key: String) -> Unit = { _, _ -> },
    onAttachWorkerDomain: (scriptName: String, zoneId: String, hostname: String) -> Unit = { _, _, _ -> },
    onDeleteWorkerDomain: (scriptName: String, domainId: String) -> Unit = { _, _ -> },
    onLoadZoneRoutes: (zoneId: String) -> Unit = {},
    onCreateZoneRoute: (zoneId: String, pattern: String, scriptName: String) -> Unit = { _, _, _ -> },
    onDeleteZoneRoute: (zoneId: String, routeId: String) -> Unit = { _, _ -> },
    onStartWorkerTail: (scriptName: String) -> Unit = {},
    onFetchWorkerDiagnostics: (workerUrl: String) -> Unit = {},
    onTestWorkerWebSocket101: (dialHost: String, sniHost: String, wsPath: String) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val clipboard = LocalClipboardManager.current

    var tokenInput by remember { mutableStateOf("") }
    var selectedPermissionProfile by rememberSaveable {
        mutableStateOf(com.cybermux.core.model.CloudflarePermissionProfile.BASIC)
    }
    var workerNameInput by rememberSaveable { mutableStateOf("") }
    var selectedTemplate by rememberSaveable { mutableStateOf(WorkerTemplateKind.PERSONAL_BPB_FULL) }
    var wsPathInput by rememberSaveable { mutableStateOf("/ws") }
    var cleanEdgeIpInput by rememberSaveable { mutableStateOf("") }
    var proxyFallbackInput by rememberSaveable { mutableStateOf("") }
    var dohUpstreamInput by rememberSaveable { mutableStateOf("https://cloudflare-dns.com/dns-query") }
    var enableTlsFragment by rememberSaveable { mutableStateOf(true) }

    var errorCodeInput by rememberSaveable { mutableStateOf("1101") }
    var showConnectExistingDialog by rememberSaveable { mutableStateOf(false) }
    var existingNameInput by rememberSaveable { mutableStateOf("") }
    var existingUrlInput by rememberSaveable { mutableStateOf("") }
    var pendingDeleteWorker by remember { mutableStateOf<CloudflareWorkerSummary?>(null) }
    var pendingDeletePersonal by remember { mutableStateOf<PersonalWorkerConfig?>(null) }
    var deleteConfirmationText by remember { mutableStateOf("") }
    var pendingUpdateWorker by remember { mutableStateOf<CloudflareWorkerSummary?>(null) }
    var qrPreviewTarget by remember { mutableStateOf<Triple<PersonalWorkerConfig, String, Boolean>?>(null) }
    var managedWorkerTarget by remember { mutableStateOf<ManagedWorkerTarget?>(null) }

    qrPreviewTarget?.let { (pw, uri, isTrojan) ->
        WorkerQrModalDialog(
            title = pw.displayName.ifBlank { pw.scriptName },
            protocolBadge = if (isTrojan) "Trojan-WS" else "VLESS-WS",
            uri = uri,
            onCopyUri = { clipboard.setText(AnnotatedString(uri)) },
            onImportToSingBox = { onImportPersonalWorkerToSingBox(pw, isTrojan) },
            onDismiss = { qrPreviewTarget = null }
        )
    }

    managedWorkerTarget?.let { target ->
        WorkerDashboardManagementDialog(
            scriptName = target.scriptName,
            workerUrl = target.workerUrl,
            isLoading = state.isLoading,
            details = state.selectedWorkerDetails?.takeIf { it.scriptName == target.scriptName },
            zones = state.accountZones,
            routes = state.zoneRoutes,
            tailInfo = state.activeTailInfo,
            diagnosticsJson = state.diagnosticsJson,
            wsProbeStatus = state.wsProbeStatus,
            onRefreshDetails = {
                onOpenWorkerDashboard(target.scriptName, target.workerUrl, target.wsPath, target.cleanEdgeIp)
            },
            onSetPlainTextVar = { k, v -> onSetWorkerPlainTextVar(target.scriptName, k, v) },
            onSetSecret = { k, v -> onSetWorkerSecret(target.scriptName, k, v) },
            onDeleteSecret = { k -> onDeleteWorkerSecret(target.scriptName, k) },
            onAttachDomain = { z, h -> onAttachWorkerDomain(target.scriptName, z, h) },
            onDeleteDomain = { d -> onDeleteWorkerDomain(target.scriptName, d) },
            onLoadZoneRoutes = onLoadZoneRoutes,
            onCreateZoneRoute = { z, p -> onCreateZoneRoute(z, p, target.scriptName) },
            onDeleteZoneRoute = onDeleteZoneRoute,
            onStartTail = { onStartWorkerTail(target.scriptName) },
            onFetchDiagnostics = { target.workerUrl?.let(onFetchWorkerDiagnostics) },
            onTestWebSocket101 = {
                val host = target.workerUrl?.removePrefix("https://")?.substringBefore('/') ?: return@WorkerDashboardManagementDialog
                onTestWorkerWebSocket101(target.cleanEdgeIp.ifBlank { host }, host, target.wsPath)
            },
            onDismiss = { managedWorkerTarget = null }
        )
    }

    if (showConnectExistingDialog) {
        AlertDialog(
            onDismissRequest = { showConnectExistingDialog = false },
            title = { Text(strings.cfConnectExistingBtn) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = existingNameInput,
                        onValueChange = { existingNameInput = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(strings.cfWorkerNameLabel) },
                        placeholder = { Text("cybermux-edge-1024") }
                    )
                    OutlinedTextField(
                        value = existingUrlInput,
                        onValueChange = { existingUrlInput = it.trim() },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Worker HTTPS URL") },
                        placeholder = { Text("https://my-worker.example.workers.dev") }
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = existingUrlInput.startsWith("https://", ignoreCase = true),
                    onClick = {
                        onConnectExistingWorker(
                            existingNameInput.ifBlank { "custom-worker" },
                            existingUrlInput
                        )
                        showConnectExistingDialog = false
                    }
                ) { Text(strings.connectAction) }
            },
            dismissButton = {
                TextButton(onClick = { showConnectExistingDialog = false }) {
                    Text(strings.cancelAction)
                }
            }
        )
    }

    pendingUpdateWorker?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingUpdateWorker = null },
            title = { Text("${strings.cfUpdateWorkerBtn}: ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (strings.language == AppLanguage.PERSIAN)
                            "قالب جدید برای بروزرسانی این ورکر را انتخاب کنید:"
                        else
                            "Choose the hardened ES Module template to deploy to this Worker:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WorkerTemplateKind.entries.forEach { tpl ->
                            FilterChip(
                                selected = selectedTemplate == tpl,
                                onClick = { selectedTemplate = tpl },
                                label = {
                                    Text(if (strings.language == AppLanguage.PERSIAN) tpl.titleFa else tpl.titleEn)
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateWorker(target, selectedTemplate)
                        pendingUpdateWorker = null
                    }
                ) { Text(strings.cfUpdateWorkerBtn) }
            },
            dismissButton = {
                TextButton(onClick = { pendingUpdateWorker = null }) { Text(strings.cancelAction) }
            }
        )
    }

    pendingDeleteWorker?.let { target ->
        AlertDialog(
            onDismissRequest = {
                pendingDeleteWorker = null
                deleteConfirmationText = ""
            },
            title = { Text("${strings.cfDeleteBtn} ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.cfConfirmDeleteHint)
                    OutlinedTextField(
                        value = deleteConfirmationText,
                        onValueChange = { deleteConfirmationText = it },
                        singleLine = true,
                        label = { Text(target.name) }
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = deleteConfirmationText.trim() == target.name,
                    colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                    onClick = {
                        onDeleteWorker(target.name)
                        pendingDeleteWorker = null
                        deleteConfirmationText = ""
                    }
                ) { Text(strings.deleteAction) }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingDeleteWorker = null
                    deleteConfirmationText = ""
                }) { Text(strings.cancelAction) }
            }
        )
    }

    pendingDeletePersonal?.let { target ->
        AlertDialog(
            onDismissRequest = {
                pendingDeletePersonal = null
                deleteConfirmationText = ""
            },
            title = { Text("${strings.cfDeleteBtn} ${target.scriptName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.cfConfirmDeleteHint)
                    OutlinedTextField(
                        value = deleteConfirmationText,
                        onValueChange = { deleteConfirmationText = it },
                        singleLine = true,
                        label = { Text(target.scriptName) }
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = deleteConfirmationText.trim() == target.scriptName,
                    colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                    onClick = {
                        onDeletePersonalWorker(target)
                        pendingDeletePersonal = null
                        deleteConfirmationText = ""
                    }
                ) { Text(strings.deleteAction) }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingDeletePersonal = null
                    deleteConfirmationText = ""
                }) { Text(strings.cancelAction) }
            }
        )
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
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.cfTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        strings.cfSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.isLoading) {
            item(key = "loading") { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        state.errorMessage?.let { err ->
            item(key = "err") {
                GlassCard(accentBorder = cyber.error) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = cyber.error)
                }
            }
        }
        state.statusMessage?.let { msg ->
            item(key = "status") {
                GlassCard(accentBorder = cyber.connected) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = cyber.connected)
                }
            }
        }

        // Personal Tunnel Workers (multi-worker manager with direct 1-tap VPN connect)
        if (state.personalWorkers.isNotEmpty()) {
            item(key = "personal_workers_header") {
                Text(strings.cfPersonalWorkersTitle, style = MaterialTheme.typography.titleMedium)
            }
            items(state.personalWorkers, key = { "pw_${it.id}" }) { pw ->
                val isActive = pw.id == state.activePersonalWorkerId
                GlassCard(accentBorder = if (isActive) cyber.connected else cyber.accentPrimary.copy(alpha = 0.4f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = pw.displayName.ifBlank { pw.scriptName },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cyber.accentPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isActive) {
                                    StatusPill(text = strings.singboxActiveBadge, color = cyber.connected)
                                }
                            }
                            Text(
                                text = AppLocaleManager.ltrIsolate("${pw.workerHost}${pw.wsPath}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    buildString {
                                        if (pw.cleanEdgeIp.isNotBlank()) append("Edge: ${pw.cleanEdgeIp}")
                                        else append("Edge: Direct SNI")
                                        if (pw.enableTlsFragment) append(" • TLS Frag")
                                        pw.lastHealthLatencyMs?.let { append(" • ${it}ms") }
                                        if (pw.lastHealthColo.isNotBlank()) append(" (${pw.lastHealthColo})")
                                    }
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (pw.lastHealthOk == false) cyber.error else cyber.connected,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onTestPersonalWorkerHealth(pw) }) {
                                Icon(CyberIcons.HeartPulse, contentDescription = strings.cfTestHealthBtn, tint = cyber.connected, modifier = Modifier.size(19.dp))
                            }
                            if (state.account != null) {
                                IconButton(onClick = { onRedeployPersonalWorker(pw) }) {
                                    Icon(CyberIcons.Upload, contentDescription = strings.cfUpdateWorkerBtn, tint = cyber.accentPrimary, modifier = Modifier.size(19.dp))
                                }
                            }
                            IconButton(onClick = { pendingDeletePersonal = pw }) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.cfDeleteBtn, tint = cyber.error)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (pw.isTunnelCapable) {
                            Button(
                                onClick = { onConnectPersonalWorker(pw.id) },
                                enabled = !state.isLoading,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.cfConnectWorkerBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (state.bestScannedEdgeIp.isNotBlank() && pw.cleanEdgeIp != state.bestScannedEdgeIp) {
                            OutlinedButton(
                                onClick = { onUpdatePersonalWorkerCleanEdgeIp(pw.id, state.bestScannedEdgeIp) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(strings.cfUseScannedEdgeBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val uri = onCopyPersonalWorkerUri(pw, pw.useTrojanClient) ?: pw.workerUrl
                                clipboard.setText(AnnotatedString(uri))
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(CyberIcons.Copy, contentDescription = strings.copyAction, modifier = Modifier.size(15.dp))
                        }
                        OutlinedButton(
                            onClick = {
                                val exported = onExportPersonalWorkerJson(pw)
                                if (exported.isNotBlank()) clipboard.setText(AnnotatedString(exported))
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text("JSON", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (pw.isTunnelCapable) {
                            OutlinedButton(
                                onClick = {
                                    val uri = onCopyPersonalWorkerUri(pw, pw.useTrojanClient)
                                    if (!uri.isNullOrBlank()) {
                                        qrPreviewTarget = Triple(pw, uri, pw.useTrojanClient)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("QR Code", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { onImportPersonalWorkerToSingBox(pw, pw.useTrojanClient) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Import sing-box", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    onTestWorkerWebSocket101(
                                        pw.cleanEdgeIp.ifBlank { pw.effectiveServerName },
                                        pw.effectiveServerName,
                                        pw.wsPath
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Test WS 101", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (state.account != null) {
                            OutlinedButton(
                                onClick = {
                                    managedWorkerTarget = ManagedWorkerTarget(
                                        scriptName = pw.scriptName,
                                        workerUrl = pw.workerUrl,
                                        wsPath = pw.wsPath,
                                        cleanEdgeIp = pw.cleanEdgeIp
                                    )
                                    onOpenWorkerDashboard(pw.scriptName, pw.workerUrl, pw.wsPath, pw.cleanEdgeIp)
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Dashboard", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { onRegeneratePersonalWorkerCredentials(pw) },
                                enabled = !state.isLoading,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Rotate Keys", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (pw.templateKind == WorkerTemplateKind.PERSONAL_BPB_FULL) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.cfProtocolToggleLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = !pw.useTrojanClient,
                                    onClick = { onTogglePersonalWorkerTrojan(pw.id, false) },
                                    label = { Text("VLESS-WS", style = MaterialTheme.typography.labelSmall) }
                                )
                                FilterChip(
                                    selected = pw.useTrojanClient,
                                    onClick = { onTogglePersonalWorkerTrojan(pw.id, true) },
                                    label = { Text("Trojan-WS", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section A: Account Connection & Guided Least-Privilege Token Setup
        item(key = "account_card") {
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.45f)) {
                if (state.account == null) {
                    Text(
                        text = strings.cfTokenGuideTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(strings.cfTokenGuideStep1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(strings.cfTokenGuideStep2, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(strings.cfTokenGuideStep3, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Spacer(modifier = Modifier.height(10.dp))
                    CloudflarePermissionProfileGuide(
                        selectedProfile = selectedPermissionProfile,
                        onSelectProfile = { selectedPermissionProfile = it }
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onOpenTokenPage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.cfGetTokenBtn, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it.trim() },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(strings.cfConnectTokenLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        leadingIcon = { Icon(CyberIcons.Key, contentDescription = null, modifier = Modifier.size(19.dp)) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotBlank()) tokenInput = pasted
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(CyberIcons.Clipboard, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.cfPasteTokenBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = {
                                onConnectToken(tokenInput)
                                tokenInput = ""
                            },
                            enabled = !state.isLoading && tokenInput.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(strings.cfVerifyConnectBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = { showConnectExistingDialog = true },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(strings.cfConnectExistingBtn)
                    }
                    Text(
                        text = strings.cfNoGlobalKeyNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(state.account.accountName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "Account: ${state.account.accountId.take(12)}… • ${state.account.workersSubdomain ?: "workers.dev pending"}"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.accentPrimary
                            )
                        }
                        StatusPill(text = state.account.tokenStatus.uppercase(), color = cyber.connected)
                    }
                    state.usageSnapshot?.let { usage ->
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = cyber.cardBorder)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(strings.cfQuota24hTitle, style = MaterialTheme.typography.labelLarge)
                        if (usage.permissionAvailable) {
                            val ratio = usage.usageFraction
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier.fillMaxWidth(),
                                color = if (ratio > 0.8f) cyber.error else cyber.accentPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "${usage.requestsLast24h} / ${usage.freeDailyLimit} req (24h) • ${usage.errorsLast24h} errors"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (usage.note.isNotBlank()) {
                            Text(
                                text = usage.note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onRefreshWorkers,
                            enabled = !state.isLoading,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.cfRefreshStatusBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onDisconnectToken,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(strings.cfDisconnectBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Section B: One-Tap Personal Worker Generator & Deployment (when account connected)
        if (state.account != null) {
            item(key = "deploy_card") {
                GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.55f)) {
                    Text(
                        text = strings.cfCreateDeployTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WorkerTemplateKind.entries.forEach { tpl ->
                            FilterChip(
                                selected = selectedTemplate == tpl,
                                onClick = { selectedTemplate = tpl },
                                label = {
                                    Text(if (strings.language == AppLanguage.PERSIAN) tpl.titleFa else tpl.titleEn)
                                }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = workerNameInput,
                        onValueChange = { workerNameInput = it.lowercase() },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(strings.cfWorkerNameLabel) },
                        placeholder = { Text("muxvpn-edge-auto") }
                    )

                    if (selectedTemplate.supportsVpnTunnel) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = wsPathInput,
                            onValueChange = { wsPathInput = it.trim() },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(strings.cfWsPathLabel) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = cleanEdgeIpInput,
                            onValueChange = { cleanEdgeIpInput = it.trim() },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(strings.cfCleanEdgeIpLabel) },
                            placeholder = { Text(state.bestScannedEdgeIp.ifBlank { "104.16.x.x" }) }
                        )
                        if (state.bestScannedEdgeIp.isNotBlank()) {
                            TextButton(
                                onClick = { cleanEdgeIpInput = state.bestScannedEdgeIp },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text("${strings.cfUseScannedEdgeBtn}: ${AppLocaleManager.ltrIsolate(state.bestScannedEdgeIp)}")
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = proxyFallbackInput,
                            onValueChange = { proxyFallbackInput = it.trim() },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(strings.cfProxyFallbackLabel) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = dohUpstreamInput,
                            onValueChange = { dohUpstreamInput = it.trim() },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(strings.cfDohUpstreamLabel) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.cfTlsFragmentLabel,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = enableTlsFragment, onCheckedChange = { enableTlsFragment = it })
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onCreateMyWorker(
                                workerNameInput.trim(),
                                selectedTemplate,
                                wsPathInput.trim().ifBlank { "/ws" },
                                cleanEdgeIpInput.trim(),
                                proxyFallbackInput.trim(),
                                dohUpstreamInput.trim().ifBlank { "https://cloudflare-dns.com/dns-query" },
                                enableTlsFragment
                            )
                        },
                        enabled = !state.isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CyberIcons.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.cfCreateMyWorkerBtn, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { showConnectExistingDialog = true },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(strings.cfConnectExistingBtn)
                    }
                }
            }

            item(key = "workers_header") {
                Text(strings.cfDeployedWorkersTitle, style = MaterialTheme.typography.titleMedium)
            }
            if (state.workers.isEmpty()) {
                item(key = "no_workers") {
                    GlassCard {
                        Text(
                            text = if (strings.language == AppLanguage.PERSIAN)
                                "هنوز ورکری روی این حساب ساخته نشده است. روی «ساخت ورکر من» بزنید."
                            else
                                "No deployed Workers found on this account yet. Tap CREATE MY WORKER above to deploy one automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(state.workers, key = { it.name }) { worker ->
                    val isSelected = worker.name == state.activeWorkerName ||
                        (!worker.subdomainUrl.isNullOrBlank() && worker.subdomainUrl == state.activeWorkerUrl)
                    GlassCard(accentBorder = if (isSelected) cyber.connected else null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = worker.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = cyber.accentPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isSelected) {
                                        StatusPill(text = strings.singboxActiveBadge, color = cyber.connected)
                                    }
                                    if (worker.supportsTunnel) {
                                        StatusPill(text = "VLESS-WS", color = cyber.accentPrimary)
                                    }
                                }
                                worker.subdomainUrl?.let { url ->
                                    Text(
                                        AppLocaleManager.ltrIsolate(url),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                worker.lastHealthOk?.let { ok ->
                                    Text(
                                        text = if (ok) {
                                            AppLocaleManager.ltrIsolate(
                                                "Healthy (${worker.lastHealthLatencyMs ?: 0} ms)" +
                                                    if (worker.lastHealthColo.isNotBlank()) " • ${worker.lastHealthColo}" else ""
                                            )
                                        } else {
                                            "Unhealthy (${worker.lastDiagnostic?.errorCode ?: "ERR"})"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ok) cyber.connected else cyber.error
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onTestWorkerHealth(worker) }) {
                                    Icon(
                                        CyberIcons.HeartPulse,
                                        contentDescription = strings.cfTestHealthBtn,
                                        tint = cyber.connected,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(onClick = { pendingUpdateWorker = worker }) {
                                    Icon(
                                        CyberIcons.Upload,
                                        contentDescription = strings.cfUpdateWorkerBtn,
                                        tint = cyber.accentPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(onClick = { pendingDeleteWorker = worker }) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = strings.cfDeleteBtn,
                                        tint = cyber.error
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    managedWorkerTarget = ManagedWorkerTarget(
                                        scriptName = worker.name,
                                        workerUrl = worker.subdomainUrl,
                                        wsPath = "/ws",
                                        cleanEdgeIp = ""
                                    )
                                    onOpenWorkerDashboard(worker.name, worker.subdomainUrl, "/ws", "")
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("Manage", style = MaterialTheme.typography.labelMedium)
                            }
                            if (!isSelected && !worker.subdomainUrl.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { onConnectExistingWorker(worker.name, worker.subdomainUrl!!) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text(strings.singboxSetActiveBtn, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Deployment History
        if (state.deploymentHistory.isNotEmpty()) {
            item(key = "history_card") {
                GlassCard {
                    Text(strings.cfDeploymentHistoryTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    state.deploymentHistory.take(8).forEachIndexed { idx, rec ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate("${rec.action}: ${rec.scriptName}"),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = AppLocaleManager.ltrIsolate(
                                        "${formatDeployTime(rec.timestampEpochMs)} • ${rec.detail}"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(
                                text = if (rec.succeeded) "OK" else "ERR",
                                color = if (rec.succeeded) cyber.connected else cyber.error
                            )
                        }
                        if (idx < state.deploymentHistory.take(8).lastIndex) {
                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = cyber.cardBorder)
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        // Honest technical transparency notice
        item(key = "infra_notice") {
            GlassCard(accentBorder = cyber.connecting.copy(alpha = 0.4f)) {
                Text(
                    text = strings.cfInfraLimitationNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Cloudflare error diagnostics (1101 / 1102 / 1027 / 1016 / 52x)
        item(key = "error_diagnostics") {
            GlassCard(accentBorder = cyber.accentSecondary.copy(alpha = 0.4f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(CyberIcons.Bug, contentDescription = null, tint = cyber.accentSecondary, modifier = Modifier.size(19.dp))
                    Text(strings.cfErrorDiagnosticsTitle, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("1101", "1102", "1027", "1016", "520", "522", "525", "526").forEach { code ->
                        FilterChip(
                            selected = errorCodeInput == code,
                            onClick = {
                                errorCodeInput = code
                                onAnalyzeErrorCode(code)
                            },
                            label = { Text(code) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = errorCodeInput,
                        onValueChange = { errorCodeInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Code (1101, 522…)") }
                    )
                    Button(onClick = { onAnalyzeErrorCode(errorCodeInput) }) {
                        Text(strings.cfAnalyzeErrorBtn)
                    }
                }

                state.analyzedDiagnostic?.let { report ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (strings.language == AppLanguage.PERSIAN) report.summaryFa else report.summaryEn,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (report.isPlatformLimitation) cyber.connecting else cyber.accentPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    report.rootCauses.forEach { cause ->
                        Text("• $cause", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    report.remediationSteps.forEach { step ->
                        Text("✓ $step", style = MaterialTheme.typography.bodySmall, color = cyber.connected)
                    }
                }
            }
        }
    }
}

private data class ManagedWorkerTarget(
    val scriptName: String,
    val workerUrl: String?,
    val wsPath: String,
    val cleanEdgeIp: String
)

private fun formatDeployTime(epochMs: Long): String {
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.US)
    return fmt.format(Date(epochMs))
}
