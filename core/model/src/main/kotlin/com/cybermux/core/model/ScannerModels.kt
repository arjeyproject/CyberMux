package com.cybermux.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class EndpointStatus {
    VERIFIED,
    DEGRADED,
    UNAVAILABLE,
    UNTESTED
}

/**
 * Explicit 6-stage endpoint verification ladder so MuxVpn never conflates raw discovery
 * or TCP reachability with protocol authentication or verified tunnel traffic.
 */
@Serializable
enum class EndpointVerificationStage(val displayName: String, val rank: Int) {
    DISCOVERED("Discovered", 0),
    REACHABLE("Reachable", 1),
    PROTOCOL_COMPATIBLE("Protocol Compatible", 2),
    AUTHENTICATED("Authenticated", 3),
    CONNECTED("Connected", 4),
    TRAFFIC_VERIFIED("Traffic Verified", 5)
}

/**
 * Strict result separation across scanner engines. A Cloudflare Clean IP is NOT automatically
 * a WARP endpoint, a custom WireGuard server, a SOCKS proxy, or a Telegram MTProto server.
 */
@Serializable
enum class ScanResultCategory(val displayName: String) {
    CLEAN_IP_CANDIDATE("Clean IP Candidate"),
    WARP_COMPATIBLE_ENDPOINT("WARP-Compatible Endpoint"),
    WIREGUARD_SERVER_ENDPOINT("WireGuard Server Endpoint"),
    PROXY_ENDPOINT("Proxy Endpoint"),
    TELEGRAM_PROXY_SERVER("Telegram Proxy Server")
}

@Serializable
enum class EndpointScanMode(val displayName: String) {
    WARP_UDP("WARP / WG UDP"),
    IPV6_WARP("WARP IPv6"),
    CLOUDFLARE_EDGE_TLS("CF Edge HTTPS / Worker"),
    COMBINED("Full Multi-Factor")
}

@Serializable
enum class IpType {
    CLOUDFLARE_ANYCAST,
    RESIDENTIAL_ISP,
    MOBILE_CELLULAR,
    DATACENTER,
    TOR_EXIT,
    UNKNOWN
}

@Serializable
enum class ReputationGrade {
    CLEAN_VERIFIED,
    GOOD,
    CAUTION,
    POOR,
    UNKNOWN
}

@Serializable
data class IpIntelligence(
    val ip: String = "",
    val ipv4: String = "",
    val ipv6: String = "",
    val previousIp: String = "",
    val asn: String = "",
    val isp: String = "",
    val organization: String = "",
    val countryCode: String = "",
    val countryName: String = "",
    val region: String = "",
    val city: String = "",
    val colo: String = "",
    val ipType: IpType = IpType.UNKNOWN,
    val reputationGrade: ReputationGrade = ReputationGrade.UNKNOWN,
    val signals: List<String> = emptyList(),
    val source: String = "",
    val fetchedAtEpochMs: Long = 0L,
    val isAvailable: Boolean = false
) {
    fun ispFingerprint(transportLabel: String = "unknown"): String {
        val normalizedAsn = asn.trim().uppercase().ifBlank { "AS_UNKNOWN" }
        val normalizedIsp = isp.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").ifBlank { "isp_unknown" }
        return "$normalizedAsn|$normalizedIsp|${transportLabel.lowercase()}"
    }
}

