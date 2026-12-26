package com.cybermux.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class VpnEngineType {
    AUTO_BEST,
    WARP_WIREGUARD,
    AETHER_MASQUE,
    SING_BOX,
    TOR
}

@Serializable
enum class AetherProtocolMode(val cliFlag: String, val displayName: String) {
    MASQUE_H3("--masque --h3", "MASQUE (HTTP/3 QUIC)"),
    MASQUE_H2("--masque --h2", "MASQUE (HTTP/2 TCP)"),
    WIREGUARD_WARP("--wg", "WireGuard WARP"),
    GOOL_NAT64("--gool", "Gool (WARP-in-MASQUE)"),
    MIM_H3("--mim --h3", "MiM (MASQUE-in-MASQUE H3)"),
    MIM_H2("--mim --h2", "MiM (MASQUE-in-MASQUE H2)")
}

@Serializable
enum class AetherScanMode(val cliValue: String, val displayName: String) {
    TURBO("turbo", "Turbo (Fastest)"),
    BALANCED("balanced", "Balanced"),
    VERIFIED("verified", "Verified Edges")
}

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
    val health: TunnelHealth = TunnelHealth.GOOD
)

sealed interface TunnelState {
    data object Disconnected : TunnelState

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
        val verifiedTraffic: Boolean = true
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
enum class ProxyProtocol {
    AETHER_MASQUE,
    AETHER_WG,
    AETHER_GOOL,
    AETHER_MIM,
    WIREGUARD,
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
