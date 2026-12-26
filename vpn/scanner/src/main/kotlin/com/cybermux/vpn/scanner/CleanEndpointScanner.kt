package com.cybermux.vpn.scanner

import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.IpType
import com.cybermux.core.model.ReputationGrade
import com.cybermux.core.model.ScanProgress
import com.cybermux.core.model.ScannedEndpoint
import com.cybermux.core.model.ScoreWeights
import com.cybermux.vpn.scanner.crypto.NoiseWireGuard
import com.cybermux.vpn.scanner.crypto.WgCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

data class EndpointCandidate(
    val ip: String,
    val port: Int,
    val protocol: String = "WARP-WG"
) {
    val id: String get() = "$ip:$port:$protocol"
}

/**
 * Stratified Cloudflare WARP candidate pool across official documented prefixes (full 1..254 host space)
 * and UDP ports. Supports ISP-aware seeding from previously verified subnets on the active network.
 */
object WarpEndpointPool {
    val warpPrefixes: List<String> = listOf(
        "162.159.192",
        "162.159.193",
        "162.159.195",
        "188.114.96",
        "188.114.97",
        "188.114.98",
        "188.114.99",
        "8.6.112",
        "8.34.70",
        "8.35.211",
        "8.39.125",
        "8.39.204",
        "8.47.69"
    )

    val warpPorts: List<Int> = listOf(
        2408, 500, 1701, 4500, 854, 859, 864, 878, 880, 890, 891, 894,
        903, 908, 928, 934, 939, 942, 943, 945, 946, 955, 968, 987,
        988, 1002, 1010, 1014, 1018, 1070, 1074, 1180, 1387, 1843, 2371,
        2506, 3138, 3476, 3581, 3854, 4177, 4198, 4233, 5279, 5956, 7103,
        7152, 7156, 7281, 7559, 8319, 8742, 8854, 8886
    )

    fun isKnownCloudflareWarpIp(ip: String): Boolean {
        val clean = ip.trim()
        return warpPrefixes.any { prefix -> clean.startsWith("$prefix.") }
    }

    fun generateStratified(
        count: Int,
        seed: Long = System.currentTimeMillis(),
        customCandidates: List<EndpointCandidate> = emptyList(),
        preferredPrefixes: List<String> = emptyList()
    ): List<EndpointCandidate> {
        val target = count.coerceIn(1, 2000)
        val rng = Random(seed)
        val out = LinkedHashMap<String, EndpointCandidate>(target)
        customCandidates.forEach { if (out.size < target) out.putIfAbsent(it.id, it) }

        // Always include well-known anchor endpoints spanning distinct /24 ranges & UDP ports
        val anchors = listOf(
            EndpointCandidate("162.159.192.1", 2408),
            EndpointCandidate("162.159.193.1", 2408),
            EndpointCandidate("162.159.195.1", 500),
            EndpointCandidate("188.114.96.1", 2408),
            EndpointCandidate("188.114.97.1", 1701),
            EndpointCandidate("188.114.98.1", 4500),
            EndpointCandidate("188.114.99.1", 894),
            EndpointCandidate("162.159.192.8", 854),
            EndpointCandidate("188.114.96.7", 942)
        )
        for (a in anchors) {
            if (out.size >= target) break
            out.putIfAbsent(a.id, a)
        }

        // Prioritize prefixes that previously succeeded on this user's ISP/transport first
        val validPreferred = preferredPrefixes
            .map { it.trim() }
            .filter { it.count { c -> c == '.' } == 2 }
            .distinct()
        val orderedPrefixes = (validPreferred + warpPrefixes).distinct()

        // Stratified round-robin across prefixes × full 1..254 host octets × ports
        var round = 0
        while (out.size < target && round < 8000) {
            val prefix = orderedPrefixes[round % orderedPrefixes.size]
            val port = warpPorts[(round + rng.nextInt(warpPorts.size)) % warpPorts.size]
            val octet = if (round < orderedPrefixes.size * 2) {
                // Early rounds cover low anycast octets + mid/high octets evenly
                1 + rng.nextInt(32)
            } else {
                1 + rng.nextInt(254)
            }
            val candidate = EndpointCandidate("$prefix.$octet", port)
            out.putIfAbsent(candidate.id, candidate)
            round++
        }
        return out.values.toList()
    }
}