@Serializable
data class ScannedEndpoint(
    val id: String,
    val ip: String,
    val port: Int,
    val protocol: String = "WARP-WG",
    val status: EndpointStatus = EndpointStatus.UNTESTED,
    val category: ScanResultCategory = ScanResultCategory.WARP_COMPATIBLE_ENDPOINT,
    val verificationStage: EndpointVerificationStage = EndpointVerificationStage.DISCOVERED,
    val dnsLatencyMs: Int? = null,
    val latencyMs: Int? = null,
    val medianLatencyMs: Int? = null,
    val jitterMs: Int? = null,
    val tcpConnectMs: Int? = null,
    val tlsHandshakeMs: Int? = null,
    val httpsLatencyMs: Int? = null,
    val downloadKbps: Int? = null,
    val packetLossPercent: Double = 100.0,
    val probesSent: Int = 0,
    val probesSucceeded: Int = 0,
    val qualityScore: Double = 0.0,
    val ispFingerprint: String = "",
    val asn: String = "AS13335",
    val isp: String = "Cloudflare",
    val countryCode: String = "",
    val region: String = "",
    val colo: String = "",
    val ipType: IpType = IpType.CLOUDFLARE_ANYCAST,
    val reputationGrade: ReputationGrade = ReputationGrade.UNKNOWN,
    val compatibleProtocols: List<String> = emptyList(),
    val qualityBadges: List<String> = emptyList(),
    val aiReachable: Boolean? = null,
    val isFavorite: Boolean = false,
    val lastTestedEpochMs: Long = 0L,
    val errorReason: String? = null
) {
    val address: String
        get() = if (ip.contains(':')) "[$ip]:$port" else "$ip:$port"
}

/**
 * Result of testing an authorized WireGuard endpoint using the imported profile's actual
 * static Curve25519 keys, PSK, and Noise_IKpsk2 handshake responder verification.
 */
@Serializable
data class WireGuardEndpointTestResult(
    val endpointHost: String,
    val resolvedIp: String = "",
    val port: Int,
    val isIpv6: Boolean = false,
    val isOriginalConfigEndpoint: Boolean = false,
    val category: ScanResultCategory = ScanResultCategory.WIREGUARD_SERVER_ENDPOINT,
    val verificationStage: EndpointVerificationStage = EndpointVerificationStage.DISCOVERED,
    val dnsLatencyMs: Int? = null,
    val medianLatencyMs: Int? = null,
    val jitterMs: Int? = null,
    val packetLossPercent: Double = 100.0,
    val probesSent: Int = 0,
    val probesSucceeded: Int = 0,
    val handshakeVerified: Boolean = false,
    val cookieChallengePassed: Boolean = false,
    val qualityScore: Double = 0.0,
    val testedAtEpochMs: Long = 0L,
    val detail: String = ""
) {
    val address: String
        get() = if (endpointHost.contains(':') && !endpointHost.startsWith("[")) "[$endpointHost]:$port" else "$endpointHost:$port"
}

@Serializable
data class WireGuardSmartScanReport(
    val isScanning: Boolean = false,
    val profileId: String = "",
    val profileName: String = "",
    val networkKey: String = "",
    val results: List<WireGuardEndpointTestResult> = emptyList(),
    val bestVerified: WireGuardEndpointTestResult? = null,
    val scannedAtEpochMs: Long = 0L,
    val errorMessage: String? = null
)

/**
 * Validated free / user-provided public proxy endpoint with explicit untrusted-proxy warnings,
 * real exit-IP verification, AI reachability status, and automatic dead-endpoint pruning.
 */
@Serializable
data class PublicProxyEndpoint(
    val id: String,
    val name: String,
    val protocol: ProxyProtocol,
    val host: String,
    val port: Int,
    val rawUri: String,
    val sourceLabel: String = "User Provided",
    val verifiedReachable: Boolean = false,
    val latencyMs: Int? = null,
    val verifiedExitIp: String = "",
    val verifiedCountryCode: String = "",
    val aiReachable: Boolean? = null,
    val consecutiveFailures: Int = 0,
    val lastCheckedEpochMs: Long = 0L,
    val lastError: String? = null
)

@Serializable
data class ScoreWeights(
    val availability: Double = 0.28,
    val latency: Double = 0.22,
    val reliability: Double = 0.16,
    val packetLoss: Double = 0.12,
    val throughput: Double = 0.10,
    val ispCompatibility: Double = 0.06,
    val reputation: Double = 0.06
) {
    fun normalized(): ScoreWeights {
        val sum = (availability + latency + reliability + packetLoss + throughput + ispCompatibility + reputation)
            .takeIf { it > 0.0 } ?: return ScoreWeights()
        return copy(
            availability = availability / sum,
            latency = latency / sum,
            reliability = reliability / sum,
            packetLoss = packetLoss / sum,
            throughput = throughput / sum,
            ispCompatibility = ispCompatibility / sum,
            reputation = reputation / sum
        )
    }
}

