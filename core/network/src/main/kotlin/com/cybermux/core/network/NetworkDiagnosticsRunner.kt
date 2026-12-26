package com.cybermux.core.network

import com.cybermux.core.model.DnsDiagnosticResult
import com.cybermux.core.model.DualStackCheckResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.StabilityTestResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Real network diagnostics suite:
 * - Dual-stack IPv4 & IPv6 connectivity verification (actual endpoints, never guessed)
 * - DNS resolution & DNS-over-HTTPS (DoH) reachability + honest DNS leak guidance
 * - 5-sample connection stability, median latency, jitter, and packet-loss estimator
 */
class NetworkDiagnosticsRunner(
    private val baseClient: OkHttpClient,
    private val pingTester: EndpointPingTester,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val ipv4ProbeUrl: String = "https://1.1.1.1/cdn-cgi/trace",
    private val ipv6ProbeUrl: String = "https://[2606:4700:4700::1111]/cdn-cgi/trace",
    private val defaultDohJsonUrl: String = "https://cloudflare-dns.com/dns-query?name=cloudflare.com&type=A"
) {

    suspend fun runDualStackCheck(localSocksPort: Int? = null): DualStackCheckResult = withContext(ioDispatcher) {
        val client = buildShortClient(localSocksPort)
        val v4 = probeTraceAddress(client, ipv4ProbeUrl)
        val v6 = probeTraceAddress(client, ipv6ProbeUrl)
        DualStackCheckResult(
            ipv4Reachable = v4.first,
            ipv4Address = v4.second,
            ipv4LatencyMs = v4.third,
            ipv6Reachable = v6.first,
            ipv6Address = v6.second,
            ipv6LatencyMs = v6.third,
            checkedAtEpochMs = System.currentTimeMillis()
        )
    }

    suspend fun runDnsDiagnostic(
        configuredDohUrl: String = "",
        isVpnConnected: Boolean = false,
        isTorActive: Boolean = false,
        localSocksPort: Int? = null
    ): DnsDiagnosticResult = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()

        // 1. System / active resolver check
        var sysOk = false
        var sysMs: Int? = null
        var resolvedIps: List<String> = emptyList()
        val dnsStart = System.nanoTime()
        runCatching {
            val addrs = InetAddress.getAllByName("cloudflare.com")
                .mapNotNull { it.hostAddress }
                .distinct()
                .take(4)
            if (addrs.isNotEmpty()) {
                sysOk = true
                resolvedIps = addrs
                sysMs = ((System.nanoTime() - dnsStart) / 1_000_000L).toInt().coerceAtLeast(1)
            }
        }

        // 2. Real DNS-over-HTTPS (DoH) probe routed via active tunnel SOCKS5 if connected
        val dohBase = configuredDohUrl.trim().takeIf { it.startsWith("https://") }
        val dohQueryUrl = if (dohBase != null) {
            if (dohBase.contains("?")) "$dohBase&name=cloudflare.com&type=A" else "$dohBase?name=cloudflare.com&type=A"
        } else {
            defaultDohJsonUrl
        }
        val client = buildShortClient(localSocksPort)
        var dohOk = false
        var dohMs: Int? = null
        val dohStart = System.nanoTime()
        runCatching {
            val req = Request.Builder()
                .url(dohQueryUrl)
                .header("Accept", "application/dns-json")
                .header("User-Agent", "CyberMux-DNS-Diag/2.0")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                resp.body?.close()
                if (resp.isSuccessful) {
                    dohOk = true
                    dohMs = ((System.nanoTime() - dohStart) / 1_000_000L).toInt().coerceAtLeast(1)
                }
            }
        }

        val leakWarning = when {
            !isVpnConnected ->
                "VPN is disconnected — DNS queries currently use your ISP or Android Private DNS."
            isTorActive ->
                "Tor VPN mode intercepts DNS via MapDNS and resolves hostnames inside the Tor circuit."
            dohOk ->
                "Encrypted DoH reachable through active tunnel (${dohMs}ms). Ensure Android Private DNS does not bypass VPN if using custom hostnames."
            else ->
                "DoH endpoint unreachable through current path; DNS falls back to tunnel DNS server. Check DNS preset in Settings."
        }

        val summary = buildString {
            append(if (sysOk) "System DNS OK (${sysMs}ms)" else "System DNS failed")
            append(" • ")
            append(if (dohOk) "DoH OK (${dohMs}ms)" else "DoH unreachable")
        }

        DnsDiagnosticResult(
            systemDnsReachable = sysOk,
            systemDnsLatencyMs = sysMs,
            resolvedAddresses = resolvedIps,
            dohReachable = dohOk,
            dohLatencyMs = dohMs,
            dohEndpoint = dohQueryUrl.substringBefore('?'),
            leakWarning = leakWarning,
            summary = summary,
            checkedAtEpochMs = now
        )
    }

    suspend fun runStabilityTest(
        samples: Int = 5,
        localSocksPort: Int? = null
    ): StabilityTestResult = withContext(ioDispatcher) {
        val count = samples.coerceIn(3, 8)
        val rtts = mutableListOf<Int>()
        for (i in 0 until count) {
            if (i > 0) delay(180L)
            val res = pingTester.measureHttpsRtt(
                localSocksPort = localSocksPort,
                targetLabel = "Stability Sample #${i + 1}"
            )
            if (res.status == PingTestStatus.SUCCESS && res.latencyMs != null) {
                rtts += res.latencyMs!!
            }
        }
        val sorted = rtts.sorted()
        val succeeded = sorted.size
        val lossPct = (((count - succeeded).toDouble() / count.toDouble()) * 100.0 * 10.0).roundToInt() / 10.0
        val minMs = sorted.firstOrNull()
        val maxMs = sorted.lastOrNull()
        val medMs = sorted.takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }
        val jitter = if (sorted.size >= 2) {
            rtts.zipWithNext { a, b -> abs(b - a) }.average().roundToInt()
        } else if (succeeded == 1) {
            0
        } else {
            null
        }

        val grade = when {
            succeeded == 0 -> "Unreachable"
            lossPct == 0.0 && (medMs ?: 999) <= 140 && (jitter ?: 999) <= 30 -> "Excellent"
            lossPct <= 20.0 && (medMs ?: 999) <= 280 -> "Good"
            else -> "Degraded"
        }

        StabilityTestResult(
            samplesSent = count,
            samplesSucceeded = succeeded,
            minLatencyMs = minMs,
            medianLatencyMs = medMs,
            maxLatencyMs = maxMs,
            jitterMs = jitter,
            packetLossPercent = lossPct,
            gradeLabel = grade,
            checkedAtEpochMs = System.currentTimeMillis()
        )
    }

    private fun buildShortClient(localSocksPort: Int?): OkHttpClient {
        val base = if (localSocksPort != null && localSocksPort > 0) {
            CyberHttpFactory.withLocalSocksProxy(baseClient, localSocksPort)
        } else {
            baseClient
        }
        return base.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private fun probeTraceAddress(client: OkHttpClient, url: String): Triple<Boolean, String, Int?> {
        val started = System.nanoTime()
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "CyberMux-DualStack/2.0")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return Triple(false, "", null)
                val body = resp.body?.string().orEmpty()
                val ms = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
                val ip = IpReputationAnalyzer.parseCloudflareTrace(body)["ip"].orEmpty()
                Triple(ip.isNotBlank(), ip, ms)
            }
        }.getOrDefault(Triple(false, "", null))
    }
}
