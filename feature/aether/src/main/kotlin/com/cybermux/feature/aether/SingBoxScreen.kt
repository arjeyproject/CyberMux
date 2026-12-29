package com.cybermux.feature.aether

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.CyberTopAppBar
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.CountryFlagHelper
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ProxyProtocol
import com.cybermux.core.model.PublicProxyEndpoint
import com.cybermux.core.model.VpnEngineType
import com.cybermux.vpn.config.ConfigParseResult
import com.cybermux.vpn.config.ProfileBundleManager
import com.cybermux.vpn.config.ProxyUriParser
import com.cybermux.vpn.config.SingBoxConfigValidator
import com.cybermux.vpn.config.SingBoxValidationReport

private enum class ProfileFilterTab {
    ALL, SING_BOX, WIREGUARD, PUBLIC_PROXIES
}

/**
 * Unified Connection Profiles Manager supporting both sing-box (v1.14.11 URIs & JSON),
 * WireGuard (.conf) profiles, and validated free/user-provided Public Proxy endpoints.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SingBoxScreen(
    profiles: List<ProxyProfile>,
    activeProfileId: String,
    feedback: String?,
    onSaveValidatedProfile: (ProxyProfile) -> Unit,
    onUpdateProfile: (existing: ProxyProfile, newName: String, newRawConfig: String) -> Unit,
    onSelectActiveProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onConnectProfile: (ProxyProfile) -> Unit,
    onTestProfile: (ProxyProfile) -> Unit,
    onExportBackupJson: () -> String,
    onRestoreBackupJson: (String) -> Unit,
    publicProxies: List<PublicProxyEndpoint> = emptyList(),
    isVerifyingProxies: Boolean = false,
    onImportPublicProxies: (rawText: String, sourceLabel: String) -> Unit = { _, _ -> },
    onVerifyPublicProxies: () -> Unit = {},
    onPruneDeadPublicProxies: () -> Unit = {},
    onDeletePublicProxy: (String) -> Unit = {},
    onConnectPublicProxy: (PublicProxyEndpoint) -> Unit = {},
    onImportSubscriptionUrl: (String) -> Unit = {},
    onSaveBatchProfiles: (List<ProxyProfile>) -> Unit = {},
    onSelectFastestProfile: () -> Unit = {},
    isBusyImportingSub: Boolean = false,
    onBack: (() -> Unit)? = null,
    onOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var selectedFilter by rememberSaveable { mutableStateOf(ProfileFilterTab.ALL) }
    val filteredProfiles = remember(profiles, selectedFilter) {
        when (selectedFilter) {
            ProfileFilterTab.ALL -> profiles
            ProfileFilterTab.SING_BOX -> profiles.filter { it.engineType == VpnEngineType.SING_BOX }
            ProfileFilterTab.WIREGUARD -> profiles.filter { it.protocol == ProxyProtocol.WIREGUARD }
            ProfileFilterTab.PUBLIC_PROXIES -> emptyList()
        }
    }

    var rawDraft by remember { mutableStateOf("") }
    var nameDraft by remember { mutableStateOf("") }
    var showPasteBox by remember { mutableStateOf(false) }
    var validationReport by remember { mutableStateOf<SingBoxValidationReport?>(null) }
    var wireGuardCandidate by remember { mutableStateOf<ProxyProfile?>(null) }
    var batchCandidates by remember { mutableStateOf<List<ProxyProfile>>(emptyList()) }
    var duplicateMatch by remember { mutableStateOf<ProxyProfile?>(null) }
    var localImportError by remember { mutableStateOf<String?>(null) }

    var editingProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var pendingDeleteProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var showImportPublicProxyDialog by rememberSaveable { mutableStateOf(false) }
    var showSubscriptionDialog by rememberSaveable { mutableStateOf(false) }
    var subscriptionUrlDraft by remember { mutableStateOf("") }
    var publicProxyDraft by remember { mutableStateOf("") }
    var publicProxySourceDraft by remember { mutableStateOf("User Provided") }

    fun inspectDraft(text: String, preferredName: String = "") {
        rawDraft = text
        localImportError = null
        wireGuardCandidate = null
        batchCandidates = emptyList()
        duplicateMatch = null
        validationReport = null

        val trimmed = text.trim()
        if (trimmed.isBlank()) return

        // Detect WireGuard INI config automatically alongside sing-box configs
        if (trimmed.contains("[Interface]", ignoreCase = true) && trimmed.contains("[Peer]", ignoreCase = true)) {
            when (val wg = ProxyUriParser.parseProfile(trimmed, fallbackName = preferredName)) {
                is ConfigParseResult.Ok -> {
                    wireGuardCandidate = wg.value
                    duplicateMatch = ProfileBundleManager.findDuplicate(wg.value, profiles)
                    if (nameDraft.isBlank()) nameDraft = wg.value.name
                }
                is ConfigParseResult.Error -> {
                    localImportError = wg.message
                }
            }
            return
        }

        // Detect OpenVPN (.ovpn) config automatically
        if (trimmed.lineSequence().any { it.trim().startsWith("remote ", ignoreCase = true) } &&
            (trimmed.contains("<ca>", ignoreCase = true) || trimmed.contains("proto ", ignoreCase = true))
        ) {
            when (val ovpn = ProxyUriParser.parseProfile(trimmed, fallbackName = preferredName)) {
                is ConfigParseResult.Ok -> {
                    wireGuardCandidate = ovpn.value
                    duplicateMatch = ProfileBundleManager.findDuplicate(ovpn.value, profiles)
                    if (nameDraft.isBlank()) nameDraft = ovpn.value.name
                }
                is ConfigParseResult.Error -> {
                    localImportError = ovpn.message
                }
            }
            return
        }

        // Detect multi-line link batches or Base64 subscription payloads
        if (!trimmed.startsWith("{")) {
            val (multi, multiErrors) = ProxyUriParser.parseMultipleProfiles(trimmed)
            if (multi.size > 1) {
                batchCandidates = multi
                if (multiErrors > 0) {
                    localImportError = "Parsed ${multi.size} valid configs ($multiErrors invalid lines skipped)."
                }
                return
            }
        }

        val report = SingBoxConfigValidator.validateAndInspect(trimmed, customName = preferredName)
        validationReport = report
        report.profile?.let { parsed ->
            duplicateMatch = ProfileBundleManager.findDuplicate(parsed, profiles)
        }
        if (report.preview != null && nameDraft.isBlank()) {
            nameDraft = report.preview!!.suggestedName
        }
    }

    // SAF JSON / CONF / OVPN / Text File Picker
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read selected file.")
            }.onSuccess { text ->
                nameDraft = ""
                showPasteBox = true
                inspectDraft(text)
            }.onFailure { err ->
                localImportError = err.message ?: "Failed to read configuration file."
            }
        }
    }

    // Permission-free Gallery QR Code Image Picker
    val qrImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            QrImageDecoder.decodeFromUri(context, uri)
                .onSuccess { decoded ->
                    nameDraft = ""
                    showPasteBox = true
                    inspectDraft(decoded)
                }
                .onFailure { err ->
                    localImportError = "Could not decode QR code from image: ${err.message ?: "no QR detected"}"
                }
        }
    }

    // SAF Backup Export (CreateDocument)
    val backupExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val payload = onExportBackupJson()
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(payload) }
                    ?: error("Could not open output file.")
            }.onFailure { err ->
                localImportError = "Backup failed: ${err.message}"
            }
        }
    }

    // SAF Backup Restore (OpenDocument)
    val backupRestorer = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not read backup file.")
            }.onSuccess { json ->
                onRestoreBackupJson(json)
            }.onFailure { err ->
                localImportError = "Restore failed: ${err.message}"
            }
        }
    }

    // Subscription URL Import Dialog
    if (showSubscriptionDialog) {
        AlertDialog(
            onDismissRequest = { showSubscriptionDialog = false },
            title = { Text(strings.singboxSubUrlBtn) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a trusted HTTPS subscription URL returning Base64 or multi-line VLESS, VMess, Trojan, SS, Hysteria2, or TUIC links.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = subscriptionUrlDraft,
                        onValueChange = { subscriptionUrlDraft = it.trim() },
                        singleLine = true,
                        label = { Text("https://example.com/sub") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = subscriptionUrlDraft.startsWith("https://", ignoreCase = true) && !isBusyImportingSub,
                    onClick = {
                        onImportSubscriptionUrl(subscriptionUrlDraft)
                        subscriptionUrlDraft = ""
                        showSubscriptionDialog = false
                    }
                ) { Text(strings.aetherImportProfileBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showSubscriptionDialog = false }) { Text(strings.cancelAction) }
            }
        )
    }

    // Edit / Rename Profile Dialog
    editingProfile?.let { existing ->
        var editName by remember(existing) { mutableStateOf(existing.name) }
        var editRaw by remember(existing) { mutableStateOf(existing.rawConfig) }
        val isWgOrOvpn = existing.protocol == ProxyProtocol.WIREGUARD ||
            existing.protocol == ProxyProtocol.OPENVPN ||
            editRaw.contains("[Interface]", ignoreCase = true)
        val isValidEdit = remember(editRaw, editName, isWgOrOvpn) {
            if (isWgOrOvpn) {
                ProxyUriParser.parseProfile(editRaw, fallbackName = editName) is ConfigParseResult.Ok
            } else {
                SingBoxConfigValidator.validateAndInspect(editRaw, customName = editName).isValid
            }
        }
        AlertDialog(
            onDismissRequest = { editingProfile = null },
            title = { Text("${strings.editAction}: ${existing.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        singleLine = true,
                        label = { Text("Profile Name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editRaw,
                        onValueChange = { editRaw = it },
                        minLines = 4,
                        maxLines = 8,
                        label = { Text(if (isWgOrOvpn) "WireGuard / OpenVPN Config" else "URI or sing-box JSON") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!isValidEdit) {
                        Text(
                            text = "Invalid syntax — check fields before saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cyber.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = isValidEdit,
                    onClick = {
                        onUpdateProfile(existing, editName.ifBlank { existing.name }, editRaw)
                        editingProfile = null
                    }
                ) { Text(strings.saveAction) }
            },
            dismissButton = {
                TextButton(onClick = { editingProfile = null }) { Text(strings.cancelAction) }
            }
        )
    }

    // Delete Confirmation Dialog
    pendingDeleteProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteProfile = null },
            title = { Text("${strings.deleteAction} ${target.name}?") },
            text = { Text("This removes the saved profile from MuxVpn.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                    onClick = {
                        onDeleteProfile(target.id)
                        pendingDeleteProfile = null
                    }
                ) { Text(strings.deleteAction) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteProfile = null }) { Text(strings.cancelAction) }
            }
        )
    }

    // Import Public Proxies Dialog
    if (showImportPublicProxyDialog) {
        AlertDialog(
            onDismissRequest = { showImportPublicProxyDialog = false },
            title = { Text(strings.publicProxiesImportBtn) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.publicProxiesWarning,
                        style = MaterialTheme.typography.bodySmall,
                        color = cyber.connecting
                    )
                    OutlinedTextField(
                        value = publicProxySourceDraft,
                        onValueChange = { publicProxySourceDraft = it },
                        singleLine = true,
                        label = { Text("Source Label") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = publicProxyDraft,
                        onValueChange = { publicProxyDraft = it },
                        minLines = 4,
                        maxLines = 8,
                        label = { Text("One per line: socks5://ip:port, http://ip:port, or ip:port") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = publicProxyDraft.isNotBlank(),
                    onClick = {
                        onImportPublicProxies(
                            publicProxyDraft,
                            publicProxySourceDraft.trim().ifBlank { "User Provided" }
                        )
                        publicProxyDraft = ""
                        showImportPublicProxyDialog = false
                    }
                ) { Text(strings.saveAction) }
            },
            dismissButton = {
                TextButton(onClick = { showImportPublicProxyDialog = false }) { Text(strings.cancelAction) }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 6.dp,
            bottom = if (onBack == null) 44.dp else 44.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item(key = "top_bar") {
            if (onOpenDrawer != null && onBack == null) {
                CyberTopAppBar(
                    onOpenDrawer = onOpenDrawer,
                    title = strings.singboxTitle,
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = { backupExporter.launch("muxvpn-profiles-backup.json") },
                                enabled = profiles.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = CyberIcons.Download,
                                    contentDescription = strings.profilesBackupBtn,
                                    tint = cyber.accentPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { backupRestorer.launch(arrayOf("application/json", "*/*")) }
                            ) {
                                Icon(
                                    imageVector = CyberIcons.Upload,
                                    contentDescription = strings.profilesRestoreBtn,
                                    tint = cyber.accentPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    onBack?.let { back ->
                        IconButton(onClick = back) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.singboxTitle, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            strings.singboxSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (isBusyImportingSub) {
            item(key = "sub_loading") { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        // Import Actions Card
        item(key = "import_actions") {
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.35f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.singboxImportHeader, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { backupExporter.launch("muxvpn-profiles-backup.json") },
                            enabled = profiles.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(strings.profilesBackupBtn, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(
                            onClick = { backupRestorer.launch(arrayOf("application/json", "*/*")) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(strings.profilesRestoreBtn, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val clipText = clipboard.getText()?.text.orEmpty()
                            if (clipText.isBlank()) {
                                localImportError = "Clipboard is empty."
                            } else {
                                nameDraft = ""
                                showPasteBox = true
                                inspectDraft(clipText)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(CyberIcons.Clipboard, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.singboxClipboardBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(CyberIcons.FileOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.singboxImportFileBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showSubscriptionDialog = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(CyberIcons.Globe, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.singboxSubUrlBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { qrImagePicker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(CyberIcons.QrCode, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.singboxImportQrBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showPasteBox = !showPasteBox },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.singboxPasteBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onSelectFastestProfile,
                        enabled = profiles.size > 1,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(CyberIcons.Speed, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.singboxAutoFastestBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                if (showPasteBox) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        singleLine = true,
                        label = { Text("Profile Name (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = rawDraft,
                        onValueChange = { inspectDraft(it, nameDraft) },
                        minLines = 3,
                        maxLines = 7,
                        label = { Text("Single/Multi links (vless/vmess/trojan/ss/hy2/tuic), Base64 sub, JSON, .conf, or .ovpn") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (batchCandidates.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onSaveBatchProfiles(batchCandidates)
                            batchCandidates = emptyList()
                            rawDraft = ""
                            showPasteBox = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("${strings.saveAction} ${batchCandidates.size} Profiles")
                    }
                }

                localImportError?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = cyber.error)
                }
            }
        }

        // Validated WireGuard .conf Preview
        wireGuardCandidate?.let { wgProfile ->
            item(key = "wg_preview") {
                GlassCard(accentBorder = cyber.connected.copy(alpha = 0.65f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.singboxPreviewTitle, style = MaterialTheme.typography.titleSmall)
                        StatusPill(text = "WireGuard .conf", color = cyber.connected)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = AppLocaleManager.ltrIsolate("WIREGUARD • ${wgProfile.host}:${wgProfile.port}"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = cyber.accentPrimary
                    )
                    duplicateMatch?.let { dup ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "⚠ ${strings.profilesDuplicateWarning}: ${dup.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = cyber.connecting
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val finalProfile = wgProfile.copy(
                                    name = nameDraft.trim().ifBlank { wgProfile.name }.take(64)
                                )
                                onSaveValidatedProfile(finalProfile)
                                rawDraft = ""
                                nameDraft = ""
                                wireGuardCandidate = null
                                duplicateMatch = null
                                showPasteBox = false
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.saveAction)
                        }
                        OutlinedButton(
                            onClick = {
                                rawDraft = ""
                                nameDraft = ""
                                wireGuardCandidate = null
                                duplicateMatch = null
                                showPasteBox = false
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(strings.cancelAction)
                        }
                    }
                }
            }
        }

        // Validated sing-box Configuration Preview Card (secret-free)
        validationReport?.let { report ->
            item(key = "validation_preview") {
                val border = if (report.isValid) cyber.connected else cyber.error
                GlassCard(accentBorder = border.copy(alpha = 0.65f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.singboxPreviewTitle, style = MaterialTheme.typography.titleSmall)
                        StatusPill(
                            text = if (report.isValid) "Valid v${SingBoxConfigValidator.TARGET_SING_BOX_VERSION}" else "Invalid",
                            color = border
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    if (report.errors.isNotEmpty()) {
                        report.errors.forEach { err ->
                            Text("• $err", style = MaterialTheme.typography.bodySmall, color = cyber.error)
                        }
                    }

                    report.preview?.let { pv ->
                        Text(
                            text = AppLocaleManager.ltrIsolate("${pv.protocolLabel} • ${pv.serverHost}:${pv.serverPort}"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cyber.accentPrimary
                        )
                        Text(
                            text = AppLocaleManager.ltrIsolate(
                                "TLS: ${pv.tlsMode} • Transport: ${pv.transport} • Outbounds: ${pv.outboundCount}"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    duplicateMatch?.let { dup ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "⚠ ${strings.profilesDuplicateWarning}: ${dup.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = cyber.connecting
                        )
                    }

                    if (report.warnings.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        report.warnings.forEach { warn ->
                            Text("⚠ $warn", style = MaterialTheme.typography.bodySmall, color = cyber.connecting)
                        }
                    }

                    if (report.isValid && report.profile != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val finalProfile = report.profile!!.copy(
                                        name = nameDraft.trim().ifBlank { report.profile!!.name }.take(64)
                                    )
                                    onSaveValidatedProfile(finalProfile)
                                    rawDraft = ""
                                    nameDraft = ""
                                    validationReport = null
                                    duplicateMatch = null
                                    showPasteBox = false
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.saveAction)
                            }
                            OutlinedButton(
                                onClick = {
                                    rawDraft = ""
                                    nameDraft = ""
                                    validationReport = null
                                    duplicateMatch = null
                                    showPasteBox = false
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(strings.cancelAction)
                            }
                        }
                    }
                }
            }
        }

        if (!feedback.isNullOrBlank()) {
            item(key = "feedback") {
                GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.5f), contentPadding = PaddingValues(12.dp)) {
                    Text(feedback, style = MaterialTheme.typography.bodySmall, color = cyber.accentPrimary)
                }
            }
        }

        // Saved Profiles Header & Engine Filter Chips
        item(key = "saved_header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.singboxSavedProfilesTitle, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (selectedFilter == ProfileFilterTab.PUBLIC_PROXIES) {
                            "${publicProxies.size}"
                        } else {
                            "${filteredProfiles.size}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = cyber.accentPrimary
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedFilter == ProfileFilterTab.ALL,
                        onClick = { selectedFilter = ProfileFilterTab.ALL },
                        label = { Text("${strings.profilesFilterAll} (${profiles.size})") }
                    )
                    FilterChip(
                        selected = selectedFilter == ProfileFilterTab.SING_BOX,
                        onClick = { selectedFilter = ProfileFilterTab.SING_BOX },
                        label = { Text("sing-box (${profiles.count { it.engineType == VpnEngineType.SING_BOX }})") }
                    )
                    FilterChip(
                        selected = selectedFilter == ProfileFilterTab.WIREGUARD,
                        onClick = { selectedFilter = ProfileFilterTab.WIREGUARD },
                        label = { Text("WireGuard (${profiles.count { it.protocol == ProxyProtocol.WIREGUARD }})") }
                    )
                    FilterChip(
                        selected = selectedFilter == ProfileFilterTab.PUBLIC_PROXIES,
                        onClick = { selectedFilter = ProfileFilterTab.PUBLIC_PROXIES },
                        label = { Text("${strings.publicProxiesTab} (${publicProxies.size})") }
                    )
                }
            }
        }

        if (selectedFilter == ProfileFilterTab.PUBLIC_PROXIES) {
            item(key = "public_proxy_warning") {
                GlassCard(accentBorder = cyber.connecting.copy(alpha = 0.55f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = cyber.connecting, modifier = Modifier.size(19.dp))
                        Text(
                            text = strings.publicProxiesWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    if (isVerifyingProxies) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = cyber.accentPrimary)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showImportPublicProxyDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(strings.publicProxiesImportBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onVerifyPublicProxies,
                            enabled = publicProxies.isNotEmpty() && !isVerifyingProxies,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.publicProxiesTestAllBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onPruneDeadPublicProxies,
                            enabled = publicProxies.isNotEmpty() && !isVerifyingProxies,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(strings.publicProxiesPruneBtn, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }

            if (publicProxies.isEmpty()) {
                item(key = "empty_public_proxies") {
                    GlassCard {
                        Text(
                            text = "No public proxies imported yet. Paste socks5:// or http:// proxy endpoints to verify real exit IP, latency, and AI reachability before connecting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(publicProxies, key = { "pp_${it.id}" }) { ep ->
                    val statusColor = when {
                        ep.verifiedReachable -> cyber.connected
                        ep.consecutiveFailures > 0 -> cyber.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    GlassCard(accentBorder = statusColor.copy(alpha = 0.45f), contentPadding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppLocaleManager.ltrIsolate("${ep.protocol.name} • ${ep.host}:${ep.port}"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val flag = CountryFlagHelper.toFlagEmoji(ep.verifiedCountryCode)
                                Text(
                                    text = AppLocaleManager.ltrIsolate(
                                        buildString {
                                            append(ep.sourceLabel)
                                            if (ep.verifiedExitIp.isNotBlank()) {
                                                append(" • Exit: ")
                                                if (flag.isNotBlank()) append("$flag ")
                                                append(ep.verifiedExitIp)
                                            }
                                            ep.latencyMs?.let { append(" • ${it}ms") }
                                            if (ep.aiReachable == true) append(" • AI OK")
                                            else if (ep.aiReachable == false) append(" • AI Blocked")
                                        }
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                ep.lastError?.takeIf { it.isNotBlank() && !ep.verifiedReachable }?.let { err ->
                                    Text(err, style = MaterialTheme.typography.labelSmall, color = cyber.error)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                StatusPill(
                                    text = when {
                                        ep.verifiedReachable -> strings.badgeVerified
                                        ep.consecutiveFailures > 0 -> strings.badgeUnavailable
                                        else -> strings.badgeUntested
                                    },
                                    color = statusColor
                                )
                                IconButton(onClick = { onDeletePublicProxy(ep.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Delete, contentDescription = strings.deleteAction, tint = cyber.error, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                        if (ep.verifiedReachable) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { onConnectPublicProxy(ep) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(vertical = 7.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.connectAction)
                            }
                        }
                    }
                }
            }
        } else if (filteredProfiles.isEmpty()) {
            item(key = "empty_profiles") {
                GlassCard {
                    Text(
                        text = strings.singboxNoProfiles,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredProfiles, key = { it.id }) { profile ->
                val isActive = profile.id == activeProfileId ||
                    (activeProfileId.isBlank() && profile.engineType == VpnEngineType.SING_BOX &&
                        filteredProfiles.firstOrNull { it.engineType == VpnEngineType.SING_BOX }?.id == profile.id)
                GlassCard(
                    accentBorder = if (isActive) cyber.accentPrimary else cyber.cardBorder,
                    contentPadding = PaddingValues(13.dp)
                ) {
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
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isActive) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = cyber.connected.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, cyber.connected.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = strings.singboxActiveBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cyber.connected,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "${profile.protocol.name} • ${profile.host}:${profile.port}" +
                                        (profile.lastLatencyMs?.let { " • ${it}ms" } ?: "")
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.accentPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row {
                            IconButton(onClick = { onTestProfile(profile) }, modifier = Modifier.size(34.dp)) {
                                Icon(CyberIcons.Speed, contentDescription = strings.aetherTestBtn, tint = cyber.connecting, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "MuxVpn Profile: ${profile.name}")
                                        putExtra(Intent.EXTRA_TEXT, profile.rawConfig)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, strings.profilesShareBtn))
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(CyberIcons.Share, contentDescription = strings.profilesShareBtn, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { editingProfile = profile }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Edit, contentDescription = strings.editAction, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { pendingDeleteProfile = profile }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.deleteAction, tint = cyber.error, modifier = Modifier.size(17.dp))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = cyber.cardBorder)
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isActive && profile.engineType == VpnEngineType.SING_BOX) {
                            OutlinedButton(
                                onClick = { onSelectActiveProfile(profile.id) },
                                modifier = Modifier.weight(0.85f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(vertical = 8.dp)
                            ) {
                                Text(strings.singboxSetActiveBtn)
                            }
                        }
                        Button(
                            onClick = {
                                if (profile.engineType == VpnEngineType.SING_BOX) {
                                    onSelectActiveProfile(profile.id)
                                }
                                onConnectProfile(profile)
                            },
                            modifier = Modifier.weight(1.15f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.connectAction)
                        }
                    }
                }
            }
        }
    }
}
