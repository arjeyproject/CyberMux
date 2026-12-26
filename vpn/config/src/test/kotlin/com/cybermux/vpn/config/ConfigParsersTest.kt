package com.cybermux.vpn.config

import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.ProxyProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ConfigParsersTest {

    private val dummyKey32 = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })

    @Test
    fun wireGuardParser_parsesValidConfAndRejectsMalformedKeys() {
        val validConf = """
            [Interface]
            PrivateKey = $dummyKey32
            Address = 172.16.0.2/32, fd00::2/128
            DNS = 1.1.1.1, 1.0.0.1
            MTU = 1280

            [Peer]
            PublicKey = $dummyKey32
            Endpoint = 162.159.192.1:2408
            AllowedIPs = 0.0.0.0/0, ::/0
            PersistentKeepalive = 25
        """.trimIndent()

        val ok = WireGuardConfigParser.parse(validConf)
        assertTrue(ok is ConfigParseResult.Ok)
        val cfg = (ok as ConfigParseResult.Ok).value
        assertEquals("162.159.192.1", cfg.endpointHost)
        assertEquals(2408, cfg.endpointPort)
        assertEquals(1280, cfg.mtu)

        val badKey = WireGuardConfigParser.parse(validConf.replace(dummyKey32, "short-invalid-key"))
        assertTrue(badKey is ConfigParseResult.Error)
    }

    @Test
    fun proxyUriParser_parsesVlessTrojanVmessSsHysteria2AndGeneratesSingBoxJson() {
        val vless = "vless://11111111-2222-3333-4444-555555555555@example.com:443?security=reality&type=tcp&sni=www.google.com&pbk=abc123&sid=01#Germany-Reality"
        val pVless = ProxyUriParser.parseProfile(vless)
        assertTrue(pVless is ConfigParseResult.Ok)
        val profile = (pVless as ConfigParseResult.Ok).value
        assertEquals(ProxyProtocol.VLESS, profile.protocol)
        assertEquals("Germany-Reality", profile.name)
        val sbJson = SingBoxConfigGenerator.buildConfigJson(profile, socksPort = 2080)
        assertTrue(sbJson is ConfigParseResult.Ok)
        assertTrue((sbJson as ConfigParseResult.Ok).value.contains("\"reality\""))

        val vmessPayload = Base64.getEncoder().encodeToString(
            """{"v":"2","ps":"NL-WS","add":"node.example.net","port":"443","id":"11111111-2222-3333-4444-555555555555","aid":"0","net":"ws","tls":"tls","path":"/ws"}""".toByteArray()
        )
        val pVmess = ProxyUriParser.parseProfile("vmess://$vmessPayload")
        assertTrue(pVmess is ConfigParseResult.Ok)
        assertEquals(ProxyProtocol.VMESS, (pVmess as ConfigParseResult.Ok).value.protocol)

        val pTrojan = ProxyUriParser.parseProfile("trojan://secretpass@tr.example.com:443?sni=tr.example.com#TrojanNode")
        assertTrue(pTrojan is ConfigParseResult.Ok)

        val ssCred = Base64.getEncoder().encodeToString("aes-256-gcm:pass123".toByteArray())
        val pSs = ProxyUriParser.parseProfile("ss://$ssCred@ss.example.com:8388#SSNode")
        assertTrue(pSs is ConfigParseResult.Ok)

        val pHy2 = ProxyUriParser.parseProfile("hysteria2://pass@hy.example.com:443?sni=hy.example.com#Hy2Node")
        assertTrue(pHy2 is ConfigParseResult.Ok)
    }

    @Test
    fun proxyUriParser_rejectsFileSchemeAndOversizedPayloads() {
        val evilJson = """{"outbounds":[{"type":"direct","tag":"file://etc/passwd"}]}"""
        assertTrue(ProxyUriParser.parseProfile(evilJson) is ConfigParseResult.Error)

        val huge = "vless://uuid@example.com:443#" + "a".repeat(300_000)
        assertTrue(ProxyUriParser.parseProfile(huge) is ConfigParseResult.Error)
    }

    @Test
    fun aetherAndHevGenerators_produceSanitizedConfigs() {
        val args = AetherCommandBuilder.buildArgs(
            binaryPath = "/data/app/lib/arm64/libaether.so",
            mode = AetherProtocolMode.GOOL_NAT64,
            socksPort = 1819,
            httpPort = 1820,
            endpointOverride = "162.159.192.1:2408",
            nat64Country = "NL",
            exitLocationFilter = "!IR,RU"
        )
        assertTrue(args.contains("--gool"))
        assertTrue(args.contains("--nat64"))
        assertTrue(args.contains("NL"))
        assertTrue(args.contains("--peer"))
        assertTrue(args.contains("162.159.192.1:2408"))
        assertTrue(args.contains("--exit-loc"))

        // Injection payload in exit filter must be rejected
        val injectedArgs = AetherCommandBuilder.buildArgs(
            binaryPath = "/lib/libaether.so",
            mode = AetherProtocolMode.MASQUE_H2,
            exitLocationFilter = "DE; rm -rf /"
        )
        assertFalse(injectedArgs.contains("--exit-loc"))

        val yaml = HevTunnelConfigGenerator.buildYaml(socksPort = 9050, mtu = 1280, enableIpv6 = false, udpOverUdp = false)
        assertTrue(yaml.contains("port: 9050"))
        assertTrue(yaml.contains("udp: 'tcp'"))
    }

    @Test
    fun singBoxValidator_validatesSchemaDetectsDeprecatedAndPreservesUserJson() {
        val validJson = """
            {
              "dns": { "servers": [{ "tag": "dns-cf", "type": "https", "server": "1.1.1.1" }] },
              "outbounds": [
                {
                  "type": "vless",
                  "tag": "proxy",
                  "server": "edge.example.com",
                  "server_port": 443,
                  "uuid": "11111111-2222-3333-4444-555555555555",
                  "tls": { "enabled": true, "server_name": "edge.example.com" }
                },
                { "type": "direct", "tag": "direct" }
              ],
              "route": { "final": "proxy" }
            }
        """.trimIndent()

        val report = SingBoxConfigValidator.validateAndInspect(validJson, customName = "My VLESS JSON")
        assertTrue(report.isValid)
        assertEquals("edge.example.com", report.preview?.serverHost)
        assertEquals(443, report.preview?.serverPort)
        assertEquals(2, report.preview?.outboundCount)
        assertEquals(validJson, report.profile?.rawConfig)

        // Runtime generation must preserve user dns & route sections verbatim
        val runtime = SingBoxConfigGenerator.buildConfigJson(report.profile!!, socksPort = 2080)
        assertTrue(runtime is ConfigParseResult.Ok)
        val runtimeJson = (runtime as ConfigParseResult.Ok).value
        assertTrue(runtimeJson.contains("\"dns-cf\""))
        assertTrue(runtimeJson.contains("\"route\""))

        // Malformed JSON rejected clearly
        val badSyntax = SingBoxConfigValidator.validateAndInspect("{ not-valid-json")
        assertFalse(badSyntax.isValid)
        assertTrue(badSyntax.errors.first().contains("syntax", ignoreCase = true))

        // Unsupported outbound type rejected clearly
        val unsupported = SingBoxConfigValidator.validateAndInspect(
            """{"outbounds":[{"type":"fakeproto","tag":"p","server":"a.com","server_port":443}]}"""
        )
        assertFalse(unsupported.isValid)
        assertTrue(unsupported.errors.any { it.contains("Unsupported outbound type") })

        // Deprecated geoip warning detected cleanly
        val legacyRoute = SingBoxConfigValidator.validateAndInspect(
            """{"outbounds":[{"type":"direct","tag":"direct"}],"route":{"geoip":{"path":"x"}}}"""
        )
        assertTrue(legacyRoute.isValid)
        assertTrue(legacyRoute.warnings.any { it.contains("geoip") })
    }

    @Test
    fun v2EngineGenerators_preventDnsLeaksSupportMapDnsAndFilterMasquePorts() {
        // 1. sing-box v1.14.11 zero-DNS-leak routing + xudp + alpn + default_domain_resolver
        val vless = "vless://11111111-2222-3333-4444-555555555555@edge.example.com:443?security=tls&type=ws&path=%2Fws%3Fed%3D2048&alpn=h2,http/1.1&fp=chrome#EdgeWS"
        val parsed = ProxyUriParser.parseProfile(vless) as ConfigParseResult.Ok
        val sb = SingBoxConfigGenerator.buildConfigJson(parsed.value, socksPort = 2080) as ConfigParseResult.Ok
        val compact = sb.value.replace(Regex("\\s+"), "")
        assertTrue(compact.contains("\"detour\":\"proxy\""))
        assertTrue(compact.contains("\"dns-direct\""))
        assertTrue(compact.contains("\"default_domain_resolver\":\"dns-direct\""))
        assertTrue(compact.contains("\"action\":\"hijack-dns\""))
        assertTrue(compact.contains("\"packet_encoding\":\"xudp\""))

        // 2. Tor MapDNS YAML generation
        val torYaml = HevTunnelConfigGenerator.buildYaml(socksPort = 9050, mtu = 1280, enableIpv6 = false, udpOverUdp = false, useMapDns = true)
        assertTrue(torYaml.contains("mapdns:"))
        assertTrue(torYaml.contains("address: 198.18.0.2"))
        assertTrue(torYaml.contains("network: 100.64.0.0"))

        // 3. Aether MASQUE H3 must NOT leak WireGuard :2408 peer, and H2 enables --fragment
        val h3Args = AetherCommandBuilder.buildArgs(
            binaryPath = "/lib/libaether.so",
            mode = AetherProtocolMode.MASQUE_H3,
            endpointOverride = "162.159.192.1:2408",
            dnsPrimary = "1.1.1.1"
        )
        assertTrue(h3Args.contains("--masque"))
        assertTrue(h3Args.contains("--h3"))
        assertTrue(h3Args.contains("--perf"))
        assertFalse("WireGuard :2408 peer must not be forwarded to MASQUE H3", h3Args.contains("162.159.192.1:2408"))

        val h2Args = AetherCommandBuilder.buildArgs(
            binaryPath = "/lib/libaether.so",
            mode = AetherProtocolMode.MASQUE_H2,
            endpointOverride = "162.159.192.1:443",
            enableH2Fragment = true
        )
        assertTrue(h2Args.contains("--h2"))
        assertTrue(h2Args.contains("--fragment"))
        assertTrue(h2Args.contains("--h2-peer"))

        // 4. HTTP proxy URI & ProfileBundleManager backup/restore + duplicate detection
        val httpParsed = ProxyUriParser.parseProfile("https://user:pass@proxy.example.com:8443#CorpProxy")
        assertTrue(httpParsed is ConfigParseResult.Ok)
        val p1 = parsed.value
        val p2 = (httpParsed as ConfigParseResult.Ok).value
        assertTrue(ProfileBundleManager.findDuplicate(p1.copy(id = "other-id"), listOf(p1)) != null)
        val exported = ProfileBundleManager.exportToJson(listOf(p1, p2))
        val restored = ProfileBundleManager.importFromJson(exported, existing = listOf(p1)) as ConfigParseResult.Ok
        assertEquals(1, restored.value.imported.size) // p2 imported
        assertEquals(1, restored.value.skippedDuplicates) // p1 skipped as duplicate
    }
}
