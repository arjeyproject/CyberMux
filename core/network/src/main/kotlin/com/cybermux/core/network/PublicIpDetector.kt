package com.cybermux.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.IpType
import com.cybermux.core.model.NetworkEnvironmentInfo
import com.cybermux.core.model.NetworkTransportType
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.ReputationGrade
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.Locale
import java.util.concurrent.TimeUnit

object CyberHttpFactory {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    fun createBaseClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    fun withLocalSocksProxy(base: OkHttpClient, socksPort: Int): OkHttpClient =
        base.newBuilder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort)))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
}

object IpReputationAnalyzer {

    private val datacenterKeywords = listOf(
        "amazon", "aws", "google cloud", "microsoft", "azure", "digitalocean",
        "hetzner", "ovh", "linode", "akamai", "vultr", "oracle", "hosting", "datacenter", "vps"
    )
    private val mobileKeywords = listOf(
        "mobile", "cellular", "wireless", "lte", "5g", "mci", "irancell", "mtn", "rightel", "t-mobile", "verizon", "vodafone"
    )

    fun classifyIpType(asn: String, isp: String, org: String, isTorExit: Boolean = false): IpType {
        if (isTorExit) return IpType.TOR_EXIT
        val combined = "$asn $isp $org".lowercase()
        return when {
            combined.contains("as13335") || combined.contains("cloudflare") -> IpType.CLOUDFLARE_ANYCAST
            mobileKeywords.any { combined.contains(it) } -> IpType.MOBILE_CELLULAR
            datacenterKeywords.any { combined.contains(it) } -> IpType.DATACENTER
            isp.isNotBlank() -> IpType.RESIDENTIAL_ISP
            else -> IpType.UNKNOWN
        }
    }

    fun evaluateReputation(
        ipType: IpType,
        colo: String,
        isWarp: Boolean,
        isTorExit: Boolean,
        countryCode: String
    ): Pair<ReputationGrade, List<String>> {
        val signals = mutableListOf<String>()
        if (colo.isNotBlank()) signals += "Edge colo: $colo"
        if (isWarp) signals += "Cloudflare WARP tunnel active"
        if (isTorExit) signals += "Verified Tor exit relay (dynamic IP; some AI sites may challenge)"
        if (countryCode.isNotBlank()) signals += "Geo country: $countryCode"
        signals += "Classification: ${ipType.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }}"

        val grade = when {
            isTorExit -> ReputationGrade.CAUTION
            ipType == IpType.CLOUDFLARE_ANYCAST && colo.isNotBlank() -> ReputationGrade.GOOD
            ipType == IpType.RESIDENTIAL_ISP || ipType == IpType.MOBILE_CELLULAR -> ReputationGrade.CLEAN_VERIFIED
            ipType == IpType.DATACENTER -> ReputationGrade.CAUTION
            else -> ReputationGrade.UNKNOWN
        }
        return grade to signals
    }

    fun resolveCountryName(countryCode: String, fallbackName: String = ""): String {
        if (fallbackName.isNotBlank()) return fallbackName
        val code = countryCode.trim().uppercase()
        if (code.length != 2 || code[0] !in 'A'..'Z' || code[1] !in 'A'..'Z') return ""
        return runCatching {
            Locale("", code).getDisplayCountry(Locale.ENGLISH).takeIf { it.isNotBlank() && !it.equals(code, true) }
        }.getOrNull().orEmpty()
    }

