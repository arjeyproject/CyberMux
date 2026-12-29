package com.cybermux.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class VpnEngineType {
    AUTO_BEST,
    WARP_WIREGUARD,
    AETHER_MASQUE,
    PERSONAL_WORKER,
    SING_BOX,
    TOR,
    PSIPHON
}

@Serializable
enum class ConnectionMode {
    VPN,
    PROXY_ONLY
}

/**
 * Verified transport modes compiled into official CluvexStudio/Aether v2.5.0 (aether/src/cli.rs).
 * Every enum value maps 1:1 to real upstream CLI flags.
 */
@Serializable
enum class AetherProtocolMode(val cliFlag: String, val displayName: String) {
    MASQUE_H3("--masque --h3", "MASQUE (HTTP/3 QUIC)"),
    MASQUE_H2("--masque --h2", "MASQUE (HTTP/2 TCP)"),
    WIREGUARD_WARP("--wg", "WireGuard WARP"),
    GOOL_NAT64("--gool", "Gool (WG-in-MASQUE + NAT64)"),
    GOOL_CLASSIC("--gool-classic", "Gool Classic (WG-in-WG)"),
    MIM_H3("--mim --h3", "MiM (MASQUE-in-MASQUE H3)"),
    MIM_H2("--mim --h2", "MiM (MASQUE-in-MASQUE H2)")
}

/**
 * Verified endpoint discovery scan modes in CluvexStudio/Aether v2.5.0 (--scan).
 */
@Serializable
enum class AetherScanMode(val cliValue: String, val displayName: String) {
    TURBO("turbo", "Turbo (Fastest)"),
    BALANCED("balanced", "Balanced"),
    THOROUGH("thorough", "Thorough"),
    VERIFIED("verified", "Stealth / Verified"),
    IRONCLAD("ironclad", "Ironclad (Full HTTP Check)")
}

/**
 * Verified UDP flow openers in CluvexStudio/Aether v2.5.0 (--opener) for HTTP/3 DPI traversal.
 */
@Serializable
enum class AetherOpenerMode(val cliValue: String, val displayName: String) {
    AUTO("auto", "Auto (STUN + QUIC v2)"),
    STUN("stun", "STUN Call Opener"),
    QUIC_V2("quic-v2", "QUIC v2 Negotiation"),
    OFF("off", "Off (Standard)")
}

/**
 * Source-audited capability descriptor for a single Aether Core v2.5.0 protocol/transport combination.
 */
@Serializable
data class AetherProtocolCapability(
    val id: String,
    val mode: AetherProtocolMode,
    val displayName: String,
    val carrierTransport: String,
    val usesUdp: Boolean,
    val usesTcp443: Boolean,
    val supportsTlsFragment: Boolean,
    val defaultEnableFragment: Boolean = false,
    val opener: AetherOpenerMode = AetherOpenerMode.AUTO,
    val supportsIpv4: Boolean = true,
    val supportsIpv6: Boolean = true,
    val supportsDnsOverride: Boolean = true,
    val supportsNat64Exit: Boolean = false,
    val dpiResistanceGrade: String,
    val priorityOrder: Int,
    val notes: String
)

/**
 * Privacy-safe, network-aware Smart Connect winner persisted locally in Room.
 * Never stores passwords, private keys, or API tokens.
 */
@Serializable
data class ConnectionMemoryRecord(
    val id: String,
    val networkKey: String,
    val networkTransport: String,
    val ispDisplay: String,
    val engine: VpnEngineType,
    val protocolId: String,
    val protocolLabel: String,
    val transportLabel: String,
    val profileId: String = "",
    val endpointAddress: String = "",
    val configParamsJson: String = "",
    val lastSuccessEpochMs: Long = 0L,
    val lastFailureEpochMs: Long = 0L,
    val consecutiveFailures: Int = 0,
    val successCount: Int = 0,
    val lastConnectTimeMs: Int? = null,
    val lastLatencyMs: Int? = null,
    val lastDownloadKbps: Int? = null,
    val lastUploadKbps: Int? = null,
    val stabilityScore: Double = 0.0,
    val qualityScore: Double = 0.0
)

@Serializable
enum class DiscoveryCandidateStatus {
    PENDING,
    TESTING,
    SUCCEEDED,
    FAILED,
    SKIPPED_COOLDOWN
}

