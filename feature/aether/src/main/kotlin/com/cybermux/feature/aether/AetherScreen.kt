package com.cybermux.feature.aether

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AetherScreen(
    tunnelState: TunnelState,
    selectedAetherMode: AetherProtocolMode,
    profiles: List<ProxyProfile>,
    engineLogs: List<String>,
    importFeedback: String?,
    onSelectAetherMode: (AetherProtocolMode) -> Unit,
    onConnectAether: (mode: AetherProtocolMode, nat64: String, exitFilter: String) -> Unit,
    onDisconnect: () -> Unit,
    onImportProfile: (name: String, rawConfig: String) -> Unit,
    onUpdateProfile: (profile: ProxyProfile, newName: String, newRawConfig: String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onConnectProfile: (ProxyProfile) -> Unit,
    onTestProfile: (ProxyProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    var nat64Country by rememberSaveable { mutableStateOf("auto") }
    var exitFilter by rememberSaveable { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ProxyProfile?>(null) }

    val isAetherActive = (tunnelState as? TunnelState.Connected)?.engine == VpnEngineType.AETHER_MASQUE ||
        (tunnelState as? TunnelState.Connecting)?.engine == VpnEngineType.AETHER_MASQUE

    if (showImportDialog || editingProfile != null) {
        val editing = editingProfile
        var nameInput by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
        var configInput by remember(editing) { mutableStateOf(editing?.rawConfig.orEmpty()) }
        AlertDialog(
            onDismissRequest = {
                showImportDialog = false
                editingProfile = null
            },
            title = { Text(if (editing == null) strings.aetherAddProfileTitle else "${strings.saveAction} ${editing.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        label = { Text("Profile Name (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = configInput,
                        onValueChange = { configInput = it },
                        minLines = 4,
                        maxLines = 8,
                        label = { Text("vless://, vmess://, trojan://, ss://, hy2://, tuic://, WG .conf, or JSON") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = configInput.isNotBlank(),
                    onClick = {
                        if (editing == null) {
                            onImportProfile(nameInput, configInput)
                        } else {
                            onUpdateProfile(editing, nameInput.ifBlank { editing.name }, configInput)
                        }
                        showImportDialog = false
                        editingProfile = null
                    }
                ) { Text(strings.saveAction) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showImportDialog = false
                    editingProfile = null
                }) { Text(strings.cancelAction) }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Column {
                Text(strings.aetherTitle, style = MaterialTheme.typography.headlineSmall)
                Text(
                    strings.aetherSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Honest engine scope card
        item(key = "notice") {
            GlassCard(accentBorder = cyber.accentCyan.copy(alpha = 0.35f)) {
                Text(
                    text = strings.aetherHonestNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Official Aether Core v2.5.0 Controls
        item(key = "aether_core_card") {
            GlassCard(accentBorder = if (isAetherActive) cyber.connected else cyber.glassBorder) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.aetherProtocolLabel, style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        text = if (isAetherActive) strings.statusConnected else "Aether v2.5.0",
                        color = if (isAetherActive) cyber.connected else cyber.accentCyan
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AetherProtocolMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedAetherMode == mode,
                            onClick = { onSelectAetherMode(mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }

                if (selectedAetherMode == AetherProtocolMode.GOOL_NAT64) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(strings.aetherNat64Label, style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("auto", "NL", "GB", "FI", "US", "off").forEach { region ->
                            FilterChip(
                                selected = nat64Country == region,
                                onClick = { nat64Country = region },
                                label = { Text(region) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = exitFilter,
                    onValueChange = { exitFilter = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.aetherExitFilterLabel) }
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isAetherActive) {
                        Button(
                            onClick = onDisconnect,
                            colors = ButtonDefaults.buttonColors(containerColor = cyber.error),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.tapToDisconnect)
                        }
                    } else {
                        Button(
                            onClick = { onConnectAether(selectedAetherMode, nat64Country, exitFilter) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.aetherConnectBtn)
                        }
                    }
                }
            }
        }

        // Saved Profiles (sing-box & WireGuard)
        item(key = "profiles_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.aetherProfilesTitle, style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { showImportDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.aetherImportProfileBtn)
                }
            }
        }

        importFeedback?.let { fb ->
            item(key = "import_fb") {
                GlassCard(accentBorder = cyber.accentCyan) {
                    Text(fb, style = MaterialTheme.typography.bodySmall, color = cyber.accentCyan)
                }
            }
        }

        if (profiles.isEmpty()) {
            item(key = "empty_profiles") {
                GlassCard {
                    Text(
                        text = "No custom sing-box or WireGuard profiles saved yet. Tap Import to add vless://, vmess://, trojan://, ss://, hysteria2://, tuic://, WireGuard .conf, or JSON.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(profiles, key = { it.id }) { profile ->
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = AppLocaleManager.ltrIsolate(
                                    "${profile.protocol.name} • ${profile.host}:${profile.port}" +
                                        (profile.lastLatencyMs?.let { " • ${it}ms" } ?: "")
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.accentCyan
                            )
                        }
                        Row {
                            IconButton(onClick = { onTestProfile(profile) }) {
                                Icon(Icons.Rounded.Speed, contentDescription = strings.aetherTestBtn, tint = cyber.connecting)
                            }
                            IconButton(onClick = { editingProfile = profile }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit")
                            }
                            IconButton(onClick = { onDeleteProfile(profile.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.deleteAction, tint = cyber.error)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = { onConnectProfile(profile) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("${strings.tapToConnect} (${profile.engineType.name})")
                    }
                }
            }
        }

        // Redacted Engine Diagnostic Logs
        if (engineLogs.isNotEmpty()) {
            item(key = "logs_card") {
                GlassCard {
                    Text(strings.aetherEngineLogsTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    engineLogs.takeLast(12).forEach { line ->
                        Text(
                            text = AppLocaleManager.ltrIsolate(line),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
