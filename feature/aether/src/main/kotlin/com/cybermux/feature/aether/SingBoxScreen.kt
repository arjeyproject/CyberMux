package com.cybermux.feature.aether

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.CyberIcons
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.VpnEngineType
import com.cybermux.vpn.config.SingBoxConfigValidator
import com.cybermux.vpn.config.SingBoxValidationReport

/**
 * Dedicated sing-box Configuration Importer & Profile Manager (sing-box v1.14.11).
 * Supports Clipboard, JSON/TXT File picker, Gallery QR Image decoding (no camera permission),
 * and manual text paste with strict JSON/schema validation, unsupported-option warnings,
 * secret-free readable preview, rename/edit/delete, active profile indicator, and 1-tap connect.
 */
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
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val singBoxProfiles = remember(profiles) {
        profiles.filter { it.engineType == VpnEngineType.SING_BOX }
    }

    var rawDraft by remember { mutableStateOf("") }
    var nameDraft by remember { mutableStateOf("") }
    var showPasteBox by remember { mutableStateOf(false) }
    var validationReport by remember { mutableStateOf<SingBoxValidationReport?>(null) }
    var localImportError by remember { mutableStateOf<String?>(null) }

    var editingProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var pendingDeleteProfile by remember { mutableStateOf<ProxyProfile?>(null) }

    fun inspectDraft(text: String, preferredName: String = "") {
        rawDraft = text
        localImportError = null
        val report = SingBoxConfigValidator.validateAndInspect(text, customName = preferredName)
        validationReport = report
        if (report.preview != null && nameDraft.isBlank()) {
            nameDraft = report.preview!!.suggestedName
        }
    }

    // SAF JSON / Text File Picker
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

    // Edit / Rename Profile Dialog
    editingProfile?.let { existing ->
        var editName by remember(existing) { mutableStateOf(existing.name) }
        var editRaw by remember(existing) { mutableStateOf(existing.rawConfig) }
        val liveCheck = remember(editRaw, editName) {
            SingBoxConfigValidator.validateAndInspect(editRaw, customName = editName)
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
                        label = { Text("URI or sing-box JSON") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!liveCheck.isValid) {
                        liveCheck.errors.take(2).forEach { e ->
                            Text(e, style = MaterialTheme.typography.bodySmall, color = cyber.error)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = liveCheck.isValid,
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
            text = { Text("This removes the saved sing-box configuration from CyberMux.") },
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item(key = "top_bar") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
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

        // Import Actions Card
        item(key = "import_actions") {
            GlassCard(accentBorder = cyber.accentPrimary.copy(alpha = 0.35f)) {
                Text(strings.singboxImportHeader, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))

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
                        onClick = { qrImagePicker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Icon(CyberIcons.QrCode, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.singboxImportQrBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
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
                        label = { Text("vless://, vmess://, trojan://, ss://, hy2://, tuic://, or JSON") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                localImportError?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = cyber.error)
                }
            }
        }

        // Validated Configuration Preview Card (secret-free)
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

        // Saved Profiles Header
        item(key = "saved_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.singboxSavedProfilesTitle, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${singBoxProfiles.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = cyber.accentPrimary
                )
            }
        }

        if (singBoxProfiles.isEmpty()) {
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
            items(singBoxProfiles, key = { it.id }) { profile ->
                val isActive = profile.id == activeProfileId || (activeProfileId.isBlank() && singBoxProfiles.firstOrNull()?.id == profile.id)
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
                            IconButton(onClick = { onTestProfile(profile) }, modifier = Modifier.size(36.dp)) {
                                Icon(CyberIcons.Speed, contentDescription = strings.aetherTestBtn, tint = cyber.connecting, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { editingProfile = profile }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Edit, contentDescription = strings.editAction, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { pendingDeleteProfile = profile }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.deleteAction, tint = cyber.error, modifier = Modifier.size(18.dp))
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
                        if (!isActive) {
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
                                onSelectActiveProfile(profile.id)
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
