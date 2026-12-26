package com.cybermux.vpn.config

import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ProxyProtocol
import com.cybermux.core.model.VpnEngineType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import java.util.UUID

data class WireGuardConfig(
    val privateKey: String,
    val addresses: List<String>,
    val dnsServers: List<String>,
    val mtu: Int = 1280,
    val peerPublicKey: String,
    val endpointHost: String,
    val endpointPort: Int,
    val allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
    val persistentKeepalive: Int = 25,
    val presharedKey: String? = null
) {
    val endpointAddress: String
        get() = if (endpointHost.contains(':')) "[$endpointHost]:$endpointPort" else "$endpointHost:$endpointPort"

    fun toWgQuickString(): String = buildString {
        appendLine("[Interface]")
        appendLine("PrivateKey = $privateKey")
        appendLine("Address = ${addresses.joinToString(", ")}")
        if (dnsServers.isNotEmpty()) appendLine("DNS = ${dnsServers.joinToString(", ")}")
        appendLine("MTU = $mtu")
        appendLine()
        appendLine("[Peer]")
        appendLine("PublicKey = $peerPublicKey")
        if (!presharedKey.isNullOrBlank()) appendLine("PresharedKey = $presharedKey")
        appendLine("Endpoint = $endpointAddress")
        appendLine("AllowedIPs = ${allowedIps.joinToString(", ")}")
        if (persistentKeepalive > 0) appendLine("PersistentKeepalive = $persistentKeepalive")
    }
}

sealed interface ConfigParseResult<out T> {
    data class Ok<T>(val value: T) : ConfigParseResult<T>
    data class Error(val message: String) : ConfigParseResult<Nothing>
}

object WireGuardConfigParser {
    private const val MAX_BYTES = 65_536

    fun parse(raw: String): ConfigParseResult<WireGuardConfig> {
        if (raw.isBlank() || raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES || raw.contains('\u0000')) {
            return ConfigParseResult.Error("WireGuard configuration is empty, oversized, or contains null bytes.")
        }
        var section = ""
        val iface = mutableMapOf<String, String>()
        val peer = mutableMapOf<String, String>()

        for (line in raw.lineSequence()) {
            val trimmed = line.substringBefore('#').trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                section = trimmed.substring(1, trimmed.length - 1).trim().lowercase()
                continue
            }
            val eq = trimmed.indexOf('=')
            if (eq <= 0) continue
            val key = trimmed.substring(0, eq).trim().lowercase()
            val value = trimmed.substring(eq + 1).trim()
            when (section) {
                "interface" -> iface[key] = value
                "peer" -> peer[key] = value
            }
        }

        val priv = iface["privatekey"] ?: return ConfigParseResult.Error("Missing [Interface] PrivateKey.")
        val pub = peer["publickey"] ?: return ConfigParseResult.Error("Missing [Peer] PublicKey.")
        if (!isValidWgBase64Key(priv)) return ConfigParseResult.Error("Invalid WireGuard PrivateKey (must decode to 32 bytes).")
        if (!isValidWgBase64Key(pub)) return ConfigParseResult.Error("Invalid WireGuard PublicKey (must decode to 32 bytes).")

        val endpointRaw = peer["endpoint"] ?: return ConfigParseResult.Error("Missing [Peer] Endpoint.")
        val (host, port) = splitHostPort(endpointRaw)
            ?: return ConfigParseResult.Error("Invalid Endpoint format (expected host:port or [ipv6]:port).")
        if (port !in 1..65535) return ConfigParseResult.Error("Endpoint port out of valid range (1–65535).")

        val addresses = iface["address"]?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: listOf("172.16.0.2/32")
        val dns = iface["dns"]?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: listOf("1.1.1.1")
        val allowed = peer["allowedips"]?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: listOf("0.0.0.0/0", "::/0")
        val mtu = iface["mtu"]?.toIntOrNull()?.coerceIn(1200, 1480) ?: 1280
        val keepalive = peer["persistentkeepalive"]?.toIntOrNull()?.coerceIn(0, 600) ?: 25
        val psk = peer["presharedkey"]?.takeIf { isValidWgBase64Key(it) }

