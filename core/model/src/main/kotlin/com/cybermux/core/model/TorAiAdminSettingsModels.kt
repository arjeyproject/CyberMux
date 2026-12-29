package com.cybermux.core.model

import kotlinx.serialization.Serializable

@Serializable
data class TorCircuitInfo(
    val id: String,
    val status: String,
    val pathHops: List<String>,
    val purpose: String = "GENERAL"
)

@Serializable
data class TorStatus(
    val isRunning: Boolean = false,
    val isVpnMode: Boolean = true,
    val bootstrapPercent: Int = 0,
    val bootstrapTag: String = "idle",
    val bootstrapSummary: String = "",
    val socksPort: Int = 9050,
    val dnsPort: Int = 5400,
    val controlPort: Int = 9051,
    val controlPortConnected: Boolean = false,
    val networkLiveness: String = "unknown",
    val socksReachable: Boolean = false,
    val geoIpLoaded: Boolean = false,
    val requestedExitCountry: String = "",
    val upstreamProxyUrl: String = "",
    val upstreamProxyEnabled: Boolean = false,
    val usedUpstreamProxy: Boolean = false,
    val upstreamFallbackNotice: String = "",
    val exitIp: String? = null,
    val exitCountryCode: String = "",
    val exitCountryName: String = "",
    val exitIsp: String = "",
    val isTorExitConfirmed: Boolean = false,
    val exitVerificationStatus: TorExitVerificationStatus = TorExitVerificationStatus.NOT_CHECKED,
    val circuits: List<TorCircuitInfo> = emptyList(),
    val retryAttempt: Int = 0,
    val lastError: String? = null
)

@Serializable
data class PsiphonStatus(
    val isRunning: Boolean = false,
    val connected: Boolean = false,
    val socksReady: Boolean = false,
    val socksPort: Int = 0,
    val httpPort: Int = 0,
    val vpnModeActive: Boolean = false,
    val configSource: PsiphonConfigSource = PsiphonConfigSource.UNCONFIGURED,
    val phase: String = "",
    val clientRegion: String = "",
    val connectedRegion: String = "",
    val transportStrategy: String = "",
    val bytesSent: Long = 0L,
    val bytesReceived: Long = 0L,
    val exitIp: String? = null,
    val exitCountryCode: String = "",
    val exitCountryName: String = "",
    val exitIsp: String = "",
    val availableRegions: List<String> = emptyList(),
    val lastError: String? = null
)

@Serializable
data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val publishedAtIso: String = "",
    val releaseNotes: String = "",
    val releasePageUrl: String = "",
    val matchedAssetName: String = "",
    val matchedAssetSizeBytes: Long? = null,
    val matchedAbi: String = "",
    val downloadUrl: String = "",
    val sha256Digest: String = "",
    val installedSigningSha256: String = ""
)