@Serializable
data class ScanProgress(
    val isScanning: Boolean = false,
    val scanMode: EndpointScanMode = EndpointScanMode.WARP_UDP,
    val completed: Int = 0,
    val total: Int = 0,
    val verifiedFound: Int = 0,
    val currentCandidate: String = "",
    val statusMessage: String = ""
) {
    val fraction: Float
        get() = if (total <= 0) 0f else (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

@Serializable
data class ScanSessionSummary(
    val id: String,
    val startedAtEpochMs: Long,
    val completedAtEpochMs: Long,
    val ispFingerprint: String,
    val ispDisplayName: String,
    val totalTested: Int,
    val verifiedCount: Int,
    val bestEndpointAddress: String?,
    val bestLatencyMs: Int?,
    val bestScore: Double?
)

@Serializable
enum class NetworkTransportType {
    WIFI,
    CELLULAR,
    ETHERNET,
    OTHER,
    OFFLINE
}

@Serializable
data class NetworkEnvironmentInfo(
    val transportType: NetworkTransportType = NetworkTransportType.OFFLINE,
    val isMetered: Boolean = false,
    val isVpnActive: Boolean = false,
    val hasValidatedInternet: Boolean = false,
    val linkDownstreamKbps: Int? = null,
    val linkUpstreamKbps: Int? = null,
    val detectedAtEpochMs: Long = 0L
) {
    val transportKey: String
        get() = transportType.name.lowercase()
}

@Serializable
enum class PingTestStatus {
    IDLE,
    TESTING,
    SUCCESS,
    FAILED
}

@Serializable
data class PingTestResult(
    val status: PingTestStatus = PingTestStatus.IDLE,
    val targetLabel: String = "",
    val latencyMs: Int? = null,
    val methodLabel: String = "",
    val errorMessage: String? = null,
    val testedAtEpochMs: Long = 0L
)

object CountryFlagHelper {
    /**
     * Converts a verified ISO-3166-1 alpha-2 country code (e.g. "DE", "US", "IR") into its Unicode flag emoji.
     * Returns empty string if the input is not a valid 2-letter ASCII country code — never guesses flags.
     */
    fun toFlagEmoji(countryCode: String): String {
        val clean = countryCode.trim().uppercase()
        if (clean.length != 2 || clean[0] !in 'A'..'Z' || clean[1] !in 'A'..'Z') return ""
        val first = 0x1F1E6 + (clean[0] - 'A')
        val second = 0x1F1E6 + (clean[1] - 'A')
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }
}

@Serializable
data class DualStackCheckResult(
    val ipv4Reachable: Boolean = false,
    val ipv4Address: String = "",
    val ipv4LatencyMs: Int? = null,
    val ipv6Reachable: Boolean = false,
    val ipv6Address: String = "",
    val ipv6LatencyMs: Int? = null,
    val checkedAtEpochMs: Long = 0L
)

@Serializable
data class DnsDiagnosticResult(
    val systemDnsReachable: Boolean = false,
    val systemDnsLatencyMs: Int? = null,
    val resolvedAddresses: List<String> = emptyList(),
    val dohReachable: Boolean = false,
    val dohLatencyMs: Int? = null,
    val dohEndpoint: String = "",
    val leakWarning: String = "",
    val summary: String = "",
    val checkedAtEpochMs: Long = 0L
)

@Serializable
data class StabilityTestResult(
    val samplesSent: Int = 0,
    val samplesSucceeded: Int = 0,
    val minLatencyMs: Int? = null,
    val medianLatencyMs: Int? = null,
    val maxLatencyMs: Int? = null,
    val jitterMs: Int? = null,
    val packetLossPercent: Double = 0.0,
    val gradeLabel: String = "Untested",
    val checkedAtEpochMs: Long = 0L
)

@Serializable
data class NetworkDiagnosticsReport(
    val isRunning: Boolean = false,
    val dualStack: DualStackCheckResult? = null,
    val dnsCheck: DnsDiagnosticResult? = null,
    val stability: StabilityTestResult? = null,
    val lastError: String? = null
)
