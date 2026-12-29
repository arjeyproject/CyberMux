package com.cybermux.vpn.engines

import com.cybermux.core.model.ConnectionStage
import com.cybermux.core.model.TunnelMetrics
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnStateMachineAndTorTest {

    @Test
    fun vpnStateMachine_tracksTruthfulTransitionsAndRecovery() {
        val sm = VpnStateMachine()
        assertEquals(TunnelState.Disconnected, sm.state.value)

        sm.beginConnecting(VpnEngineType.WARP_WIREGUARD, ConnectionStage.ENROLLING, "Enrolling…")
        val connecting = sm.state.value as TunnelState.Connecting
        assertEquals(ConnectionStage.ENROLLING, connecting.stage)
        assertEquals(25, connecting.progressPercent)

        sm.markConnected(
            engine = VpnEngineType.WARP_WIREGUARD,
            endpointLabel = "162.159.192.1:2408",
            protocolLabel = "WARP WireGuard",
            latencyMs = 42,
            measuredDownloadKbps = 920,
            measuredUploadKbps = 410,
            isDeviceWideVpn = true
        )
        val connected = sm.state.value as TunnelState.Connected
        assertEquals(42, connected.metrics.latencyMs)
        assertEquals(920, connected.metrics.measuredDownloadKbps)
        assertEquals(410, connected.metrics.measuredUploadKbps)
        assertTrue(connected.isDeviceWideVpn)

        sm.updateMetrics(TunnelMetrics(uploadBytesPerSec = 1024, downloadBytesPerSec = 8192), exitIp = "104.28.1.2", colo = "FRA")
        val updated = sm.state.value as TunnelState.Connected
        assertEquals("104.28.1.2", updated.exitIp)
        assertEquals("FRA", updated.colo)

        sm.markReconnecting(VpnEngineType.WARP_WIREGUARD, 1, "Network changed")
        assertTrue(sm.state.value is TunnelState.Reconnecting)
        assertTrue(VpnStateMachine.reconnectBackoffMs(2) > VpnStateMachine.reconnectBackoffMs(1))

        sm.markError(VpnEngineType.WARP_WIREGUARD, "TIMEOUT", "Timeout", "Endpoint silent")
        assertTrue(sm.state.value is TunnelState.Error)

        sm.markDisconnecting()
        assertEquals(TunnelState.Disconnecting, sm.state.value)

        sm.markDisconnected()
        assertEquals(TunnelState.Disconnected, sm.state.value)
    }

    @Test
    fun torOutputParser_parsesBootstrapNoticesCircuitsAndBuildsGeoIpTorrc() {
        val ev = TorOutputParser.parseBootstrapLine(
            "Dec 26 08:00:12.000 [notice] Bootstrapped 85% (ap_conn_done): Connected to a relay to build circuits"
        )
        assertNotNull(ev)
        assertEquals(85, ev!!.percent)
        assertEquals("ap_conn_done", ev.tag)

        val circuits = TorOutputParser.parseCircuitStatus(
            listOf(
                "250+circuit-status=",
                "12 BUILT \$AAAA~GuardDE,\$BBBB~MiddleNL,\$CCCC~ExitSE BUILD_FLAGS=NEED_CAPACITY PURPOSE=GENERAL",
                "13 EXTENDED \$DDDD~GuardFR PURPOSE=HS_CLIENT_REND",
                ".",
                "250 OK"
            )
        )
        assertEquals(2, circuits.size)
        assertEquals("12", circuits[0].id)
        assertEquals("BUILT", circuits[0].status)
        assertEquals(listOf("GuardDE", "MiddleNL", "ExitSE"), circuits[0].pathHops)
        assertEquals("GENERAL", circuits[0].purpose)

        assertEquals("US", TorOutputParser.sanitizeExitCountry("us"))
        assertEquals("", TorOutputParser.sanitizeExitCountry("USA"))
        assertEquals("", TorOutputParser.sanitizeExitCountry("U1"))

        val withGeo = TorOutputParser.buildTorrc(
            dataDirPath = "/tmp/tor-data",
            socksPort = 9050,
            dnsPort = 5400,
            controlPort = 9051,
            cookieFilePath = "/tmp/tor-data/cookie",
            geoIpPath = "/tmp/tor-data/geoip",
            geoIp6Path = "/tmp/tor-data/geoip6",
            exitCountryCode = "DE"
        )
        assertTrue(withGeo.contains("GeoIPFile /tmp/tor-data/geoip"))
        assertTrue(withGeo.contains("ExitNodes {DE}"))
        assertTrue(withGeo.contains("StrictNodes 0"))

        // Without GeoIP file, ExitNodes must NOT be emitted
        val withoutGeo = TorOutputParser.buildTorrc(
            dataDirPath = "/tmp/tor-data",
            socksPort = 9050,
            dnsPort = 5400,
            controlPort = 9051,
            cookieFilePath = "/tmp/tor-data/cookie",
            geoIpPath = null,
            geoIp6Path = null,
            exitCountryCode = "DE"
        )
        assertTrue(!withoutGeo.contains("ExitNodes"))
    }

    @Test
    fun smartConnectMemoryPolicy_handlesWarmWinnersCooldownAndStaleness() {
        val now = 1_750_000_000_000L
        val key = SmartConnectMemoryPolicy.buildNetworkKey("wifi", "AS1234|myisp|wifi")
        assertTrue(key.startsWith("WIFI::"))

        val winner = SmartConnectMemoryPolicy.markSuccess(
            existing = null,
            networkKey = key,
            networkTransport = "wifi",
            ispDisplay = "MyISP",
            engine = VpnEngineType.AETHER_MASQUE,
            protocolId = "aether_masque_h2_frag",
            protocolLabel = "Aether MASQUE H2",
            transportLabel = "TCP/443",
            connectTimeMs = 1800,
            latencyMs = 95,
            downloadKbps = 800,
            uploadKbps = 300,
            stabilityScore = 88.0,
            qualityScore = 86.0,
            nowEpochMs = now
        )
        assertTrue(SmartConnectMemoryPolicy.isEligibleWarmWinner(winner, nowEpochMs = now + 60_000L))
        assertTrue(!SmartConnectMemoryPolicy.isCoolingDown(winner, nowEpochMs = now + 60_000L))

        // After 20 days, winner is stale and should trigger fresh discovery
        assertTrue(!SmartConnectMemoryPolicy.isEligibleWarmWinner(winner, nowEpochMs = now + 20L * 86_400_000L))

        // After a failure, cooldown activates and warm eligibility clears
        val failed = SmartConnectMemoryPolicy.markFailure(
            existing = winner,
            networkKey = key,
            networkTransport = "wifi",
            ispDisplay = "MyISP",
            engine = VpnEngineType.AETHER_MASQUE,
            protocolId = "aether_masque_h2_frag",
            protocolLabel = "Aether MASQUE H2",
            transportLabel = "TCP/443",
            nowEpochMs = now + 1000L
        )
        assertTrue(SmartConnectMemoryPolicy.isCoolingDown(failed, nowEpochMs = now + 60_000L))
        assertTrue(!SmartConnectMemoryPolicy.isEligibleWarmWinner(failed, nowEpochMs = now + 60_000L))
        assertTrue(!SmartConnectMemoryPolicy.isCoolingDown(failed, nowEpochMs = now + 20L * 60_000L))
    }

    @Test
    fun vpnStateMachine_logsAreTimestampedAndRedacted() {
        val sm = VpnStateMachine()
        sm.appendLog("Engine initialized — Authorization: Bearer super_secret_token_1234567890")
        assertEquals(1, sm.logs.value.size)
        val entry = sm.logs.value.first()
        assertTrue("Expected [HH:mm:ss] prefix, got: $entry", Regex("^\\[\\d{2}:\\d{2}:\\d{2}\\] ").containsMatchIn(entry))
        assertTrue("Secret token must be redacted, got: $entry", !entry.contains("super_secret_token_1234567890"))
    }

    @Test
    fun torOutputParser_supportsSocks5AndHttpUpstreamProxiesAndDnsLeakHardening() {
        val socks = TorOutputParser.parseUpstreamProxy("socks5://user1:pass1@198.51.100.5:1080")
        assertNotNull(socks)
        assertEquals("socks5", socks!!.scheme)
        assertEquals("198.51.100.5", socks.host)
        assertEquals(1080, socks.port)
        assertEquals("user1", socks.username)

        val http = TorOutputParser.parseUpstreamProxy("http://proxy.example.com:8080")
        assertNotNull(http)
        assertEquals("http", http!!.scheme)

        assertTrue(TorOutputParser.parseUpstreamProxy("ftp://bad:21") == null)
        assertTrue(TorOutputParser.parseUpstreamProxy("socks5://host:99999") == null)

        val torrcSocks = TorOutputParser.buildTorrc(
            dataDirPath = "/tmp/tor",
            socksPort = 9050,
            dnsPort = 5400,
            controlPort = 9051,
            cookieFilePath = "/tmp/tor/cookie",
            upstreamProxyUrl = "socks5://u:p@198.51.100.5:1080"
        )
        assertTrue(torrcSocks.contains("AutomapHostsOnResolve 1"))
        assertTrue(torrcSocks.contains("Socks5Proxy 198.51.100.5:1080"))
        assertTrue(torrcSocks.contains("Socks5ProxyUsername u"))
        assertTrue(torrcSocks.contains("Socks5ProxyPassword p"))

        val torrcHttp = TorOutputParser.buildTorrc(
            dataDirPath = "/tmp/tor",
            socksPort = 9050,
            dnsPort = 5400,
            controlPort = 9051,
            cookieFilePath = "/tmp/tor/cookie",
            upstreamProxyUrl = "http://proxy.example.com:8080"
        )
        assertTrue(torrcHttp.contains("HTTPSProxy proxy.example.com:8080"))
    }
}

