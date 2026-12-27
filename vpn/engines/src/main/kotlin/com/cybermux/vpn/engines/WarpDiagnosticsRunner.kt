package com.cybermux.vpn.engines

import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.ScoreWeights
import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.vpn.config.WireGuardConfigParser
import com.cybermux.vpn.scanner.EndpointCandidate
import com.cybermux.vpn.scanner.RealWarpHandshakeProber
import com.cybermux.vpn.scanner.crypto.NoiseWireGuard
import com.cybermux.vpn.scanner.crypto.WgCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Dedicated Cloudflare WARP / WireGuard diagnostic suite (v2.2.0 Priority-1).
 *
 * Reports ONLY measured facts — never a fabricated success:
 *  - Registration status: whether a locally-generated WARP identity exists (keys never leave
 *    the encrypted vault; only structural facts like "client_id present" are reported).
 *  - Endpoint handshake: a real Noise_IKpsk2 initiation against the selected endpoint.
 *    Skipped while a device-wide tunnel is active, because then the probe itself would be
 *    routed through the tunnel and would prove nothing about the direct path.
 *  - Edge trace: GET /cdn-cgi/trace — reports warp=on/off, exit IPv4, colo and latency.
 *    `warp=on` is only meaningful while a device-wide tunnel is active; without a tunnel,
 *    `warp=off` is the expected direct-connection answer and is NOT an error.
 *  - DNS health: real DoH JSON query latency.
 *  - Overall status aggregates the measured results.
 */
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
            "Handshake: " + if (handshakeOk) "OK (${handshakeLatencyMs ?: "?"}ms) ${probedEndpoint}" else "FAILED ${probedEndpoint} ${handshakeDetail.take(90)}"
        )
        add(
            "Edge trace: ${traceWarpState} colo=${traceColo.ifBlank { "?" }} country=${traceCountry.ifBlank { "?" }} ${traceLatencyMs?.let { "${it}ms" } ?: ""}"
        )
        if (traceExitIp.isNotBlank()) add("Exit IP: $traceExitIp")
        add("DNS (DoH): " + if (dohOk) "OK ${dohLatencyMs ?: "?"}ms" else "FAILED")
        add("Overall: ${overallStatus.name}")
    }
}

