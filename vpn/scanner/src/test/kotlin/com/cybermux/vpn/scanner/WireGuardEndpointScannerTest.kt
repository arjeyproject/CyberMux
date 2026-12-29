package com.cybermux.vpn.scanner

import com.cybermux.core.model.EndpointVerificationStage
import com.cybermux.core.model.ScanResultCategory
import com.cybermux.vpn.scanner.crypto.Blake2s
import com.cybermux.vpn.scanner.crypto.NoiseWireGuard
import com.cybermux.vpn.scanner.crypto.WgCrypto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class WireGuardEndpointScannerTest {

    private val construction = "Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s".toByteArray()
    private val identifier = "WireGuard v1 zx2c4 Jason@zx2c4.com".toByteArray()
    private val labelMac1 = "mac1----".toByteArray()

    /**
     * Genuine cryptographic Noise_IKpsk2 responder for loopback WireGuard verification tests.
     * Validates MAC1, decrypts initiator static public key, checks optional reserved bytes,
     * mixes optional PresharedKey, and constructs a valid 92-byte TYPE_RESPONSE packet.
     */
    private fun buildAuthenticResponse(
        initiation: ByteArray,
        responderStaticPriv: ByteArray,
        responderStaticPub: ByteArray,
        expectedInitiatorPub: ByteArray,
        presharedKey: ByteArray? = null,
        expectedReserved: ByteArray? = null
    ): ByteArray? {
        if (initiation.size != NoiseWireGuard.INITIATION_LEN || initiation[0] != NoiseWireGuard.TYPE_INITIATION.toByte()) {
            return null
        }
        if (expectedReserved != null && expectedReserved.size == 3) {
            if (initiation[1] != expectedReserved[0] || initiation[2] != expectedReserved[1] || initiation[3] != expectedReserved[2]) {
                return null
            }
        }
        val expectedMac1 = Blake2s.mac(Blake2s.hash(labelMac1 + responderStaticPub), initiation.copyOfRange(0, 116))
        if (!expectedMac1.contentEquals(initiation.copyOfRange(116, 132))) return null

        val initSenderIdx = WgCrypto.readLe32(initiation, 4)
        val initEphPub = initiation.copyOfRange(8, 40)
        val encStatic = initiation.copyOfRange(40, 88)
        val encTs = initiation.copyOfRange(88, 116)

        var ck = Blake2s.hash(construction)
        var h = Blake2s.hash(ck + identifier)
        h = Blake2s.hash(h + responderStaticPub)
        h = Blake2s.hash(h + initEphPub)

        var temp = Blake2s.hmac(ck, initEphPub)
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        temp = Blake2s.hmac(ck, WgCrypto.dh(responderStaticPriv, initEphPub))
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        var key = Blake2s.hmac(temp, ck + byteArrayOf(0x02))

        val zeroNonce = ByteArray(12)
        val initStaticPub = WgCrypto.chacha20Poly1305Open(key, zeroNonce, encStatic, h) ?: return null
        if (!initStaticPub.contentEquals(expectedInitiatorPub)) return null
        h = Blake2s.hash(h + encStatic)

        temp = Blake2s.hmac(ck, WgCrypto.dh(responderStaticPriv, initStaticPub))
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        key = Blake2s.hmac(temp, ck + byteArrayOf(0x02))
        WgCrypto.chacha20Poly1305Open(key, zeroNonce, encTs, h) ?: return null
        h = Blake2s.hash(h + encTs)

        // Build Noise_IKpsk2 response (type 2, 92 bytes)
        val respEphPriv = ByteArray(32).also { WgCrypto.random.nextBytes(it) }
        val respEphPub = WgCrypto.publicOf(respEphPriv)
        val psk = presharedKey?.takeIf { it.size == 32 } ?: ByteArray(32)

        h = Blake2s.hash(h + respEphPub)
        temp = Blake2s.hmac(ck, respEphPub)
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        temp = Blake2s.hmac(ck, WgCrypto.dh(respEphPriv, initEphPub))
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        temp = Blake2s.hmac(ck, WgCrypto.dh(respEphPriv, initStaticPub))
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        temp = Blake2s.hmac(ck, psk)
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        val temp2 = Blake2s.hmac(temp, ck + byteArrayOf(0x02))
        key = Blake2s.hmac(temp, temp2 + byteArrayOf(0x03))
        h = Blake2s.hash(h + temp2)

        val encryptedNothing = WgCrypto.chacha20Poly1305Seal(key, zeroNonce, ByteArray(0), h)
        val out = ByteArray(NoiseWireGuard.RESPONSE_LEN)
        out[0] = NoiseWireGuard.TYPE_RESPONSE.toByte()
        WgCrypto.le32(0x11223344).copyInto(out, 4)
        WgCrypto.le32(initSenderIdx).copyInto(out, 8)
        respEphPub.copyInto(out, 12)
        encryptedNothing.copyInto(out, 44)
        val mac1 = Blake2s.mac(Blake2s.hash(labelMac1 + initStaticPub), out.copyOfRange(0, 60))
        mac1.copyInto(out, 60)
        return out
    }

    @Test
    fun `scanner verifies real Noise_IKpsk2 responder with PSK and reserved bytes and rejects closed or wrong-key ports`() = runTest {
        val (clientPriv, clientPub) = WgCrypto.generateKeyPair()
        val (serverPriv, serverPub) = WgCrypto.generateKeyPair()
        val psk = ByteArray(32).also { WgCrypto.random.nextBytes(it) }
        val reserved = byteArrayOf(0x0A, 0x14, 0x1E)

        val goodServer = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val wrongKeyServer = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val deadPort = DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { it.localPort }

        try {
            val goodThread = Thread {
                val buf = ByteArray(512)
                repeat(4) {
                    runCatching {
                        val rx = DatagramPacket(buf, buf.size)
                        goodServer.soTimeout = 3_000
                        goodServer.receive(rx)
                        val resp = buildAuthenticResponse(
                            initiation = buf.copyOfRange(0, rx.length),
                            responderStaticPriv = serverPriv,
                            responderStaticPub = serverPub,
                            expectedInitiatorPub = clientPub,
                            presharedKey = psk,
                            expectedReserved = reserved
                        )
                        if (resp != null) {
                            goodServer.send(DatagramPacket(resp, resp.size, rx.address, rx.port))
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val wrongThread = Thread {
                val buf = ByteArray(512)
                runCatching {
                    val rx = DatagramPacket(buf, buf.size)
                    wrongKeyServer.soTimeout = 2_000
                    wrongKeyServer.receive(rx)
                    // Send random non-WireGuard garbage
                    val junk = ByteArray(92) { 0x42 }
                    wrongKeyServer.send(DatagramPacket(junk, junk.size, rx.address, rx.port))
                }
            }.apply { isDaemon = true; start() }

            val scanner = WireGuardEndpointScanner(probesPerEndpoint = 2, timeoutMs = 800, concurrency = 3)
            val report = scanner.scanProfileEndpoints(
                profileId = "wg-1",
                profileName = "Office WG",
                networkKey = "WIFI::TEST",
                localPrivateKeyBase64 = WgCrypto.base64(clientPriv),
                peerPublicKeyBase64 = WgCrypto.base64(serverPub),
                presharedKeyBase64 = WgCrypto.base64(psk),
                reservedBytes = reserved.map { it.toInt() and 0xff },
                primaryEndpointHost = "127.0.0.1",
                primaryEndpointPort = deadPort,
                alternateEndpoints = listOf(
                    "127.0.0.1" to wrongKeyServer.localPort,
                    "127.0.0.1" to goodServer.localPort
                ),
                includeIpv6 = false
            )

            assertEquals(3, report.results.size)
            assertNotNull(report.bestVerified)
            val best = report.bestVerified!!
            assertEquals(goodServer.localPort, best.port)
            assertTrue(best.handshakeVerified)
            assertEquals(EndpointVerificationStage.AUTHENTICATED, best.verificationStage)
            assertEquals(ScanResultCategory.WIREGUARD_SERVER_ENDPOINT, best.category)
            assertTrue((best.medianLatencyMs ?: 0) >= 1)

            val wrongRes = report.results.first { it.port == wrongKeyServer.localPort }
            assertFalse(wrongRes.handshakeVerified)
            assertEquals(EndpointVerificationStage.DISCOVERED, wrongRes.verificationStage)

            val deadRes = report.results.first { it.port == deadPort }
            assertFalse(deadRes.handshakeVerified)
            assertEquals(EndpointVerificationStage.DISCOVERED, deadRes.verificationStage)

            // Safe substitution preserves keys & refuses unverified endpoint
            val originalConf = """
                [Interface]
                PrivateKey = ${WgCrypto.base64(clientPriv)}
                Address = 10.66.66.2/32
                DNS = 1.1.1.1
                MTU = 1280

                [Peer]
                PublicKey = ${WgCrypto.base64(serverPub)}
                PresharedKey = ${WgCrypto.base64(psk)}
                AllowedIPs = 0.0.0.0/0, ::/0
                Endpoint = 127.0.0.1:$deadPort
            """.trimIndent()

            val rejected = WireGuardEndpointScanner.replaceVerifiedEndpoint(originalConf, wrongRes)
            assertTrue("Unverified endpoint must be refused", rejected.isFailure)

            val updated = WireGuardEndpointScanner.replaceVerifiedEndpoint(originalConf, best).getOrThrow()
            assertTrue(updated.contains("Endpoint = 127.0.0.1:${goodServer.localPort}"))
            assertTrue(updated.contains("PrivateKey = ${WgCrypto.base64(clientPriv)}"))
            assertTrue(updated.contains("PresharedKey = ${WgCrypto.base64(psk)}"))
            assertTrue(updated.contains("AllowedIPs = 0.0.0.0/0, ::/0"))

            goodThread.join(1_500)
            wrongThread.join(1_500)
        } finally {
            runCatching { goodServer.close() }
            runCatching { wrongKeyServer.close() }
        }
    }

    @Test
    fun `parseAlternateEndpoints handles IPv4, host-port, bracketed IPv6, and bare IPv6`() {
        val parsed = WireGuardEndpointScanner.parseAlternateEndpoints(
            "198.51.100.1:51820, vpn.example.com, [2001:db8::1]:2408\n2001:db8::2",
            defaultPort = 51820
        )
        assertEquals(
            listOf(
                "198.51.100.1" to 51820,
                "vpn.example.com" to 51820,
                "2001:db8::1" to 2408,
                "2001:db8::2" to 51820
            ),
            parsed
        )
    }
}
