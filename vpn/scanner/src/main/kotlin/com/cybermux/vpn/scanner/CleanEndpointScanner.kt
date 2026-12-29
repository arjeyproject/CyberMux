package com.cybermux.vpn.scanner

import com.cybermux.core.model.EndpointScanMode
import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.EndpointVerificationStage
import com.cybermux.core.model.IpType
import com.cybermux.core.model.ReputationGrade
import com.cybermux.core.model.ScanProgress
import com.cybermux.core.model.ScanResultCategory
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
import java.io.BufferedInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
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
 * Stratified Cloudflare WARP & Cloudflare Edge Anycast candidate pools built strictly from
 * official documented Cloudflare IP prefixes (never scans random private networks).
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

    val cloudflareEdgePrefixes: List<String> = listOf(
        "104.16.132",
        "104.16.133",
        "104.17.3",
        "104.18.2",
        "104.18.3",
        "104.19.192",
        "104.21.48",
        "104.22.4",
        "104.24.10",
        "104.26.10",
        "172.64.155",
        "172.67.70",
        "162.159.135",
        "162.159.136",
        "188.114.96",
        "188.114.97"
    )

    val warpIpv6Prefixes: List<String> = listOf(
        "2606:4700:d0::",
        "2606:4700:d1::"
    )

    val warpPorts: List<Int> = listOf(
        2408, 500, 1701, 4500, 854, 859, 864, 878, 880, 890, 891, 894,
        903, 908, 928, 934, 939, 942, 943, 945, 946, 955, 968, 987,
        988, 1002, 1010, 1014, 1018, 1070, 1074, 1180, 1387, 1843, 2371,
        2506, 3138, 3476, 3581, 3854, 4177, 4198, 4233, 5279, 5956, 7103,
        7152, 7156, 7281, 7559, 8319, 8742, 8854, 8886
    )

    fun isIpv6Address(ip: String): Boolean = ip.trim().contains(':')

    fun formatHostPort(ip: String, port: Int): String =
        if (isIpv6Address(ip) && !ip.startsWith("[")) "[$ip]:$port" else "$ip:$port"

    fun isKnownCloudflareWarpIp(ip: String): Boolean {
        val clean = ip.trim().lowercase().removeSurrounding("[", "]")
        return warpPrefixes.any { prefix -> clean.startsWith("$prefix.") } ||
            warpIpv6Prefixes.any { prefix -> clean.startsWith(prefix) }
    }

    fun isKnownCloudflareEdgeIp(ip: String): Boolean {
        val clean = ip.trim().lowercase().removeSurrounding("[", "]")
        return cloudflareEdgePrefixes.any { prefix -> clean.startsWith("$prefix.") } ||
            isKnownCloudflareWarpIp(clean) ||
            clean.startsWith("2606:4700:") ||
            clean.startsWith("104.16.") || clean.startsWith("104.17.") || clean.startsWith("104.18.") ||
            clean.startsWith("172.64.") || clean.startsWith("172.67.") || clean.startsWith("162.159.")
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

        val validPreferred = preferredPrefixes
            .map { it.trim() }
            .filter { it.count { c -> c == '.' } == 2 }
            .distinct()
        val orderedPrefixes = (validPreferred + warpPrefixes).distinct()

        var round = 0
        while (out.size < target && round < 8000) {
            val prefix = orderedPrefixes[round % orderedPrefixes.size]
            val port = warpPorts[(round + rng.nextInt(warpPorts.size)) % warpPorts.size]
            val octet = if (round < orderedPrefixes.size * 2) 1 + rng.nextInt(32) else 1 + rng.nextInt(254)
            val candidate = EndpointCandidate("$prefix.$octet", port, "WARP-WG")
            out.putIfAbsent(candidate.id, candidate)
            round++
        }
        return out.values.toList()
    }

    /**
     * Generates official Cloudflare WARP IPv6 endpoints (`2606:4700:d0::` / `2606:4700:d1::`).
     * Only probed when real IPv6 routing is verified or explicitly requested by the user.
     */
    fun generateIpv6WarpCandidates(
        count: Int,
        seed: Long = System.currentTimeMillis()
    ): List<EndpointCandidate> {
        val target = count.coerceIn(1, 500)
        val rng = Random(seed)
        val out = LinkedHashMap<String, EndpointCandidate>(target)

        val anchors = listOf(
            EndpointCandidate("2606:4700:d0::a29f:c001", 2408, "WARP-WG-v6"),
            EndpointCandidate("2606:4700:d0::a29f:c101", 2408, "WARP-WG-v6"),
            EndpointCandidate("2606:4700:d0::a29f:c301", 500, "WARP-WG-v6"),
            EndpointCandidate("2606:4700:d1::a29f:c001", 2408, "WARP-WG-v6"),
            EndpointCandidate("2606:4700:d1::a29f:c101", 1701, "WARP-WG-v6"),
            EndpointCandidate("2606:4700:d0::a29f:c002", 4500, "WARP-WG-v6"),
            EndpointCandidate("2606:4700:d0::a29f:c003", 894, "WARP-WG-v6"),
            EndpointCandidate("2606:4700:d1::a29f:c005", 854, "WARP-WG-v6")
        )
        for (a in anchors) {
            if (out.size >= target) break
            out.putIfAbsent(a.id, a)
        }

        var round = 0
        while (out.size < target && round < 4000) {
            val prefix = warpIpv6Prefixes[round % warpIpv6Prefixes.size]
            val seg3 = (0xa29f).toString(16)
            val seg4 = (0xc000 + rng.nextInt(0x03ff)).toString(16)
            val port = warpPorts[(round + rng.nextInt(warpPorts.size)) % warpPorts.size]
            val candidate = EndpointCandidate("${prefix}${seg3}:${seg4}", port, "WARP-WG-v6")
            out.putIfAbsent(candidate.id, candidate)
            round++
        }
        return out.values.toList()
    }

    fun generateCloudflareEdgeCandidates(
        count: Int,
        seed: Long = System.currentTimeMillis(),
        preferredPrefixes: List<String> = emptyList()
    ): List<EndpointCandidate> {
        val target = count.coerceIn(1, 500)
        val rng = Random(seed)
        val out = LinkedHashMap<String, EndpointCandidate>(target)

        val anchors = listOf(
            EndpointCandidate("104.16.132.229", 443, "CF-Edge-TLS"),
            EndpointCandidate("104.16.133.229", 443, "CF-Edge-TLS"),
            EndpointCandidate("104.18.2.161", 443, "CF-Edge-TLS"),
            EndpointCandidate("104.18.3.161", 443, "CF-Edge-TLS"),
            EndpointCandidate("162.159.135.42", 443, "CF-Edge-TLS"),
            EndpointCandidate("172.64.155.1", 443, "CF-Edge-TLS"),
            EndpointCandidate("188.114.96.1", 443, "CF-Edge-TLS"),
            EndpointCandidate("188.114.97.1", 443, "CF-Edge-TLS")
        )
        for (a in anchors) {
            if (out.size >= target) break
            out.putIfAbsent(a.id, a)
        }

        val validPreferred = preferredPrefixes
            .map { it.trim() }
            .filter { it.count { c -> c == '.' } == 2 }
            .distinct()
        val orderedPrefixes = (validPreferred + cloudflareEdgePrefixes).distinct()

        var round = 0
        while (out.size < target && round < 4000) {
            val prefix = orderedPrefixes[round % orderedPrefixes.size]
            val octet = 1 + rng.nextInt(250)
            val candidate = EndpointCandidate("$prefix.$octet", 443, "CF-Edge-TLS")
            out.putIfAbsent(candidate.id, candidate)
            round++
        }
        return out.values.toList()
    }

    fun generateForMode(
        mode: EndpointScanMode,
        count: Int,
        seed: Long = System.currentTimeMillis(),
        customCandidates: List<EndpointCandidate> = emptyList(),
        preferredPrefixes: List<String> = emptyList(),
        includeIpv6InCombined: Boolean = false
    ): List<EndpointCandidate> = when (mode) {
        EndpointScanMode.WARP_UDP -> generateStratified(count, seed, customCandidates, preferredPrefixes)
        EndpointScanMode.IPV6_WARP -> generateIpv6WarpCandidates(count, seed)
        EndpointScanMode.CLOUDFLARE_EDGE_TLS -> generateCloudflareEdgeCandidates(count, seed, preferredPrefixes)
        EndpointScanMode.COMBINED -> {
            val v6Count = if (includeIpv6InCombined) (count * 0.20).roundToInt().coerceAtLeast(4) else 0
            val edgeCount = (count * 0.40).roundToInt().coerceAtLeast(8)
            val warpCount = (count - edgeCount - v6Count).coerceAtLeast(8)
            val warp = generateStratified(warpCount, seed, customCandidates, preferredPrefixes)
            val edge = generateCloudflareEdgeCandidates(edgeCount, seed + 17L, preferredPrefixes)
            val v6 = if (v6Count > 0) generateIpv6WarpCandidates(v6Count, seed + 31L) else emptyList()
            val interleaved = mutableListOf<EndpointCandidate>()
            val maxLen = maxOf(warp.size, edge.size, v6.size)
            for (i in 0 until maxLen) {
                if (i < edge.size) interleaved += edge[i]
                if (i < warp.size) interleaved += warp[i]
                if (i < v6.size) interleaved += v6[i]
            }
            interleaved
        }
    }
}

