package com.cybermux.vpn.config

import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ProxyProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

object HevTunnelConfigGenerator {
    const val TOR_MAPDNS_ADDRESS = "198.18.0.2"

    /**
     * Generates a valid hev-socks5-tunnel v2.21.0 YAML configuration bridging Android VpnService TUN
     * to a loopback SOCKS5 proxy (Aether Core, sing-box, or Tor).
     *
     * When [useMapDns] is true (required for Tor VPN mode since Tor does not support SOCKS5 UDP ASSOCIATE),
     * enables hev-socks5-tunnel's native `mapdns` engine so all DNS queries are mapped to 100.64.0.0/10
     * and resolved through Tor's SOCKS5 domain-name resolution (ATYP=0x03) with zero DNS leaks.
     */
    fun buildYaml(
        socksPort: Int,
        mtu: Int = 1280,
        enableIpv6: Boolean = false,
        udpOverUdp: Boolean = true,
        useMapDns: Boolean = false,
        ipv4Address: String = "172.19.0.1",
        ipv6Address: String = "fd00:0:0:1::1",
        mapDnsAddress: String = TOR_MAPDNS_ADDRESS
    ): String = buildString {
        appendLine("tunnel:")
        appendLine("  mtu: ${mtu.coerceIn(1200, 1480)}")
        appendLine("  ipv4: $ipv4Address")
        if (enableIpv6) {
            appendLine("  ipv6: '$ipv6Address'")
        }
        appendLine("socks5:")
        appendLine("  port: $socksPort")
        appendLine("  address: 127.0.0.1")
        // Note: Standard SOCKS5 servers (sing-box, Aether, Tor) do not speak hev's custom UDP-in-TCP protocol;
        // always use 'udp' (RFC 1928 UDP ASSOCIATE) and rely on mapdns for TCP-only proxies like Tor.
        appendLine("  udp: '${if (udpOverUdp || useMapDns) "udp" else "tcp"}'")
        if (useMapDns) {
            appendLine("mapdns:")
            appendLine("  address: $mapDnsAddress")
            appendLine("  port: 53")
            appendLine("  network: 100.64.0.0")
            appendLine("  netmask: 255.192.0.0")
            appendLine("  cache-size: 10000")
        }
        appendLine("misc:")
        appendLine("  task-stack-size: 86016")
        appendLine("  connect-timeout: 10000")
        appendLine("  tcp-read-write-timeout: 300000")
        appendLine("  udp-read-write-timeout: 60000")
        appendLine("  log-level: warn")
    }
}

object AetherCommandBuilder {
    private val safeFilterRegex = Regex("^[!A-Za-z0-9,.:/\\-\\[\\]]{1,96}$")
    private val safeDnsRegex = Regex("^[0-9a-fA-F.:, ]{3,128}$")
    private val masquePorts = setOf(443, 500, 1701, 4500, 4443, 8443)

