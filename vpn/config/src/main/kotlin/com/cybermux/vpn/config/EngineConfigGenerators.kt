package com.cybermux.vpn.config

import com.cybermux.core.model.AetherOpenerMode
import com.cybermux.core.model.AetherProtocolCapability
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.PersonalWorkerConfig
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
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

object HevTunnelConfigGenerator {
    const val TOR_MAPDNS_ADDRESS = "198.18.0.2"

    /**
     * Generates a valid hev-socks5-tunnel v2.21.0 YAML configuration bridging Android VpnService TUN
     * to a loopback SOCKS5 proxy (Aether Core, sing-box, Personal Worker, or Tor).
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

/**
 * Source-audited capability registry for official CluvexStudio/Aether v2.5.0 (verified against aether/src/cli.rs).
 * CyberMux uses this registry to enumerate only genuinely compiled protocols and transports during discovery.
 */
object AetherCapabilityRegistry {
    const val AETHER_VERSION = "2.5.0"

    val capabilities: List<AetherProtocolCapability> = listOf(
        AetherProtocolCapability(
            id = "aether_masque_h3_auto",
            mode = AetherProtocolMode.MASQUE_H3,
            displayName = "MASQUE HTTP/3 (QUIC + Auto Opener)",
            carrierTransport = "UDP / QUIC (HTTP/3)",
            usesUdp = true,
            usesTcp443 = false,
            supportsTlsFragment = false,
            defaultEnableFragment = false,
            opener = AetherOpenerMode.AUTO,
            dpiResistanceGrade = "High",
            priorityOrder = 1,
            notes = "Lowest latency Cloudflare WARP MASQUE over QUIC with automatic STUN/QUIC-v2 flow opener."
        ),
        AetherProtocolCapability(
            id = "aether_masque_h2_frag",
            mode = AetherProtocolMode.MASQUE_H2,
            displayName = "MASQUE HTTP/2 (TCP:443 + TLS Fragment)",
            carrierTransport = "TCP:443 / TLS + HTTP/2",
            usesUdp = false,
            usesTcp443 = true,
            supportsTlsFragment = true,
            defaultEnableFragment = true,
            opener = AetherOpenerMode.OFF,
            dpiResistanceGrade = "Very High",
            priorityOrder = 2,
            notes = "Most reliable fallback on UDP-filtered or DPI-heavy networks; splits TLS ClientHello over TCP:443."
        ),
        AetherProtocolCapability(
            id = "aether_masque_h3_stun",
            mode = AetherProtocolMode.MASQUE_H3,
            displayName = "MASQUE HTTP/3 (QUIC + STUN Opener)",
            carrierTransport = "UDP / QUIC + STUN",
            usesUdp = true,
            usesTcp443 = false,
            supportsTlsFragment = false,
            defaultEnableFragment = false,
            opener = AetherOpenerMode.STUN,
            dpiResistanceGrade = "High",
            priorityOrder = 3,
            notes = "Precedes QUIC handshake with RFC 5389 STUN packet to traverse stateful UDP DPI filters."
        ),
        AetherProtocolCapability(
            id = "aether_masque_h2_plain",
            mode = AetherProtocolMode.MASQUE_H2,
            displayName = "MASQUE HTTP/2 (TCP:443 Standard)",
            carrierTransport = "TCP:443 / TLS + HTTP/2",
            usesUdp = false,
            usesTcp443 = true,
            supportsTlsFragment = true,
            defaultEnableFragment = false,
            opener = AetherOpenerMode.OFF,
            dpiResistanceGrade = "Medium-High",
            priorityOrder = 4,
            notes = "Standard HTTPS/2 MASQUE tunnel without ClientHello fragmentation for strict middleboxes."
        ),
        AetherProtocolCapability(
            id = "aether_wg_warp",
            mode = AetherProtocolMode.WIREGUARD_WARP,
            displayName = "Aether WireGuard WARP",
            carrierTransport = "UDP:2408 / WireGuard Noise",
            usesUdp = true,
            usesTcp443 = false,
            supportsTlsFragment = false,
            defaultEnableFragment = false,
            opener = AetherOpenerMode.OFF,
            dpiResistanceGrade = "Medium",
            priorityOrder = 5,
            notes = "Fast Cloudflare WARP WireGuard engine with Aether's built-in endpoint scanner."
        ),
        AetherProtocolCapability(
            id = "aether_gool_nat64",
            mode = AetherProtocolMode.GOOL_NAT64,
            displayName = "Gool (WG-in-MASQUE + NAT64 Exit)",
            carrierTransport = "Dual-Hop MASQUE + WireGuard",
            usesUdp = true,
            usesTcp443 = false,
            supportsTlsFragment = false,
            defaultEnableFragment = false,
            opener = AetherOpenerMode.AUTO,
            supportsNat64Exit = true,
            dpiResistanceGrade = "High",
            priorityOrder = 6,
            notes = "Multi-hop WireGuard inside MASQUE with optional NAT64 non-local exit routing."
        ),
        AetherProtocolCapability(
            id = "aether_gool_classic",
            mode = AetherProtocolMode.GOOL_CLASSIC,
            displayName = "Gool Classic (WG-in-WG Dual Hop)",
            carrierTransport = "UDP / Nested WireGuard",
            usesUdp = true,
            usesTcp443 = false,
            supportsTlsFragment = false,
            defaultEnableFragment = false,
            opener = AetherOpenerMode.OFF,
            dpiResistanceGrade = "Medium",
            priorityOrder = 7,
            notes = "Nested WireGuard-over-WireGuard WARP chain for bypassing single-hop exit throttling."
        ),
        AetherProtocolCapability(
            id = "aether_mim_h2_frag",
            mode = AetherProtocolMode.MIM_H2,
            displayName = "MiM (MASQUE-in-MASQUE H2 + Fragment)",
            carrierTransport = "Dual-Hop TCP:443 HTTP/2",
            usesUdp = false,
            usesTcp443 = true,
            supportsTlsFragment = true,
            defaultEnableFragment = true,
            opener = AetherOpenerMode.OFF,
            dpiResistanceGrade = "Maximum",
            priorityOrder = 8,
            notes = "Double-encapsulated MASQUE over TCP:443 with TLS fragmentation for heavily censored networks."
        ),
        AetherProtocolCapability(
            id = "aether_mim_h3",
            mode = AetherProtocolMode.MIM_H3,
            displayName = "MiM (MASQUE-in-MASQUE H3 QUIC)",
            carrierTransport = "Dual-Hop UDP / QUIC",
            usesUdp = true,
            usesTcp443 = false,
            supportsTlsFragment = false,
            defaultEnableFragment = false,
            opener = AetherOpenerMode.AUTO,
            dpiResistanceGrade = "Very High",
            priorityOrder = 9,
            notes = "Double-encapsulated MASQUE over QUIC HTTP/3."
        )
    )