    fun parseCloudflareTrace(body: String): Map<String, String> =
        body.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
            }
            .toMap()

    fun parseIpWhoIs(jsonBody: String, colo: String = "", isWarp: Boolean = false): IpIntelligence? {
        val obj = runCatching { CyberHttpFactory.json.parseToJsonElement(jsonBody).jsonObject }.getOrNull()
            ?: return null
        if (obj["success"]?.jsonPrimitive?.booleanOrNull == false) return null
        val ip = obj.str("ip") ?: return null
        val conn = obj["connection"]?.let { runCatching { it.jsonObject }.getOrNull() }
        val asnNum = conn?.str("asn")?.let { if (it.startsWith("AS", true)) it.uppercase() else "AS$it" }.orEmpty()
        val isp = conn?.str("isp").orEmpty()
        val org = conn?.str("org").orEmpty()
        val countryCode = obj.str("country_code").orEmpty().uppercase()
        val country = resolveCountryName(countryCode, obj.str("country").orEmpty())
        val region = obj.str("region").orEmpty()
        val city = obj.str("city").orEmpty()
        val ipType = classifyIpType(asnNum, isp, org)
        val (grade, signals) = evaluateReputation(ipType, colo, isWarp, isTorExit = false, countryCode = countryCode)
        return IpIntelligence(
            ip = ip,
            asn = asnNum,
            isp = isp.ifBlank { org },
            organization = org,
            countryCode = countryCode,
            countryName = country,
            region = region,
            city = city,
            colo = colo,
            ipType = ipType,
            reputationGrade = grade,
            signals = signals,
            source = "ipwho.is",
            fetchedAtEpochMs = System.currentTimeMillis(),
            isAvailable = true
        )
    }

    fun parseIpApiCo(jsonBody: String, colo: String = "", isWarp: Boolean = false): IpIntelligence? {
        val obj = runCatching { CyberHttpFactory.json.parseToJsonElement(jsonBody).jsonObject }.getOrNull()
            ?: return null
        if (obj["error"]?.jsonPrimitive?.booleanOrNull == true) return null
        val ip = obj.str("ip") ?: return null
        val asn = obj.str("asn").orEmpty().uppercase()
        val org = obj.str("org").orEmpty()
        val countryCode = obj.str("country_code").orEmpty().uppercase()
        val countryName = resolveCountryName(countryCode, obj.str("country_name").orEmpty())
        val region = obj.str("region").orEmpty()
        val city = obj.str("city").orEmpty()
        val ipType = classifyIpType(asn, org, org)
        val (grade, signals) = evaluateReputation(ipType, colo, isWarp, isTorExit = false, countryCode = countryCode)
        return IpIntelligence(
            ip = ip,
            asn = asn,
            isp = org,
            organization = org,
            countryCode = countryCode,
            countryName = countryName,
            region = region,
            city = city,
            colo = colo,
            ipType = ipType,
            reputationGrade = grade,
            signals = signals,
            source = "ipapi.co",
            fetchedAtEpochMs = System.currentTimeMillis(),
            isAvailable = true
        )
    }

    fun parseIpInfo(jsonBody: String, colo: String = "", isWarp: Boolean = false): IpIntelligence? {
        val obj = runCatching { CyberHttpFactory.json.parseToJsonElement(jsonBody).jsonObject }.getOrNull()
            ?: return null
        val ip = obj.str("ip") ?: return null
        val rawOrg = obj.str("org").orEmpty()
        val asn = rawOrg.substringBefore(' ').takeIf { it.startsWith("AS", true) }?.uppercase().orEmpty()
        val isp = if (asn.isNotBlank()) rawOrg.substringAfter(' ', "").trim() else rawOrg
        val countryCode = obj.str("country").orEmpty().uppercase()
        val countryName = resolveCountryName(countryCode)
        val region = obj.str("region").orEmpty()
        val city = obj.str("city").orEmpty()
        val ipType = classifyIpType(asn, isp, rawOrg)
        val (grade, signals) = evaluateReputation(ipType, colo, isWarp, isTorExit = false, countryCode = countryCode)
        return IpIntelligence(
            ip = ip,
            asn = asn,
            isp = isp.ifBlank { rawOrg },
            organization = rawOrg,
            countryCode = countryCode,
            countryName = countryName,
            region = region,
            city = city,
            colo = colo,
            ipType = ipType,
            reputationGrade = grade,
            signals = signals,
            source = "ipinfo.io",
            fetchedAtEpochMs = System.currentTimeMillis(),
            isAvailable = true
        )
    }

    fun parseIpSb(jsonBody: String, colo: String = "", isWarp: Boolean = false): IpIntelligence? {
        val obj = runCatching { CyberHttpFactory.json.parseToJsonElement(jsonBody).jsonObject }.getOrNull()
            ?: return null
        val ip = obj.str("ip") ?: return null
        val asnRaw = obj.str("asn").orEmpty()
        val asn = if (asnRaw.isNotBlank()) {
            if (asnRaw.startsWith("AS", true)) asnRaw.uppercase() else "AS$asnRaw"
        } else ""
        val isp = obj.str("isp").orEmpty()
        val org = obj.str("organization").orEmpty().ifBlank { obj.str("asn_organization").orEmpty() }
        val countryCode = obj.str("country_code").orEmpty().uppercase()
        val countryName = resolveCountryName(countryCode, obj.str("country").orEmpty())
        val region = obj.str("region").orEmpty()
        val city = obj.str("city").orEmpty()
        val ipType = classifyIpType(asn, isp, org)
        val (grade, signals) = evaluateReputation(ipType, colo, isWarp, isTorExit = false, countryCode = countryCode)
        return IpIntelligence(
            ip = ip,
            asn = asn,
            isp = isp.ifBlank { org },
            organization = org,
            countryCode = countryCode,
            countryName = countryName,
            region = region,
            city = city,
            colo = colo,
            ipType = ipType,
            reputationGrade = grade,
            signals = signals,
            source = "ip.sb",
            fetchedAtEpochMs = System.currentTimeMillis(),
            isAvailable = true
        )
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
}

