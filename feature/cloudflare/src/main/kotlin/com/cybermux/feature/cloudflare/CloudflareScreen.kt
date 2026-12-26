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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import com.cybermux.core.model.WorkerTemplateKind

data class CloudflareUiState(
    val isLoading: Boolean = false,
    val account: CloudflareAccountInfo? = null,
    val workers: List<CloudflareWorkerSummary> = emptyList(),
    val activeWorkerName: String = "",
    val activeWorkerUrl: String = "",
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
    onCreateMyWorker: (String, WorkerTemplateKind) -> Unit,
    onUpdateWorker: (CloudflareWorkerSummary, WorkerTemplateKind) -> Unit,
    onConnectExistingWorker: (String, String) -> Unit,
    onDeleteWorker: (String) -> Unit,
    onTestWorkerHealth: (CloudflareWorkerSummary) -> Unit,
    onAnalyzeErrorCode: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val clipboard = LocalClipboardManager.current

    var tokenInput by remember { mutableStateOf("") }
    var workerNameInput by rememberSaveable { mutableStateOf("") }
    var selectedTemplate by rememberSaveable { mutableStateOf(WorkerTemplateKind.HEALTH_DIAGNOSTICS) }
    var errorCodeInput by rememberSaveable { mutableStateOf("1101") }
    var showConnectExistingDialog by rememberSaveable { mutableStateOf(false) }
    var existingNameInput by rememberSaveable { mutableStateOf("") }
    var existingUrlInput by rememberSaveable { mutableStateOf("") }
    var pendingDeleteWorker by remember { mutableStateOf<CloudflareWorkerSummary?>(null) }
    var deleteConfirmationText by remember { mutableStateOf("") }
    var pendingUpdateWorker by remember { mutableStateOf<CloudflareWorkerSummary?>(null) }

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

        // Active connected Worker spotlight card (shown whenever user deployed or connected a Worker)
        if (state.activeWorkerUrl.isNotBlank()) {
            item(key = "active_worker") {
                val activeWorker = state.workers.firstOrNull {
                    it.name == state.activeWorkerName || it.subdomainUrl == state.activeWorkerUrl
                } ?: CloudflareWorkerSummary(
                    name = state.activeWorkerName.ifBlank { "cybermux-worker" },
                    subdomainUrl = state.activeWorkerUrl
                )
                GlassCard(accentBorder = cyber.connected.copy(alpha = 0.65f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.cfActiveWorkerTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = cyber.connected,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = activeWorker.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = AppLocaleManager.ltrIsolate(state.activeWorkerUrl),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            activeWorker.lastHealthOk?.let { ok ->
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = if (ok) {
                                        AppLocaleManager.ltrIsolate("Healthy • ${activeWorker.lastHealthLatencyMs ?: 0} ms")
                                    } else {
                                        "Error ${activeWorker.lastDiagnostic?.errorCode ?: "Check failed"}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (ok) cyber.connected else cyber.error
                                )
                            }
                        }
                        StatusPill(
                            text = if (activeWorker.lastHealthOk == false) strings.statusError else strings.badgeVerified,
                            color = if (activeWorker.lastHealthOk == false) cyber.error else cyber.connected
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onTestWorkerHealth(activeWorker) },
                            enabled = !state.isLoading,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(CyberIcons.HeartPulse, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.cfTestHealthBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(state.activeWorkerUrl)) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(CyberIcons.Copy, contentDescription = strings.copyAction, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.copyAction)
                        }
                    }
                }
            }
        }

        // Section A: Account Connection & Guided Token Setup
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
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cyber.cardSecondary,
                        border = BorderStroke(1.dp, cyber.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.cfRequiredPermsLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = cyber.accentPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    // Prominent primary CTA: GET CLOUDFLARE TOKEN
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

        // Section B: One-Tap Automatic Worker Creation (when account connected)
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
                        placeholder = { Text("cybermux-edge-auto") }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onCreateMyWorker(workerNameInput.trim(), selectedTemplate) },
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
                                            AppLocaleManager.ltrIsolate("Healthy (${worker.lastHealthLatencyMs ?: 0} ms)")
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
                        if (!isSelected && !worker.subdomainUrl.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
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