@Serializable
data class ProtocolDiscoveryResult(
    val candidateId: String,
    val engine: VpnEngineType,
    val protocolLabel: String,
    val transportLabel: String,
    val status: DiscoveryCandidateStatus = DiscoveryCandidateStatus.PENDING,
    val connectTimeMs: Int? = null,
    val latencyMs: Int? = null,
    val downloadKbps: Int? = null,
    val uploadKbps: Int? = null,
    val dnsVerified: Boolean = false,
    val trafficVerified: Boolean = false,
    val stabilityScore: Double = 0.0,
    val totalScore: Double = 0.0,
    val exitIp: String? = null,
    val failureReason: String? = null,
    val testedAtEpochMs: Long = 0L
)

@Serializable
data class ProtocolDiscoveryState(
    val isDiscovering: Boolean = false,
    val networkKey: String = "",
    val phaseLabel: String = "",
    val currentCandidateLabel: String = "",
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val usedRememberedWinner: Boolean = false,
    val winnerId: String? = null,
    val results: List<ProtocolDiscoveryResult> = emptyList(),
    val summaryMessage: String = ""
)

@Serializable
enum class TunnelHealth {
    EXCELLENT,
    GOOD,
    DEGRADED,
    VERIFYING
}

@Serializable
enum class ConnectionStage {
    IDLE,
    PREPARING,
    ENROLLING,
    PROBING,
    HANDSHAKING,
    BOOTSTRAPPING_TOR,
    ESTABLISHING_TUN,
    VERIFYING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTING,
    ERROR
}

@Serializable
data class TunnelMetrics(
    val uploadBytesPerSec: Long = 0L,
    val downloadBytesPerSec: Long = 0L,
    val totalUploadBytes: Long = 0L,
    val totalDownloadBytes: Long = 0L,
    val latencyMs: Int? = null,
    val handshakeAgeSec: Long? = null,
    val measuredDownloadKbps: Int? = null,
    val measuredUploadKbps: Int? = null,
    val health: TunnelHealth = TunnelHealth.GOOD
)

sealed interface TunnelState {
    data object Disconnected : TunnelState

    data object Disconnecting : TunnelState

    data class Connecting(
        val engine: VpnEngineType,
        val stage: ConnectionStage,
        val progressPercent: Int = 0,
        val detail: String = ""
    ) : TunnelState

    data class Connected(
        val engine: VpnEngineType,
        val endpointLabel: String,
        val protocolLabel: String,
        val connectedAtEpochMs: Long,
        val metrics: TunnelMetrics = TunnelMetrics(),
        val exitIp: String? = null,
        val colo: String? = null,
        val localSocksPort: Int? = null,
        val activeProfileName: String? = null,
        val verifiedTraffic: Boolean = true,
        val isDeviceWideVpn: Boolean = true
    ) : TunnelState

    data class Reconnecting(
        val engine: VpnEngineType,
        val attempt: Int,
        val reason: String
    ) : TunnelState

    data class Error(
        val engine: VpnEngineType,
        val code: String,
        val title: String,
        val message: String,
        val remediation: String = ""
    ) : TunnelState
}

@Serializable
enum class WarpTransportMode(
    val displayName: String,
    val description: String
) {
    NATIVE_SINGBOX(
        "Native WireGuard (sing-box)",
        "Primary native WireGuard via sing-box v1.14.11 — works in both VPN Mode and Proxy-only Mode with IPv4/IPv6 failover."
    ),
    WARP_PRO_AMNEZIA(
        "WARP Pro (AmneziaWG)",
        "Adds configurable AmneziaWG junk-packet obfuscation (Jc/Jmin/Jmax) before Noise initiation for DPI-restricted networks (VPN Mode)."
    ),
    DIRECT_TUN(
        "Direct Userspace TUN",
        "Pure-Kotlin Noise_IKpsk2 userspace WireGuard data plane directly over Android VpnService TUN."
    )
}