        return ConfigParseResult.Ok(
            WireGuardConfig(
                privateKey = priv,
                addresses = addresses,
                dnsServers = dns,
                mtu = mtu,
                peerPublicKey = pub,
                endpointHost = host,
                endpointPort = port,
                allowedIps = allowed,
                persistentKeepalive = keepalive,
                presharedKey = psk
            )
        )
    }

    fun isValidWgBase64Key(value: String): Boolean = runCatching {
        Base64.getDecoder().decode(value.trim()).size == 32
    }.getOrDefault(false)

    fun splitHostPort(raw: String): Pair<String, Int>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            if (close <= 1 || close + 2 >= trimmed.length || trimmed[close + 1] != ':') return null
            val host = trimmed.substring(1, close)
            val port = trimmed.substring(close + 2).toIntOrNull() ?: return null
            host to port
        } else {
            val colon = trimmed.lastIndexOf(':')
            if (colon <= 0 || colon == trimmed.lastIndex) return null
            val host = trimmed.substring(0, colon)
            val port = trimmed.substring(colon + 1).toIntOrNull() ?: return null
            host to port
        }
    }
}

object ProxyUriParser {
    private const val MAX_BYTES = 262_144
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseProfile(rawInput: String, fallbackName: String = ""): ConfigParseResult<ProxyProfile> {
        val raw = rawInput.trim()
        if (raw.isEmpty() || raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES || raw.contains('\u0000')) {
            return ConfigParseResult.Error("Profile input is empty, oversized (>256 KB), or invalid.")
        }

        // Check WireGuard INI config
        if (raw.contains("[Interface]", ignoreCase = true) && raw.contains("[Peer]", ignoreCase = true)) {
            return when (val wg = WireGuardConfigParser.parse(raw)) {
                is ConfigParseResult.Error -> wg
                is ConfigParseResult.Ok -> ConfigParseResult.Ok(
                    ProxyProfile(
                        id = UUID.randomUUID().toString(),
                        name = fallbackName.ifBlank { "WireGuard ${wg.value.endpointHost}" },
                        protocol = ProxyProtocol.WIREGUARD,
                        engineType = VpnEngineType.WARP_WIREGUARD,
                        host = wg.value.endpointHost,
                        port = wg.value.endpointPort,
                        rawConfig = raw,
                        createdAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
        }

        // Check raw sing-box JSON config
        if (raw.startsWith("{") && raw.endsWith("}")) {
            if (raw.contains("file://", ignoreCase = true) || raw.contains("../")) {
                return ConfigParseResult.Error("Rejected unsafe filesystem path reference in imported JSON.")
            }
            val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                ?: return ConfigParseResult.Error("Malformed JSON configuration.")
            if (!parsed.containsKey("outbounds")) {
                return ConfigParseResult.Error("JSON config must contain an 'outbounds' array.")
            }
            return ConfigParseResult.Ok(
                ProxyProfile(
                    id = UUID.randomUUID().toString(),
                    name = fallbackName.ifBlank { "sing-box JSON Profile" },
                    protocol = ProxyProtocol.SING_BOX_JSON,
                    engineType = VpnEngineType.SING_BOX,
                    host = "custom-json",
                    port = 443,
                    rawConfig = raw,
                    createdAtEpochMs = System.currentTimeMillis()
                )
            )
        }

        val scheme = raw.substringBefore("://", "").lowercase()
        return when (scheme) {
            "vless" -> parseStandardUri(raw, ProxyProtocol.VLESS, fallbackName, requireUserInfo = true)
            "trojan" -> parseStandardUri(raw, ProxyProtocol.TROJAN, fallbackName, requireUserInfo = true)
            "hysteria2", "hy2" -> parseStandardUri(raw, ProxyProtocol.HYSTERIA2, fallbackName, requireUserInfo = true)
            "tuic" -> parseStandardUri(raw, ProxyProtocol.TUIC, fallbackName, requireUserInfo = true)
            "socks5", "socks" -> parseStandardUri(raw, ProxyProtocol.SOCKS5, fallbackName, requireUserInfo = false)
            "vmess" -> parseVmess(raw, fallbackName)
            "ss" -> parseShadowsocks(raw, fallbackName)
            else -> ConfigParseResult.Error(
                "Unsupported configuration format. Supported: vless://, vmess://, trojan://, ss://, hysteria2://, tuic://, WireGuard .conf, or sing-box JSON."
            )
        }
    }

    private fun parseStandardUri(
        raw: String,
        protocol: ProxyProtocol,
        fallbackName: String,
        requireUserInfo: Boolean
    ): ConfigParseResult<ProxyProfile> {
        val uri = runCatching { URI(raw) }.getOrNull()
            ?: return ConfigParseResult.Error("Malformed ${protocol.name} URI syntax.")
        val host = uri.host?.trim().orEmpty()
        val port = uri.port
        if (host.isEmpty() || !isSafeHost(host)) {
            return ConfigParseResult.Error("Invalid server host in ${protocol.name} URI.")
        }
        if (port !in 1..65535) {
            return ConfigParseResult.Error("Invalid server port ($port) in ${protocol.name} URI.")
        }
        if (requireUserInfo && uri.userInfo.isNullOrBlank()) {
            return ConfigParseResult.Error("Missing UUID or credentials in ${protocol.name} URI.")
        }
        val fragment = uri.rawFragment?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        val name = fallbackName.ifBlank { fragment?.takeIf { it.isNotBlank() } ?: "${protocol.name} ($host)" }
        return ConfigParseResult.Ok(
            ProxyProfile(
                id = UUID.randomUUID().toString(),
                name = name.take(64),
                protocol = protocol,
                engineType = VpnEngineType.SING_BOX,
                host = host,
                port = port,
                rawConfig = raw,
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private fun parseVmess(raw: String, fallbackName: String): ConfigParseResult<ProxyProfile> {
        val encoded = raw.removePrefix("vmess://").trim()
        val decoded = decodeBase64Flexible(encoded)
            ?: return ConfigParseResult.Error("Invalid VMess base64 payload.")
        val obj: JsonObject = runCatching { json.parseToJsonElement(decoded).jsonObject }.getOrNull()
            ?: return ConfigParseResult.Error("Invalid VMess JSON structure.")
        val host = obj["add"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val port = obj["port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: -1
        val uuid = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (host.isEmpty() || !isSafeHost(host) || port !in 1..65535 || uuid.isEmpty()) {
            return ConfigParseResult.Error("VMess payload missing valid add/port/id fields.")
        }
        val ps = obj["ps"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        return ConfigParseResult.Ok(
            ProxyProfile(
                id = UUID.randomUUID().toString(),
                name = fallbackName.ifBlank { ps.ifBlank { "VMess ($host)" } }.take(64),
                protocol = ProxyProtocol.VMESS,
                engineType = VpnEngineType.SING_BOX,
                host = host,
                port = port,
                rawConfig = raw,
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private fun parseShadowsocks(raw: String, fallbackName: String): ConfigParseResult<ProxyProfile> {
        val withoutScheme = raw.removePrefix("ss://")
        val fragment = withoutScheme.substringAfter('#', "").let {
            runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
        }
        val body = withoutScheme.substringBefore('#').substringBefore('?')
        val hostPort = if (body.contains('@')) {
            body.substringAfter('@')
        } else {
            val decoded = decodeBase64Flexible(body)
                ?: return ConfigParseResult.Error("Invalid Shadowsocks base64 URI.")
            decoded.substringAfter('@', "")
        }
        val (host, port) = WireGuardConfigParser.splitHostPort(hostPort)
            ?: return ConfigParseResult.Error("Invalid Shadowsocks host:port.")
        if (!isSafeHost(host) || port !in 1..65535) {
            return ConfigParseResult.Error("Invalid Shadowsocks host or port.")
        }
        return ConfigParseResult.Ok(
            ProxyProfile(
                id = UUID.randomUUID().toString(),
                name = fallbackName.ifBlank { fragment.ifBlank { "Shadowsocks ($host)" } }.take(64),
                protocol = ProxyProtocol.SHADOWSOCKS,
                engineType = VpnEngineType.SING_BOX,
                host = host,
                port = port,
                rawConfig = raw,
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private fun isSafeHost(host: String): Boolean =
        host.length in 1..253 && host.all { it.isLetterOrDigit() || it in ".-_:" } && !host.contains("..")

    private fun decodeBase64Flexible(input: String): String? = runCatching {
        val normalized = input.replace('-', '+').replace('_', '/').let {
            val mod = it.length % 4
            if (mod == 0) it else it + "=".repeat(4 - mod)
        }
        String(Base64.getDecoder().decode(normalized), Charsets.UTF_8)
    }.getOrNull()
}