    /**
     * Builds an explicit, verified argument array for official CluvexStudio/Aether v2.5.0 (libaether.so).
     * Never passes shell commands — intended strictly for ProcessBuilder(List<String>).
     *
     * Important fix: WireGuard-only UDP endpoints (e.g. :2408 from Clean IP Scanner) are NEVER forwarded
     * as `--peer` to MASQUE/Gool/MiM modes, preventing Aether from skipping scan and failing on port 2408.
     */
    fun buildArgs(
        binaryPath: String,
        mode: AetherProtocolMode,
        socksPort: Int = 1819,
        httpPort: Int? = 1820,
        endpointOverride: String = "",
        nat64Country: String = "auto",
        exitLocationFilter: String = "",
        enableIpv6: Boolean = false,
        scanMode: AetherScanMode = AetherScanMode.TURBO,
        dnsPrimary: String = "1.1.1.1",
        dnsSecondary: String = "1.0.0.1",
        enableH2Fragment: Boolean = true,
        startupTimeoutSec: Int = 35
    ): List<String> {
        val args = mutableListOf(binaryPath)
        when (mode) {
            AetherProtocolMode.MASQUE_H3 -> {
                args += "--masque"
                args += "--h3"
            }
            AetherProtocolMode.MASQUE_H2 -> {
                args += "--masque"
                args += "--h2"
                if (enableH2Fragment) args += "--fragment"
            }
            AetherProtocolMode.WIREGUARD_WARP -> {
                args += "--wg"
            }
            AetherProtocolMode.GOOL_NAT64 -> {
                args += "--gool"
                val cleanNat = nat64Country.trim()
                if (cleanNat.isNotBlank() && safeFilterRegex.matches(cleanNat)) {
                    args += "--nat64"
                    args += cleanNat
                }
            }
            AetherProtocolMode.MIM_H3 -> {
                args += "--mim"
                args += "--h3"
            }
            AetherProtocolMode.MIM_H2 -> {
                args += "--mim"
                args += "--h2"
                if (enableH2Fragment) args += "--fragment"
            }
        }

        args += "--bind"
        args += "127.0.0.1:$socksPort"

        if (httpPort != null && httpPort in 1024..65535 && httpPort != socksPort) {
            args += "--http-proxy"
            args += "127.0.0.1:$httpPort"
        }

        args += if (enableIpv6) "--dual" else "-4"
        args += "--scan"
        args += scanMode.cliValue
        args += "--perf"
        args += "low"
        args += "--startup-secs"
        args += startupTimeoutSec.coerceIn(15, 60).toString()
        args += "--quick-reconnect"
        args += "--stats"

        val dnsList = listOf(dnsPrimary.trim(), dnsSecondary.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(",")
        if (dnsList.isNotBlank() && safeDnsRegex.matches(dnsList)) {
            args += "--dns"
            args += dnsList
        }

        // Only pass --peer / --h2-peer when the endpoint port actually matches the selected transport protocol!
        val cleanPeer = endpointOverride.trim()
        val parsedPeer = WireGuardConfigParser.splitHostPort(cleanPeer)
        if (cleanPeer.isNotBlank() && parsedPeer != null && safeFilterRegex.matches(cleanPeer)) {
            val port = parsedPeer.second
            when (mode) {
                AetherProtocolMode.WIREGUARD_WARP, AetherProtocolMode.GOOL_NAT64 -> {
                    args += "--peer"
                    args += cleanPeer
                }
                AetherProtocolMode.MASQUE_H3 -> {
                    if (port in masquePorts) {
                        args += "--peer"
                        args += cleanPeer
                    }
                }
                AetherProtocolMode.MASQUE_H2 -> {
                    if (port == 443 || port == 8443) {
                        args += "--h2-peer"
                        args += cleanPeer
                    }
                }
                else -> Unit // Gool & MiM select dual-hop edges automatically via Aether's built-in scanner
            }
        }

        val cleanExit = exitLocationFilter.trim()
        if (cleanExit.isNotBlank() && safeFilterRegex.matches(cleanExit)) {
            args += "--exit-loc"
            args += cleanExit
        }

        return args
    }
}

object SingBoxConfigGenerator {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; isLenient = true }
    private val ipv4LiteralRegex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val ipv6LiteralRegex = Regex("^[0-9a-fA-F:]+$")

    fun isIpLiteral(host: String): Boolean {
        val h = host.trim().removePrefix("[").removeSuffix("]")
        return ipv4LiteralRegex.matches(h) || (h.contains(':') && ipv6LiteralRegex.matches(h))
    }

