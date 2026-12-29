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
    val presharedKey: String? = null,
    val reservedBytes: List<Int> = emptyList(),
    val amneziaJc: Int = 0,
    val amneziaJmin: Int = 0,
    val amneziaJmax: Int = 0,
    val amneziaS1: Int = 0,
    val amneziaS2: Int = 0,
    val amneziaH1: Long = 1L,
    val amneziaH2: Long = 2L,
    val amneziaH3: Long = 3L,
    val amneziaH4: Long = 4L
) {
    val endpointAddress: String
        get() = if (endpointHost.contains(':')) "[$endpointHost]:$endpointPort" else "$endpointHost:$endpointPort"

    val hasAmneziaObfuscation: Boolean
        get() = amneziaJc > 0 || amneziaS1 > 0 || amneziaS2 > 0 ||
            amneziaH1 != 1L || amneziaH2 != 2L || amneziaH3 != 3L || amneziaH4 != 4L

    fun toWgQuickString(): String = buildString {
        appendLine("[Interface]")
        appendLine("PrivateKey = $privateKey")
        appendLine("Address = ${addresses.joinToString(", ")}")
        if (dnsServers.isNotEmpty()) appendLine("DNS = ${dnsServers.joinToString(", ")}")
        appendLine("MTU = $mtu")
        if (amneziaJc > 0) {
            appendLine("Jc = $amneziaJc")
            appendLine("Jmin = $amneziaJmin")
            appendLine("Jmax = $amneziaJmax")
            appendLine("S1 = $amneziaS1")
            appendLine("S2 = $amneziaS2")
            appendLine("H1 = $amneziaH1")
            appendLine("H2 = $amneziaH2")
            appendLine("H3 = $amneziaH3")
            appendLine("H4 = $amneziaH4")
        }
        appendLine()
        appendLine("[Peer]")
        appendLine("PublicKey = $peerPublicKey")
        if (!presharedKey.isNullOrBlank()) appendLine("PresharedKey = $presharedKey")
        appendLine("Endpoint = $endpointAddress")
        appendLine("AllowedIPs = ${allowedIps.joinToString(", ")}")
        if (persistentKeepalive > 0) appendLine("PersistentKeepalive = $persistentKeepalive")
    }
}

data class OpenVpnConfig(
    val remoteHost: String,
    val remotePort: Int = 1194,
    val proto: String = "udp",
    val cipher: String = "AES-256-GCM",
    val auth: String = "SHA256",
    val caPem: String = "",
    val certPem: String = "",
    val keyPem: String = "",
    val tlsAuthPem: String = "",
    val tlsCryptPem: String = "",
    val keyDirection: Int? = null,
    val username: String = "",
    val password: String = "",
    val mssFix: Int? = null
)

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
        val reserved = (iface["reserved"] ?: peer["reserved"])?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull()?.takeIf { b -> b in 0..255 } }
            ?.takeIf { it.size == 3 }
            .orEmpty()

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
                presharedKey = psk,
                reservedBytes = reserved,
                amneziaJc = iface["jc"]?.toIntOrNull()?.coerceIn(0, 128) ?: 0,
                amneziaJmin = iface["jmin"]?.toIntOrNull()?.coerceIn(0, 1280) ?: 0,
                amneziaJmax = iface["jmax"]?.toIntOrNull()?.coerceIn(0, 1280) ?: 0,
                amneziaS1 = iface["s1"]?.toIntOrNull()?.coerceIn(0, 1132) ?: 0,
                amneziaS2 = iface["s2"]?.toIntOrNull()?.coerceIn(0, 1188) ?: 0,
                amneziaH1 = iface["h1"]?.toLongOrNull() ?: 1L,
                amneziaH2 = iface["h2"]?.toLongOrNull() ?: 2L,
                amneziaH3 = iface["h3"]?.toLongOrNull() ?: 3L,
                amneziaH4 = iface["h4"]?.toLongOrNull() ?: 4L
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

/**
 * Security-hardened inline OpenVPN (.ovpn) parser for native sing-box v1.14.11 (`openvpn-client`).
 * Explicitly rejects shell-execution directives (`up`, `down`, `plugin`, `script-security`, `route-up`).
 */
object OpenVpnConfigParser {
    private const val MAX_BYTES = 262_144
    private val dangerousDirectives = setOf("up", "down", "plugin", "script-security", "route-up", "ipchange", "learn-address")

    fun looksLikeOpenVpn(raw: String): Boolean {
        val lower = raw.lowercase()
        return (lower.contains("\nremote ") || lower.startsWith("remote ")) &&
            (lower.contains("<ca>") || lower.contains("dev tun") || lower.contains("proto udp") || lower.contains("proto tcp"))
    }

