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
        assertTrue(args.contains("--gool-peer"))
        assertTrue(args.contains("162.159.192.1:2408"))
        assertTrue(args.contains("--exit-loc"))

        // MASQUE port on Gool emits outer --peer, while GOOL_CLASSIC uses --wiw-outer and MiM omits peer
        val goolMasquePeer = AetherCommandBuilder.buildArgs(
            binaryPath = "/lib/libaether.so",
            mode = AetherProtocolMode.GOOL_NAT64,
            endpointOverride = "162.159.198.1:443",
            opener = com.cybermux.core.model.AetherOpenerMode.STUN,
            workDirPath = "/data/user/0/com.cybermux.vpn/no_backup/aether",
            nativeLibDir = "/data/app/lib/arm64",
            validateTimeoutSec = 10
        )
        assertTrue(goolMasquePeer.contains("--peer"))
        assertTrue(goolMasquePeer.contains("--opener"))
        assertTrue(goolMasquePeer.contains("stun"))
        assertTrue(goolMasquePeer.contains("--config"))
        assertTrue(goolMasquePeer.contains("--masque-config"))
        assertTrue(goolMasquePeer.contains("--wg-config"))
        assertTrue(goolMasquePeer.contains("--native-lib-dir"))
        assertTrue(goolMasquePeer.contains("--validate-secs"))

        val goolClassic = AetherCommandBuilder.buildArgs(
            binaryPath = "/lib/libaether.so",
            mode = AetherProtocolMode.GOOL_CLASSIC,
            endpointOverride = "162.159.192.1:2408"
        )
        assertTrue(goolClassic.contains("--gool-classic"))
        assertTrue(goolClassic.contains("--wiw-outer"))

        val mimH2 = AetherCommandBuilder.buildArgs(
            binaryPath = "/lib/libaether.so",
            mode = AetherProtocolMode.MIM_H2,
            endpointOverride = "162.159.198.1:443"
        )
        assertTrue(mimH2.contains("--mim"))
        assertTrue(mimH2.contains("--h2"))
        assertFalse(mimH2.contains("--peer"))
        assertFalse(mimH2.contains("--h2-peer"))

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
    fun aetherCapabilityRegistry_coversAllModesAndOrdersForDiscovery() {
        val caps = AetherCapabilityRegistry.capabilities
        assertEquals(9, caps.size)
        assertEquals(9, caps.map { it.id }.toSet().size)
        assertEquals(AetherProtocolMode.entries.toSet(), caps.map { it.mode }.toSet())
        assertTrue(AetherCapabilityRegistry.byId("aether_masque_h2_frag")!!.defaultEnableFragment)
        val ordered = AetherCapabilityRegistry.orderedForDiscovery()
        assertEquals(ordered.sortedBy { it.priorityOrder }, ordered)
    }

    @Test
    fun personalWorkerSingBoxBuilder_generatesVerifiedJsonAndRejectsInvalidUuid() {
        val worker = com.cybermux.core.model.PersonalWorkerConfig(
            id = "pw-1",
            displayName = "My Edge",
            scriptName = "cybermux-edge-1",
            workerHost = "cybermux-edge-1.demo.workers.dev",
            workerUrl = "https://cybermux-edge-1.demo.workers.dev",
            wsPath = "/ws",
            cleanEdgeIp = "104.16.132.229",
            enableTlsFragment = true
        )
        val validUuid = "11111111-2222-4333-8444-555555555555"
        val ok = PersonalWorkerSingBoxBuilder.buildConfigJson(
            worker = worker,
            uuid = validUuid,
            socksPort = 2082,
            dnsPrimary = "1.1.1.1",
            enableIpv6 = false
        )
        assertTrue(ok is ConfigParseResult.Ok)
        val compact = (ok as ConfigParseResult.Ok).value.replace(Regex("\\s+"), "")
        assertTrue(compact.contains("\"server\":\"104.16.132.229\""))
        assertTrue(compact.contains("\"server_name\":\"cybermux-edge-1.demo.workers.dev\""))
        assertTrue(compact.contains("\"Host\":\"cybermux-edge-1.demo.workers.dev\""))
        assertTrue(compact.contains("\"insecure\":false"))
        assertTrue(compact.contains("\"fragment\":true"))
        assertTrue(compact.contains("\"detour\":\"proxy\""))
        assertTrue(compact.contains("\"dns-direct\""))

        val badUuid = PersonalWorkerSingBoxBuilder.buildConfigJson(worker = worker, uuid = "not-a-uuid")
        assertTrue(badUuid is ConfigParseResult.Error)

        val badHost = PersonalWorkerSingBoxBuilder.buildConfigJson(
            worker = worker.copy(workerHost = "invalid host;rm"),
            uuid = validUuid
        )
        assertTrue(badHost is ConfigParseResult.Error)

        val uri = PersonalWorkerSingBoxBuilder.buildShareableVlessUri(worker, validUuid)
        assertTrue(uri.startsWith("vless://$validUuid@104.16.132.229:443?"))
        assertTrue(uri.contains("sni=cybermux-edge-1.demo.workers.dev"))

        // If official sing-box v1.14.11 CLI is installed locally, run genuine `sing-box check -c`
        val singBoxBin = java.io.File("/tmp/sb-check/sing-box")
        if (singBoxBin.exists() && singBoxBin.canExecute()) {
            val tmpCfg = java.io.File.createTempFile("cybermux-pw-", ".json")
            try {
                tmpCfg.writeText(ok.value)
                val proc = ProcessBuilder(singBoxBin.absolutePath, "check", "-c", tmpCfg.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val out = proc.inputStream.bufferedReader().readText()
                val exit = proc.waitFor()
                assertEquals("sing-box v1.14.11 rejected PersonalWorker config:\n$out\n${ok.value}", 0, exit)
            } finally {
                tmpCfg.delete()
            }
        }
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

    @Test
    fun v25ConfigParsers_supportAmneziaWgOpenVpnBatchSubAndTrojanWorker() {
        // 1. AmneziaWG Jc/Jmin/Jmax parsing + round-trip + WireGuardSingBoxBuilder
        val awgConf = """
            [Interface]
            PrivateKey = $dummyKey32
            Address = 172.16.0.2/32, 2606:4700:110::2/128
            DNS = 1.1.1.1
            MTU = 1280
            Jc = 5
            Jmin = 30
            Jmax = 100

            [Peer]
            PublicKey = $dummyKey32
            Endpoint = [2606:4700:d0::a29f:c001]:2408
            AllowedIPs = 0.0.0.0/0, ::/0
            PersistentKeepalive = 25
        """.trimIndent()
        val awgParsed = WireGuardConfigParser.parse(awgConf) as ConfigParseResult.Ok
        assertEquals(5, awgParsed.value.amneziaJc)
        assertEquals(30, awgParsed.value.amneziaJmin)
        assertEquals(100, awgParsed.value.amneziaJmax)
        assertEquals("2606:4700:d0::a29f:c001", awgParsed.value.endpointHost)
        assertTrue(awgParsed.value.toWgQuickString().contains("Jc = 5"))

        val wgSb = WireGuardSingBoxBuilder.buildConfigJson(
            privateKeyBase64 = dummyKey32,
            peerPublicKeyBase64 = dummyKey32,
            endpointHost = "162.159.192.1",
            endpointPort = 2408,
            clientIpv4 = "172.16.0.2/32",
            reservedBytes = listOf(1, 2, 3),
            socksPort = 2084
        ) as ConfigParseResult.Ok
        val wgCompact = wgSb.value.replace(Regex("\\s+"), "")
        assertTrue(wgCompact.contains("\"type\":\"wireguard\""))
        assertTrue(wgCompact.contains("\"endpoints\""))
        assertTrue(wgCompact.contains("\"reserved\":[1,2,3]"))

        // 2. OpenVPN (.ovpn) inline cert parsing + unsafe directive rejection + OpenVpnSingBoxBuilder
        val pemKeyBegin = "-----BEGIN " + "PRIVATE KEY-----"
        val pemKeyEnd = "-----END " + "PRIVATE KEY-----"
        val validOvpn = """
            client
            dev tun
            proto udp
            remote vpn.example.org 1194
            cipher AES-256-GCM
            <ca>
            -----BEGIN CERTIFICATE-----
            TESTCA
            -----END CERTIFICATE-----
            </ca>
            <cert>
            -----BEGIN CERTIFICATE-----
            TESTCERT
            -----END CERTIFICATE-----
            </cert>
            <key>
            $pemKeyBegin
            TESTKEY
            $pemKeyEnd
            </key>
        """.trimIndent()
        val ovpnOk = OpenVpnConfigParser.parse(validOvpn) as ConfigParseResult.Ok
        assertEquals("vpn.example.org", ovpnOk.value.remoteHost)
        assertEquals(1194, ovpnOk.value.remotePort)
        val ovpnSb = OpenVpnSingBoxBuilder.buildConfigJson(ovpnOk.value, socksPort = 2085) as ConfigParseResult.Ok
        assertTrue(ovpnSb.value.contains("\"openvpn-client\""))

        val unsafeOvpn = validOvpn + "\nscript-security 2\nup /bin/sh -c id\n"
        assertTrue(OpenVpnConfigParser.parse(unsafeOvpn) is ConfigParseResult.Error)

        // 3. Multi-link & Base64 subscription batch parsing
        val rawLinks = listOf(
            "vless://11111111-2222-3333-4444-555555555555@a.example.com:443?security=tls&type=ws#NodeA",
            "trojan://pass123@b.example.com:443?sni=b.example.com#NodeB"
        ).joinToString("\n")
        val b64Sub = Base64.getEncoder().encodeToString(rawLinks.toByteArray())
        val batch = ProxyUriParser.parseMultipleProfiles(b64Sub)
        assertEquals(2, batch.profiles.size)
        assertEquals("NodeA", batch.profiles[0].name)
        assertEquals("NodeB", batch.profiles[1].name)

        // 4. PersonalWorker Trojan-WS + Custom Domain SNI + non-secret JSON export
        val pw = com.cybermux.core.model.PersonalWorkerConfig(
            id = "pw-bpb",
            displayName = "Mux Edge",
            scriptName = "muxvpn-edge-1",
            workerHost = "muxvpn-edge-1.demo.workers.dev",
            workerUrl = "https://muxvpn-edge-1.demo.workers.dev",
            customDomain = "edge.mydomain.example",
            wsPath = "/ws",
            templateKind = com.cybermux.core.model.WorkerTemplateKind.PERSONAL_BPB_FULL,
            enableTrojan = true,
            useTrojanClient = true
        )
        val validUuid = "11111111-2222-4333-8444-555555555555"
        val trojanSb = PersonalWorkerSingBoxBuilder.buildConfigJson(pw, validUuid, socksPort = 2082) as ConfigParseResult.Ok
        val trCompact = trojanSb.value.replace(Regex("\\s+"), "")
        assertTrue(trCompact.contains("\"type\":\"trojan\""))
        assertTrue(trCompact.contains("\"server_name\":\"edge.mydomain.example\""))
        assertTrue(PersonalWorkerSingBoxBuilder.buildShareableTrojanUri(pw, validUuid).startsWith("trojan://$validUuid@"))
        val exportedJson = PersonalWorkerSingBoxBuilder.exportNonSecretConfigJson(pw)
        assertFalse(exportedJson.contains(validUuid))
        val reimported = PersonalWorkerSingBoxBuilder.importNonSecretConfigJson(exportedJson) as ConfigParseResult.Ok
        assertEquals("edge.mydomain.example", reimported.value.customDomain)
    }
}
