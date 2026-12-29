package com.cybermux.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cybermux.core.model.AetherOpenerMode
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.AppLanguage
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.AppThemeMode
import com.cybermux.core.model.ConnectionMode
import com.cybermux.core.model.DnsPreset
import com.cybermux.core.model.PsiphonTransportStrategy
import com.cybermux.core.model.SplitTunnelMode
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.model.WarpTransportMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cyberMuxDataStore: DataStore<Preferences> by preferencesDataStore(name = "cybermux_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val AUTO_CONNECT_ON_LAUNCH = booleanPreferencesKey("auto_connect_on_launch")
        val AUTO_SCAN_ON_NETWORK_CHANGE = booleanPreferencesKey("auto_scan_on_network_change")
        val ENABLE_IPV6 = booleanPreferencesKey("enable_ipv6")
        val MTU = intPreferencesKey("mtu")
        val CONNECTION_TIMEOUT_SEC = intPreferencesKey("connection_timeout_sec")
        val DNS_PRESET = stringPreferencesKey("dns_preset")
        val CUSTOM_DNS_PRIMARY = stringPreferencesKey("custom_dns_primary")
        val CUSTOM_DNS_SECONDARY = stringPreferencesKey("custom_dns_secondary")
        val SPLIT_TUNNEL_MODE = stringPreferencesKey("split_tunnel_mode")
        val SPLIT_TUNNEL_PACKAGES = stringSetPreferencesKey("split_tunnel_packages")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val PRIVACY_MINIMAL_LOGS = booleanPreferencesKey("privacy_minimal_logs")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val SELECTED_ENGINE = stringPreferencesKey("selected_engine")
        val SELECTED_AETHER_MODE = stringPreferencesKey("selected_aether_mode")
        val AETHER_SCAN_MODE = stringPreferencesKey("aether_scan_mode")
        val AETHER_OPENER = stringPreferencesKey("aether_opener")
        val AETHER_FRAGMENT_H2 = booleanPreferencesKey("aether_fragment_h2")
        val WARP_TRANSPORT_MODE = stringPreferencesKey("warp_transport_mode")
        val WARP_AMNEZIA_JC = intPreferencesKey("warp_amnezia_jc")
        val WARP_AMNEZIA_JMIN = intPreferencesKey("warp_amnezia_jmin")
        val WARP_AMNEZIA_JMAX = intPreferencesKey("warp_amnezia_jmax")
        val SELECTED_ENDPOINT = stringPreferencesKey("selected_endpoint_address")
        val ACTIVE_SINGBOX_PROFILE_ID = stringPreferencesKey("active_singbox_profile_id")
        val ACTIVE_PERSONAL_WORKER_ID = stringPreferencesKey("active_personal_worker_id")
        val SMART_CONNECT_REMEMBER = booleanPreferencesKey("smart_connect_remember_winners")
        val SCANNER_TIMEOUT_MS = intPreferencesKey("scanner_timeout_ms")
        val SCANNER_CONCURRENCY = intPreferencesKey("scanner_concurrency")
        val SCANNER_PROBES = intPreferencesKey("scanner_probes_per_endpoint")
        val TOR_VPN_MODE = booleanPreferencesKey("tor_vpn_mode")
        val TOR_AUTO_RETRY = booleanPreferencesKey("tor_auto_retry")
        val TOR_EXIT_COUNTRY = stringPreferencesKey("tor_exit_country_code")
        val TOR_UPSTREAM_PROXY = stringPreferencesKey("tor_upstream_proxy")
        val TOR_UPSTREAM_PROXY_ENABLED = booleanPreferencesKey("tor_upstream_proxy_enabled")
        val TOR_UPSTREAM_FALLBACK_DIRECT = booleanPreferencesKey("tor_upstream_fallback_direct")
        val CHAIN_ENABLED = booleanPreferencesKey("chain_enabled")
        val CHAIN_HOP_1 = stringPreferencesKey("chain_hop_1")
        val CHAIN_HOP_2 = stringPreferencesKey("chain_hop_2")
        val PSIPHON_SPONSOR_ID = stringPreferencesKey("psiphon_sponsor_id")
        val PSIPHON_PROPAGATION_CHANNEL_ID = stringPreferencesKey("psiphon_propagation_channel_id")
        val PSIPHON_EGRESS_REGION = stringPreferencesKey("psiphon_egress_region")
        val PSIPHON_TRANSPORT_STRATEGY = stringPreferencesKey("psiphon_transport_strategy")
        val PSIPHON_UPSTREAM_PROXY = stringPreferencesKey("psiphon_upstream_proxy")
        val PSIPHON_EMBEDDED_SERVERS = stringPreferencesKey("psiphon_embedded_servers")
        val ADMIN_WORKER_URL = stringPreferencesKey("admin_worker_url")
        val CONNECTED_WORKER_NAME = stringPreferencesKey("connected_worker_name")
        val CONNECTED_WORKER_URL = stringPreferencesKey("connected_worker_url")
        val CONNECTION_MODE = stringPreferencesKey("connection_mode")
        val UPDATE_SNOOZED_UNTIL = longPreferencesKey("update_snoozed_until_epoch_ms")
        val SNOOZED_RELEASE_TAG = stringPreferencesKey("snoozed_release_tag")
    }

    val preferences: Flow<AppPreferences> = context.cyberMuxDataStore.data.map { p ->
        val rawTorProxy = p[Keys.TOR_UPSTREAM_PROXY] ?: ""
        AppPreferences(
            language = p[Keys.LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.ENGLISH,
            themeMode = p[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.DARK,
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
            autoReconnect = p[Keys.AUTO_RECONNECT] ?: true,
            autoConnectOnLaunch = p[Keys.AUTO_CONNECT_ON_LAUNCH] ?: false,
            autoScanOnNetworkChange = p[Keys.AUTO_SCAN_ON_NETWORK_CHANGE] ?: false,
            enableIpv6 = p[Keys.ENABLE_IPV6] ?: false,
            mtu = (p[Keys.MTU] ?: 1280).coerceIn(1200, 1480),
            connectionTimeoutSec = (p[Keys.CONNECTION_TIMEOUT_SEC] ?: 35).coerceIn(15, 90),
            dnsPreset = p[Keys.DNS_PRESET]?.let { runCatching { DnsPreset.valueOf(it) }.getOrNull() }
                ?: DnsPreset.CLOUDFLARE,
            customDnsPrimary = p[Keys.CUSTOM_DNS_PRIMARY] ?: "1.1.1.1",
            customDnsSecondary = p[Keys.CUSTOM_DNS_SECONDARY] ?: "1.0.0.1",
            splitTunnelMode = p[Keys.SPLIT_TUNNEL_MODE]?.let { runCatching { SplitTunnelMode.valueOf(it) }.getOrNull() }
                ?: SplitTunnelMode.ALL_APPS,
            splitTunnelPackages = p[Keys.SPLIT_TUNNEL_PACKAGES] ?: emptySet(),
            notificationsEnabled = p[Keys.NOTIFICATIONS_ENABLED] ?: true,
            privacyMinimalLogs = p[Keys.PRIVACY_MINIMAL_LOGS] ?: true,
            onboardingDismissed = p[Keys.ONBOARDING_DISMISSED] ?: false,
            selectedEngine = p[Keys.SELECTED_ENGINE]?.let { runCatching { VpnEngineType.valueOf(it) }.getOrNull() }
                ?: VpnEngineType.AUTO_BEST,
            selectedAetherMode = p[Keys.SELECTED_AETHER_MODE]?.let { runCatching { AetherProtocolMode.valueOf(it) }.getOrNull() }
                ?: AetherProtocolMode.MASQUE_H3,
            aetherScanMode = p[Keys.AETHER_SCAN_MODE]?.let { runCatching { AetherScanMode.valueOf(it) }.getOrNull() }
                ?: AetherScanMode.BALANCED,
            aetherOpener = p[Keys.AETHER_OPENER]?.let { runCatching { AetherOpenerMode.valueOf(it) }.getOrNull() }
                ?: AetherOpenerMode.AUTO,
            aetherFragmentH2 = p[Keys.AETHER_FRAGMENT_H2] ?: true,
            warpTransportMode = p[Keys.WARP_TRANSPORT_MODE]?.let { runCatching { WarpTransportMode.valueOf(it) }.getOrNull() }
                ?: WarpTransportMode.NATIVE_SINGBOX,
            warpAmneziaJc = (p[Keys.WARP_AMNEZIA_JC] ?: 4).coerceIn(0, 12),
            warpAmneziaJmin = (p[Keys.WARP_AMNEZIA_JMIN] ?: 20).coerceIn(8, 200),
            warpAmneziaJmax = (p[Keys.WARP_AMNEZIA_JMAX] ?: 80).coerceIn(16, 400),
            selectedEndpointAddress = p[Keys.SELECTED_ENDPOINT] ?: "",
            activeSingBoxProfileId = p[Keys.ACTIVE_SINGBOX_PROFILE_ID] ?: "",
            activePersonalWorkerId = p[Keys.ACTIVE_PERSONAL_WORKER_ID] ?: "",
            smartConnectRememberWinners = p[Keys.SMART_CONNECT_REMEMBER] ?: true,
            scannerTimeoutMs = (p[Keys.SCANNER_TIMEOUT_MS] ?: 1200).coerceIn(400, 4000),
            scannerConcurrency = (p[Keys.SCANNER_CONCURRENCY] ?: 20).coerceIn(4, 40),
            scannerProbesPerEndpoint = (p[Keys.SCANNER_PROBES] ?: 3).coerceIn(2, 6),
            torVpnMode = p[Keys.TOR_VPN_MODE] ?: true,
            torAutoRetry = p[Keys.TOR_AUTO_RETRY] ?: true,
            torExitCountryCode = p[Keys.TOR_EXIT_COUNTRY] ?: "",
            torUpstreamProxy = rawTorProxy,
            torUpstreamProxyEnabled = p[Keys.TOR_UPSTREAM_PROXY_ENABLED] ?: rawTorProxy.isNotBlank(),
            torUpstreamFallbackToDirect = p[Keys.TOR_UPSTREAM_FALLBACK_DIRECT] ?: true,
            chainEnabled = p[Keys.CHAIN_ENABLED] ?: false,
            chainHop1 = p[Keys.CHAIN_HOP_1]?.let { runCatching { VpnEngineType.valueOf(it) }.getOrNull() }
                ?: VpnEngineType.WARP_WIREGUARD,
            chainHop2 = p[Keys.CHAIN_HOP_2]?.let { runCatching { VpnEngineType.valueOf(it) }.getOrNull() }
                ?: VpnEngineType.TOR,
            psiphonSponsorId = p[Keys.PSIPHON_SPONSOR_ID] ?: "",
            psiphonPropagationChannelId = p[Keys.PSIPHON_PROPAGATION_CHANNEL_ID] ?: "",
            psiphonEgressRegion = p[Keys.PSIPHON_EGRESS_REGION] ?: "",
            psiphonTransportStrategy = p[Keys.PSIPHON_TRANSPORT_STRATEGY]?.let {
                runCatching { PsiphonTransportStrategy.valueOf(it) }.getOrNull()
            } ?: PsiphonTransportStrategy.AUTO,
            psiphonUpstreamProxy = p[Keys.PSIPHON_UPSTREAM_PROXY] ?: "",
            psiphonEmbeddedServers = p[Keys.PSIPHON_EMBEDDED_SERVERS] ?: "",
            adminWorkerUrl = p[Keys.ADMIN_WORKER_URL] ?: DEFAULT_ADMIN_WORKER_URL,
            connectedWorkerName = p[Keys.CONNECTED_WORKER_NAME] ?: "",
            connectedWorkerUrl = p[Keys.CONNECTED_WORKER_URL] ?: "",
            connectionMode = p[Keys.CONNECTION_MODE]?.let { runCatching { ConnectionMode.valueOf(it) }.getOrNull() }
                ?: ConnectionMode.VPN,
            updateSnoozedUntilEpochMs = p[Keys.UPDATE_SNOOZED_UNTIL] ?: 0L,
            snoozedReleaseTag = p[Keys.SNOOZED_RELEASE_TAG] ?: ""
        )
    }

    suspend fun setLanguage(language: AppLanguage) = edit { it[Keys.LANGUAGE] = language.name }
    suspend fun setThemeMode(mode: AppThemeMode) = edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun setDynamicColor(enabled: Boolean) = edit { it[Keys.DYNAMIC_COLOR] = enabled }
    suspend fun setAutoReconnect(enabled: Boolean) = edit { it[Keys.AUTO_RECONNECT] = enabled }
    suspend fun setAutoConnectOnLaunch(enabled: Boolean) = edit { it[Keys.AUTO_CONNECT_ON_LAUNCH] = enabled }
    suspend fun setAutoScanOnNetworkChange(enabled: Boolean) = edit { it[Keys.AUTO_SCAN_ON_NETWORK_CHANGE] = enabled }
    suspend fun setEnableIpv6(enabled: Boolean) = edit { it[Keys.ENABLE_IPV6] = enabled }
    suspend fun setMtu(mtu: Int) = edit { it[Keys.MTU] = mtu.coerceIn(1200, 1480) }
    suspend fun setConnectionTimeoutSec(sec: Int) = edit { it[Keys.CONNECTION_TIMEOUT_SEC] = sec.coerceIn(15, 90) }
    suspend fun setDnsPreset(preset: DnsPreset) = edit { it[Keys.DNS_PRESET] = preset.name }
    suspend fun setCustomDns(primary: String, secondary: String) = edit {
        it[Keys.CUSTOM_DNS_PRIMARY] = primary.trim()
        it[Keys.CUSTOM_DNS_SECONDARY] = secondary.trim()
    }
    suspend fun setSplitTunnel(mode: SplitTunnelMode, packages: Set<String>) = edit {
        it[Keys.SPLIT_TUNNEL_MODE] = mode.name
        it[Keys.SPLIT_TUNNEL_PACKAGES] = packages
    }
    suspend fun setNotificationsEnabled(enabled: Boolean) = edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    suspend fun setPrivacyMinimalLogs(enabled: Boolean) = edit { it[Keys.PRIVACY_MINIMAL_LOGS] = enabled }
    suspend fun setOnboardingDismissed(dismissed: Boolean) = edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    suspend fun setSelectedEngine(engine: VpnEngineType) = edit { it[Keys.SELECTED_ENGINE] = engine.name }
    suspend fun setSelectedAetherMode(mode: AetherProtocolMode) = edit { it[Keys.SELECTED_AETHER_MODE] = mode.name }
    suspend fun setAetherScanMode(mode: AetherScanMode) = edit { it[Keys.AETHER_SCAN_MODE] = mode.name }
    suspend fun setAetherOpener(opener: AetherOpenerMode) = edit { it[Keys.AETHER_OPENER] = opener.name }
    suspend fun setAetherFragmentH2(enabled: Boolean) = edit { it[Keys.AETHER_FRAGMENT_H2] = enabled }
    suspend fun setWarpTransportMode(mode: WarpTransportMode) = edit { it[Keys.WARP_TRANSPORT_MODE] = mode.name }
    suspend fun setWarpAmneziaParams(jc: Int, jmin: Int, jmax: Int) = edit {
        val safeMin = jmin.coerceIn(8, 200)
        it[Keys.WARP_AMNEZIA_JC] = jc.coerceIn(0, 12)
        it[Keys.WARP_AMNEZIA_JMIN] = safeMin
        it[Keys.WARP_AMNEZIA_JMAX] = jmax.coerceIn(safeMin, 400)
    }
    suspend fun setSelectedEndpointAddress(address: String) = edit { it[Keys.SELECTED_ENDPOINT] = address.trim() }
    suspend fun setActiveSingBoxProfileId(id: String) = edit { it[Keys.ACTIVE_SINGBOX_PROFILE_ID] = id.trim() }
    suspend fun setActivePersonalWorkerId(id: String) = edit { it[Keys.ACTIVE_PERSONAL_WORKER_ID] = id.trim() }
    suspend fun setSmartConnectRememberWinners(enabled: Boolean) = edit { it[Keys.SMART_CONNECT_REMEMBER] = enabled }
    suspend fun setScannerConfig(timeoutMs: Int, concurrency: Int, probes: Int) = edit {
        it[Keys.SCANNER_TIMEOUT_MS] = timeoutMs.coerceIn(400, 4000)
        it[Keys.SCANNER_CONCURRENCY] = concurrency.coerceIn(4, 40)
        it[Keys.SCANNER_PROBES] = probes.coerceIn(2, 6)
    }
    suspend fun setTorVpnMode(vpnMode: Boolean) = edit { it[Keys.TOR_VPN_MODE] = vpnMode }
    suspend fun setTorAutoRetry(enabled: Boolean) = edit { it[Keys.TOR_AUTO_RETRY] = enabled }
    suspend fun setTorExitCountryCode(code: String) = edit {
        val clean = code.trim().uppercase()
        it[Keys.TOR_EXIT_COUNTRY] = if (clean.length == 2 && clean.all { c -> c in 'A'..'Z' }) clean else ""
    }
    suspend fun setTorUpstreamProxy(proxyUrl: String) = edit {
        val clean = proxyUrl.trim()
        it[Keys.TOR_UPSTREAM_PROXY] = clean
        it[Keys.TOR_UPSTREAM_PROXY_ENABLED] = clean.isNotBlank()
    }
    suspend fun setTorUpstreamProxyEnabled(enabled: Boolean) = edit {
        it[Keys.TOR_UPSTREAM_PROXY_ENABLED] = enabled
    }
    suspend fun setTorUpstreamFallbackToDirect(enabled: Boolean) = edit {
        it[Keys.TOR_UPSTREAM_FALLBACK_DIRECT] = enabled
    }
    suspend fun setEngineChain(enabled: Boolean, hop1: VpnEngineType, hop2: VpnEngineType) = edit {
        it[Keys.CHAIN_ENABLED] = enabled
        it[Keys.CHAIN_HOP_1] = hop1.name
        it[Keys.CHAIN_HOP_2] = hop2.name
    }
    suspend fun setPsiphonSponsorId(sponsorId: String) = edit {
        it[Keys.PSIPHON_SPONSOR_ID] = sponsorId.trim()
    }
    suspend fun setPsiphonPropagationChannelId(channelId: String) = edit {
        it[Keys.PSIPHON_PROPAGATION_CHANNEL_ID] = channelId.trim()
    }
    suspend fun setPsiphonEgressRegion(region: String) = edit {
        val clean = region.trim().uppercase()
        it[Keys.PSIPHON_EGRESS_REGION] = if (clean.length == 2 && clean.all { c -> c in 'A'..'Z' }) clean else ""
    }
    suspend fun setPsiphonTransportStrategy(strategy: PsiphonTransportStrategy) = edit {
        it[Keys.PSIPHON_TRANSPORT_STRATEGY] = strategy.name
    }
    suspend fun setPsiphonUpstreamProxy(proxyUrl: String) = edit {
        it[Keys.PSIPHON_UPSTREAM_PROXY] = proxyUrl.trim()
    }
    suspend fun setPsiphonEmbeddedServers(servers: String) = edit {
        it[Keys.PSIPHON_EMBEDDED_SERVERS] = servers.trim()
    }
    suspend fun setAdminWorkerUrl(url: String) = edit { it[Keys.ADMIN_WORKER_URL] = url.trim() }
    suspend fun setConnectedWorker(name: String, url: String) = edit {
        it[Keys.CONNECTED_WORKER_NAME] = name.trim()
        it[Keys.CONNECTED_WORKER_URL] = url.trim()
    }
    suspend fun setConnectionMode(mode: ConnectionMode) = edit {
        it[Keys.CONNECTION_MODE] = mode.name
    }
    suspend fun snoozeUpdateRelease(tag: String, untilEpochMs: Long) = edit {
        it[Keys.SNOOZED_RELEASE_TAG] = tag.trim()
        it[Keys.UPDATE_SNOOZED_UNTIL] = untilEpochMs
    }
    suspend fun clearUpdateSnooze() = edit {
        it[Keys.SNOOZED_RELEASE_TAG] = ""
        it[Keys.UPDATE_SNOOZED_UNTIL] = 0L
    }

    suspend fun resetToDefaults(keepOnboarding: Boolean = true) = edit { prefs ->
        val onboarding = prefs[Keys.ONBOARDING_DISMISSED] ?: false
        prefs.clear()
        if (keepOnboarding && onboarding) {
            prefs[Keys.ONBOARDING_DISMISSED] = true
        }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.cyberMuxDataStore.edit(block)
    }

    companion object {
        const val DEFAULT_ADMIN_WORKER_URL = ""
    }
}
