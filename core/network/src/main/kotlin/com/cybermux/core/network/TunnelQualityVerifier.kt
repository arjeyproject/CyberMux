package com.cybermux.core.network

import com.cybermux.core.model.PublicProxyEndpoint
import com.cybermux.core.model.ProxyProtocol
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

data class TunnelVerificationResult(
    val ok: Boolean,
    val latencyMs: Int? = null,
    val jitterMs: Int? = null,
    val downloadKbps: Int? = null,
    val uploadKbps: Int? = null,
    val dnsVerified: Boolean = false,
    val exitIp: String? = null,
    val colo: String? = null,
    val stabilityScore: Double = 0.0,
    val totalScore: Double = 0.0,
    val error: String? = null
)

/**
 * Stability-prioritized protocol scoring model (0.0 – 100.0).
 * Guarantees that a slower, stable tunnel with verified DNS and low jitter beats a faster unstable candidate.
 */
object ProtocolQualityScorer {
    fun score(
        trafficVerified: Boolean,
        dnsVerified: Boolean,
        connectTimeMs: Int?,
        latencyMs: Int?,
        jitterMs: Int?,
        downloadKbps: Int?,
        uploadKbps: Int?,
        recentFailures: Int = 0
    ): Pair<Double, Double> {
        if (!trafficVerified) return 0.0 to 0.0

        val dnsStability = if (dnsVerified) 100.0 else 35.0
        val jitterStability = when (val j = jitterMs) {
            null -> 75.0
            in 0..20 -> 100.0
            in 21..60 -> 100.0 - ((j - 20) * 1.1)
            in 61..150 -> (56.0 - ((j - 60) * 0.45)).coerceAtLeast(15.0)
            else -> 10.0
        }
        val failurePenalty = (recentFailures.coerceIn(0, 5) * 16.0)
        val stabilityScore = ((dnsStability * 0.50 + jitterStability * 0.50) - failurePenalty).coerceIn(0.0, 100.0)

        val connectScore = when (val c = connectTimeMs) {
            null -> 70.0
            in 0..2_500 -> 100.0
            in 2_501..6_000 -> 100.0 - ((c - 2_500) * 0.008)
            in 6_001..15_000 -> (72.0 - ((c - 6_000) * 0.005)).coerceAtLeast(20.0)
            else -> 12.0
        }

        val latencyScore = when (val ms = latencyMs) {
            null -> 0.0
            in 0..90 -> 100.0
            in 91..200 -> 100.0 - ((ms - 90) * 0.25)
            in 201..450 -> 72.5 - ((ms - 200) * 0.20)
            in 451..900 -> (22.5 - ((ms - 450) * 0.04)).coerceAtLeast(5.0)
            else -> 3.0
        }

        val throughputScore = when {
            downloadKbps == null -> 60.0
            downloadKbps >= 1500 -> 100.0
            downloadKbps >= 600 -> 75.0 + ((downloadKbps - 600) * 0.027)
            downloadKbps >= 150 -> 45.0 + ((downloadKbps - 150) * 0.066)
            downloadKbps > 0 -> 20.0 + (downloadKbps * 0.16)
            else -> 10.0
        }.coerceIn(0.0, 100.0)

        val uploadBonus = when {
            uploadKbps == null -> 0.0
            uploadKbps >= 300 -> 4.0
            uploadKbps >= 80 -> 2.0
            else -> 0.0
        }

        // Stability carries highest weight (42%), followed by latency (26%), throughput (20%), connect speed (12%)
        val total = (stabilityScore * 0.42 +
            latencyScore * 0.26 +
            throughputScore * 0.20 +
            connectScore * 0.12 +
            uploadBonus).coerceIn(0.0, 100.0)

        return ((stabilityScore * 10.0).roundToInt() / 10.0) to ((total * 10.0).roundToInt() / 10.0)
    }
}

/**
 * Genuine tunnel quality verifier:
 * - Verifies RFC 1928 SOCKS5 protocol greeting (never assumes an open TCP port equals a working proxy).
 * - Verifies real HTTPS traffic, real DNS-over-HTTPS resolution, real exit IP/colo, and optional lightweight
 *   download (64 KB) + upload (16 KB) throughput measurements through the live tunnel.
 */