    /**
     * Generates a hardened, zero-DNS-leak sing-box v1.14.11 JSON configuration.
     * - Remote DNS uses DNS-over-HTTPS with `"detour": "proxy"` so user DNS never leaks to the ISP.
     * - Bootstrap `dns-direct` (UDP IP resolver) is set as `route.default_domain_resolver` so domain-based
     *   proxy servers resolve cleanly without DNS loops.
     * - Route rules enable `sniff` and `hijack-dns` for transparent DNS handling over SOCKS5 UDP.
     */
    fun buildConfigJson(
        profile: ProxyProfile,
        socksPort: Int = 2080,
        dnsPrimary: String = "1.1.1.1",
        enableIpv6: Boolean = false
    ): ConfigParseResult<String> {
        if (profile.protocol == ProxyProtocol.SING_BOX_JSON) {
            val parsed = runCatching { json.parseToJsonElement(profile.rawConfig).jsonObject }.getOrNull()
                ?: return ConfigParseResult.Error("Invalid sing-box JSON profile.")
            val outbounds = parsed["outbounds"] as? JsonArray
                ?: return ConfigParseResult.Error("sing-box JSON missing outbounds.")
            val runtimeDoc = buildJsonObject {
                parsed.forEach { (key, value) ->
                    if (key != "inbounds") put(key, value)
                }
                if (!parsed.containsKey("log")) {
                    put("log", buildJsonObject {
                        put("level", "warn")
                        put("timestamp", false)
                    })
                }
                put("inbounds", buildSocksInbound(socksPort))
                put("outbounds", outbounds)
            }
            return ConfigParseResult.Ok(json.encodeToString(JsonObject.serializer(), runtimeDoc))
        }

        val outbound = when (profile.protocol) {
            ProxyProtocol.VLESS -> buildVlessOutbound(profile.rawConfig)
            ProxyProtocol.TROJAN -> buildTrojanOutbound(profile.rawConfig)
            ProxyProtocol.VMESS -> buildVmessOutbound(profile.rawConfig)
            ProxyProtocol.SHADOWSOCKS -> buildShadowsocksOutbound(profile.rawConfig)
            ProxyProtocol.HYSTERIA2 -> buildHysteria2Outbound(profile.rawConfig)
            ProxyProtocol.TUIC -> buildTuicOutbound(profile.rawConfig)
            ProxyProtocol.SOCKS5 -> buildSocksOutbound(profile.rawConfig)
            ProxyProtocol.HTTP -> buildHttpOutbound(profile.rawConfig)
            else -> return ConfigParseResult.Error("Protocol ${profile.protocol} is not handled by sing-box.")
        } ?: return ConfigParseResult.Error("Failed to synthesize valid sing-box outbound for ${profile.protocol}.")

        val cleanDns = dnsPrimary.trim().ifBlank { "1.1.1.1" }
        val directBootstrapIp = if (isIpLiteral(cleanDns)) cleanDns else "1.1.1.1"
        val dnsStrategy = if (enableIpv6) "prefer_ipv4" else "ipv4_only"

        val doc = buildJsonObject {
            put("log", buildJsonObject {
                put("level", "warn")
                put("timestamp", false)
            })
            put("dns", buildJsonObject {
                put("servers", buildJsonArray {
                    add(buildJsonObject {
                        put("tag", "dns-remote")
                        put("type", "https")
                        put("server", cleanDns)
                        put("detour", "proxy")
                        if (!isIpLiteral(cleanDns)) {
                            put("domain_resolver", "dns-direct")
                        }
                    })
                    add(buildJsonObject {
                        put("tag", "dns-direct")
                        put("type", "udp")
                        put("server", directBootstrapIp)
                    })
                })
                put("final", "dns-remote")
                put("strategy", dnsStrategy)
            })
            put("inbounds", buildSocksInbound(socksPort))
            put("outbounds", buildJsonArray {
                add(outbound)
                add(buildJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                })
            })
            put("route", buildJsonObject {
                put("rules", buildJsonArray {
                    add(buildJsonObject { put("action", "sniff") })
                    add(buildJsonObject {
                        put("protocol", "dns")
                        put("action", "hijack-dns")
                    })
                })
                put("final", "proxy")
                put("default_domain_resolver", "dns-direct")
            })
        }
        return ConfigParseResult.Ok(json.encodeToString(JsonObject.serializer(), doc))
    }

    private fun buildSocksInbound(port: Int): JsonArray = buildJsonArray {
        add(buildJsonObject {
            put("type", "socks")
            put("tag", "socks-in")
            put("listen", "127.0.0.1")
            put("listen_port", port)
        })
    }

    private fun queryMap(uri: URI): Map<String, String> =
        uri.rawQuery.orEmpty().split('&')
            .mapNotNull { kv ->
                val idx = kv.indexOf('=')
                if (idx <= 0) null
                else decode(kv.substring(0, idx)).lowercase() to decode(kv.substring(idx + 1))
            }.toMap()

    private fun decode(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun isTruthy(value: String?): Boolean =
        value.equals("1", true) || value.equals("true", true) || value.equals("yes", true)

    private fun parseAlpn(raw: String?): List<String> =
        raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotBlank() }

    private fun buildTlsObject(
        serverName: String,
        fingerprint: String? = null,
        alpn: List<String> = emptyList(),
        insecure: Boolean = false,
        realityPublicKey: String? = null,
        realityShortId: String? = null
    ): JsonObject = buildJsonObject {
        put("enabled", true)
        if (serverName.isNotBlank()) put("server_name", serverName)
        if (insecure) put("insecure", true)
        if (alpn.isNotEmpty()) {
            put("alpn", buildJsonArray { alpn.forEach { add(JsonPrimitive(it)) } })
        }
        if (!fingerprint.isNullOrBlank()) {
            put("utls", buildJsonObject {
                put("enabled", true)
                put("fingerprint", fingerprint)
            })
        }
        if (!realityPublicKey.isNullOrBlank()) {
            put("reality", buildJsonObject {
                put("enabled", true)
                put("public_key", realityPublicKey)
                put("short_id", realityShortId.orEmpty())
            })
        }
    }

    private fun buildTransportObject(
        transportType: String,
        path: String?,
        host: String?,
        serviceName: String?
    ): JsonObject? = when (transportType.lowercase()) {
        "ws" -> {
            val rawPath = path.orEmpty().ifBlank { "/" }
            val edMatch = Regex("[?&]ed=(\\d+)").find(rawPath)
            val cleanPath = if (edMatch != null) rawPath.replace(edMatch.value, "").ifBlank { "/" } else rawPath
            val maxEarlyData = edMatch?.groupValues?.get(1)?.toIntOrNull()
            buildJsonObject {
                put("type", "ws")
                put("path", cleanPath)
                if (!host.isNullOrBlank()) {
                    put("headers", buildJsonObject { put("Host", host) })
                }
                if (maxEarlyData != null && maxEarlyData > 0) {
                    put("max_early_data", maxEarlyData)
                    put("early_data_header_name", "Sec-WebSocket-Protocol")
                }
            }
        }
        "httpupgrade" -> buildJsonObject {
            put("type", "httpupgrade")
            put("path", path.orEmpty().ifBlank { "/" })
            if (!host.isNullOrBlank()) put("host", host)
        }
        "grpc" -> buildJsonObject {
            put("type", "grpc")
            put("service_name", serviceName.orEmpty())
        }
        "http", "h2" -> buildJsonObject {
            put("type", "http")
            if (!host.isNullOrBlank()) {
                put("host", buildJsonArray { host.split(',').map { it.trim() }.filter { it.isNotBlank() }.forEach { add(JsonPrimitive(it)) } })
            }
            if (!path.isNullOrBlank()) put("path", path)
        }
        else -> null
    }

    private fun buildVlessOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val q = queryMap(uri)
        val security = q["security"].orEmpty().lowercase()
        val transportType = q["type"].orEmpty().lowercase()
        val sni = q["sni"].orEmpty().ifBlank { q["host"].orEmpty().ifBlank { host } }
        val insecure = isTruthy(q["allowinsecure"]) || isTruthy(q["insecure"])
        return buildJsonObject {
            put("type", "vless")
            put("tag", "proxy")
            put("server", host)
            put("server_port", uri.port)
            put("uuid", decode(uri.rawUserInfo ?: return null))
            q["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
            put("packet_encoding", "xudp")
            if (security == "tls" || security == "reality") {
                put(
                    "tls",
                    buildTlsObject(
                        serverName = sni,
                        fingerprint = q["fp"],
                        alpn = parseAlpn(q["alpn"]),
                        insecure = insecure,
                        realityPublicKey = if (security == "reality") q["pbk"] else null,
                        realityShortId = if (security == "reality") q["sid"] else null
                    )
                )
            }
            buildTransportObject(
                transportType = transportType,
                path = q["path"],
                host = q["host"],
                serviceName = q["servicename"] ?: q["service_name"]
            )?.let { put("transport", it) }
        }
    }

    private fun buildTrojanOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val q = queryMap(uri)
        val security = q["security"].orEmpty().lowercase()
        val sni = q["sni"].orEmpty().ifBlank { q["peer"].orEmpty().ifBlank { host } }
        val insecure = isTruthy(q["allowinsecure"]) || isTruthy(q["insecure"])
        return buildJsonObject {
            put("type", "trojan")
            put("tag", "proxy")
            put("server", host)
            put("server_port", uri.port)
            put("password", decode(uri.rawUserInfo ?: return null))
            if (security != "none") {
                put(
                    "tls",
                    buildTlsObject(
                        serverName = sni,
                        fingerprint = q["fp"],
                        alpn = parseAlpn(q["alpn"]),
                        insecure = insecure,
                        realityPublicKey = if (security == "reality") q["pbk"] else null,
                        realityShortId = if (security == "reality") q["sid"] else null
                    )
                )
            }
            buildTransportObject(
                transportType = q["type"].orEmpty(),
                path = q["path"],
                host = q["host"],
                serviceName = q["servicename"] ?: q["service_name"]
            )?.let { put("transport", it) }
        }
    }

    private fun buildVmessOutbound(raw: String): JsonObject? {
        val encoded = raw.removePrefix("vmess://").trim()
        val padded = encoded.replace('-', '+').replace('_', '/').let {
            val m = it.length % 4; if (m == 0) it else it + "=".repeat(4 - m)
        }
        val decoded = runCatching { String(Base64.getDecoder().decode(padded), Charsets.UTF_8) }.getOrNull() ?: return null
        val obj = runCatching { json.parseToJsonElement(decoded).jsonObject }.getOrNull() ?: return null
        val host = obj["add"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        val port = obj["port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return null
        val uuid = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        val tls = obj["tls"]?.jsonPrimitive?.contentOrNull.equals("tls", true)
        val net = obj["net"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
        val wsHost = obj["host"]?.jsonPrimitive?.contentOrNull?.trim()
        val sni = obj["sni"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: wsHost?.takeIf { it.isNotBlank() } ?: host
        val fp = obj["fp"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val alpn = parseAlpn(obj["alpn"]?.jsonPrimitive?.contentOrNull)
        val insecure = isTruthy(obj["skip-cert-verify"]?.jsonPrimitive?.contentOrNull) ||
            isTruthy(obj["allowInsecure"]?.jsonPrimitive?.contentOrNull)
        return buildJsonObject {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("uuid", uuid)
            put("security", obj["scy"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "auto" })
            put("alter_id", obj["aid"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0)
            put("packet_encoding", "xudp")
            if (tls) {
                put("tls", buildTlsObject(serverName = sni, fingerprint = fp, alpn = alpn, insecure = insecure))
            }
            buildTransportObject(
                transportType = net,
                path = obj["path"]?.jsonPrimitive?.contentOrNull,
                host = wsHost,
                serviceName = obj["path"]?.jsonPrimitive?.contentOrNull
            )?.let { put("transport", it) }
        }
    }

    private fun buildShadowsocksOutbound(raw: String): JsonObject? {
        val body = raw.removePrefix("ss://").substringBefore('#').substringBefore('?')
        val (methodPass, hostPort) = if (body.contains('@')) {
            val mpRaw = decode(body.substringBefore('@'))
            val decoded = if (mpRaw.contains(':')) {
                mpRaw
            } else {
                runCatching {
                    val p = mpRaw.replace('-', '+').replace('_', '/').let {
                        val m = it.length % 4; if (m == 0) it else it + "=".repeat(4 - m)
                    }
                    String(Base64.getDecoder().decode(p), Charsets.UTF_8)
                }.getOrDefault(mpRaw)
            }
            decoded to body.substringAfter('@')
        } else {
            val p = body.replace('-', '+').replace('_', '/').let {
                val m = it.length % 4; if (m == 0) it else it + "=".repeat(4 - m)
            }
            val full = runCatching { String(Base64.getDecoder().decode(p), Charsets.UTF_8) }.getOrNull() ?: return null
            full.substringBefore('@') to full.substringAfter('@')
        }
        val (host, port) = WireGuardConfigParser.splitHostPort(hostPort) ?: return null
        val method = methodPass.substringBefore(':').trim()
        val password = methodPass.substringAfter(':', "").trim()
        if (method.isBlank() || password.isBlank()) return null
        return buildJsonObject {
            put("type", "shadowsocks")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("method", method)
            put("password", password)
        }
    }

    private fun buildHysteria2Outbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val q = queryMap(uri)
        val obfsType = q["obfs"]?.trim().orEmpty()
        val obfsPass = q["obfs-password"]?.trim().orEmpty()
        val insecure = isTruthy(q["insecure"]) || isTruthy(q["allowinsecure"])
        return buildJsonObject {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", host)
            put("server_port", uri.port)
            put("password", decode(uri.rawUserInfo ?: return null))
            if (obfsType.equals("salamander", true) && obfsPass.isNotBlank()) {
                put("obfs", buildJsonObject {
                    put("type", "salamander")
                    put("password", obfsPass)
                })
            }
            put(
                "tls",
                buildTlsObject(
                    serverName = q["sni"].orEmpty().ifBlank { host },
                    alpn = parseAlpn(q["alpn"]),
                    insecure = insecure
                )
            )
        }
    }

    private fun buildTuicOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val q = queryMap(uri)
        val user = decode(uri.rawUserInfo ?: return null)
        val uuid = user.substringBefore(':')
        val pass = user.substringAfter(':', "")
        val insecure = isTruthy(q["allow_insecure"]) || isTruthy(q["insecure"]) || isTruthy(q["allowinsecure"])
        return buildJsonObject {
            put("type", "tuic")
            put("tag", "proxy")
            put("server", host)
            put("server_port", uri.port)
            put("uuid", uuid)
            put("password", pass)
            put("congestion_control", q["congestion_control"].orEmpty().ifBlank { "bbr" })
            put("udp_relay_mode", q["udp_relay_mode"].orEmpty().ifBlank { "native" })
            put(
                "tls",
                buildTlsObject(
                    serverName = q["sni"].orEmpty().ifBlank { host },
                    alpn = parseAlpn(q["alpn"]).ifEmpty { listOf("h3") },
                    insecure = insecure
                )
            )
        }
    }

    private fun buildSocksOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        return buildJsonObject {
            put("type", "socks")
            put("tag", "proxy")
            put("server", host)
            put("server_port", uri.port)
            uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { rawUi ->
                val ui = decode(rawUi)
                put("username", ui.substringBefore(':'))
                put("password", ui.substringAfter(':', ""))
            }
        }
    }

    private fun buildHttpOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val isHttps = uri.scheme.equals("https", true)
        return buildJsonObject {
            put("type", "http")
            put("tag", "proxy")
            put("server", host)
            put("server_port", if (uri.port > 0) uri.port else if (isHttps) 443 else 80)
            uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { rawUi ->
                val ui = decode(rawUi)
                put("username", ui.substringBefore(':'))
                put("password", ui.substringAfter(':', ""))
            }
            if (isHttps) {
                put("tls", buildTlsObject(serverName = host))
            }
        }
    }
}
