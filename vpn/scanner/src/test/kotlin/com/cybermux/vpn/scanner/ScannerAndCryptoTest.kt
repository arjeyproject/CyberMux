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

        val payload = "CyberMux-WG-Payload".toByteArray()
        val (wirePkt, nextSender) = NoiseWireGuard.buildTransport(42, senderSession, payload)
        assertEquals(1L, nextSender.sendCounter)

        val opened = NoiseWireGuard.openTransport(wirePkt, 42, receiverSession)
        assertNotNull(opened)
        assertArrayEquals(payload, opened!!.first)
        assertEquals(0L, opened.second.receiveCounter)

        // Replay of same counter must be rejected
        assertNull(NoiseWireGuard.openTransport(wirePkt, 42, opened.second))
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
                val score = EndpointScorer.score(status, if (ok) lat else null, 4, if (ok) 0.0 else 100.0, true, ReputationGrade.GOOD, weights)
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
}