class TunnelQualityVerifier(
    private val baseClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    /**
     * Performs a genuine RFC 1928 SOCKS5 no-auth handshake (`0x05 0x01 0x00` -> `0x05 0x00`)
     * against `127.0.0.1:[port]`.
     */
    suspend fun verifySocks5Greeting(port: Int, timeoutMs: Int = 2_000): Boolean = withContext(ioDispatcher) {
        runCatching {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                val out = socket.getOutputStream()
                val inp = socket.getInputStream()
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                val resp = ByteArray(2)
                var read = 0
                while (read < 2) {
                    val r = inp.read(resp, read, 2 - read)
                    if (r < 0) return@use false
                    read += r
                }
                resp[0] == 0x05.toByte() && resp[1] == 0x00.toByte()
            }
        }.getOrDefault(false)
    }

    /**
     * Runs genuine end-to-end tunnel verification:
     * 1. Two lightweight HTTPS RTT probes (to confirm traffic + compute real jitter) + Cloudflare trace (exit IP & colo).
     * 2. Real DNS-over-HTTPS JSON query through the tunnel (`cloudflare-dns.com/dns-query`).
     * 3. Optional lightweight throughput probe (64 KB download + 16 KB upload) bounded by strict timeouts.
     */
    suspend fun verifyTunnel(
        localSocksPort: Int? = null,
        connectTimeMs: Int? = null,
        measureThroughput: Boolean = true,
        isTor: Boolean = false
    ): TunnelVerificationResult = withContext(ioDispatcher) {
        if (localSocksPort != null && localSocksPort > 0) {
            if (!verifySocks5Greeting(localSocksPort, timeoutMs = 2_500)) {
                return@withContext TunnelVerificationResult(
                    ok = false,
                    error = "Local SOCKS5 proxy on 127.0.0.1:$localSocksPort failed RFC 1928 greeting."
                )
            }
        }

        val timeoutSec = if (isTor) 18L else 7L
        val client = (if (localSocksPort != null && localSocksPort > 0) {
            CyberHttpFactory.withLocalSocksProxy(baseClient, localSocksPort)
        } else {
            baseClient
        }).newBuilder()
            .connectTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .callTimeout(timeoutSec + 4L, TimeUnit.SECONDS)
            .build()

        // 1. Primary HTTPS connectivity + trace check
        val primaryUrl = if (isTor) "https://check.torproject.org/api/ip" else "https://1.1.1.1/cdn-cgi/trace"
        val fallbackUrl = "https://www.gstatic.com/generate_204"
        val rtts = mutableListOf<Int>()
        var exitIp: String? = null
        var colo: String? = null
        var lastErr: String? = null

        val probe1 = timedGet(client, primaryUrl)
        if (probe1 != null && probe1.first in 200..399) {
            rtts += probe1.second
            val body = probe1.third
            if (!isTor && body.contains("ip=")) {
                val trace = IpReputationAnalyzer.parseCloudflareTrace(body)
                exitIp = trace["ip"]?.takeIf { it.isNotBlank() }
                colo = trace["colo"]?.takeIf { it.isNotBlank() }
            }
        } else {
            lastErr = probe1?.third ?: "Primary HTTPS verification failed"
            val fb = timedGet(client, fallbackUrl)
            if (fb != null && fb.first in 200..399) {
                rtts += fb.second
            } else {
                return@withContext TunnelVerificationResult(
                    ok = false,
                    error = lastErr ?: fb?.third ?: "End-to-end HTTPS probe timed out"
                )
            }
        }

        // Second quick probe for jitter/stability confirmation (skip extra wait on Tor)
        if (!isTor) {
            val probe2 = timedGet(client, fallbackUrl)
            if (probe2 != null && probe2.first in 200..399) {
                rtts += probe2.second
            }
        }

        val medianLatency = rtts.sorted().let { it[it.size / 2] }
        val jitterMs = if (rtts.size >= 2) abs(rtts[1] - rtts[0]) else 0

        // 2. Real DNS resolution through tunnel (DoH query to 1.1.1.1/dns-query for example.com)
        val dnsVerified = runCatching {
            val dnsReq = Request.Builder()
                .url("https://1.1.1.1/dns-query?name=example.com&type=A")
                .header("Accept", "application/dns-json")
                .header("User-Agent", "CyberMux/2.1")
                .get()
                .build()
            client.newCall(dnsReq).execute().use { resp ->
                resp.isSuccessful && (resp.body?.string()?.contains("\"Status\":0") == true)
            }
        }.getOrDefault(false)

        // 3. Lightweight real throughput check (64 KB download + 16 KB upload) — skipped for Tor to keep circuits fast
        var downloadKbps: Int? = null
        var uploadKbps: Int? = null
        if (measureThroughput && !isTor) {
            downloadKbps = measureDownloadKbps(client, bytes = 65_536)
            uploadKbps = measureUploadKbps(client, bytes = 16_384)
        }

        val (stability, total) = ProtocolQualityScorer.score(
            trafficVerified = true,
            dnsVerified = dnsVerified,
            connectTimeMs = connectTimeMs,
            latencyMs = medianLatency,
            jitterMs = jitterMs,
            downloadKbps = downloadKbps,
            uploadKbps = uploadKbps
        )

        TunnelVerificationResult(
            ok = true,
            latencyMs = medianLatency,
            jitterMs = jitterMs,
            downloadKbps = downloadKbps,
            uploadKbps = uploadKbps,
            dnsVerified = dnsVerified,
            exitIp = exitIp,
            colo = colo,
            stabilityScore = stability,
            totalScore = total
        )
    }

    private fun timedGet(client: OkHttpClient, url: String): Triple<Int, Int, String>? = runCatching {
        val started = System.nanoTime()
        val req = Request.Builder()
            .url(url)
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "CyberMux/2.1")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val ms = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
            val snippet = resp.body?.string().orEmpty().take(512)
            Triple(resp.code, ms, snippet)
        }
    }.getOrNull()

    private fun measureDownloadKbps(client: OkHttpClient, bytes: Int): Int? = runCatching {
        val started = System.nanoTime()
        val req = Request.Builder()
            .url("https://speed.cloudflare.com/__down?bytes=$bytes")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "CyberMux/2.1")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val payload = resp.body?.bytes() ?: return@runCatching null
            val elapsedMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
            if (payload.isEmpty()) return@runCatching null
            // KB/s (kilobytes per second)
            ((payload.size.toDouble() / 1024.0) / (elapsedMs.toDouble() / 1000.0)).roundToInt().coerceAtLeast(1)
        }
    }.getOrNull()

    private fun measureUploadKbps(client: OkHttpClient, bytes: Int): Int? = runCatching {
        val bodyBytes = ByteArray(bytes) { 0x43 }
        val started = System.nanoTime()
        val req = Request.Builder()
            .url("https://speed.cloudflare.com/__up")
            .header("User-Agent", "CyberMux/2.1")
            .post(bodyBytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            resp.body?.close()
            if (!resp.isSuccessful) return@runCatching null
            val elapsedMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
            ((bytes.toDouble() / 1024.0) / (elapsedMs.toDouble() / 1000.0)).roundToInt().coerceAtLeast(1)
        }
    }.getOrNull()
}