class PublicIpDetector(
    private val baseClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val traceUrl: String = "https://cloudflare.com/cdn-cgi/trace",
    private val traceFallbackUrl: String = "https://1.1.1.1/cdn-cgi/trace",
    private val ipv4TraceUrl: String = "https://1.1.1.1/cdn-cgi/trace",
    private val ipv4FallbackUrl: String = "https://api4.ipify.org",
    private val ipv6TraceUrl: String = "https://[2606:4700:4700::1111]/cdn-cgi/trace",
    private val ipv6FallbackUrl: String = "https://api6.ipify.org",
    private val ipWhoIsBaseUrl: String = "https://ipwho.is/",
    private val ipInfoUrl: String = "https://ipinfo.io/json",
    private val ipApiCoUrl: String = "https://ipapi.co/json/",
    private val ipSbUrl: String = "https://api.ip.sb/geoip",
    private val torCheckUrl: String = "https://check.torproject.org/api/ip"
) {
    /**
     * Independently probes public IPv4 and IPv6 egress addresses in parallel with short bounded
     * timeouts so IPv4-only networks never hang waiting for IPv6. Returns verified public IPs only.
     */
    suspend fun detectDualStackIps(localSocksPort: Int? = null): Pair<String, String> = withContext(ioDispatcher) {
        val fastClient = (if (localSocksPort != null && localSocksPort > 0) {
            CyberHttpFactory.withLocalSocksProxy(baseClient, localSocksPort)
        } else {
            baseClient
        }).newBuilder()
            .connectTimeout(2_500, TimeUnit.MILLISECONDS)
            .readTimeout(2_500, TimeUnit.MILLISECONDS)
            .callTimeout(3_500, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()

        coroutineScope {
            val v4Job = async {
                extractTraceOrPlainIp(fastClient, ipv4TraceUrl, expectV6 = false)
                    ?: extractTraceOrPlainIp(fastClient, ipv4FallbackUrl, expectV6 = false)
                    ?: ""
            }
            val v6Job = async {
                extractTraceOrPlainIp(fastClient, ipv6TraceUrl, expectV6 = true)
                    ?: extractTraceOrPlainIp(fastClient, ipv6FallbackUrl, expectV6 = true)
                    ?: ""
            }
            v4Job.await() to v6Job.await()
        }
    }

    suspend fun detectCurrentIp(
        localSocksPort: Int? = null,
        previousIp: String = ""
    ): IpIntelligence = withContext(ioDispatcher) {
        val client = if (localSocksPort != null && localSocksPort > 0) {
            CyberHttpFactory.withLocalSocksProxy(baseClient, localSocksPort)
        } else {
            baseClient
        }

        val (detectedV4, detectedV6) = detectDualStackIps(localSocksPort)

        // 1. Cloudflare trace (primary + 1.1.1.1 fallback) for real public IP, colo, and WARP status
        val traceBody = fetchText(client, traceUrl) ?: fetchText(client, traceFallbackUrl)
        val traceMap = traceBody?.let { IpReputationAnalyzer.parseCloudflareTrace(it) }.orEmpty()
        val traceIp = traceMap["ip"].orEmpty().ifBlank { detectedV4.ifBlank { detectedV6 } }
        val colo = traceMap["colo"].orEmpty()
        val warpActive = traceMap["warp"].equals("on", ignoreCase = true) || traceMap["warp"].equals("plus", ignoreCase = true)
        val traceLoc = traceMap["loc"].orEmpty().uppercase()

        fun IpIntelligence.withDualStackAndPrevious(): IpIntelligence {
            val finalV4 = detectedV4.ifBlank { if (ip.isNotBlank() && !ip.contains(':')) ip else "" }
            val finalV6 = detectedV6.ifBlank { if (ip.contains(':')) ip else "" }
            val prev = previousIp.trim().takeIf { it.isNotBlank() && it != ip }.orEmpty()
            return copy(ipv4 = finalV4, ipv6 = finalV6, previousIp = prev)
        }

        // 2. Primary ASN/ISP/Country enrichment: ipwho.is
        val whoIsUrl = if (traceIp.isNotBlank()) "$ipWhoIsBaseUrl$traceIp" else ipWhoIsBaseUrl
        fetchText(client, whoIsUrl)?.let { body ->
            IpReputationAnalyzer.parseIpWhoIs(body, colo = colo, isWarp = warpActive)
                ?.withDualStackAndPrevious()
                ?.let { return@withContext it }
        }

        // 3. Secondary HTTPS fallback: ipinfo.io
        fetchText(client, ipInfoUrl)?.let { body ->
            IpReputationAnalyzer.parseIpInfo(body, colo = colo, isWarp = warpActive)
                ?.withDualStackAndPrevious()
                ?.let { return@withContext it }
        }

        // 4. Tertiary HTTPS fallback: ipapi.co
        fetchText(client, ipApiCoUrl)?.let { body ->
            IpReputationAnalyzer.parseIpApiCo(body, colo = colo, isWarp = warpActive)
                ?.withDualStackAndPrevious()
                ?.let { return@withContext it }
        }

        // 5. Quaternary HTTPS fallback: api.ip.sb
        fetchText(client, ipSbUrl)?.let { body ->
            IpReputationAnalyzer.parseIpSb(body, colo = colo, isWarp = warpActive)
                ?.withDualStackAndPrevious()
                ?.let { return@withContext it }
        }

        // 6. Honest trace-only fallback (uses verified Cloudflare loc code only; never fabricates ASN/ISP)
        if (traceIp.isNotBlank()) {
            val ipType = if (warpActive) IpType.CLOUDFLARE_ANYCAST else IpType.UNKNOWN
            val (grade, signals) = IpReputationAnalyzer.evaluateReputation(
                ipType = ipType,
                colo = colo,
                isWarp = warpActive,
                isTorExit = false,
                countryCode = traceLoc
            )
            return@withContext IpIntelligence(
                ip = traceIp,
                asn = if (warpActive) "AS13335" else "",
                isp = if (warpActive) "Cloudflare WARP" else "",
                countryCode = traceLoc,
                countryName = IpReputationAnalyzer.resolveCountryName(traceLoc),
                colo = colo,
                ipType = ipType,
                reputationGrade = grade,
                signals = signals + "ASN enrichment unavailable — Cloudflare trace verified",
                source = "cloudflare-trace",
                fetchedAtEpochMs = System.currentTimeMillis(),
                isAvailable = true
            ).withDualStackAndPrevious()
        }

        IpIntelligence(
            previousIp = previousIp.trim(),
            signals = listOf("All IP intelligence providers unreachable on current network"),
            fetchedAtEpochMs = System.currentTimeMillis(),
            isAvailable = false
        )
    }

    suspend fun verifyTorExit(socksPort: Int): Pair<String?, Boolean> = withContext(ioDispatcher) {
        val client = CyberHttpFactory.withLocalSocksProxy(baseClient, socksPort)
        val raw = fetchText(client, torCheckUrl)
        if (raw != null) {
            val obj = runCatching { CyberHttpFactory.json.parseToJsonElement(raw).jsonObject }.getOrNull()
            val ip = obj?.get("IP")?.jsonPrimitive?.contentOrNull
            val isTor = obj?.get("IsTor")?.jsonPrimitive?.booleanOrNull ?: false
            if (!ip.isNullOrBlank()) return@withContext ip to isTor
        }
        val fallback = fetchText(client, traceUrl)?.let { IpReputationAnalyzer.parseCloudflareTrace(it)["ip"] }
        fallback to false
    }

    private fun extractTraceOrPlainIp(client: OkHttpClient, url: String, expectV6: Boolean): String? {
        val body = fetchText(client, url)?.trim().orEmpty()
        if (body.isBlank()) return null
        val candidate = if (body.contains("ip=")) {
            IpReputationAnalyzer.parseCloudflareTrace(body)["ip"].orEmpty().trim()
        } else {
            body.lineSequence().firstOrNull().orEmpty().trim()
        }
        if (candidate.isBlank() || candidate.length > 64) return null
        val isV6 = candidate.contains(':')
        if (expectV6 != isV6) return null
        if (!expectV6 && !Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(candidate)) return null
        if (expectV6 && !Regex("^[0-9a-fA-F:]{3,45}$").matches(candidate)) return null
        return candidate
    }

    private fun fetchText(client: OkHttpClient, url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "MuxVpn/2.5")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    }.getOrNull()
}

