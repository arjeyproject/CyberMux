package com.cybermux.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.IpType
import com.cybermux.core.model.ReputationGrade
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
import java.util.concurrent.TimeUnit

object CyberHttpFactory {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    fun createBaseClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    fun withLocalSocksProxy(base: OkHttpClient, socksPort: Int): OkHttpClient =
        base.newBuilder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort)))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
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
        val countryCode = obj.str("country_code").orEmpty()
        val country = obj.str("country").orEmpty()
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
        val countryCode = obj.str("country_code").orEmpty()
        val countryName = obj.str("country_name").orEmpty()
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

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
}

class PublicIpDetector(
    private val baseClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val traceUrl: String = "https://cloudflare.com/cdn-cgi/trace",
    private val ipWhoIsBaseUrl: String = "https://ipwho.is/",
    private val ipApiCoUrl: String = "https://ipapi.co/json/",
    private val torCheckUrl: String = "https://check.torproject.org/api/ip"
) {
    suspend fun detectCurrentIp(localSocksPort: Int? = null): IpIntelligence = withContext(ioDispatcher) {
        val client = if (localSocksPort != null && localSocksPort > 0) {
            CyberHttpFactory.withLocalSocksProxy(baseClient, localSocksPort)
        } else {
            baseClient
        }

        // 1. Cloudflare trace gives real public IP, edge colo, and WARP status reliably
        val traceMap = fetchText(client, traceUrl)?.let { IpReputationAnalyzer.parseCloudflareTrace(it) }.orEmpty()
        val traceIp = traceMap["ip"].orEmpty()
        val colo = traceMap["colo"].orEmpty()
        val warpActive = traceMap["warp"].equals("on", ignoreCase = true) || traceMap["warp"].equals("plus", ignoreCase = true)
        val traceLoc = traceMap["loc"].orEmpty()

        // 2. Primary ASN/ISP/Geo enrichment: ipwho.is
        val whoIsUrl = if (traceIp.isNotBlank()) "$ipWhoIsBaseUrl$traceIp" else ipWhoIsBaseUrl
        fetchText(client, whoIsUrl)?.let { body ->
            IpReputationAnalyzer.parseIpWhoIs(body, colo = colo, isWarp = warpActive)?.let { return@withContext it }
        }

        // 3. Secondary ASN/ISP/Geo fallback: ipapi.co
        fetchText(client, ipApiCoUrl)?.let { body ->
            IpReputationAnalyzer.parseIpApiCo(body, colo = colo, isWarp = warpActive)?.let { return@withContext it }
        }

        // 4. Honest trace-only fallback (no fabricated ASN/ISP)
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
                colo = colo,
                ipType = ipType,
                reputationGrade = grade,
                signals = signals + "ASN enrichment unavailable — trace verified",
                source = "cloudflare-trace",
                fetchedAtEpochMs = System.currentTimeMillis(),
                isAvailable = true
            )
        }

        IpIntelligence(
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

    private fun fetchText(client: OkHttpClient, url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "CyberMux/1.0")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    }.getOrNull()
}

class NetworkTransportInspector(private val context: Context) {
    fun activeTransportLabel(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "unknown"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "other"
        }
    }
}