/**
 * Transparent, configurable ISP-aware endpoint scoring model (0.0 – 100.0).
 */
object EndpointScorer {
    fun score(
        status: EndpointStatus,
        medianLatencyMs: Int?,
        jitterMs: Int?,
        packetLossPercent: Double,
        ispMatchesCurrent: Boolean,
        reputationGrade: ReputationGrade,
        weights: ScoreWeights = ScoreWeights()
    ): Double {
        if (status == EndpointStatus.UNAVAILABLE || status == EndpointStatus.UNTESTED) return 0.0
        val w = weights.normalized()

        val availabilityScore = when (status) {
            EndpointStatus.VERIFIED -> 100.0
            EndpointStatus.DEGRADED -> 55.0
            else -> 0.0
        }

        val latencyScore = when (val ms = medianLatencyMs) {
            null -> 0.0
            in 0..50 -> 100.0
            in 51..120 -> 100.0 - ((ms - 50) * 0.35)
            in 121..250 -> 75.5 - ((ms - 120) * 0.30)
            in 251..600 -> (36.5 - ((ms - 250) * 0.10)).coerceAtLeast(5.0)
            else -> 2.0
        }

        val lossScore = (100.0 - packetLossPercent.coerceIn(0.0, 100.0))

        val reliabilityScore = when (val j = jitterMs) {
            null -> 60.0
            in 0..10 -> 100.0
            in 11..40 -> 100.0 - ((j - 10) * 1.3)
            in 41..120 -> (61.0 - ((j - 40) * 0.6)).coerceAtLeast(15.0)
            else -> 10.0
        }

        val ispScore = if (ispMatchesCurrent) 100.0 else 40.0

        val repScore = when (reputationGrade) {
            ReputationGrade.CLEAN_VERIFIED -> 100.0
            ReputationGrade.GOOD -> 85.0
            ReputationGrade.CAUTION -> 50.0
            ReputationGrade.UNKNOWN -> 65.0
            ReputationGrade.POOR -> 15.0
        }

        val total = availabilityScore * w.availability +
            latencyScore * w.latency +
            lossScore * w.packetLoss +
            reliabilityScore * w.reliability +
            ispScore * w.ispCompatibility +
            repScore * w.reputation

        return (total * 10.0).roundToInt() / 10.0
    }
}

interface EndpointProber {
    suspend fun probe(
        candidate: EndpointCandidate,
        ispFingerprint: String,
        localPrivateKey: ByteArray,
        localPublicKey: ByteArray,
        peerPublicKey: ByteArray,
        weights: ScoreWeights
    ): ScannedEndpoint
}

/**
 * Two-stage WireGuard Noise_IKpsk2 UDP handshake prober:
 * - Stage 1 (Fast discovery): sends 1 authentic 148-byte Noise_IKpsk2 Handshake Initiation.
 *   Fast-fails unreachable/filtered endpoints instead of wasting multiple full timeouts & battery.
 * - Stage 2 (Multi-probe verification): when a cryptographic Handshake Response (92B) or
 *   Cookie Reply (64B) is confirmed, sends remaining probes to measure genuine median RTT, jitter,
 *   and packet loss %. Never fabricates results and never marks a ping-only host as verified.
 */