class WarpDiagnosticsRunner(
    private val enrollment: WarpEnrollmentClient,
    private val httpClient: OkHttpClient = CyberHttpFactory.createBaseClient(),
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO
) {
    private val handshakeProber = RealWarpHandshakeProber(probesPerEndpoint = 2, timeoutMs = 2500)

    suspend fun run(
        endpointAddress: String = "engage.cloudflareclient.com:2408",
        tunnelActive: Boolean,
        onLog: (String) -> Unit = {}
    ): WarpDiagnosticsReport = withContext(ioDispatcher) {
        val notes = mutableListOf<String>()
        val startedAt = System.currentTimeMillis()

        // 1) Registration / cached identity check
        val creds = runCatching { enrollment.loadCached() }.getOrNull()
        val identityAgeDays = creds?.enrolledAtEpochMs?.takeIf { it > 0 }
            ?.let { ((startedAt - it) / 86_400_000L).toInt() }

        // 2) Real handshake probe (never faked — cryptographic response or nothing)
        val pair = WireGuardConfigParser.splitHostPort(endpointAddress)
        var handshakeOk = false
        var handshakeLatency: Int? = null
        var handshakeDetail = ""
        val probedEndpoint = if (pair != null) endpointAddress else "engage.cloudflareclient.com:2408"

        val privateKey = creds?.privateKeyBase64?.let { runCatching { WgCrypto.unBase64(it) }.getOrNull() }
        if (tunnelActive) {
            // While a device-wide tunnel is active, UDP probes to WARP endpoints would be
            // routed THROUGH the tunnel itself — measuring them proves nothing about the
            // direct path. Verification falls back to the edge-trace warp= check below.
            handshakeDetail = "skipped while tunnel active (probe would route through the tunnel); verified via edge trace instead"
        } else if (privateKey == null) {
            handshakeDetail = "No local WARP identity to probe with"
            notes += "Run a connection once (or reset identity) so CyberMux can enroll a WARP identity."
        } else {
            val (host, port) = pair ?: ("engage.cloudflareclient.com" to 2408)
            val resolved = runCatching { java.net.InetAddress.getByName(host) }.getOrNull()
            if (resolved == null) {
                handshakeDetail = "DNS resolution failed for $host"
                notes += "Endpoint hostname '$host' did not resolve — use a Clean IP endpoint."
            } else {
                onLog("[WARP-DIAG] Probing handshake $host:$port …")
                val endpoint = handshakeProber.probe(
                    candidate = EndpointCandidate(ip = host, port = port),
                    ispFingerprint = "diagnostics",
                    localPrivateKey = privateKey,
                    localPublicKey = WgCrypto.publicOf(privateKey),
                    peerPublicKey = runCatching { WgCrypto.unBase64(creds.peerPublicKeyBase64) }
                        .getOrElse { WgCrypto.unBase64(NoiseWireGuard.CLOUDFLARE_WARP_PUBLIC_KEY) },
                    weights = ScoreWeights()
                )
                handshakeOk = endpoint.status == EndpointStatus.VERIFIED ||
                    endpoint.status == EndpointStatus.DEGRADED ||
                    endpoint.qualityScore > 0.0
                handshakeLatency = endpoint.medianLatencyMs ?: endpoint.latencyMs
                handshakeDetail = if (handshakeOk) "verified" else (endpoint.errorReason ?: "no cryptographic response")
            }
        }

        // 3) Cloudflare edge trace (warp= state, exit IP, colo)
        var traceLatency: Int? = null
        var warpState = "unknown"
        var exitIp = ""
        var colo = ""
        var country = ""
        runCatching {
            val t0 = System.currentTimeMillis()
            val req = Request.Builder()
                .url("https://www.cloudflare.com/cdn-cgi/trace")
                .header("User-Agent", "cybermux-diagnostics")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                traceLatency = (System.currentTimeMillis() - t0).toInt()
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val kv = body.lineSequence().mapNotNull {
                        val i = it.indexOf('='); if (i > 0) it.substring(0, i) to it.substring(i + 1) else null
                    }.toMap()
                    warpState = kv["warp"] ?: "unknown"
                    exitIp = kv["ip"].orEmpty()
                    colo = kv["colo"].orEmpty()
                    country = kv["loc"].orEmpty()
                } else {
                    notes += "Edge trace HTTP ${resp.code}"
                }
            }
        }.onFailure {
            notes += "Edge trace unreachable: ${it.message?.take(80)}"
        }

        // 4) DoH health
        var dohOk = false
        var dohLatency: Int? = null
        runCatching {
            val t0 = System.currentTimeMillis()
            val req = Request.Builder()
                .url("https://cloudflare-dns.com/dns-query?name=example.com&type=A")
                .header("Accept", "application/dns-json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                dohLatency = (System.currentTimeMillis() - t0).toInt()
                dohOk = resp.isSuccessful && resp.body?.string().orEmpty().contains("\"Status\":0")
            }
        }.onFailure {
            notes += "DoH query failed: ${it.message?.take(80)}"
        }

        val directReachable = traceLatency != null || dohOk
        val status = when {
            !directReachable -> WarpDiagnosticStatus.OFFLINE
            tunnelActive && warpState == "on" -> WarpDiagnosticStatus.HEALTHY
            !tunnelActive && handshakeOk -> WarpDiagnosticStatus.HEALTHY
            tunnelActive && warpState != "on" -> WarpDiagnosticStatus.DEGRADED
            handshakeOk || directReachable -> WarpDiagnosticStatus.BLOCKED
            else -> WarpDiagnosticStatus.BLOCKED
        }
        if (tunnelActive && warpState == "off") {
            notes += "Tunnel is active but trace reports warp=off — traffic may be leaking outside the tunnel."
        }

        WarpDiagnosticsReport(
            generatedAtEpochMs = startedAt,
            hasRegisteredIdentity = creds != null,
            identitySource = creds?.source?.takeIf { it.isNotBlank() } ?: "",
            identityAgeDays = identityAgeDays,
            registeredIpv4Present = !creds?.clientIpv4.isNullOrBlank(),
            clientIdPresent = creds?.clientIdBase64?.isNotBlank() == true,
            probedEndpoint = probedEndpoint,
            handshakeOk = handshakeOk,
            handshakeLatencyMs = handshakeLatency,
            handshakeDetail = handshakeDetail,
            traceLatencyMs = traceLatency,
            traceWarpState = warpState,
            traceExitIp = exitIp,
            traceColo = colo,
            traceCountry = country,
            dohLatencyMs = dohLatency,
            dohOk = dohOk,
            directInternetReachable = directReachable,
            tunnelActiveWhileChecked = tunnelActive,
            overallStatus = status,
            notes = notes
        )
    }
}