@Serializable
enum class PsiphonTransportStrategy(
    val displayName: String,
    val limitTunnelProtocols: List<String>,
    val description: String
) {
    AUTO(
        "Auto (All Transports)",
        emptyList(),
        "Lets Psiphon Tunnel Core automatically test direct, CDN-fronted, and decoy transports supported by your authorized config."
    ),
    DIRECT_OSSH(
        "Direct Obfuscated SSH / QUIC",
        listOf("OSSH", "TLS-OSSH", "QUIC-OSSH", "SHADOWSOCKS-OSSH"),
        "Prioritizes direct obfuscated SSH, TLS-OSSH, and QUIC-OSSH tunnels when direct edges are reachable."
    ),
    CDN_FRONTING(
        "CDN Domain Fronting (Meek)",
        listOf("FRONTED-MEEK-OSSH", "FRONTED-MEEK-HTTP-OSSH", "FRONTED-MEEK-QUIC-OSSH"),
        "Uses official Meek CDN domain-fronting protocols when enabled by your Psiphon server list (not universally available on every network)."
    ),
    UNFRONTED_MEEK(
        "Unfronted Meek HTTPS",
        listOf("UNFRONTED-MEEK-OSSH", "UNFRONTED-MEEK-HTTPS-OSSH", "UNFRONTED-MEEK-SESSION-TICKET-OSSH"),
        "Uses standard HTTPS/session-ticket Meek transport without CDN domain fronting."
    ),
    DECOY_ROUTING(
        "Decoy / Refraction (TapDance / Conjure)",
        listOf("TAPDANCE-OSSH", "CONJURE-OSSH"),
        "Uses TapDance/Conjure refraction networking protocols when advertised by available Psiphon servers."
    )
}

@Serializable
enum class ProxyProtocol {
    AETHER_MASQUE,
    AETHER_WG,
    AETHER_GOOL,
    AETHER_MIM,
    WIREGUARD,
    OPENVPN,
    VLESS,
    VMESS,
    TROJAN,
    SHADOWSOCKS,
    HYSTERIA2,
    TUIC,
    SOCKS5,
    HTTP,
    SING_BOX_JSON
}

@Serializable
data class ProxyProfile(
    val id: String,
    val name: String,
    val protocol: ProxyProtocol,
    val engineType: VpnEngineType,
    val host: String = "",
    val port: Int = 0,
    val rawConfig: String = "",
    val aetherMode: AetherProtocolMode = AetherProtocolMode.MASQUE_H3,
    val nat64Country: String = "auto",
    val exitLocationFilter: String = "",
    val endpointOverride: String = "",
    val createdAtEpochMs: Long = 0L,
    val lastLatencyMs: Int? = null,
    val isFavorite: Boolean = false
)

@Serializable
enum class WarpDiagnosticStatus { HEALTHY, DEGRADED, BLOCKED, OFFLINE, UNKNOWN }

@Serializable
data class WarpDiagnosticsReport(
    val generatedAtEpochMs: Long,
    val hasRegisteredIdentity: Boolean = false,
    val identitySource: String = "",
    val identityAgeDays: Int? = null,
    val registeredIpv4Present: Boolean = false,
    val clientIdPresent: Boolean = false,
    val probedEndpoint: String = "",
    val handshakeOk: Boolean = false,
    val handshakeLatencyMs: Int? = null,
    val handshakeDetail: String = "",
    val traceLatencyMs: Int? = null,
    val traceWarpState: String = "unknown",
    val traceExitIp: String = "",
    val traceColo: String = "",
    val traceCountry: String = "",
    val dohLatencyMs: Int? = null,
    val dohOk: Boolean = false,
    val directInternetReachable: Boolean = false,
    val tunnelActiveWhileChecked: Boolean = false,
    val overallStatus: WarpDiagnosticStatus = WarpDiagnosticStatus.UNKNOWN,
    val notes: List<String> = emptyList()
) {
    /** Human-readable, secret-free summary suitable for UI rendering. */
    fun summaryLines(): List<String> = buildList {
        add("Registration: " + if (hasRegisteredIdentity) "cached WARP identity present" else "no local WARP identity")
        if (identityAgeDays != null) add("Identity age: ${identityAgeDays}d")
        add(
            "Handshake: " + if (handshakeOk) "OK (${handshakeLatencyMs ?: "?"}ms) $probedEndpoint" else "FAILED $probedEndpoint ${handshakeDetail.take(90)}"
        )
        add(
            "Edge trace: $traceWarpState colo=${traceColo.ifBlank { "?" }} country=${traceCountry.ifBlank { "?" }} ${traceLatencyMs?.let { "${it}ms" } ?: ""}"
        )
        if (traceExitIp.isNotBlank()) add("Exit IP: $traceExitIp")
        add("DNS (DoH): " + if (dohOk) "OK ${dohLatencyMs ?: "?"}ms" else "FAILED")
        add("Overall: ${overallStatus.name}")
    }
}