class RealWarpHandshakeProber(
    private val probesPerEndpoint: Int = 4,
    private val timeoutMs: Int = 1200,
    private val fastFailOnFirstTimeout: Boolean = true,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : EndpointProber {

    override suspend fun probe(
        candidate: EndpointCandidate,
        ispFingerprint: String,
        localPrivateKey: ByteArray,
        localPublicKey: ByteArray,
        peerPublicKey: ByteArray,
        weights: ScoreWeights
    ): ScannedEndpoint = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        val rtts = mutableListOf<Int>()
        var cookieReplied = false
        var probesSent = 0
        var lastError: String? = null
        val totalAttempts = probesPerEndpoint.coerceIn(1, 8)
        val effectiveTimeout = timeoutMs.coerceIn(350, 5000)

        val inetAddr = try {
            InetAddress.getByName(candidate.ip)
        } catch (e: Exception) {
            return@withContext unavailableEndpoint(candidate, ispFingerprint, now, "DNS error: ${e.message}")
        }

        DatagramSocket().use { socket ->
            try {
                socket.soTimeout = effectiveTimeout
                socket.connect(InetSocketAddress(inetAddr, candidate.port))
            } catch (e: Exception) {
                return@withContext unavailableEndpoint(candidate, ispFingerprint, now, "Socket error: ${e.message}")
            }

            val rxBuf = ByteArray(512)
            for (attempt in 0 until totalAttempts) {
                if (attempt > 0) delay(35L)
                probesSent++
                val senderIndex = WgCrypto.random.nextInt()
                val initiation = NoiseWireGuard.buildInitiation(
                    localStaticPrivate = localPrivateKey,
                    localStaticPublic = localPublicKey,
                    remoteStaticPublic = peerPublicKey,
                    senderIndex = senderIndex
                )
                val t0 = System.nanoTime()
                try {
                    socket.send(DatagramPacket(initiation.packet, initiation.packet.size))
                    val rxPacket = DatagramPacket(rxBuf, rxBuf.size)
                    socket.receive(rxPacket)
                    val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                    val replyBytes = rxBuf.copyOfRange(0, rxPacket.length)
                    val parsed = NoiseWireGuard.consumeResponse(replyBytes, initiation, peerPublicKey)
                    when (parsed.kind) {
                        NoiseWireGuard.ResponseKind.HANDSHAKE_RESPONSE -> rtts += elapsedMs
                        NoiseWireGuard.ResponseKind.COOKIE_REPLY -> {
                            cookieReplied = true
                            rtts += elapsedMs
                        }
                        NoiseWireGuard.ResponseKind.MALFORMED, NoiseWireGuard.ResponseKind.MISMATCH -> {
                            lastError = "Unexpected UDP reply (${replyBytes.size}B)"
                            if (attempt == 0 && fastFailOnFirstTimeout) break
                        }
                    }
                } catch (_: PortUnreachableException) {
                    lastError = "ICMP port unreachable"
                    break
                } catch (_: SocketTimeoutException) {
                    lastError = "Handshake timed out (${effectiveTimeout}ms)"
                    if (attempt == 0 && fastFailOnFirstTimeout) break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e.javaClass.simpleName
                    if (attempt == 0) break
                }
            }
        }

        val sent = probesSent.coerceAtLeast(1)
        val succeeded = rtts.size
        val lossPercent = ((sent - succeeded).toDouble() / sent.toDouble()) * 100.0
        val sorted = rtts.sorted()
        val minLatency = sorted.firstOrNull()
        val medianLatency = sorted.takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }
        val jitter = if (sorted.size >= 2) {
            sorted.zipWithNext { a, b -> abs(b - a) }.average().roundToInt()
        } else {
            0
        }

        val isDocumentedWarpPrefix = WarpEndpointPool.isKnownCloudflareWarpIp(candidate.ip)
        val status = when {
            succeeded == 0 -> EndpointStatus.UNAVAILABLE
            lossPercent > 35.0 || (medianLatency ?: 999) > 450 -> EndpointStatus.DEGRADED
            else -> EndpointStatus.VERIFIED
        }

        // Distinguish handshake reachability from IP reputation:
        // Never mark an IP as CLEAN_VERIFIED based on handshake/ping alone.
        val reputation = when {
            status == EndpointStatus.VERIFIED && lossPercent == 0.0 && isDocumentedWarpPrefix -> ReputationGrade.GOOD
            status == EndpointStatus.VERIFIED && isDocumentedWarpPrefix -> ReputationGrade.CAUTION
            status == EndpointStatus.DEGRADED -> ReputationGrade.CAUTION
            else -> ReputationGrade.UNKNOWN
        }

        val qualityScore = EndpointScorer.score(
            status = status,
            medianLatencyMs = medianLatency,
            jitterMs = jitter,
            packetLossPercent = lossPercent,
            ispMatchesCurrent = true,
            reputationGrade = reputation,
            weights = weights
        )

        ScannedEndpoint(
            id = candidate.id,
            ip = candidate.ip,
            port = candidate.port,
            protocol = candidate.protocol,
            status = status,
            latencyMs = minLatency,
            medianLatencyMs = medianLatency,
            jitterMs = if (succeeded > 0) jitter else null,
            packetLossPercent = (lossPercent * 10.0).roundToInt() / 10.0,
            probesSent = sent,
            probesSucceeded = succeeded,
            qualityScore = qualityScore,
            ispFingerprint = ispFingerprint,
            asn = if (isDocumentedWarpPrefix) "AS13335" else "Unknown",
            isp = if (isDocumentedWarpPrefix) "Cloudflare WARP" else "Custom Endpoint",
            ipType = if (isDocumentedWarpPrefix) IpType.CLOUDFLARE_ANYCAST else IpType.UNKNOWN,
            reputationGrade = reputation,
            lastTestedEpochMs = now,
            errorReason = when {
                succeeded > 0 && cookieReplied -> "Noise_IKpsk2 verified (cookie challenge passed)"
                succeeded > 0 -> "Noise_IKpsk2 handshake verified ($succeeded/$sent probes)"
                else -> lastError ?: "No WireGuard handshake response"
            }
        )
    }

    private fun unavailableEndpoint(
        candidate: EndpointCandidate,
        ispFingerprint: String,
        now: Long,
        reason: String
    ): ScannedEndpoint {
        val isCf = WarpEndpointPool.isKnownCloudflareWarpIp(candidate.ip)
        return ScannedEndpoint(
            id = candidate.id,
            ip = candidate.ip,
            port = candidate.port,
            protocol = candidate.protocol,
            status = EndpointStatus.UNAVAILABLE,
            packetLossPercent = 100.0,
            probesSent = 1,
            probesSucceeded = 0,
            qualityScore = 0.0,
            ispFingerprint = ispFingerprint,
            asn = if (isCf) "AS13335" else "Unknown",
            isp = if (isCf) "Cloudflare WARP" else "Custom Endpoint",
            ipType = if (isCf) IpType.CLOUDFLARE_ANYCAST else IpType.UNKNOWN,
            reputationGrade = ReputationGrade.UNKNOWN,
            lastTestedEpochMs = now,
            errorReason = reason
        )
    }
}