    fun parse(raw: String): ConfigParseResult<OpenVpnConfig> {
        if (raw.isBlank() || raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES || raw.contains('\u0000')) {
            return ConfigParseResult.Error("OpenVPN .ovpn file is empty, oversized (>256 KB), or invalid.")
        }
        var remoteHost = ""
        var remotePort = 1194
        var proto = "udp"
        var cipher = "AES-256-GCM"
        var auth = "SHA256"
        var keyDirection: Int? = null
        var mssFix: Int? = null
        var activeBlock: String? = null
        val blocks = mutableMapOf<String, StringBuilder>()

        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            if (activeBlock != null) {
                if (line.equals("</$activeBlock>", ignoreCase = true)) {
                    activeBlock = null
                } else {
                    blocks.getOrPut(activeBlock) { StringBuilder() }.appendLine(line)
                }
                continue
            }
            if (line.startsWith("<") && line.endsWith(">") && !line.startsWith("</")) {
                activeBlock = line.substring(1, line.length - 1).lowercase()
                blocks[activeBlock] = StringBuilder()
                continue
            }
            val tokens = line.split(Regex("\\s+"))
            val directive = tokens.first().lowercase()
            if (directive in dangerousDirectives) {
                return ConfigParseResult.Error("Rejected unsafe OpenVPN script directive '$directive'.")
            }
            when (directive) {
                "remote" -> {
                    if (tokens.size >= 2 && remoteHost.isBlank()) {
                        remoteHost = tokens[1]
                        tokens.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..65535 }?.let { remotePort = it }
                        tokens.getOrNull(3)?.lowercase()?.let { p ->
                            if (p.startsWith("tcp")) proto = "tcp" else if (p.startsWith("udp")) proto = "udp"
                        }
                    }
                }
                "proto" -> {
                    val p = tokens.getOrNull(1)?.lowercase().orEmpty()
                    if (p.startsWith("tcp")) proto = "tcp" else if (p.startsWith("udp")) proto = "udp"
                }
                "cipher", "data-ciphers-fallback" -> tokens.getOrNull(1)?.let { cipher = it }
                "data-ciphers" -> tokens.getOrNull(1)?.substringBefore(':')?.takeIf { it.isNotBlank() }?.let { cipher = it }
                "auth" -> tokens.getOrNull(1)?.let { auth = it }
                "key-direction" -> keyDirection = tokens.getOrNull(1)?.toIntOrNull()
                "mssfix" -> mssFix = tokens.getOrNull(1)?.toIntOrNull()
            }
        }

        if (remoteHost.isBlank() || remoteHost.contains("..")) {
            return ConfigParseResult.Error("OpenVPN .ovpn missing valid 'remote <host> <port>' directive.")
        }
        val caPem = blocks["ca"]?.toString()?.trim().orEmpty()
        if (caPem.isBlank()) {
            return ConfigParseResult.Error("OpenVPN .ovpn must include an inline <ca>...</ca> certificate block.")
        }
        val authLines = blocks["auth-user-pass"]?.toString()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

        return ConfigParseResult.Ok(
            OpenVpnConfig(
                remoteHost = remoteHost,
                remotePort = remotePort,
                proto = proto,
                cipher = cipher,
                auth = auth,
                caPem = caPem,
                certPem = blocks["cert"]?.toString()?.trim().orEmpty(),
                keyPem = blocks["key"]?.toString()?.trim().orEmpty(),
                tlsAuthPem = blocks["tls-auth"]?.toString()?.trim().orEmpty(),
                tlsCryptPem = blocks["tls-crypt"]?.toString()?.trim().orEmpty(),
                keyDirection = keyDirection,
                username = authLines.getOrNull(0).orEmpty(),
                password = authLines.getOrNull(1).orEmpty(),
                mssFix = mssFix
            )
        )
    }
}

data class BatchProfileParseResult(
    val profiles: List<ProxyProfile>,
    val errorCount: Int,
    val firstError: String?
)

