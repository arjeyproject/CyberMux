package com.cybermux.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cybermux.core.designsystem.GlassCard
import com.cybermux.core.designsystem.LocalCyberColors
import com.cybermux.core.designsystem.MetricTile
import com.cybermux.core.designsystem.StatusPill
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.localization.LocalCyberStrings
import com.cybermux.core.model.AdminDashboardSnapshot
import com.cybermux.core.model.AdminSession

data class AdminUiState(
    val isLoading: Boolean = false,
    val session: AdminSession? = null,
    val dashboard: AdminDashboardSnapshot? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

@Composable
fun AdminScreen(
    state: AdminUiState,
    defaultWorkerUrl: String,
    onAuthenticate: (workerUrl: String, accessCode: String) -> Unit,
    onRefreshDashboard: () -> Unit,
    onUpdateRemoteConfig: (
        maintenanceMode: Boolean,
        scannerEnabled: Boolean,
        featureFlags: Map<String, Boolean>,
        protocolAvailability: Map<String, Boolean>
    ) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalCyberStrings.current
    val cyber = LocalCyberColors.current

    var workerUrl by rememberSaveable(defaultWorkerUrl) { mutableStateOf(defaultWorkerUrl) }
    var accessCode by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.closeAction)
                    }
                    Column {
                        Text(strings.adminTitle, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            strings.adminSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (state.session != null) {
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = strings.adminSignOutBtn, tint = cyber.error)
                    }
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
            item(key = "msg") {
                GlassCard(accentBorder = cyber.connected) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = cyber.connected)
                }
            }
        }

        val session = state.session
        if (session == null || session.isExpired()) {
            item(key = "auth_card") {
                GlassCard(accentBorder = cyber.accentIndigo.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = cyber.accentIndigo)
                        Text(strings.adminSecurityNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = workerUrl,
                        onValueChange = { workerUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(strings.adminWorkerUrlLabel) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = accessCode,
                        onValueChange = { accessCode = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text(strings.adminAccessCodeLabel) }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            onAuthenticate(workerUrl, accessCode)
                            accessCode = ""
                        },
                        enabled = !state.isLoading && workerUrl.startsWith("https://") && accessCode.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.adminSignInBtn)
                    }
                }
            }
        } else {
            val dash = state.dashboard
            item(key = "session_banner") {
                GlassCard(accentBorder = cyber.connected.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Owner: ${session.ownerLabel}", style = MaterialTheme.typography.titleSmall)
                            val minsLeft = ((session.expiresAtEpochMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
                            Text(
                                text = AppLocaleManager.ltrIsolate("Session expires in ~${minsLeft}m • ${dash?.edgeColo.orEmpty()}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = cyber.accentCyan
                            )
                        }
                        StatusPill(text = dash?.serviceHealth?.uppercase() ?: "AUTH", color = cyber.connected)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onRefreshDashboard, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.retryAction)
                    }
                }
            }

            if (dash != null) {
                item(key = "metrics_row") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricTile(label = "Release", value = AppLocaleManager.ltrIsolate(dash.latestReleaseTag), modifier = Modifier.weight(1f))
                        MetricTile(label = "Sessions", value = dash.activeSessionsCount.toString(), modifier = Modifier.weight(1f), accent = cyber.connected)
                        MetricTile(label = "Workers", value = dash.workerDeploymentsCount.toString(), modifier = Modifier.weight(1f), accent = cyber.accentIndigo)
                    }
                }

                // Maintenance Mode & Scanner Toggle
                item(key = "controls_card") {
                    GlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.adminMaintenanceMode, style = MaterialTheme.typography.titleSmall)
                            Switch(
                                checked = dash.maintenanceMode,
                                onCheckedChange = { next ->
                                    onUpdateRemoteConfig(next, dash.scannerEnabled, dash.featureFlags, dash.protocolAvailability)
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Endpoint Scanner Enabled", style = MaterialTheme.typography.titleSmall)
                            Switch(
                                checked = dash.scannerEnabled,
                                onCheckedChange = { next ->
                                    onUpdateRemoteConfig(dash.maintenanceMode, next, dash.featureFlags, dash.protocolAvailability)
                                }
                            )
                        }
                    }
                }

                // Protocol Availability Controls
                item(key = "protocols_card") {
                    GlassCard {
                        Text(strings.adminProtocolAvailability, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        dash.protocolAvailability.forEach { (proto, enabled) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(proto, style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = enabled,
                                    onCheckedChange = { next ->
                                        val updated = dash.protocolAvailability.toMutableMap().apply { put(proto, next) }
                                        onUpdateRemoteConfig(dash.maintenanceMode, dash.scannerEnabled, dash.featureFlags, updated)
                                    }
                                )
                            }
                        }
                    }
                }

                // Remote Feature Flags
                if (dash.featureFlags.isNotEmpty()) {
                    item(key = "flags_card") {
                        GlassCard {
                            Text(strings.adminFeatureFlags, style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(6.dp))
                            dash.featureFlags.forEach { (flag, enabled) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(flag, style = MaterialTheme.typography.bodySmall)
                                    Switch(
                                        checked = enabled,
                                        onCheckedChange = { next ->
                                            val updated = dash.featureFlags.toMutableMap().apply { put(flag, next) }
                                            onUpdateRemoteConfig(dash.maintenanceMode, dash.scannerEnabled, updated, dash.protocolAvailability)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Audit Logs
                item(key = "audit_header") {
                    Text(strings.adminAuditLogs, style = MaterialTheme.typography.titleMedium)
                }
                items(dash.auditLogs.take(20), key = { it.id.ifBlank { "${it.timestampIso}_${it.action}" } }) { log ->
                    GlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(log.action, style = MaterialTheme.typography.titleSmall, color = cyber.accentCyan)
                            StatusPill(
                                text = log.outcome,
                                color = if (log.outcome.equals("OK", true)) cyber.connected else cyber.error
                            )
                        }
                        Text(
                            text = AppLocaleManager.ltrIsolate("${log.timestampIso} • ${log.actor} • ${log.target}"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
