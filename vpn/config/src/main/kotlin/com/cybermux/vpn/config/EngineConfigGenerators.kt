package com.cybermux.vpn.config

import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ProxyProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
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
    /**
     * Generates a valid hev-socks5-tunnel v2.21.0 YAML configuration bridging Android VpnService TUN
     * to a loopback SOCKS5 proxy (Aether Core, sing-box, or Tor).
     */
    fun buildYaml(
        socksPort: Int,
        mtu: Int = 1280,
        enableIpv6: Boolean = false,
        udpOverUdp: Boolean = true,
        ipv4Address: String = "172.19.0.1",
        ipv6Address: String = "fd00:0:0:1::1"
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
        appendLine("  udp: '${if (udpOverUdp) "udp" else "tcp"}'")
        appendLine("misc:")
        appendLine("  task-stack-size: 81920")
        appendLine("  connect-timeout: 5000")
        appendLine("  read-write-timeout: 60000")
        appendLine("  log-level: warn")
    }
}

object AetherCommandBuilder {
    private val safeFilterRegex = Regex("^[!A-Za-z0-9,.:/\\-\\[\\]]{1,96}$")

    /**
     * Builds an explicit argument array for official CluvexStudio/Aether v2.5.0 (libaether.so).
     * Never passes shell commands — intended strictly for ProcessBuilder(List<String>).
     */
    fun buildArgs(
        binaryPath: String,
        mode: AetherProtocolMode,
        socksPort: Int = 1819,
        httpPort: Int? = 1820,
        endpointOverride: String = "",
        nat64Country: String = "auto",
        exitLocationFilter: String = "",
        enableIpv6: Boolean = false
    ): List<String> {
        val args = mutableListOf(binaryPath)
        when (mode) {
            AetherProtocolMode.MASQUE_H3 -> args += "--masque"
            AetherProtocolMode.MASQUE_H2 -> {
                args += "--masque"
                args += "--h2"
            }
            AetherProtocolMode.WIREGUARD_WARP -> args += "--wg"
            AetherProtocolMode.GOOL_NAT64 -> {
                args += "--gool"
                val cleanNat = nat64Country.trim()
                if (cleanNat.isNotBlank() && safeFilterRegex.matches(cleanNat)) {
                    args += "--nat64"
                    args += cleanNat
                }
            }
            AetherProtocolMode.MIM_H3 -> args += "--mim"
            AetherProtocolMode.MIM_H2 -> {
                args += "--mim"
                args += "--h2"
            }
        }

        args += "--bind"
        args += "127.0.0.1:$socksPort"

        if (httpPort != null && httpPort in 1024..65535) {
            args += "--http-proxy"
            args += "127.0.0.1:$httpPort"
        }

        args += if (enableIpv6) "--dual" else "-4"
        args += "--quick-reconnect"
        args += "--stats"

        val cleanPeer = endpointOverride.trim()
        if (cleanPeer.isNotBlank() && safeFilterRegex.matches(cleanPeer)) {
            args += "--peer"
            args += cleanPeer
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

    fun buildConfigJson(
        profile: ProxyProfile,
        socksPort: Int = 2080,
        dnsPrimary: String = "1.1.1.1"
    ): ConfigParseResult<String> {
        if (profile.protocol == ProxyProtocol.SING_BOX_JSON) {
            val parsed = runCatching { json.parseToJsonElement(profile.rawConfig).jsonObject }.getOrNull()
                ?: return ConfigParseResult.Error("Invalid sing-box JSON profile.")
            val outbounds = parsed["outbounds"] as? JsonArray
                ?: return ConfigParseResult.Error("sing-box JSON missing outbounds.")
            val runtimeDoc = buildJsonObject {
                // Preserve user-defined sections verbatim (dns, route, experimental, endpoints, etc.)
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
            else -> return ConfigParseResult.Error("Protocol ${profile.protocol} is not handled by sing-box.")
        } ?: return ConfigParseResult.Error("Failed to synthesize valid sing-box outbound for ${profile.protocol}.")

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
                        put("server", dnsPrimary)
                    })
                })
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
                put("final", "proxy")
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

