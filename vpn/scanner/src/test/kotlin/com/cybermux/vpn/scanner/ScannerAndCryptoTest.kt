package com.cybermux.vpn.scanner

import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.ReputationGrade
import com.cybermux.core.model.ScannedEndpoint
import com.cybermux.core.model.ScoreWeights
import com.cybermux.vpn.scanner.crypto.Blake2s
import com.cybermux.vpn.scanner.crypto.NoiseWireGuard
import com.cybermux.vpn.scanner.crypto.WgCrypto
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannerAndCryptoTest {

    @Test
    fun blake2s_matchesRfc7693EmptyAndAbcVectors() {
        val emptyHex = Blake2s.hash(ByteArray(0)).joinToString("") { "%02x".format(it) }
        assertEquals("69217a3079908094e11121d042354a7c1f55b6482ca1a51e1b250dfd1ed0eef9", emptyHex)

        val abcHex = Blake2s.hash("abc".toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals("508c5e8c327c14e2e1a72ba34eeb452f37458b209ed63a294d999b4c86675982", abcHex)
    }

    @Test
    fun noiseWireGuard_buildsValid148ByteInitiationAndTransportRoundTrip() {
        val client = WgCrypto.generateKeyPair()
        val server = WgCrypto.generateKeyPair()
        val init = NoiseWireGuard.buildInitiation(
            localStaticPrivate = client.privateKey,
            localStaticPublic = client.publicKey,
            remoteStaticPublic = server.publicKey,
            senderIndex = 0x12345678
        )
        assertEquals(NoiseWireGuard.INITIATION_LEN, init.packet.size)
        assertEquals(NoiseWireGuard.TYPE_INITIATION, WgCrypto.readLe32(init.packet, 0))
        assertEquals(0x12345678, WgCrypto.readLe32(init.packet, 4))

        // Transport packet seal + open + replay protection
        val sendKey = Blake2s.hash("send-key".toByteArray())
        val recvKey = Blake2s.hash("recv-key".toByteArray())
        val senderSession = NoiseWireGuard.Session(receiveKey = recvKey, sendKey = sendKey)
        val receiverSession = NoiseWireGuard.Session(receiveKey = sendKey, sendKey = recvKey)

        // Build realistic 20-byte IPv4 header packet so RFC 5.4.6 16-byte padding (32B on wire) trims cleanly to 20B
        val ipv4Payload = ByteArray(20).also {
            it[0] = 0x45.toByte()
            it[2] = 0x00
            it[3] = 20
            it[12] = 10; it[15] = 1
        }
        val (wirePkt, nextSender) = NoiseWireGuard.buildTransport(42, senderSession, ipv4Payload)
        assertEquals(1L, nextSender.sendCounter)
        // 32B WireGuard header+MAC + 32B (20B padded to 16B multiple) = 64B
        assertEquals(64, wirePkt.size)

        val opened = NoiseWireGuard.openTransport(wirePkt, 42, receiverSession)
        assertNotNull(opened)
        assertArrayEquals(ipv4Payload, opened!!.first)
        assertEquals(0L, opened.second.receiveCounter)

        // Keepalive 0-byte transport packet stays 32B
        val (keepalivePkt, senderAfterKa) = NoiseWireGuard.buildTransport(42, nextSender, ByteArray(0))
        assertEquals(32, keepalivePkt.size)

        // Replay of same counter must be rejected
        assertNull(NoiseWireGuard.openTransport(wirePkt, 42, opened.second))

        // Out-of-order UDP delivery (packet #2 arrives before packet #1) MUST succeed within 2048-bit window
        val pkt1Payload = ByteArray(20).also { it[0] = 0x45.toByte(); it[3] = 20; it[19] = 1 }
        val pkt2Payload = ByteArray(20).also { it[0] = 0x45.toByte(); it[3] = 20; it[19] = 2 }
        val (pkt1, senderAfter1) = NoiseWireGuard.buildTransport(42, senderAfterKa, pkt1Payload)
        val (pkt2, _) = NoiseWireGuard.buildTransport(42, senderAfter1, pkt2Payload)
        val opened2 = NoiseWireGuard.openTransport(pkt2, 42, opened.second)
        assertNotNull("Expected packet #2 to be accepted", opened2)
        val opened1 = NoiseWireGuard.openTransport(pkt1, 42, opened2!!.second)
        assertNotNull("Expected delayed out-of-order packet #1 to be accepted", opened1)
        assertArrayEquals(pkt1Payload, opened1!!.first)
        // Replaying packet #1 again MUST now be rejected
        assertNull(NoiseWireGuard.openTransport(pkt1, 42, opened1.second))
    }

    @Test
    fun noiseWireGuard_tai64nIsMonotonicBigEndianAndReservedBytesPreserved() {
        val t1 = NoiseWireGuard.tai64n()
        val t2 = NoiseWireGuard.tai64n()
        assertEquals(12, t1.size)
        assertEquals(12, t2.size)
        // First byte of 0x400000000000000A + epochSec in big-endian must be 0x40
        assertEquals(0x40.toByte(), t1[0])
        val cmp = t1.zip(t2).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> (a.toInt() and 0xFF) - (b.toInt() and 0xFF) } ?: 0
        assertTrue("Expected strictly monotonic TAI64N timestamps", cmp < 0)

        // WARP 3-byte client_id reserved header bytes
        val client = WgCrypto.generateKeyPair()
        val server = WgCrypto.generateKeyPair()
        val reserved = byteArrayOf(0x11, 0x22, 0x33)
        val init = NoiseWireGuard.buildInitiation(
            localStaticPrivate = client.privateKey,
            localStaticPublic = client.publicKey,
            remoteStaticPublic = server.publicKey,
            senderIndex = 7,
            reserved = reserved
        )
        assertEquals(1, NoiseWireGuard.messageType(init.packet))
        assertEquals(0x11.toByte(), init.packet[1])
        assertEquals(0x22.toByte(), init.packet[2])
        assertEquals(0x33.toByte(), init.packet[3])

        // IPv4 & IPv6 padding trimming
        val paddedIpv4 = ByteArray(32).apply {
            this[0] = 0x45.toByte() // IPv4
            this[2] = 0x00
            this[3] = 20 // total length = 20
        }
        assertEquals(20, NoiseWireGuard.trimIpPacketPadding(paddedIpv4).size)

        val paddedIpv6 = ByteArray(64).apply {
            this[0] = 0x60.toByte() // IPv6
            this[4] = 0x00
            this[5] = 8 // payload length = 8 -> total = 48
        }
        assertEquals(48, NoiseWireGuard.trimIpPacketPadding(paddedIpv6).size)

        assertTrue(WarpEndpointPool.isKnownCloudflareWarpIp("162.159.192.1"))
        assertTrue(WarpEndpointPool.isKnownCloudflareWarpIp("188.114.99.224"))
        assertTrue(!WarpEndpointPool.isKnownCloudflareWarpIp("198.51.100.10"))
    }

    @Test
    fun warpEndpointPool_stratifiedSamplingCoversMultiplePrefixesPortsAndFull24Octets() {
        val pool = WarpEndpointPool.generateStratified(
            count = 80,
            seed = 42L,
            preferredPrefixes = listOf("188.114.99")
        )
        assertEquals(80, pool.size)
        val distinctPrefixes = pool.map { it.ip.substringBeforeLast('.') }.toSet()
        val distinctPorts = pool.map { it.port }.toSet()
        val maxOctet = pool.maxOf { it.ip.substringAfterLast('.').toInt() }
        assertTrue("Expected stratified pool to cover >= 6 prefixes", distinctPrefixes.size >= 6)
        assertTrue("Expected stratified pool to cover >= 10 ports", distinctPorts.size >= 10)
        assertTrue("Expected pool to sample beyond octet 1..10 (found max $maxOctet)", maxOctet > 32)
        assertTrue("Expected preferred prefix to appear early", pool.take(15).any { it.ip.startsWith("188.114.99.") })
    }

    @Test
    fun warpEndpointPool_generatesValidIpv6CandidatesAndFormatsBracketedAddresses() {
        val v6Pool = WarpEndpointPool.generateForMode(
            mode = com.cybermux.core.model.EndpointScanMode.IPV6_WARP,
            count = 16,
            seed = 7L
        )
        assertEquals(16, v6Pool.size)
        assertTrue(v6Pool.all { it.ip.startsWith("2606:4700:d") && it.protocol == "WARP-WG-v6" })
        assertEquals("[2606:4700:d0::a29f:c001]:2408", WarpEndpointPool.formatHostPort("2606:4700:d0::a29f:c001", 2408))
        assertEquals("162.159.192.1:2408", WarpEndpointPool.formatHostPort("162.159.192.1", 2408))
    }

    @Test
    fun endpointScorer_ranksVerifiedFastCurrentIspAboveSlowOrForeignOrUnavailable() {
        val fastLocal = EndpointScorer.score(
            status = EndpointStatus.VERIFIED,
            medianLatencyMs = 45,
            jitterMs = 5,
            packetLossPercent = 0.0,
            ispMatchesCurrent = true,
            reputationGrade = ReputationGrade.GOOD
        )
        val slowLocal = EndpointScorer.score(
            status = EndpointStatus.VERIFIED,
            medianLatencyMs = 260,
            jitterMs = 35,
            packetLossPercent = 15.0,
            ispMatchesCurrent = true,
            reputationGrade = ReputationGrade.GOOD
        )
        val fastOtherIsp = EndpointScorer.score(
            status = EndpointStatus.VERIFIED,
            medianLatencyMs = 45,
            jitterMs = 5,
            packetLossPercent = 0.0,
            ispMatchesCurrent = false,
            reputationGrade = ReputationGrade.GOOD
        )
        val unavailable = EndpointScorer.score(
            status = EndpointStatus.UNAVAILABLE,
            medianLatencyMs = null,
            jitterMs = null,
            packetLossPercent = 100.0,
            ispMatchesCurrent = true,
            reputationGrade = ReputationGrade.UNKNOWN
        )

        assertTrue(fastLocal > fastOtherIsp)
        assertTrue(fastLocal > slowLocal)
        assertEquals(0.0, unavailable, 0.001)
    }

    @Test
    fun cleanEndpointScanner_emitsProgressAndRanksResultsByScore() = runTest {
        val fakeProber = object : EndpointProber {
            override suspend fun probe(
                candidate: EndpointCandidate,
                ispFingerprint: String,
                localPrivateKey: ByteArray,
                localPublicKey: ByteArray,
                peerPublicKey: ByteArray,
                weights: ScoreWeights
            ): ScannedEndpoint {
                val ok = candidate.port == 2408
                val lat = if (candidate.ip.endsWith(".1")) 38 else 140
                val status = if (ok) EndpointStatus.VERIFIED else EndpointStatus.UNAVAILABLE
                val score = EndpointScorer.score(
                    status = status,
                    medianLatencyMs = if (ok) lat else null,
                    jitterMs = 4,
                    packetLossPercent = if (ok) 0.0 else 100.0,
                    ispMatchesCurrent = true,
                    reputationGrade = ReputationGrade.GOOD,
                    weights = weights
                )
                return ScannedEndpoint(
                    id = candidate.id,
                    ip = candidate.ip,
                    port = candidate.port,
                    status = status,
                    latencyMs = if (ok) lat else null,
                    medianLatencyMs = if (ok) lat else null,
                    packetLossPercent = if (ok) 0.0 else 100.0,
                    qualityScore = score,
                    ispFingerprint = ispFingerprint
                )
            }
        }
        val scanner = CleanEndpointScanner(prober = fakeProber, concurrency = 4)
        val candidates = listOf(
            EndpointCandidate("162.159.192.2", 500),
            EndpointCandidate("162.159.192.5", 2408),
            EndpointCandidate("162.159.192.1", 2408)
        )
        val events = scanner.scan(candidates, ispFingerprint = "AS44244|irancell|cellular").toList()
        val completed = events.filterIsInstance<ScanEvent.Completed>().single()
        assertEquals("AS44244|irancell|cellular", completed.ispFingerprint)
        assertEquals("162.159.192.1", completed.results.first().ip)
        assertEquals(EndpointStatus.VERIFIED, completed.results.first().status)
        assertEquals(EndpointStatus.UNAVAILABLE, completed.results.last().status)
    }

    @Test
    fun multiFactorScanner_generatesEdgeTlsCandidatesScoresThroughputAndBuildsBadges() {
        val edgeOnly = WarpEndpointPool.generateForMode(
            mode = com.cybermux.core.model.EndpointScanMode.CLOUDFLARE_EDGE_TLS,
            count = 20,
            seed = 7L
        )
        assertEquals(20, edgeOnly.size)
        assertTrue(edgeOnly.all { it.port == 443 && it.protocol == "CF-Edge-TLS" })
        assertTrue(WarpEndpointPool.isKnownCloudflareEdgeIp("104.16.132.229"))

        val combined = WarpEndpointPool.generateForMode(
            mode = com.cybermux.core.model.EndpointScanMode.COMBINED,
            count = 30,
            seed = 7L
        )
        assertEquals(30, combined.size)
        assertTrue(combined.any { it.protocol == "WARP-WG" })
        assertTrue(combined.any { it.protocol == "CF-Edge-TLS" })

        val highThroughput = EndpointScorer.score(
            status = EndpointStatus.VERIFIED,
            medianLatencyMs = 80,
            jitterMs = 8,
            packetLossPercent = 0.0,
            ispMatchesCurrent = true,
            reputationGrade = ReputationGrade.GOOD,
            downloadKbps = 1200
        )
        val lowThroughput = EndpointScorer.score(
            status = EndpointStatus.VERIFIED,
            medianLatencyMs = 80,
            jitterMs = 8,
            packetLossPercent = 0.0,
            ispMatchesCurrent = true,
            reputationGrade = ReputationGrade.GOOD,
            downloadKbps = 60
        )
        assertTrue(highThroughput > lowThroughput)

        val badges = EndpointScorer.buildBadges(
            status = EndpointStatus.VERIFIED,
            latencyMs = 65,
            jitterMs = 10,
            packetLossPercent = 0.0,
            downloadKbps = 900,
            reputationGrade = ReputationGrade.GOOD,
            protocol = "CF-Edge-TLS"
        )
        assertTrue(badges.contains("Low Latency"))
        assertTrue(badges.contains("Fast"))
        assertTrue(badges.contains("Stable"))
        assertTrue(badges.contains("CF Edge TLS"))
    }
}