/**
 * Safely fetches remote HTTPS subscription lists (Base64 or plain multi-URI) with strict
 * HTTPS-only, loopback/private SSRF rejection, and 512 KB response size limit.
 */
class SubscriptionFetcher(
    private val baseClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val allowLoopbackForTests: Boolean = false
) {
    suspend fun fetchSubscription(url: String): Result<String> = withContext(ioDispatcher) {
        val clean = url.trim()
        if (!clean.startsWith("https://", ignoreCase = true) && !allowLoopbackForTests) {
            return@withContext Result.failure(IllegalArgumentException("Subscription URL must use https://."))
        }
        val uri = runCatching { java.net.URI(clean) }.getOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Malformed subscription URL."))
        val host = uri.host.orEmpty().lowercase()
        if (host.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Subscription URL is missing a host."))
        }
        if (!allowLoopbackForTests && isPrivateOrLoopback(host)) {
            return@withContext Result.failure(IllegalArgumentException("Refusing to fetch private or loopback subscription URL."))
        }
        runCatching {
            val client = baseClient.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .callTimeout(18, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url(clean)
                .header("User-Agent", "MuxVpn/2.5")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Subscription server returned HTTP ${resp.code}.")
                }
                val bytes = resp.body?.byteStream()?.use { stream ->
                    val buf = ByteArray(MAX_BYTES + 1)
                    var total = 0
                    while (total < buf.size) {
                        val n = stream.read(buf, total, buf.size - total)
                        if (n <= 0) break
                        total += n
                    }
                    if (total > MAX_BYTES) error("Subscription response exceeds 512 KB safety limit.")
                    buf.copyOf(total)
                } ?: error("Subscription returned an empty body.")
                String(bytes, Charsets.UTF_8).trim()
            }
        }
    }

    private fun isPrivateOrLoopback(host: String): Boolean {
        if (host == "localhost" || host == "::1" || host == "0.0.0.0" || host.endsWith(".local")) return true
        val p = host.split('.')
        val o1 = p.getOrNull(0)?.toIntOrNull()
        val o2 = p.getOrNull(1)?.toIntOrNull()
        return o1 == 127 || o1 == 10 || (o1 == 192 && o2 == 168) ||
            (o1 == 172 && o2 != null && o2 in 16..31) || (o1 == 169 && o2 == 254)
    }

    companion object {
        private const val MAX_BYTES = 512 * 1024
    }
}