    private fun buildVlessOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val q = queryMap(uri)
        val security = q["security"].orEmpty().lowercase()
        val transportType = q["type"].orEmpty().lowercase()
        return buildJsonObject {
            put("type", "vless")
            put("tag", "proxy")
            put("server", uri.host ?: return null)
            put("server_port", uri.port)
            put("uuid", uri.userInfo ?: return null)
            q["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
            if (security == "tls" || security == "reality") {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    put("server_name", q["sni"].orEmpty().ifBlank { uri.host })
                    q["fp"]?.takeIf { it.isNotBlank() }?.let {
                        put("utls", buildJsonObject {
                            put("enabled", true)
                            put("fingerprint", it)
                        })
                    }
                    if (security == "reality") {
                        put("reality", buildJsonObject {
                            put("enabled", true)
                            put("public_key", q["pbk"].orEmpty())
                            put("short_id", q["sid"].orEmpty())
                        })
                    }
                })
            }
            when (transportType) {
                "ws" -> put("transport", buildJsonObject {
                    put("type", "ws")
                    put("path", q["path"].orEmpty().ifBlank { "/" })
                    q["host"]?.takeIf { it.isNotBlank() }?.let { host ->
                        put("headers", buildJsonObject { put("Host", host) })
                    }
                })
                "httpupgrade" -> put("transport", buildJsonObject {
                    put("type", "httpupgrade")
                    put("path", q["path"].orEmpty().ifBlank { "/" })
                    q["host"]?.takeIf { it.isNotBlank() }?.let { put("host", it) }
                })
                "grpc" -> put("transport", buildJsonObject {
                    put("type", "grpc")
                    put("service_name", q["servicename"].orEmpty())
                })
            }
        }
    }

    private fun buildTrojanOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val q = queryMap(uri)
        return buildJsonObject {
            put("type", "trojan")
            put("tag", "proxy")
            put("server", uri.host ?: return null)
            put("server_port", uri.port)
            put("password", uri.userInfo ?: return null)
            put("tls", buildJsonObject {
                put("enabled", true)
                put("server_name", q["sni"].orEmpty().ifBlank { uri.host })
            })
            if (q["type"].equals("ws", true)) {
                put("transport", buildJsonObject {
                    put("type", "ws")
                    put("path", q["path"].orEmpty().ifBlank { "/" })
                    q["host"]?.takeIf { it.isNotBlank() }?.let { h ->
                        put("headers", buildJsonObject { put("Host", h) })
                    }
                })
            }
        }
    }

    private fun buildVmessOutbound(raw: String): JsonObject? {
        val encoded = raw.removePrefix("vmess://").trim()
        val padded = encoded.replace('-', '+').replace('_', '/').let {
            val m = it.length % 4; if (m == 0) it else it + "=".repeat(4 - m)
        }
        val decoded = runCatching { String(Base64.getDecoder().decode(padded), Charsets.UTF_8) }.getOrNull() ?: return null
        val obj = runCatching { json.parseToJsonElement(decoded).jsonObject }.getOrNull() ?: return null
        val host = obj["add"]?.jsonPrimitive?.contentOrNull ?: return null
        val port = obj["port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return null
        val uuid = obj["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val tls = obj["tls"]?.jsonPrimitive?.contentOrNull.equals("tls", true)
        val net = obj["net"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
        val sni = obj["sni"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: obj["host"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: host
        return buildJsonObject {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("uuid", uuid)
            put("security", obj["scy"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "auto" })
            put("alter_id", obj["aid"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0)
            if (tls) {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    put("server_name", sni)
                })
            }
            if (net == "ws") {
                put("transport", buildJsonObject {
                    put("type", "ws")
                    put("path", obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "/" })
                    obj["host"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { h ->
                        put("headers", buildJsonObject { put("Host", h) })
                    }
                })
            }
        }
    }

    private fun buildShadowsocksOutbound(raw: String): JsonObject? {
        val body = raw.removePrefix("ss://").substringBefore('#').substringBefore('?')
        val (methodPass, hostPort) = if (body.contains('@')) {
            val mpEncoded = body.substringBefore('@')
            val decoded = runCatching {
                val p = mpEncoded.replace('-', '+').replace('_', '/').let {
                    val m = it.length % 4; if (m == 0) it else it + "=".repeat(4 - m)
                }
                String(Base64.getDecoder().decode(p), Charsets.UTF_8)
            }.getOrDefault(mpEncoded)
            decoded to body.substringAfter('@')
        } else {
            val p = body.replace('-', '+').replace('_', '/').let {
                val m = it.length % 4; if (m == 0) it else it + "=".repeat(4 - m)
            }
            val full = runCatching { String(Base64.getDecoder().decode(p), Charsets.UTF_8) }.getOrNull() ?: return null
            full.substringBefore('@') to full.substringAfter('@')
        }
        val (host, port) = WireGuardConfigParser.splitHostPort(hostPort) ?: return null
        val method = methodPass.substringBefore(':')
        val password = methodPass.substringAfter(':', "")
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
        val q = queryMap(uri)
        return buildJsonObject {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", uri.host ?: return null)
            put("server_port", uri.port)
            put("password", uri.userInfo ?: return null)
            put("tls", buildJsonObject {
                put("enabled", true)
                put("server_name", q["sni"].orEmpty().ifBlank { uri.host })
                if (q["insecure"] == "1") put("insecure", true)
            })
        }
    }

    private fun buildTuicOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val q = queryMap(uri)
        val user = uri.userInfo ?: return null
        val uuid = user.substringBefore(':')
        val pass = user.substringAfter(':', "")
        return buildJsonObject {
            put("type", "tuic")
            put("tag", "proxy")
            put("server", uri.host ?: return null)
            put("server_port", uri.port)
            put("uuid", uuid)
            put("password", pass)
            put("congestion_control", q["congestion_control"].orEmpty().ifBlank { "bbr" })
            put("tls", buildJsonObject {
                put("enabled", true)
                put("server_name", q["sni"].orEmpty().ifBlank { uri.host })
            })
        }
    }

    private fun buildSocksOutbound(raw: String): JsonObject? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        return buildJsonObject {
            put("type", "socks")
            put("tag", "proxy")
            put("server", uri.host ?: return null)
            put("server_port", uri.port)
            uri.userInfo?.takeIf { it.isNotBlank() }?.let { ui ->
                put("username", ui.substringBefore(':'))
                put("password", ui.substringAfter(':', ""))
            }
        }
    }
}