sealed interface ScanEvent {
    data class Progress(val progress: ScanProgress) : ScanEvent
    data class EndpointTested(val endpoint: ScannedEndpoint) : ScanEvent
    data class Completed(val results: List<ScannedEndpoint>, val ispFingerprint: String) : ScanEvent
}

class CleanEndpointScanner(
    private val prober: EndpointProber = RealWarpHandshakeProber(),
    private val concurrency: Int = 20
) {
    suspend fun probeSingle(
        ip: String,
        port: Int,
        ispFingerprint: String = "manual",
        timeoutMs: Int = 1200,
        probes: Int = 2,
        localPrivateKeyBase64: String? = null,
        peerPublicKeyBase64: String = NoiseWireGuard.CLOUDFLARE_WARP_PUBLIC_KEY
    ): ScannedEndpoint {
        val (privKey, pubKey) = resolveKeyPair(localPrivateKeyBase64)
        val peerPub = WgCrypto.unBase64(peerPublicKeyBase64)
        val singleProber = RealWarpHandshakeProber(
            probesPerEndpoint = probes.coerceIn(1, 5),
            timeoutMs = timeoutMs.coerceIn(400, 4000),
            fastFailOnFirstTimeout = true
        )
        return singleProber.probe(
            candidate = EndpointCandidate(ip = ip, port = port),
            ispFingerprint = ispFingerprint,
            localPrivateKey = privKey,
            localPublicKey = pubKey,
            peerPublicKey = peerPub,
            weights = ScoreWeights()
        )
    }

    fun scan(
        candidates: List<EndpointCandidate>,
        ispFingerprint: String,
        localPrivateKeyBase64: String? = null,
        peerPublicKeyBase64: String = NoiseWireGuard.CLOUDFLARE_WARP_PUBLIC_KEY,
        weights: ScoreWeights = ScoreWeights(),
        concurrencyOverride: Int? = null,
        proberOverride: EndpointProber? = null
    ): Flow<ScanEvent> = channelFlow {
        val startedAt = System.currentTimeMillis()
        val (privKey, pubKey) = resolveKeyPair(localPrivateKeyBase64)
        val peerPub = WgCrypto.unBase64(peerPublicKeyBase64)
        val activeProber = proberOverride ?: prober

        val scanned = AtomicInteger(0)
        val verified = AtomicInteger(0)
        val sem = Semaphore((concurrencyOverride ?: concurrency).coerceIn(1, 48))

        send(
            ScanEvent.Progress(
                ScanProgress(
                    isScanning = true,
                    scannedCount = 0,
                    totalCount = candidates.size,
                    verifiedCount = 0,
                    activeIspFingerprint = ispFingerprint,
                    startedAtEpochMs = startedAt,
                    statusMessage = "Probing WireGuard Noise handshakes…"
                )
            )
        )

        val results = coroutineScope {
            candidates.map { candidate ->
                async {
                    sem.withPermit {
                        val result = activeProber.probe(
                            candidate = candidate,
                            ispFingerprint = ispFingerprint,
                            localPrivateKey = privKey,
                            localPublicKey = pubKey,
                            peerPublicKey = peerPub,
                            weights = weights
                        )
                        val done = scanned.incrementAndGet()
                        val okCount = if (result.status == EndpointStatus.VERIFIED) {
                            verified.incrementAndGet()
                        } else {
                            verified.get()
                        }
                        send(ScanEvent.EndpointTested(result))
                        send(
                            ScanEvent.Progress(
                                ScanProgress(
                                    isScanning = done < candidates.size,
                                    scannedCount = done,
                                    totalCount = candidates.size,
                                    verifiedCount = okCount,
                                    currentCandidate = "${candidate.ip}:${candidate.port}",
                                    activeIspFingerprint = ispFingerprint,
                                    startedAtEpochMs = startedAt,
                                    statusMessage = "Tested $done / ${candidates.size} ($okCount verified)"
                                )
                            )
                        )
                        result
                    }
                }
            }.awaitAll()
        }

        val ranked = results.sortedWith(
            compareByDescending<ScannedEndpoint> { it.qualityScore }
                .thenBy { it.medianLatencyMs ?: Int.MAX_VALUE }
        )
        send(ScanEvent.Completed(ranked, ispFingerprint))
    }

    private fun resolveKeyPair(localPrivateKeyBase64: String?): Pair<ByteArray, ByteArray> {
        if (!localPrivateKeyBase64.isNullOrBlank()) {
            val priv = runCatching { WgCrypto.unBase64(localPrivateKeyBase64) }.getOrNull()
                ?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
            if (priv != null) return priv to WgCrypto.publicOf(priv)
        }
        return WgCrypto.generateKeyPair().let { it.privateKey to it.publicKey }
    }
}