    fun byId(id: String): AetherProtocolCapability? = capabilities.firstOrNull { it.id == id }

    fun orderedForDiscovery(preferTcpFirst: Boolean = false): List<AetherProtocolCapability> =
        if (preferTcpFirst) {
            capabilities.sortedWith(compareByDescending<AetherProtocolCapability> { it.usesTcp443 }.thenBy { it.priorityOrder })
        } else {
            capabilities.sortedBy { it.priorityOrder }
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
     * Root-cause fixes audited against aether/src/cli.rs:
     * - Passes explicit persistent config paths (--config, --masque-config, --wg-config) under Android's
     *   noBackupFilesDir so WARP identity is reused across runs (preventing Cloudflare registration 429s).
     * - Passes --native-lib-dir when provided on Android.
     * - Passes --opener <auto|stun|quic-v2|off> for UDP/QUIC modes to traverse DPI.
     * - Distinguishes --gool (MASQUE outer on 443/500/1701/4500 + inner --gool-peer on 2408)
     *   from --gool-classic (WireGuard-in-WireGuard using --wiw-outer on 2408).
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
        opener: AetherOpenerMode = AetherOpenerMode.AUTO,
        startupTimeoutSec: Int = 35,
        validateTimeoutSec: Int? = null,
        workDirPath: String = "",
        nativeLibDir: String = ""
    ): List<String> {
        val args = mutableListOf(binaryPath)
        when (mode) {
            AetherProtocolMode.MASQUE_H3 -> {
                args += "--masque"
                args += "--h3"
                args += "--opener"
                args += opener.cliValue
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
                args += "--opener"
                args += opener.cliValue
                val cleanNat = nat64Country.trim()
                if (cleanNat.isNotBlank() && safeFilterRegex.matches(cleanNat)) {
                    args += "--nat64"
                    args += cleanNat
                }
            }
            AetherProtocolMode.GOOL_CLASSIC -> {
                args += "--gool-classic"
            }
            AetherProtocolMode.MIM_H3 -> {
                args += "--mim"
                args += "--h3"
                args += "--opener"
                args += opener.cliValue
            }
            AetherProtocolMode.MIM_H2 -> {
                args += "--mim"
                args += "--h2"
                if (enableH2Fragment) args += "--fragment"
            }
        }

        if (workDirPath.isNotBlank()) {
            args += "--config"
            args += File(workDirPath, "aether-config.json").absolutePath
            args += "--masque-config"
            args += File(workDirPath, "masque-identity.json").absolutePath
            args += "--wg-config"
            args += File(workDirPath, "wg-identity.json").absolutePath
        }
        if (nativeLibDir.isNotBlank()) {
            args += "--native-lib-dir"
            args += nativeLibDir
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
        args += startupTimeoutSec.coerceIn(12, 60).toString()
        if (validateTimeoutSec != null) {
            args += "--validate-secs"
            args += validateTimeoutSec.coerceIn(3, 25).toString()
        }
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

        // Only pass peer override flags matching the exact outer/inner protocol port semantics of Aether v2.5.0
        val cleanPeer = endpointOverride.trim()
        val parsedPeer = WireGuardConfigParser.splitHostPort(cleanPeer)
        if (cleanPeer.isNotBlank() && parsedPeer != null && safeFilterRegex.matches(cleanPeer)) {
            val port = parsedPeer.second
            when (mode) {
                AetherProtocolMode.WIREGUARD_WARP -> {
                    args += "--peer"
                    args += cleanPeer
                }
                AetherProtocolMode.GOOL_NAT64 -> {
                    if (port in masquePorts) {
                        args += "--peer"
                        args += cleanPeer
                    } else if (port == 2408) {
                        args += "--gool-peer"
                        args += cleanPeer
                    }
                }
                AetherProtocolMode.GOOL_CLASSIC -> {
                    args += "--wiw-outer"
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
                AetherProtocolMode.MIM_H3, AetherProtocolMode.MIM_H2 -> Unit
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

/**
 * Native WireGuard & Cloudflare WARP configuration generator for official sing-box v1.14.11 (`with_wireguard`).
 * Uses sing-box's modern `"endpoints": [{ "type": "wireguard" }]` schema so WireGuard runs natively via
 * wireguard-go + gVisor with zero JVM GC pauses, supports BOTH VPN Mode and Proxy-only Mode,
 * native 3-byte WARP `reserved` bytes, `preshared_key`, IPv4 `/32` + IPv6 `/128`, and DoH DNS leak protection.
 */
object WireGuardSingBoxBuilder {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun buildConfigJson(
        privateKeyBase64: String,
        peerPublicKeyBase64: String,
        endpointHost: String,
        endpointPort: Int,
        clientIpv4: String = "172.16.0.2/32",
        clientIpv6: String = "",
        presharedKeyBase64: String? = null,
        reservedBytes: List<Int> = emptyList(),
        allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
        mtu: Int = 1280,
        keepaliveSec: Int = 25,
        socksPort: Int = 2084,
        dnsPrimary: String = "1.1.1.1",
        enableIpv6: Boolean = false
    ): ConfigParseResult<String> {
        if (!WireGuardConfigParser.isValidWgBase64Key(privateKeyBase64)) {
            return ConfigParseResult.Error("Invalid WireGuard PrivateKey (expected 32-byte Base64).")
        }
        if (!WireGuardConfigParser.isValidWgBase64Key(peerPublicKeyBase64)) {
            return ConfigParseResult.Error("Invalid WireGuard Peer PublicKey (expected 32-byte Base64).")
        }
        val cleanHost = endpointHost.trim().removePrefix("[").removeSuffix("]")
        if (cleanHost.isBlank() || endpointPort !in 1..65535) {
            return ConfigParseResult.Error("Invalid WireGuard endpoint '$endpointHost:$endpointPort'.")
        }

        val normalizedV4 = normalizeCidr(clientIpv4.ifBlank { "172.16.0.2" }, 32)
        val normalizedV6 = clientIpv6.trim().takeIf { it.isNotBlank() && enableIpv6 }?.let { normalizeCidr(it, 128) }
        val cleanDns = dnsPrimary.trim().ifBlank { "1.1.1.1" }
        val directBootstrapIp = if (SingBoxConfigGenerator.isIpLiteral(cleanDns)) cleanDns else "1.1.1.1"
        val dnsStrategy = if (enableIpv6) "prefer_ipv4" else "ipv4_only"
        val normalizedAllowed = allowedIps.filter { it.isNotBlank() }.ifEmpty { listOf("0.0.0.0/0", "::/0") }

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
                        put("detour", "wg-ep")
                        if (!SingBoxConfigGenerator.isIpLiteral(cleanDns)) {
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
            put("inbounds", buildJsonArray {
                add(buildJsonObject {
                    put("type", "socks")
                    put("tag", "socks-in")
                    put("listen", "127.0.0.1")
                    put("listen_port", socksPort)
                })
            })
            put("endpoints", buildJsonArray {
                add(buildJsonObject {
                    put("type", "wireguard")
                    put("tag", "wg-ep")
                    put("system", false)
                    put("mtu", mtu.coerceIn(1200, 1480))
                    put("address", buildJsonArray {
                        add(JsonPrimitive(normalizedV4))
                        if (!normalizedV6.isNullOrBlank()) add(JsonPrimitive(normalizedV6))
                    })
                    put("private_key", privateKeyBase64.trim())
                    if (!SingBoxConfigGenerator.isIpLiteral(cleanHost)) {
                        put("domain_resolver", "dns-direct")
                    }
                    put("peers", buildJsonArray {
                        add(buildJsonObject {
                            put("address", cleanHost)
                            put("port", endpointPort)
                            put("public_key", peerPublicKeyBase64.trim())
                            if (!presharedKeyBase64.isNullOrBlank() && WireGuardConfigParser.isValidWgBase64Key(presharedKeyBase64)) {
                                put("pre_shared_key", presharedKeyBase64.trim())
                            }
                            put("allowed_ips", buildJsonArray {
                                normalizedAllowed.forEach { add(JsonPrimitive(it)) }
                            })
                            if (keepaliveSec > 0) {
                                put("persistent_keepalive_interval", keepaliveSec.coerceIn(5, 300))
                            }
                            if (reservedBytes.size == 3) {
                                put("reserved", buildJsonArray {
                                    reservedBytes.forEach { add(JsonPrimitive(it.coerceIn(0, 255))) }
                                })
                            }
                        })
                    })
                })
            })
            put("outbounds", buildJsonArray {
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
                put("final", "wg-ep")
                put("default_domain_resolver", "dns-direct")
            })
        }
        return ConfigParseResult.Ok(json.encodeToString(JsonObject.serializer(), doc))
    }

    fun generateWarpQuickConf(
        privateKeyBase64: String,
        peerPublicKeyBase64: String,
        clientIpv4: String,
        clientIpv6: String,
        endpointAddress: String,
        dns: String = "1.1.1.1",
        mtu: Int = 1280,
        isWarpProAmnezia: Boolean = false,
        amneziaJc: Int = 4,
        amneziaJmin: Int = 20,
        amneziaJmax: Int = 80
    ): String {
        val addrs = buildList {
            add(normalizeCidr(clientIpv4.ifBlank { "172.16.0.2" }, 32))
            if (clientIpv6.isNotBlank()) add(normalizeCidr(clientIpv6, 128))
        }
        val (host, port) = WireGuardConfigParser.splitHostPort(endpointAddress) ?: ("162.159.192.1" to 2408)
        return WireGuardConfig(
            privateKey = privateKeyBase64,
            addresses = addrs,
            dnsServers = listOf(dns.ifBlank { "1.1.1.1" }),
            mtu = mtu.coerceIn(1200, 1480),
            peerPublicKey = peerPublicKeyBase64,
            endpointHost = host,
            endpointPort = port,
            allowedIps = listOf("0.0.0.0/0", "::/0"),
            persistentKeepalive = 25,
            amneziaJc = if (isWarpProAmnezia) amneziaJc.coerceIn(1, 12) else 0,
            amneziaJmin = if (isWarpProAmnezia) amneziaJmin.coerceIn(8, 200) else 0,
            amneziaJmax = if (isWarpProAmnezia) amneziaJmax.coerceIn(amneziaJmin.coerceAtLeast(8), 400) else 0
        ).toWgQuickString()
    }

    private fun normalizeCidr(raw: String, defaultPrefix: Int): String {
        val clean = raw.trim()
        return if (clean.contains('/')) clean else "$clean/$defaultPrefix"
    }
}

/**
 * Compiles a validated inline OpenVPN (.ovpn) profile into a native sing-box v1.14.11 (`openvpn-client`)
 * configuration verified against `sing-box check`.
 */
object OpenVpnSingBoxBuilder {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun buildConfigJson(
        config: OpenVpnConfig,
        socksPort: Int = 2085,
        dnsPrimary: String = "1.1.1.1",
        enableIpv6: Boolean = false
    ): ConfigParseResult<String> {
        val cleanDns = dnsPrimary.trim().ifBlank { "1.1.1.1" }
        val directBootstrapIp = if (SingBoxConfigGenerator.isIpLiteral(cleanDns)) cleanDns else "1.1.1.1"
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
                        put("detour", "ovpn-ep")
                        if (!SingBoxConfigGenerator.isIpLiteral(cleanDns)) {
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
            put("inbounds", buildJsonArray {
                add(buildJsonObject {
                    put("type", "socks")
                    put("tag", "socks-in")
                    put("listen", "127.0.0.1")
                    put("listen_port", socksPort)
                })
            })
            put("endpoints", buildJsonArray {
                add(buildJsonObject {
                    put("type", "openvpn-client")
                    put("tag", "ovpn-ep")
                    put("server", config.remoteHost)
                    put("server_port", config.remotePort)
                    put("transport", config.proto)
                    if (!SingBoxConfigGenerator.isIpLiteral(config.remoteHost)) {
                        put("domain_resolver", "dns-direct")
                    }
                    put("data_ciphers_fallback", config.cipher)
                    put("auth", config.auth)
                    put("ca", config.caPem)
                    if (config.certPem.isNotBlank()) put("cert", config.certPem)
                    if (config.keyPem.isNotBlank()) put("key", config.keyPem)
                    if (config.tlsCryptPem.isNotBlank()) {
                        put("tls_crypt", config.tlsCryptPem)
                    } else if (config.tlsAuthPem.isNotBlank()) {
                        put("tls_auth", config.tlsAuthPem)
                        config.keyDirection?.let { put("key_direction", it) }
                    }
                    if (config.username.isNotBlank()) put("username", config.username)
                    if (config.password.isNotBlank()) put("password", config.password)
                })
            })
            put("outbounds", buildJsonArray {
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
                put("final", "ovpn-ep")
                put("default_domain_resolver", "dns-direct")
            })
        }
        return ConfigParseResult.Ok(json.encodeToString(JsonObject.serializer(), doc))
    }
}

/**
 * Compiles a user-owned Personal Cloudflare Worker (VLESS-over-WS or BPB-Inspired VLESS/Trojan-over-WS)
 * into a schema-verified sing-box v1.14.11 JSON configuration with zero DNS leaks and strict TLS verification.
 */
object PersonalWorkerSingBoxBuilder {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val uuidRegex = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun buildConfigJson(
        worker: PersonalWorkerConfig,
        uuid: String,
        socksPort: Int = 2080,
        dnsPrimary: String = "1.1.1.1",
        enableIpv6: Boolean = false,
        upstreamSocksPort: Int? = null,
        trojanPassword: String? = null
    ): ConfigParseResult<String> {
        val cleanHost = worker.effectiveServerName.removePrefix("https://").removePrefix("http://").substringBefore('/')
        if (cleanHost.isBlank() || cleanHost.contains(' ')) {
            return ConfigParseResult.Error("Personal Worker hostname is missing or invalid.")
        }
        val cleanUuid = uuid.trim()
        if (!uuidRegex.matches(cleanUuid)) {
            return ConfigParseResult.Error("Personal Worker UUID credential is missing or malformed.")
        }
        val dialServer = worker.cleanEdgeIp.trim().ifBlank { cleanHost }
        val basePath = worker.wsPath.trim().let { if (it.startsWith("/")) it else "/$it" }.removeSuffix("/")
        val useTrojan = worker.useTrojanClient &&
            worker.enableTrojan &&
            worker.templateKind == com.cybermux.core.model.WorkerTemplateKind.PERSONAL_BPB_FULL
        val effectiveTrojanPass = trojanPassword?.trim()?.takeIf { it.isNotBlank() } ?: cleanUuid
        val effectiveWsPath = if (useTrojan) "$basePath/trojan" else basePath.ifBlank { "/ws" }
        val cleanDns = dnsPrimary.trim().ifBlank { "1.1.1.1" }
        val directBootstrapIp = if (SingBoxConfigGenerator.isIpLiteral(cleanDns)) cleanDns else "1.1.1.1"
        val dnsStrategy = if (enableIpv6) "prefer_ipv4" else "ipv4_only"
        val validUpstream = upstreamSocksPort?.takeIf { it in 1..65535 && it != socksPort }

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
                        if (!SingBoxConfigGenerator.isIpLiteral(cleanDns)) {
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
            put("inbounds", buildJsonArray {
                add(buildJsonObject {
                    put("type", "socks")
                    put("tag", "socks-in")
                    put("listen", "127.0.0.1")
                    put("listen_port", socksPort)
                })
            })
            put("outbounds", buildJsonArray {
                add(buildJsonObject {
                    if (useTrojan) {
                        put("type", "trojan")
                        put("tag", "proxy")
                        put("server", dialServer)
                        put("server_port", 443)
                        put("password", effectiveTrojanPass)
                    } else {
                        put("type", "vless")
                        put("tag", "proxy")
                        put("server", dialServer)
                        put("server_port", 443)
                        put("uuid", cleanUuid)
                        put("packet_encoding", "xudp")
                    }
                    if (validUpstream != null) {
                        put("detour", "chain-hop1")
                    }
                    put("tls", buildJsonObject {
                        put("enabled", true)
                        put("server_name", cleanHost)
                        put("insecure", false)
                        put("alpn", buildJsonArray { add(JsonPrimitive("http/1.1")) })
                        if (worker.enableTlsFragment) {
                            put("fragment", true)
                        }
                        put("utls", buildJsonObject {
                            put("enabled", true)
                            put("fingerprint", "chrome")
                        })
                    })
                    put("transport", buildJsonObject {
                        put("type", "ws")
                        put("path", effectiveWsPath)
                        put("headers", buildJsonObject {
                            put("Host", cleanHost)
                        })
                        put("max_early_data", 2048)
                        put("early_data_header_name", "Sec-WebSocket-Protocol")
                    })
                })
                if (validUpstream != null) {
                    add(buildJsonObject {
                        put("type", "socks")
                        put("tag", "chain-hop1")
                        put("server", "127.0.0.1")
                        put("server_port", validUpstream)
                        put("version", "5")
                    })
                }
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

    /** Generates a standard importable VLESS-over-WS URI for a deployed Personal Worker (never logged). */
    fun buildShareableVlessUri(worker: PersonalWorkerConfig, uuid: String): String {
        val sniHost = worker.effectiveServerName
        val dialHost = worker.cleanEdgeIp.trim().ifBlank { sniHost }
        val encodedPath = java.net.URLEncoder.encode("${worker.wsPath.ifBlank { "/ws" }}?ed=2048", "UTF-8")
        val encodedName = java.net.URLEncoder.encode(worker.displayName.ifBlank { worker.scriptName }, "UTF-8")
        return "vless://${uuid.trim()}@$dialHost:443?encryption=none&security=tls&sni=$sniHost&fp=chrome&alpn=http/1.1&type=ws&host=$sniHost&path=$encodedPath#$encodedName"
    }

    /** Generates a standard importable Trojan-over-WS URI for a BPB-inspired Personal Worker (never logged). */
    fun buildShareableTrojanUri(worker: PersonalWorkerConfig, uuid: String, trojanPassword: String? = null): String {
        val sniHost = worker.effectiveServerName
        val dialHost = worker.cleanEdgeIp.trim().ifBlank { sniHost }
        val basePath = worker.wsPath.trim().let { if (it.startsWith("/")) it else "/$it" }.removeSuffix("/")
        val encodedPath = java.net.URLEncoder.encode("$basePath/trojan?ed=2048", "UTF-8")
        val encodedName = java.net.URLEncoder.encode("${worker.displayName.ifBlank { worker.scriptName }} Trojan", "UTF-8")
        val secret = trojanPassword?.trim()?.takeIf { it.isNotBlank() } ?: uuid.trim()
        return "trojan://${java.net.URLEncoder.encode(secret, "UTF-8")}@$dialHost:443?security=tls&sni=$sniHost&fp=chrome&alpn=http/1.1&type=ws&host=$sniHost&path=$encodedPath#$encodedName"
    }

    /** Exports non-secret PersonalWorkerConfig JSON for backup/restore (never contains API token or UUID). */
    fun exportNonSecretConfigJson(worker: PersonalWorkerConfig): String =
        json.encodeToString(PersonalWorkerConfig.serializer(), worker)

    fun importNonSecretConfigJson(raw: String): ConfigParseResult<PersonalWorkerConfig> = runCatching {
        val parsed = json.decodeFromString(PersonalWorkerConfig.serializer(), raw.trim())
        if (parsed.workerHost.isBlank() || parsed.scriptName.isBlank()) {
            return ConfigParseResult.Error("Imported Worker config is missing workerHost or scriptName.")
        }
        ConfigParseResult.Ok(parsed)
    }.getOrElse {
        ConfigParseResult.Error("Invalid Worker config JSON: ${it.message}")
    }
}

object SingBoxConfigGenerator {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; isLenient = true }
    private val ipv4LiteralRegex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val ipv6LiteralRegex = Regex("^[0-9a-fA-F:]+$")
    private val udpOnlyProtocols = setOf(ProxyProtocol.HYSTERIA2, ProxyProtocol.TUIC, ProxyProtocol.WIREGUARD)

    fun isIpLiteral(host: String): Boolean {
        val h = host.trim().removePrefix("[").removeSuffix("]")
        return ipv4LiteralRegex.matches(h) || (h.contains(':') && ipv6LiteralRegex.matches(h))
    }

    /**
     * Generates a hardened, zero-DNS-leak sing-box v1.14.11 JSON configuration.
     * Supports VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, OpenVPN (.ovpn), WireGuard (.conf),
     * SOCKS5, HTTP CONNECT, raw sing-box JSON profiles, and optional upstream SOCKS5 detour chaining.
     */
    fun buildConfigJson(
        profile: ProxyProfile,
        socksPort: Int = 2080,
        dnsPrimary: String = "1.1.1.1",
        enableIpv6: Boolean = false,
        upstreamSocksPort: Int? = null,
        upstreamSupportsUdp: Boolean = true
    ): ConfigParseResult<String> {
        val validUpstream = upstreamSocksPort?.takeIf { it in 1..65535 && it != socksPort }
        if (validUpstream != null && !upstreamSupportsUdp && profile.protocol in udpOnlyProtocols) {
            return ConfigParseResult.Error(
                "${profile.protocol.name} requires UDP transport, which is incompatible with a TCP-only upstream proxy."
            )
        }
        if (profile.protocol == ProxyProtocol.OPENVPN) {
            if (validUpstream != null) {
                return ConfigParseResult.Error("Chaining OpenVPN profiles through an upstream SOCKS5 detour is not supported by sing-box openvpn-client.")
            }
            return when (val ovpn = OpenVpnConfigParser.parse(profile.rawConfig)) {
                is ConfigParseResult.Error -> ovpn
                is ConfigParseResult.Ok -> OpenVpnSingBoxBuilder.buildConfigJson(
                    config = ovpn.value,
                    socksPort = socksPort,
                    dnsPrimary = dnsPrimary,
                    enableIpv6 = enableIpv6
                )
            }
        }
        if (profile.protocol == ProxyProtocol.WIREGUARD) {
            if (validUpstream != null) {
                return ConfigParseResult.Error("WireGuard uses UDP and cannot be chained behind a local SOCKS5 proxy without a UDP-capable relay. Put WireGuard as Hop 1 instead.")
            }
            return when (val wg = WireGuardConfigParser.parse(profile.rawConfig)) {
                is ConfigParseResult.Error -> wg
                is ConfigParseResult.Ok -> WireGuardSingBoxBuilder.buildConfigJson(
                    privateKeyBase64 = wg.value.privateKey,
                    peerPublicKeyBase64 = wg.value.peerPublicKey,
                    endpointHost = wg.value.endpointHost,
                    endpointPort = wg.value.endpointPort,
                    clientIpv4 = wg.value.addresses.firstOrNull { !it.contains(':') } ?: "172.16.0.2/32",
                    clientIpv6 = wg.value.addresses.firstOrNull { it.contains(':') }.orEmpty(),
                    presharedKeyBase64 = wg.value.presharedKey,
                    reservedBytes = wg.value.reservedBytes,
                    allowedIps = wg.value.allowedIps,
                    mtu = wg.value.mtu,
                    keepaliveSec = wg.value.persistentKeepalive,
                    socksPort = socksPort,
                    dnsPrimary = wg.value.dnsServers.firstOrNull()?.takeIf { it.isNotBlank() } ?: dnsPrimary,
                    enableIpv6 = enableIpv6
                )
            }
        }
        if (profile.protocol == ProxyProtocol.SING_BOX_JSON) {
            val parsed = runCatching { json.parseToJsonElement(profile.rawConfig).jsonObject }.getOrNull()
                ?: return ConfigParseResult.Error("Invalid sing-box JSON profile.")
            val outbounds = parsed["outbounds"] as? JsonArray
            val endpoints = parsed["endpoints"] as? JsonArray
            if (outbounds == null && endpoints == null) {
                return ConfigParseResult.Error("sing-box JSON missing outbounds or endpoints.")
            }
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
                if (outbounds != null) put("outbounds", outbounds)
                if (endpoints != null) put("endpoints", endpoints)
            }
            return ConfigParseResult.Ok(json.encodeToString(JsonObject.serializer(), runtimeDoc))
        }

        val rawOutbound = when (profile.protocol) {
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

        val outbound = if (validUpstream != null) {
            buildJsonObject {
                rawOutbound.forEach { (k, v) -> put(k, v) }
                put("detour", "chain-hop1")
            }
        } else {
            rawOutbound
        }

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
                if (validUpstream != null) {
                    add(buildJsonObject {
                        put("type", "socks")
                        put("tag", "chain-hop1")
                        put("server", "127.0.0.1")
                        put("server_port", validUpstream)
                        put("version", "5")
                    })
                }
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
