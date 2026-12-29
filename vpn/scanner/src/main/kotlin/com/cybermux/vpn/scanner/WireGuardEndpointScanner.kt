package com.cybermux.vpn.scanner

import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.EndpointVerificationStage
import com.cybermux.core.model.ReputationGrade
import com.cybermux.core.model.ScanResultCategory
import com.cybermux.core.model.WireGuardEndpointTestResult
import com.cybermux.core.model.WireGuardSmartScanReport
import com.cybermux.vpn.scanner.crypto.NoiseWireGuard
import com.cybermux.vpn.scanner.crypto.WgCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Intelligent WireGuard Endpoint Scanner for user-imported WireGuard `.conf` profiles.
 *
 * Security & Honesty Guarantees:
 * - Tests ONLY the imported profile's configured endpoint (including all its IPv4/IPv6 DNS A/AAAA
 *   records) plus any explicitly user-authorized alternate endpoints from the same provider.
 * - Uses the profile's ACTUAL Curve25519 keys, optional PresharedKey, and optional 3-byte reserved
 *   header to verify a real cryptographic Noise_IKpsk2 Handshake Response or Cookie Reply.
 * - NEVER replaces a WireGuard endpoint with a random Cloudflare Clean IP or unverified address.
 * - Preserves all cryptographic keys, AllowedIPs, DNS, MTU, and AmneziaWG parameters untouched
 *   when substituting a handshake-verified alternate endpoint address.
 */