/**
 * Performs genuine network latency measurements (TCP socket connect or HTTPS RTT — never simulated).
 */
class EndpointPingTester(
    private val baseClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    suspend fun measureTcp(
        host: String,
        port: Int,
        timeoutMs: Int = 3_500,
        targetLabel: String = "$host:$port"
    ): PingTestResult = withContext(ioDispatcher) {
        val started = System.nanoTime()
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            val elapsed = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
            PingTestResult(
                status = PingTestStatus.SUCCESS,
                targetLabel = targetLabel,
                latencyMs = elapsed,
                methodLabel = "TCP",
                testedAtEpochMs = System.currentTimeMillis()
            )
        }.getOrElse { err ->
            PingTestResult(
                status = PingTestStatus.FAILED,
                targetLabel = targetLabel,
                methodLabel = "TCP",
                errorMessage = err.message ?: err.javaClass.simpleName,
                testedAtEpochMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun measureHttpsRtt(
        url: String = "https://www.gstatic.com/generate_204",
        fallbackUrl: String = "https://1.1.1.1/cdn-cgi/trace",
        localSocksPort: Int? = null,
        targetLabel: String = "Cloudflare Edge"
    ): PingTestResult = withContext(ioDispatcher) {
        val client = if (localSocksPort != null && localSocksPort > 0) {
            CyberHttpFactory.withLocalSocksProxy(baseClient, localSocksPort)
        } else {
            baseClient.newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .callTimeout(6, TimeUnit.SECONDS)
                .build()
        }

        val urls = listOf(url, fallbackUrl)
        var lastErr = "Connection timed out"
        for (probeUrl in urls) {
            val started = System.nanoTime()
            val result = runCatching {
                val req = Request.Builder()
                    .url(probeUrl)
                    .header("Cache-Control", "no-cache")
                    .header("User-Agent", "CyberMux/1.1")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    resp.body?.close()
                    if (resp.code in 200..399) {
                        val ms = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
                        PingTestResult(
                            status = PingTestStatus.SUCCESS,
                            targetLabel = targetLabel,
                            latencyMs = ms,
                            methodLabel = "HTTPS",
                            testedAtEpochMs = System.currentTimeMillis()
                        )
                    } else {
                        lastErr = "HTTP ${resp.code}"
                        null
                    }
                }
            }.onFailure { lastErr = it.message ?: it.javaClass.simpleName }.getOrNull()
            if (result != null) return@withContext result
        }

        PingTestResult(
            status = PingTestStatus.FAILED,
            targetLabel = targetLabel,
            methodLabel = "HTTPS",
            errorMessage = lastErr,
            testedAtEpochMs = System.currentTimeMillis()
        )
    }
}

/**
 * Inspects Android's real active network transport (Wi-Fi vs Cellular vs Ethernet vs VPN)
 * without ever assuming the SIM carrier equals the active internet provider.
 */
class NetworkTransportInspector(private val context: Context) {

    fun currentEnvironment(): NetworkEnvironmentInfo {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkEnvironmentInfo(detectedAtEpochMs = System.currentTimeMillis())

        val active = cm.activeNetwork
        val activeCaps = cm.getNetworkCapabilities(active)
        val isVpn = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        // When VPN is active, inspect underlying non-VPN networks to determine true physical transport (Wi-Fi vs Cellular)
        val physicalCaps = if (isVpn) {
            cm.allNetworks
                .mapNotNull { cm.getNetworkCapabilities(it) }
                .firstOrNull {
                    !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                        it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                } ?: activeCaps
        } else {
            activeCaps
        }

        val transport = when {
            physicalCaps == null -> NetworkTransportType.OFFLINE
            physicalCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportType.WIFI
            physicalCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportType.CELLULAR
            physicalCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportType.ETHERNET
            physicalCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> NetworkTransportType.OTHER
            else -> NetworkTransportType.OFFLINE
        }

        val downstreamKbps = physicalCaps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 }
        val upstreamKbps = physicalCaps?.linkUpstreamBandwidthKbps?.takeIf { it > 0 }

        return NetworkEnvironmentInfo(
            transportType = transport,
            isMetered = physicalCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false,
            isVpnActive = isVpn,
            hasValidatedInternet = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            linkDownstreamKbps = downstreamKbps,
            linkUpstreamKbps = upstreamKbps,
            detectedAtEpochMs = System.currentTimeMillis()
        )
    }

    fun activeTransportLabel(): String = currentEnvironment().transportKey

    fun observeEnvironment(): Flow<NetworkEnvironmentInfo> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        trySend(currentEnvironment())
        if (cm == null) {
            close()
            return@callbackFlow
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(currentEnvironment())
            }

            override fun onLost(network: Network) {
                trySend(currentEnvironment())
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(currentEnvironment())
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
        awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged { old, new ->
        old.transportType == new.transportType &&
            old.isVpnActive == new.isVpnActive &&
            old.hasValidatedInternet == new.hasValidatedInternet &&
            old.linkDownstreamKbps == new.linkDownstreamKbps
    }
}