@Serializable
data class AppUpdateState(
    val isChecking: Boolean = false,
    val isUpdateAvailable: Boolean = false,
    val currentVersion: String = "",
    val release: AppReleaseInfo? = null,
    val checkedAtEpochMs: Long = 0L,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@Serializable
data class AiServiceTarget(
    val id: String,
    val name: String,
    val category: String,
    val host: String,
    val testUrl: String,
    val openUrl: String
)

@Serializable
enum class AiProbeStatus {
    UNTESTED,
    TESTING,
    REACHABLE,
    CHALLENGED_OR_BLOCKED,
    DNS_FAILED,
    TLS_FAILED,
    TIMEOUT,
    ERROR
}

@Serializable
data class AiConnectivityResult(
    val target: AiServiceTarget,
    val status: AiProbeStatus = AiProbeStatus.UNTESTED,
    val dnsResolvedIps: List<String> = emptyList(),
    val dnsLatencyMs: Int? = null,
    val tcpTlsLatencyMs: Int? = null,
    val totalLatencyMs: Int? = null,
    val httpStatusCode: Int? = null,
    val observedPublicIp: String? = null,
    val diagnosticDetail: String = "",
    val testedAtEpochMs: Long = 0L
)

@Serializable
data class AdminSession(
    val sessionToken: String,
    val ownerLabel: String,
    val expiresAtEpochMs: Long,
    val workerBaseUrl: String
) {
    override fun toString(): String =
        "AdminSession(ownerLabel=$ownerLabel, expiresAt=$expiresAtEpochMs, workerBaseUrl=$workerBaseUrl)"

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs >= expiresAtEpochMs
}

@Serializable
data class AdminAuditEntry(
    val id: String,
    val timestampIso: String,
    val actor: String,
    val action: String,
    val target: String,
    val outcome: String
)

@Serializable
data class AdminDashboardSnapshot(
    val appVersion: String = "2.5.0",
    val latestReleaseTag: String = "v2.5.0",
    val activeSessionsCount: Int = 0,
    val workerDeploymentsCount: Int = 0,
    val serviceHealth: String = "unknown",
    val edgeColo: String = "",
    val scannerEnabled: Boolean = true,
    val maintenanceMode: Boolean = false,
    val protocolAvailability: Map<String, Boolean> = mapOf(
        "WARP_WIREGUARD" to true,
        "AETHER_MASQUE" to true,
        "PERSONAL_WORKER" to true,
        "SING_BOX" to true,
        "OPENVPN" to true,
        "TOR" to true,
        "PSIPHON" to true
    ),
    val featureFlags: Map<String, Boolean> = mapOf(
        "clean_ip_scanner" to true,
        "cloudflare_worker_manager" to true,
        "ai_connectivity_checks" to true,
        "tor_engine" to true,
        "smart_connect_memory" to true,
        "telegram_proxy_center" to true,
        "psiphon_engine" to true
    ),
    val recentErrors: List<String> = emptyList(),
    val auditLogs: List<AdminAuditEntry> = emptyList(),
    val syncedAtEpochMs: Long = 0L
)

@Serializable
enum class AppLanguage(val tag: String, val nativeName: String, val isRtl: Boolean) {
    ENGLISH("en", "English", false),
    PERSIAN("fa", "فارسی", true)
}

@Serializable
enum class AppThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

@Serializable
enum class DnsPreset(val displayName: String, val primary: String, val secondary: String, val dohUrl: String) {
    CLOUDFLARE("Cloudflare (1.1.1.1)", "1.1.1.1", "1.0.0.1", "https://cloudflare-dns.com/dns-query"),
    GOOGLE("Google (8.8.8.8)", "8.8.8.8", "8.8.4.4", "https://dns.google/dns-query"),
    QUAD9("Quad9 (9.9.9.9)", "9.9.9.9", "149.112.112.112", "https://dns.quad9.net/dns-query"),
    CUSTOM("Custom DNS", "1.1.1.1", "1.0.0.1", "")
}

@Serializable
enum class SplitTunnelMode {
    ALL_APPS,
    BYPASS_SELECTED,
    ONLY_SELECTED
}

@Serializable
data class AppPreferences(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val connectionMode: ConnectionMode = ConnectionMode.VPN,
    val selectedEngine: VpnEngineType = VpnEngineType.AUTO_BEST,
    val selectedAetherMode: AetherProtocolMode = AetherProtocolMode.MASQUE_H3,
    val aetherScanMode: AetherScanMode = AetherScanMode.BALANCED,
    val aetherOpener: AetherOpenerMode = AetherOpenerMode.AUTO,
    val aetherFragmentH2: Boolean = true,
    val warpTransportMode: WarpTransportMode = WarpTransportMode.NATIVE_SINGBOX,
    val warpAmneziaJc: Int = 4,
    val warpAmneziaJmin: Int = 20,
    val warpAmneziaJmax: Int = 80,
    val selectedEndpointAddress: String = "",
    val activeSingBoxProfileId: String = "",
    val activePersonalWorkerId: String = "",
    val smartConnectRememberWinners: Boolean = true,
    val dnsPreset: DnsPreset = DnsPreset.CLOUDFLARE,
    val customDnsPrimary: String = "1.1.1.1",
    val customDnsSecondary: String = "1.0.0.1",
    val enableIpv6: Boolean = false,
    val autoReconnect: Boolean = true,
    val autoConnectOnLaunch: Boolean = false,
    val autoScanOnNetworkChange: Boolean = false,
    val mtu: Int = 1280,
    val connectionTimeoutSec: Int = 35,
    val scannerTimeoutMs: Int = 1200,
    val scannerConcurrency: Int = 20,
    val scannerProbesPerEndpoint: Int = 3,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.ALL_APPS,
    val splitTunnelPackages: Set<String> = emptySet(),
    val notificationsEnabled: Boolean = true,
    val privacyMinimalLogs: Boolean = true,
    val onboardingDismissed: Boolean = false,
    val torVpnMode: Boolean = true,
    val torAutoRetry: Boolean = true,
    val torExitCountryCode: String = "",
    val torUpstreamProxy: String = "",
    val torUpstreamProxyEnabled: Boolean = false,
    val torUpstreamFallbackToDirect: Boolean = true,
    val chainEnabled: Boolean = false,
    val chainHop1: VpnEngineType = VpnEngineType.WARP_WIREGUARD,
    val chainHop2: VpnEngineType = VpnEngineType.TOR,
    val psiphonSponsorId: String = "",
    val psiphonPropagationChannelId: String = "",
    val psiphonEgressRegion: String = "",
    val psiphonTransportStrategy: PsiphonTransportStrategy = PsiphonTransportStrategy.AUTO,
    val psiphonUpstreamProxy: String = "",
    val psiphonEmbeddedServers: String = "",
    val adminWorkerUrl: String = "",
    val connectedWorkerName: String = "",
    val connectedWorkerUrl: String = "",
    val updateSnoozedUntilEpochMs: Long = 0L,
    val snoozedReleaseTag: String = ""
) {
    val activeDnsPrimary: String
        get() = if (dnsPreset == DnsPreset.CUSTOM) customDnsPrimary.ifBlank { "1.1.1.1" } else dnsPreset.primary

    val activeDnsSecondary: String
        get() = if (dnsPreset == DnsPreset.CUSTOM) customDnsSecondary.ifBlank { "1.0.0.1" } else dnsPreset.secondary
}