/**
 * Transparent, configurable multi-factor ISP-aware endpoint scoring model (0.0 – 100.0).
 */
object EndpointScorer {
    fun score(
        status: EndpointStatus,
        medianLatencyMs: Int?,
        jitterMs: Int?,
        packetLossPercent: Double,
        ispMatchesCurrent: Boolean,
        reputationGrade: ReputationGrade,
        downloadKbps: Int? = null,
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

        val throughputScore = when {
            downloadKbps == null -> 65.0
            downloadKbps >= 1500 -> 100.0
            downloadKbps >= 500 -> 75.0 + ((downloadKbps - 500) * 0.025)
            downloadKbps >= 120 -> 45.0 + ((downloadKbps - 120) * 0.078)
            downloadKbps > 0 -> 20.0 + (downloadKbps * 0.2)
            else -> 10.0
        }.coerceIn(0.0, 100.0)

        val total = availabilityScore * w.availability +
            latencyScore * w.latency +
            lossScore * w.packetLoss +
            reliabilityScore * w.reliability +
            ispScore * w.ispCompatibility +
            repScore * w.reputation +
            throughputScore * w.throughput

        return (total * 10.0).roundToInt() / 10.0
    }

    fun buildBadges(
        status: EndpointStatus,
        latencyMs: Int?,
        jitterMs: Int?,
        packetLossPercent: Double,
        downloadKbps: Int?,
        reputationGrade: ReputationGrade,
        protocol: String
    ): List<String> {
        if (status != EndpointStatus.VERIFIED) return emptyList()
        val badges = mutableListOf<String>()
        if (protocol == "CF-Edge-TLS") badges += "CF Edge TLS" else badges += "WARP Noise"
        if (latencyMs != null && latencyMs <= 120) badges += "Low Latency"
        if (packetLossPercent == 0.0 && (jitterMs ?: 0) <= 25) badges += "Stable"
        if (downloadKbps != null && downloadKbps >= 500) badges += "Fast"
        if (reputationGrade == ReputationGrade.GOOD || reputationGrade == ReputationGrade.CLEAN_VERIFIED) {
            badges += "Good Rep"
        }
        return badges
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
 * Multi-factor Cloudflare Edge TCP + TLS 1.3 + HTTPS `/cdn-cgi/trace` + 64 KB real download speed prober.
 * Used for discovering fast Clean Edge IPs compatible with Personal Cloudflare Workers (VLESS-over-WS TLS)
 * and Aether MASQUE HTTP/2. Always enforces strict system TLS certificate verification!
 */
class CloudflareEdgeTlsProber(
    private val timeoutMs: Int = 2_200,
    private val measureDownloadSpeed: Boolean = true,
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
        val effTimeout = timeoutMs.coerceIn(700, 5_000)
        val isKnownCf = WarpEndpointPool.isKnownCloudflareEdgeIp(candidate.ip)

        var tcpMs: Int? = null
        var tlsMs: Int? = null
        var httpsMs: Int? = null
        var downloadKbps: Int? = null
        var colo = ""
        var country = ""

        try {
            val t0 = System.nanoTime()
            Socket().use { rawSock ->
                rawSock.soTimeout = effTimeout
                rawSock.connect(InetSocketAddress(candidate.ip, candidate.port), effTimeout)
                tcpMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)

                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val sslSock = sslFactory.createSocket(rawSock, "cloudflare.com", candidate.port, true) as SSLSocket
                sslSock.use { tls ->
                    tls.soTimeout = effTimeout
                    val params = tls.sslParameters
                    params.serverNames = listOf(SNIHostName("cloudflare.com"))
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    tls.sslParameters = params

                    val tTls = System.nanoTime()
                    tls.startHandshake()
                    tlsMs = ((System.nanoTime() - tTls) / 1_000_000L).toInt().coerceAtLeast(1)

                    // Genuine HTTPS trace request to confirm Cloudflare Edge serving traffic + extract real colo
                    val tHttp = System.nanoTime()
                    val out = tls.outputStream
                    out.write(
                        ("GET /cdn-cgi/trace HTTP/1.1\r\n" +
                            "Host: cloudflare.com\r\n" +
                            "User-Agent: CyberMux-EdgeProbe/2.1\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
                    )
                    out.flush()

                    val inp = BufferedInputStream(tls.inputStream)
                    val buf = ByteArray(2048)
                    val readCount = inp.read(buf)
                    httpsMs = ((System.nanoTime() - tHttp) / 1_000_000L).toInt().coerceAtLeast(1)
                    if (readCount <= 0) {
                        return@withContext failEdge(candidate, ispFingerprint, now, tcpMs, tlsMs, "Empty HTTPS response")
                    }
                    val respText = String(buf, 0, readCount, Charsets.UTF_8)
                    if (!respText.startsWith("HTTP/1.1 200") && !respText.startsWith("HTTP/1.0 200")) {
                        val firstLine = respText.lineSequence().firstOrNull().orEmpty().take(48)
                        return@withContext failEdge(candidate, ispFingerprint, now, tcpMs, tlsMs, "HTTP error: $firstLine")
                    }
                    val body = respText.substringAfter("\r\n\r\n", "")
                    body.lineSequence().forEach { line ->
                        when {
                            line.startsWith("colo=") -> colo = line.substringAfter("colo=").trim()
                            line.startsWith("loc=") -> country = line.substringAfter("loc=").trim().uppercase()
                        }
                    }
                }
            }

            // Optional lightweight 64 KB real download speed check for fast verified edges
            if (measureDownloadSpeed && (httpsMs ?: 999) <= 650) {
                downloadKbps = measureEdgeDownloadKbps(candidate.ip, candidate.port, effTimeout)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return@withContext failEdge(
                candidate = candidate,
                ispFingerprint = ispFingerprint,
                now = now,
                tcpMs = tcpMs,
                tlsMs = tlsMs,
                reason = e.message?.take(72) ?: e.javaClass.simpleName
            )
        }

        val totalRtt = (tcpMs ?: 0) + (httpsMs ?: 0)
        val status = if (totalRtt > 800 || colo.isBlank()) EndpointStatus.DEGRADED else EndpointStatus.VERIFIED
        val reputation = when {
            status == EndpointStatus.VERIFIED && isKnownCf && colo.isNotBlank() -> ReputationGrade.GOOD
            status == EndpointStatus.VERIFIED -> ReputationGrade.CAUTION
            else -> ReputationGrade.CAUTION
        }
        val score = EndpointScorer.score(
            status = status,
            medianLatencyMs = totalRtt,
            jitterMs = abs((httpsMs ?: 0) - (tcpMs ?: 0)),
            packetLossPercent = 0.0,
            ispMatchesCurrent = true,
            reputationGrade = reputation,
            downloadKbps = downloadKbps,
            weights = weights
        )
        val badges = EndpointScorer.buildBadges(
            status = status,
            latencyMs = totalRtt,
            jitterMs = abs((httpsMs ?: 0) - (tcpMs ?: 0)),
            packetLossPercent = 0.0,
            downloadKbps = downloadKbps,
            reputationGrade = reputation,
            protocol = "CF-Edge-TLS"
        )

        ScannedEndpoint(
            id = candidate.id,
            ip = candidate.ip,
            port = candidate.port,
            protocol = "CF-Edge-TLS",
            status = status,
            category = ScanResultCategory.CLEAN_IP_CANDIDATE,
            verificationStage = EndpointVerificationStage.PROTOCOL_COMPATIBLE,
            latencyMs = tcpMs,
            medianLatencyMs = totalRtt,
            jitterMs = abs((httpsMs ?: 0) - (tcpMs ?: 0)),
            tcpConnectMs = tcpMs,
            tlsHandshakeMs = tlsMs,
            httpsLatencyMs = httpsMs,
            downloadKbps = downloadKbps,
            packetLossPercent = 0.0,
            probesSent = 1,
            probesSucceeded = 1,
            qualityScore = score,
            ispFingerprint = ispFingerprint,
            asn = if (isKnownCf) "AS13335" else "Unknown",
            isp = if (isKnownCf) "Cloudflare Edge" else "Custom Edge",
            countryCode = country,
            colo = colo,
            ipType = if (isKnownCf) IpType.CLOUDFLARE_ANYCAST else IpType.UNKNOWN,
            reputationGrade = reputation,
            compatibleProtocols = listOf("CF-Edge-TLS", "Worker-WS", "MASQUE-H2"),
            qualityBadges = badges,
            lastTestedEpochMs = now,
            errorReason = "TLS+HTTPS verified (colo=${colo.ifBlank { "edge" }}, TCP ${tcpMs}ms, TLS ${tlsMs}ms)"
        )
    }

    private fun measureEdgeDownloadKbps(ip: String, port: Int, timeoutMs: Int): Int? = runCatching {
        Socket().use { raw ->
            raw.soTimeout = timeoutMs + 1_500
            raw.connect(InetSocketAddress(ip, port), timeoutMs)
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val tls = sslFactory.createSocket(raw, "speed.cloudflare.com", port, true) as SSLSocket
            tls.use { s ->
                s.soTimeout = timeoutMs + 1_500
                val p = s.sslParameters
                p.serverNames = listOf(SNIHostName("speed.cloudflare.com"))
                p.endpointIdentificationAlgorithm = "HTTPS"
                s.sslParameters = p
                s.startHandshake()
                val start = System.nanoTime()
                s.outputStream.write(
                    ("GET /__down?bytes=65536 HTTP/1.1\r\n" +
                        "Host: speed.cloudflare.com\r\n" +
                        "User-Agent: CyberMux-EdgeProbe/2.1\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
                )
                s.outputStream.flush()
                val buf = ByteArray(8192)
                var totalBytes = 0
                val inp = s.inputStream
                while (totalBytes < 70_000) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    totalBytes += n
                }
                val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                if (totalBytes < 4_096) return@runCatching null
                ((totalBytes.toDouble() / 1024.0) / (elapsedMs.toDouble() / 1000.0)).roundToInt().coerceAtLeast(1)
            }
        }
    }.getOrNull()

    private fun failEdge(
        candidate: EndpointCandidate,
        ispFingerprint: String,
        now: Long,
        tcpMs: Int?,
        tlsMs: Int?,
        reason: String
    ): ScannedEndpoint {
        val isCf = WarpEndpointPool.isKnownCloudflareEdgeIp(candidate.ip)
        val stage = when {
            tcpMs != null -> EndpointVerificationStage.REACHABLE
            else -> EndpointVerificationStage.DISCOVERED
        }
        return ScannedEndpoint(
            id = candidate.id,
            ip = candidate.ip,
            port = candidate.port,
            protocol = "CF-Edge-TLS",
            status = EndpointStatus.UNAVAILABLE,
            category = ScanResultCategory.CLEAN_IP_CANDIDATE,
            verificationStage = stage,
            tcpConnectMs = tcpMs,
            tlsHandshakeMs = tlsMs,
            packetLossPercent = 100.0,
            probesSent = 1,
            probesSucceeded = 0,
            qualityScore = 0.0,
            ispFingerprint = ispFingerprint,
            asn = if (isCf) "AS13335" else "Unknown",
            isp = if (isCf) "Cloudflare Edge" else "Custom Edge",
            ipType = if (isCf) IpType.CLOUDFLARE_ANYCAST else IpType.UNKNOWN,
            reputationGrade = ReputationGrade.UNKNOWN,
            lastTestedEpochMs = now,
            errorReason = reason
        )
    }
}

/**
 * Two-stage WireGuard Noise_IKpsk2 UDP handshake prober:
 * - Stage 1 (Fast discovery): sends 1 authentic 148-byte Noise_IKpsk2 Handshake Initiation.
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

        val dnsStart = System.nanoTime()
        val inetAddr = try {
            InetAddress.getByName(candidate.ip)
        } catch (e: Exception) {
            return@withContext unavailableEndpoint(candidate, ispFingerprint, now, "DNS error: ${e.message}", null)
        }
        val dnsMs = ((System.nanoTime() - dnsStart) / 1_000_000L).toInt().coerceAtLeast(0)

        DatagramSocket().use { socket ->
            try {
                socket.soTimeout = effectiveTimeout
                socket.connect(InetSocketAddress(inetAddr, candidate.port))
            } catch (e: Exception) {
                return@withContext unavailableEndpoint(candidate, ispFingerprint, now, "Socket error: ${e.message}", dnsMs)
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
        val badges = EndpointScorer.buildBadges(
            status = status,
            latencyMs = medianLatency,
            jitterMs = jitter,
            packetLossPercent = lossPercent,
            downloadKbps = null,
            reputationGrade = reputation,
            protocol = candidate.protocol
        )
        val category = if (isDocumentedWarpPrefix || candidate.protocol.startsWith("WARP")) {
            ScanResultCategory.WARP_COMPATIBLE_ENDPOINT
        } else {
            ScanResultCategory.WIREGUARD_SERVER_ENDPOINT
        }
        val stage = when {
            succeeded > 0 -> EndpointVerificationStage.AUTHENTICATED
            else -> EndpointVerificationStage.DISCOVERED
        }

        ScannedEndpoint(
            id = candidate.id,
            ip = candidate.ip,
            port = candidate.port,
            protocol = candidate.protocol,
            status = status,
            category = category,
            verificationStage = stage,
            dnsLatencyMs = dnsMs,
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
            compatibleProtocols = if (status == EndpointStatus.VERIFIED) listOf("WARP-WG", "Aether-WG") else emptyList(),
            qualityBadges = badges,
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
        reason: String,
        dnsMs: Int?
    ): ScannedEndpoint {
        val isCf = WarpEndpointPool.isKnownCloudflareWarpIp(candidate.ip)
        return ScannedEndpoint(
            id = candidate.id,
            ip = candidate.ip,
            port = candidate.port,
            protocol = candidate.protocol,
            status = EndpointStatus.UNAVAILABLE,
            category = if (isCf || candidate.protocol.startsWith("WARP")) {
                ScanResultCategory.WARP_COMPATIBLE_ENDPOINT
            } else {
                ScanResultCategory.WIREGUARD_SERVER_ENDPOINT
            },
            verificationStage = EndpointVerificationStage.DISCOVERED,
            dnsLatencyMs = dnsMs,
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

/**
 * Dispatches each candidate to the matching protocol-aware prober (Cloudflare Edge TLS vs WARP Noise UDP).
 */
class MultiFactorEndpointProber(
    private val warpProber: EndpointProber = RealWarpHandshakeProber(),
    private val edgeTlsProber: EndpointProber = CloudflareEdgeTlsProber()
) : EndpointProber {
    override suspend fun probe(
        candidate: EndpointCandidate,
        ispFingerprint: String,
        localPrivateKey: ByteArray,
        localPublicKey: ByteArray,
        peerPublicKey: ByteArray,
        weights: ScoreWeights
    ): ScannedEndpoint = if (candidate.protocol == "CF-Edge-TLS") {
        edgeTlsProber.probe(candidate, ispFingerprint, localPrivateKey, localPublicKey, peerPublicKey, weights)
    } else {
        warpProber.probe(candidate, ispFingerprint, localPrivateKey, localPublicKey, peerPublicKey, weights)
    }
}

sealed interface ScanEvent {
    data class Progress(val progress: ScanProgress) : ScanEvent
    data class EndpointTested(val endpoint: ScannedEndpoint) : ScanEvent
    data class Completed(val results: List<ScannedEndpoint>, val ispFingerprint: String) : ScanEvent
}

class CleanEndpointScanner(
    private val prober: EndpointProber = MultiFactorEndpointProber(),
    private val concurrency: Int = 20
) {
    suspend fun probeSingle(
        ip: String,
        port: Int,
        protocol: String = "WARP-WG",
        ispFingerprint: String = "manual",
        timeoutMs: Int = 1200,
        probes: Int = 2,
        localPrivateKeyBase64: String? = null,
        peerPublicKeyBase64: String = NoiseWireGuard.CLOUDFLARE_WARP_PUBLIC_KEY
    ): ScannedEndpoint {
        val (privKey, pubKey) = resolveKeyPair(localPrivateKeyBase64)
        val peerPub = WgCrypto.unBase64(peerPublicKeyBase64)
        val singleProber: EndpointProber = if (protocol == "CF-Edge-TLS") {
            CloudflareEdgeTlsProber(timeoutMs = timeoutMs.coerceIn(700, 5000))
        } else {
            RealWarpHandshakeProber(
                probesPerEndpoint = probes.coerceIn(1, 5),
                timeoutMs = timeoutMs.coerceIn(400, 4000),
                fastFailOnFirstTimeout = true
            )
        }
        return singleProber.probe(
            candidate = EndpointCandidate(ip = ip, port = port, protocol = protocol),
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
                    completed = 0,
                    total = candidates.size,
                    verifiedFound = 0,
                    statusMessage = "Running multi-factor endpoint verification…"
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
                                    completed = done,
                                    total = candidates.size,
                                    verifiedFound = okCount,
                                    currentCandidate = WarpEndpointPool.formatHostPort(candidate.ip, candidate.port),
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

    companion object {
        /**
         * Verifies genuine end-to-end IPv6 routing by attempting a short TCP handshake to
         * Cloudflare's official IPv6 edge (`[2606:4700:4700::1111]:443`). Never assumes IPv6
         * works merely because a local interface reports an IPv6 address.
         */
        suspend fun probeIpv6RoutingAvailable(
            timeoutMs: Int = 1_500,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): Boolean = withContext(ioDispatcher) {
            runCatching {
                val addr = InetAddress.getByName("2606:4700:4700::1111")
                Socket().use { sock ->
                    sock.soTimeout = timeoutMs
                    sock.connect(InetSocketAddress(addr, 443), timeoutMs)
                    true
                }
            }.getOrDefault(false)
        }
    }
}