object ProxyUriParser {
    private const val MAX_BYTES = 262_144
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Parses a multi-line or Base64-encoded subscription payload containing multiple proxy links
     * (`vless://`, `vmess://`, `trojan://`, `ss://`, `hy2://`, `tuic://`, `socks5://`, `http://`).
     * Never silently drops malformed entries; returns exact error count and first diagnostic message.
     */
    fun parseMultipleProfiles(rawInput: String, maxProfiles: Int = 200): BatchProfileParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return BatchProfileParseResult(emptyList(), 1, "Subscription or batch input is empty.")
        }

        // Single JSON, WireGuard .conf, or OpenVPN .ovpn document
        if ((trimmed.startsWith("{") && trimmed.endsWith("}")) ||
            (trimmed.contains("[Interface]", true) && trimmed.contains("[Peer]", true)) ||
            OpenVpnConfigParser.looksLikeOpenVpn(trimmed)
        ) {
            return when (val single = parseProfile(trimmed)) {
                is ConfigParseResult.Ok -> BatchProfileParseResult(listOf(single.value), 0, null)
                is ConfigParseResult.Error -> BatchProfileParseResult(emptyList(), 1, single.message)
            }
        }

        val expanded = if (!trimmed.contains("://") && !trimmed.contains('\n')) {
            decodeBase64Flexible(trimmed)?.takeIf { it.contains("://") } ?: trimmed
        } else {
            trimmed
        }

        val profiles = mutableListOf<ProxyProfile>()
        val errors = mutableListOf<String>()
        expanded.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .distinct()
            .take(maxProfiles)
            .forEach { line ->
                when (val res = parseProfile(line)) {
                    is ConfigParseResult.Ok -> profiles += res.value
                    is ConfigParseResult.Error -> errors += res.message
                }
            }
        return BatchProfileParseResult(
            profiles = profiles,
            errorCount = errors.size,
            firstError = errors.firstOrNull()
        )
    }

    fun parseProfile(rawInput: String, fallbackName: String = ""): ConfigParseResult<ProxyProfile> {
        val raw = rawInput.trim()
        if (raw.isEmpty() || raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES || raw.contains('\u0000')) {
            return ConfigParseResult.Error("Profile input is empty, oversized (>256 KB), or invalid.")
        }

        // Check WireGuard / AmneziaWG INI config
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

        // Check inline OpenVPN (.ovpn) config
        if (OpenVpnConfigParser.looksLikeOpenVpn(raw)) {
            return when (val ovpn = OpenVpnConfigParser.parse(raw)) {
                is ConfigParseResult.Error -> ovpn
                is ConfigParseResult.Ok -> ConfigParseResult.Ok(
                    ProxyProfile(
                        id = UUID.randomUUID().toString(),
                        name = fallbackName.ifBlank { "OpenVPN ${ovpn.value.remoteHost}" },
                        protocol = ProxyProtocol.OPENVPN,
                        engineType = VpnEngineType.SING_BOX,
                        host = ovpn.value.remoteHost,
                        port = ovpn.value.remotePort,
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
            if (!parsed.containsKey("outbounds") && !parsed.containsKey("endpoints")) {
                return ConfigParseResult.Error("JSON config must contain an 'outbounds' or 'endpoints' array.")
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
            "http", "https" -> parseStandardUri(raw, ProxyProtocol.HTTP, fallbackName, requireUserInfo = false)
            "vmess" -> parseVmess(raw, fallbackName)
            "ss" -> parseShadowsocks(raw, fallbackName)
            else -> ConfigParseResult.Error(
                "Unsupported configuration format. Supported: vless://, vmess://, trojan://, ss://, hysteria2://, tuic://, socks5://, http://, WireGuard .conf, OpenVPN .ovpn, or sing-box JSON."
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

/**
 * Deterministic duplicate detection and JSON backup/restore codec for CyberMux VPN profiles.
 */
object ProfileBundleManager {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    @kotlinx.serialization.Serializable
    data class ProfileBackupBundle(
        val format: String = "cybermux-profiles-v1",
        val exportedAtEpochMs: Long = System.currentTimeMillis(),
        val profiles: List<ProxyProfile> = emptyList()
    )

    data class BundleRestoreResult(
        val imported: List<ProxyProfile>,
        val skippedDuplicates: Int,
        val rejectedInvalid: Int
    )

    /** Normalizes raw config content to detect functionally identical profiles even if renamed. */
    fun duplicateFingerprint(profile: ProxyProfile): String =
        "${profile.engineType.name}|${profile.protocol.name}|${profile.rawConfig.trim()}"

    fun findDuplicate(candidate: ProxyProfile, existing: List<ProxyProfile>): ProxyProfile? {
        val fp = duplicateFingerprint(candidate)
        return existing.firstOrNull { it.id != candidate.id && duplicateFingerprint(it) == fp }
    }

    fun exportToJson(profiles: List<ProxyProfile>): String {
        val bundle = ProfileBackupBundle(
            exportedAtEpochMs = System.currentTimeMillis(),
            profiles = profiles
        )
        return json.encodeToString(ProfileBackupBundle.serializer(), bundle)
    }

    fun importFromJson(rawBundle: String, existing: List<ProxyProfile>): ConfigParseResult<BundleRestoreResult> {
        val trimmed = rawBundle.trim()
        if (trimmed.isEmpty() || trimmed.toByteArray(Charsets.UTF_8).size > 2_000_000) {
            return ConfigParseResult.Error("Backup file is empty or exceeds 2 MB safety limit.")
        }
        val bundle = runCatching {
            json.decodeFromString(ProfileBackupBundle.serializer(), trimmed)
        }.getOrNull() ?: return ConfigParseResult.Error("Invalid MuxVpn profile backup JSON format.")

        val existingFps = existing.map { duplicateFingerprint(it) }.toMutableSet()
        val imported = mutableListOf<ProxyProfile>()
        var duplicates = 0
        var invalid = 0

        for (item in bundle.profiles) {
            val check = ProxyUriParser.parseProfile(item.rawConfig, fallbackName = item.name)
            if (check is ConfigParseResult.Error) {
                invalid++
                continue
            }
            val validated = (check as ConfigParseResult.Ok).value.copy(
                name = item.name.trim().ifBlank { check.value.name }.take(64),
                isFavorite = item.isFavorite
            )
            val fp = duplicateFingerprint(validated)
            if (!existingFps.add(fp)) {
                duplicates++
            } else {
                imported += validated
            }
        }
        return ConfigParseResult.Ok(
            BundleRestoreResult(
                imported = imported,
                skippedDuplicates = duplicates,
                rejectedInvalid = invalid
            )
        )
    }
}