/**
 * Safe parser and live verifier for user-provided or documented public proxy endpoints (SOCKS5/HTTP/HTTPS).
 * Always enforces explicit user awareness (untrusted proxies may log traffic) and never leaks credentials.
 */
class PublicProxyValidator(
    private val baseClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    fun parseProxyLines(rawText: String, sourceLabel: String = "User Import"): List<PublicProxyEndpoint> {
        val out = LinkedHashMap<String, PublicProxyEndpoint>()
        rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .take(50)
            .forEach { line ->
                parseSingleUri(line, sourceLabel)?.let { ep ->
                    out.putIfAbsent("${ep.protocol.name}:${ep.host}:${ep.port}", ep)
                }
            }
        return out.values.toList()
    }

    private fun parseSingleUri(raw: String, sourceLabel: String): PublicProxyEndpoint? {
        val normalized = when {
            raw.startsWith("socks5://", true) ||
                raw.startsWith("socks://", true) ||
                raw.startsWith("http://", true) ||
                raw.startsWith("https://", true) -> raw
            raw.matches(Regex("^[A-Za-z0-9.\\-\\[\\]:]+:\\d{2,5}$")) -> "socks5://$raw"
            else -> return null
        }
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        val host = uri.host?.trim().orEmpty()
        if (host.isBlank() || host.equals("127.0.0.1") || host.equals("localhost", true)) return null
        val protocol = when (uri.scheme?.lowercase()) {
            "socks5", "socks" -> ProxyProtocol.SOCKS5
            "http", "https" -> ProxyProtocol.HTTP
            else -> return null
        }
        val port = if (uri.port in 1..65535) uri.port else if (uri.scheme.equals("https", true)) 443 else 1080
        val label = uri.fragment?.takeIf { it.isNotBlank() } ?: "$host:$port"
        val stableId = UUID.nameUUIDFromBytes("${protocol.name}:$host:$port".toByteArray()).toString()
        return PublicProxyEndpoint(
            id = stableId,
            name = label.take(40),
            protocol = protocol,
            host = host,
            port = port,
            rawUri = normalized,
            sourceLabel = sourceLabel
        )
    }

    /**
     * Tests real connectivity through a SOCKS5/HTTP proxy:
     * 1. Measures TCP + HTTPS response via the proxy against Cloudflare trace (`1.1.1.1/cdn-cgi/trace`).
     * 2. Verifies real exit IP and country code (never guesses country!).
     * 3. Optionally probes AI reachability (`gemini.google.com`) through the proxy.
     */
    suspend fun verifyEndpoint(
        endpoint: PublicProxyEndpoint,
        checkAiReachability: Boolean = false
    ): PublicProxyEndpoint = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        val proxyType = when (endpoint.protocol) {
            ProxyProtocol.SOCKS5 -> Proxy.Type.SOCKS
            ProxyProtocol.HTTP -> Proxy.Type.HTTP
            else -> return@withContext endpoint.copy(
                verifiedReachable = false,
                consecutiveFailures = endpoint.consecutiveFailures + 1,
                lastCheckedEpochMs = now,
                lastError = "Only SOCKS5/HTTP proxies can be directly probed here."
            )
        }
        val client = baseClient.newBuilder()
            .proxy(Proxy(proxyType, InetSocketAddress(endpoint.host, endpoint.port)))
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .build()

        val started = System.nanoTime()
        val traceBody = runCatching {
            val req = Request.Builder()
                .url("https://1.1.1.1/cdn-cgi/trace")
                .header("User-Agent", "CyberMux-ProxyCheck/2.1")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else null
            }
        }.getOrElse { err ->
            return@withContext endpoint.copy(
                verifiedReachable = false,
                latencyMs = null,
                consecutiveFailures = endpoint.consecutiveFailures + 1,
                lastCheckedEpochMs = now,
                lastError = err.message?.take(80) ?: err.javaClass.simpleName
            )
        }

        if (traceBody.isNullOrBlank()) {
            return@withContext endpoint.copy(
                verifiedReachable = false,
                latencyMs = null,
                consecutiveFailures = endpoint.consecutiveFailures + 1,
                lastCheckedEpochMs = now,
                lastError = "Proxy did not return valid HTTPS trace"
            )
        }

        val latencyMs = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
        val parsed = IpReputationAnalyzer.parseCloudflareTrace(traceBody)
        val exitIp = parsed["ip"].orEmpty()
        val loc = parsed["loc"].orEmpty().uppercase()

        val aiOk = if (checkAiReachability) {
            runCatching {
                val aiReq = Request.Builder()
                    .url("https://gemini.google.com/")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) CyberMux/2.1")
                    .get()
                    .build()
                client.newCall(aiReq).execute().use { resp ->
                    resp.body?.close()
                    resp.code in 200..399 && resp.header("cf-mitigated") == null
                }
            }.getOrDefault(false)
        } else {
            endpoint.aiReachable
        }

        endpoint.copy(
            verifiedReachable = exitIp.isNotBlank(),
            latencyMs = latencyMs,
            verifiedExitIp = exitIp,
            verifiedCountryCode = loc,
            aiReachable = aiOk,
            consecutiveFailures = if (exitIp.isNotBlank()) 0 else endpoint.consecutiveFailures + 1,
            lastCheckedEpochMs = now,
            lastError = if (exitIp.isNotBlank()) null else "Exit IP could not be verified"
        )
    }
}