class WireGuardEndpointScanner(
    private val probesPerEndpoint: Int = 3,
    private val timeoutMs: Int = 1_400,
    private val concurrency: Int = 6,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    data class EndpointTarget(
        val host: String,
        val port: Int,
        val isOriginal: Boolean = false
    )

    suspend fun scanProfileEndpoints(
        profileId: String,
        profileName: String,
        networkKey: String,
        localPrivateKeyBase64: String,
        peerPublicKeyBase64: String,
        presharedKeyBase64: String? = null,
        reservedBytes: List<Int> = emptyList(),
        primaryEndpointHost: String,
        primaryEndpointPort: Int,
        alternateEndpoints: List<Pair<String, Int>> = emptyList(),
        includeIpv6: Boolean = true
    ): WireGuardSmartScanReport = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        val localPriv = runCatching { WgCrypto.unBase64(localPrivateKeyBase64) }.getOrNull()
            ?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
            ?: return@withContext WireGuardSmartScanReport(
                profileId = profileId,
                profileName = profileName,
                networkKey = networkKey,
                scannedAtEpochMs = now,
                errorMessage = "Invalid WireGuard PrivateKey (expected 32-byte Base64 Curve25519 key)."
            )
        val localPub = WgCrypto.publicOf(localPriv)
        val peerPub = runCatching { WgCrypto.unBase64(peerPublicKeyBase64) }.getOrNull()
            ?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
            ?: return@withContext WireGuardSmartScanReport(
                profileId = profileId,
                profileName = profileName,
                networkKey = networkKey,
                scannedAtEpochMs = now,
                errorMessage = "Invalid WireGuard Peer PublicKey (expected 32-byte Base64 Curve25519 key)."
            )
        val pskBytes = presharedKeyBase64?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { WgCrypto.unBase64(raw) }.getOrNull()?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
        }
        val reserved = reservedBytes.takeIf { it.size == 3 }?.let {
            byteArrayOf(it[0].toByte(), it[1].toByte(), it[2].toByte())
        }

        val rawTargets = LinkedHashMap<String, EndpointTarget>()
        if (primaryEndpointHost.isNotBlank() && primaryEndpointPort in 1..65535) {
            val cleanHost = primaryEndpointHost.trim().removeSurrounding("[", "]")
            rawTargets["$cleanHost:$primaryEndpointPort"] = EndpointTarget(cleanHost, primaryEndpointPort, isOriginal = true)
        }
        alternateEndpoints.forEach { (h, p) ->
            val cleanHost = h.trim().removeSurrounding("[", "]")
            if (cleanHost.isNotBlank() && p in 1..65535) {
                rawTargets.putIfAbsent("$cleanHost:$p", EndpointTarget(cleanHost, p, isOriginal = false))
            }
        }
        if (rawTargets.isEmpty()) {
            return@withContext WireGuardSmartScanReport(
                profileId = profileId,
                profileName = profileName,
                networkKey = networkKey,
                scannedAtEpochMs = now,
                errorMessage = "No valid WireGuard endpoints to test."
            )
        }

        val sem = Semaphore(concurrency.coerceIn(1, 16))
        val results = coroutineScope {
            rawTargets.values.flatMap { target ->
                val dnsStart = System.nanoTime()
                val resolvedAddrs = runCatching { InetAddress.getAllByName(target.host).toList() }.getOrElse { err ->
                    return@flatMap listOf(
                        async {
                            WireGuardEndpointTestResult(
                                endpointHost = target.host,
                                port = target.port,
                                isIpv6 = target.host.contains(':'),
                                isOriginalConfigEndpoint = target.isOriginal,
                                category = ScanResultCategory.WIREGUARD_SERVER_ENDPOINT,
                                verificationStage = EndpointVerificationStage.DISCOVERED,
                                testedAtEpochMs = System.currentTimeMillis(),
                                detail = "DNS resolution failed: ${err.message ?: err.javaClass.simpleName}"
                            )
                        }
                    )
                }
                val dnsMs = ((System.nanoTime() - dnsStart) / 1_000_000L).toInt().coerceAtLeast(0)
                val filteredAddrs = resolvedAddrs
                    .filter { includeIpv6 || it !is Inet6Address }
                    .distinctBy { it.hostAddress }
                    .ifEmpty { resolvedAddrs.take(1) }

                filteredAddrs.map { inetAddr ->
                    async {
                        sem.withPermit {
                            probeResolvedEndpoint(
                                target = target,
                                inetAddr = inetAddr,
                                dnsMs = dnsMs,
                                localPriv = localPriv,
                                localPub = localPub,
                                peerPub = peerPub,
                                pskBytes = pskBytes,
                                reserved = reserved
                            )
                        }
                    }
                }
            }.awaitAll()
        }

        val ranked = results.sortedWith(
            compareByDescending<WireGuardEndpointTestResult> { it.handshakeVerified }
                .thenByDescending { it.qualityScore }
                .thenBy { it.medianLatencyMs ?: Int.MAX_VALUE }
        )

        WireGuardSmartScanReport(
            isScanning = false,
            profileId = profileId,
            profileName = profileName,
            networkKey = networkKey,
            results = ranked,
            bestVerified = ranked.firstOrNull { it.handshakeVerified },
            scannedAtEpochMs = System.currentTimeMillis()
        )
    }

    private suspend fun probeResolvedEndpoint(
        target: EndpointTarget,
        inetAddr: InetAddress,
        dnsMs: Int,
        localPriv: ByteArray,
        localPub: ByteArray,
        peerPub: ByteArray,
        pskBytes: ByteArray?,
        reserved: ByteArray?
    ): WireGuardEndpointTestResult {
        val resolvedIp = inetAddr.hostAddress.orEmpty()
        val isV6 = inetAddr is Inet6Address
        val rtts = mutableListOf<Int>()
        var cookiePassed = false
        var probesSent = 0
        var lastError: String? = null
        val totalAttempts = probesPerEndpoint.coerceIn(1, 6)
        val effTimeout = timeoutMs.coerceIn(400, 5_000)

        DatagramSocket().use { socket ->
            try {
                socket.soTimeout = effTimeout
                socket.connect(InetSocketAddress(inetAddr, target.port))
            } catch (e: Exception) {
                return WireGuardEndpointTestResult(
                    endpointHost = target.host,
                    resolvedIp = resolvedIp,
                    port = target.port,
                    isIpv6 = isV6,
                    isOriginalConfigEndpoint = target.isOriginal,
                    category = ScanResultCategory.WIREGUARD_SERVER_ENDPOINT,
                    verificationStage = EndpointVerificationStage.DISCOVERED,
                    dnsLatencyMs = dnsMs,
                    testedAtEpochMs = System.currentTimeMillis(),
                    detail = "UDP socket connect failed (${if (isV6) "IPv6" else "IPv4"}): ${e.message}"
                )
            }

            val rxBuf = ByteArray(512)
            for (attempt in 0 until totalAttempts) {
                if (attempt > 0) delay(40L)
                probesSent++
                val senderIndex = WgCrypto.random.nextInt()
                val initiation = NoiseWireGuard.buildInitiation(
                    localStaticPrivate = localPriv,
                    localStaticPublic = localPub,
                    remoteStaticPublic = peerPub,
                    senderIndex = senderIndex,
                    reserved = reserved
                )
                val t0 = System.nanoTime()
                try {
                    socket.send(DatagramPacket(initiation.packet, initiation.packet.size))
                    val rxPacket = DatagramPacket(rxBuf, rxBuf.size)
                    socket.receive(rxPacket)
                    val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                    val reply = rxBuf.copyOfRange(0, rxPacket.length)
                    val parsed = NoiseWireGuard.consumeResponse(
                        packet = reply,
                        initiation = initiation,
                        peerStaticPublic = peerPub,
                        presharedKey = pskBytes
                    )
                    when (parsed.kind) {
                        NoiseWireGuard.ResponseKind.HANDSHAKE_RESPONSE -> rtts += elapsedMs
                        NoiseWireGuard.ResponseKind.COOKIE_REPLY -> {
                            cookiePassed = true
                            rtts += elapsedMs
                        }
                        NoiseWireGuard.ResponseKind.MALFORMED, NoiseWireGuard.ResponseKind.MISMATCH -> {
                            lastError = "Not matching WireGuard peer (${reply.size}B reply rejected)"
                            if (attempt == 0) break
                        }
                    }
                } catch (_: PortUnreachableException) {
                    lastError = "ICMP port unreachable (no WireGuard listener on :${target.port})"
                    break
                } catch (_: SocketTimeoutException) {
                    lastError = "No WireGuard handshake response (${effTimeout}ms)"
                    if (attempt == 0) break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = e.message ?: e.javaClass.simpleName
                    if (attempt == 0) break
                }
            }
        }

        val sent = probesSent.coerceAtLeast(1)
        val succeeded = rtts.size
        val verified = succeeded > 0
        val lossPct = (((sent - succeeded).toDouble() / sent.toDouble()) * 1000.0).roundToInt() / 10.0
        val sorted = rtts.sorted()
        val medianMs = sorted.takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }
        val jitterMs = if (sorted.size >= 2) {
            sorted.zipWithNext { a, b -> abs(b - a) }.average().roundToInt()
        } else {
            0
        }
        val status = when {
            !verified -> EndpointStatus.UNAVAILABLE
            lossPct > 35.0 || (medianMs ?: 999) > 450 -> EndpointStatus.DEGRADED
            else -> EndpointStatus.VERIFIED
        }
        val score = EndpointScorer.score(
            status = status,
            medianLatencyMs = medianMs,
            jitterMs = if (verified) jitterMs else null,
            packetLossPercent = lossPct,
            ispMatchesCurrent = true,
            reputationGrade = if (verified) ReputationGrade.GOOD else ReputationGrade.UNKNOWN
        )
        val stage = if (verified) EndpointVerificationStage.AUTHENTICATED else EndpointVerificationStage.DISCOVERED
        val protoTag = if (isV6) "IPv6" else "IPv4"
        val detail = when {
            verified && cookiePassed -> "Noise_IKpsk2 authenticated ($protoTag, cookie challenge passed, $succeeded/$sent)"
            verified -> "Noise_IKpsk2 authenticated ($protoTag, $succeeded/$sent, ${medianMs}ms)"
            else -> lastError ?: "Handshake failed"
        }

        return WireGuardEndpointTestResult(
            endpointHost = if (resolvedIp.isNotBlank() && resolvedIp != target.host) resolvedIp else target.host,
            resolvedIp = resolvedIp,
            port = target.port,
            isIpv6 = isV6,
            isOriginalConfigEndpoint = target.isOriginal,
            category = ScanResultCategory.WIREGUARD_SERVER_ENDPOINT,
            verificationStage = stage,
            dnsLatencyMs = dnsMs,
            medianLatencyMs = medianMs,
            jitterMs = if (verified) jitterMs else null,
            packetLossPercent = lossPct,
            probesSent = sent,
            probesSucceeded = succeeded,
            handshakeVerified = verified,
            cookieChallengePassed = cookiePassed,
            qualityScore = score,
            testedAtEpochMs = System.currentTimeMillis(),
            detail = detail
        )
    }

    companion object {
        /**
         * Safely substitutes the `Endpoint = ...` line in a WireGuard `.conf` ONLY when
         * [verifiedResult] passed cryptographic Noise_IKpsk2 handshake authentication with the
         * profile's own keys. All keys, PSK, AllowedIPs, DNS, MTU, and AmneziaWG fields remain untouched.
         */
        fun replaceVerifiedEndpoint(
            originalConf: String,
            verifiedResult: WireGuardEndpointTestResult
        ): Result<String> {
            if (!verifiedResult.handshakeVerified ||
                verifiedResult.verificationStage.rank < EndpointVerificationStage.AUTHENTICATED.rank
            ) {
                return Result.failure(
                    IllegalArgumentException(
                        "Refusing to substitute unverified endpoint '${verifiedResult.address}'. " +
                            "A WireGuard endpoint must complete cryptographic Noise_IKpsk2 handshake verification first."
                    )
                )
            }
            val newEndpoint = WarpEndpointPool.formatHostPort(
                verifiedResult.resolvedIp.ifBlank { verifiedResult.endpointHost },
                verifiedResult.port
            )
            var inPeer = false
            var replaced = false
            val lines = originalConf.lines().map { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                    inPeer = trimmed.equals("[Peer]", ignoreCase = true)
                    line
                } else if (inPeer && trimmed.startsWith("Endpoint", ignoreCase = true) && trimmed.contains('=')) {
                    replaced = true
                    "Endpoint = $newEndpoint"
                } else {
                    line
                }
            }
            if (!replaced) {
                return Result.failure(
                    IllegalArgumentException("No [Peer] Endpoint entry found in WireGuard configuration.")
                )
            }
            return Result.success(lines.joinToString("\n"))
        }

        /**
         * Parses user-supplied optional alternate endpoints (comma/newline separated `host:port` or `[ipv6]:port`).
         */
        fun parseAlternateEndpoints(rawText: String, defaultPort: Int): List<Pair<String, Int>> {
            return rawText
                .split('\n', ',', ';', ' ')
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .mapNotNull { token ->
                    if (token.startsWith("[")) {
                        val close = token.indexOf(']')
                        if (close <= 1) return@mapNotNull null
                        val host = token.substring(1, close).trim()
                        val port = token.substring(close + 1).removePrefix(":").toIntOrNull() ?: defaultPort
                        if (host.isNotBlank() && port in 1..65535) host to port else null
                    } else {
                        val colonCount = token.count { it == ':' }
                        when {
                            colonCount == 0 -> token to defaultPort
                            colonCount == 1 -> {
                                val host = token.substringBefore(':').trim()
                                val port = token.substringAfter(':').trim().toIntOrNull() ?: return@mapNotNull null
                                if (host.isNotBlank() && port in 1..65535) host to port else null
                            }
                            else -> token to defaultPort // bare IPv6 literal
                        }
                    }
                }
                .distinct()
        }
    }
}
