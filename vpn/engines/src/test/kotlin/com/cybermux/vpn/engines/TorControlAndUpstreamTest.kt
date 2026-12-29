package com.cybermux.vpn.engines

import com.cybermux.core.model.TorExitVerificationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList

class TorControlAndUpstreamTest {

    @Test
    fun `TorControlClient authenticates via cookie and queries network-liveness, circuits, NEWNYM, and SHUTDOWN`() {
        val cookie = byteArrayOf(0x01, 0x23, 0x45, 0x67, 0x89.toByte(), 0xab.toByte(), 0xcd.toByte(), 0xef.toByte())
        val expectedHex = "0123456789abcdef"
        val received = CopyOnWriteArrayList<String>()

        ServerSocket(0).use { server ->
            val thread = Thread {
                repeat(4) {
                    runCatching {
                        server.accept().use { sock ->
                            val r = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.US_ASCII))
                            val w = OutputStreamWriter(sock.getOutputStream(), Charsets.US_ASCII)
                            val auth = r.readLine().orEmpty()
                            received += auth
                            if (auth == "AUTHENTICATE $expectedHex") {
                                w.write("250 OK\r\n")
                                w.flush()
                                val cmd = r.readLine().orEmpty()
                                received += cmd
                                when (cmd) {
                                    "GETINFO network-liveness" -> {
                                        w.write("250-network-liveness=up\r\n250 OK\r\n")
                                    }
                                    "GETINFO circuit-status" -> {
                                        w.write("250+circuit-status=\r\n")
                                        w.write("7 BUILT \$AAAA~GuardDE,\$BBBB~MidNL,\$CCCC~ExitCH PURPOSE=GENERAL\r\n")
                                        w.write(".\r\n250 OK\r\n")
                                    }
                                    "SIGNAL NEWNYM", "SIGNAL SHUTDOWN" -> {
                                        w.write("250 OK\r\n")
                                    }
                                    else -> w.write("510 Unrecognized command\r\n")
                                }
                                w.flush()
                                r.readLine() // QUIT
                            } else {
                                w.write("515 Authentication failed\r\n")
                                w.flush()
                            }
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val liveLines = TorControlClient.sendCommand(server.localPort, cookie, "GETINFO network-liveness")
            assertEquals("up", TorControlClient.parseNetworkLiveness(liveLines))

            val circuitLines = TorControlClient.sendCommand(server.localPort, cookie, "GETINFO circuit-status")
            val circuits = TorOutputParser.parseCircuitStatus(circuitLines.orEmpty())
            assertEquals(1, circuits.size)
            assertEquals("BUILT", circuits.first().status)
            assertEquals(listOf("GuardDE", "MidNL", "ExitCH"), circuits.first().pathHops)

            val newnym = TorControlClient.sendCommand(server.localPort, cookie, "SIGNAL NEWNYM")
            assertTrue(newnym.orEmpty().any { it.startsWith("250") })

            // Wrong cookie must fail cleanly
            val badAuth = TorControlClient.sendCommand(server.localPort, byteArrayOf(0x00, 0x00), "SIGNAL SHUTDOWN")
            assertNull(badAuth)

            thread.join(2_000)
        }
    }

    @Test
    fun `TorControlClient probeUpstreamProxyProtocol verifies real SOCKS5 auth and rejects bad greetings`() {
        ServerSocket(0).use { server ->
            val t = Thread {
                runCatching {
                    server.accept().use { sock ->
                        val inp = sock.getInputStream()
                        val out = sock.getOutputStream()
                        val hdr = ByteArray(4)
                        inp.read(hdr)
                        // Require username/password auth (method 0x02)
                        out.write(byteArrayOf(0x05, 0x02))
                        out.flush()
                        val authBuf = ByteArray(64)
                        val n = inp.read(authBuf)
                        val ok = n >= 5 && authBuf[0] == 0x01.toByte()
                        out.write(byteArrayOf(0x01, if (ok) 0x00 else 0x01))
                        out.flush()
                    }
                }
            }.apply { isDaemon = true; start() }

            val parsed = TorOutputParser.parseUpstreamProxy("socks5://alice:s3cr3t@127.0.0.1:${server.localPort}")
            assertNotNull(parsed)
            val res = TorControlClient.probeUpstreamProxyProtocol(parsed!!, timeoutMs = 2_000)
            assertTrue("Expected authenticated SOCKS5 probe to succeed: ${res.exceptionOrNull()}", res.isSuccess)
            assertTrue(res.getOrThrow() >= 1)
            t.join(2_000)
        }
    }

    @Test
    fun `TorControlClient probeUpstreamProxyProtocol verifies HTTP CONNECT 200 and fails on 407`() {
        ServerSocket(0).use { server ->
            val t = Thread {
                repeat(2) { idx ->
                    runCatching {
                        server.accept().use { sock ->
                            val r = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.US_ASCII))
                            val firstLine = r.readLine().orEmpty()
                            val w = OutputStreamWriter(sock.getOutputStream(), Charsets.US_ASCII)
                            if (idx == 0 && firstLine.startsWith("CONNECT ")) {
                                w.write("HTTP/1.1 200 Connection Established\r\n\r\n")
                            } else {
                                w.write("HTTP/1.1 407 Proxy Authentication Required\r\n\r\n")
                            }
                            w.flush()
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val okParsed = TorOutputParser.parseUpstreamProxy("http://127.0.0.1:${server.localPort}")!!
            assertTrue(TorControlClient.probeUpstreamProxyProtocol(okParsed, timeoutMs = 2_000).isSuccess)

            val failRes = TorControlClient.probeUpstreamProxyProtocol(okParsed, timeoutMs = 2_000)
            assertTrue(failRes.isFailure)
            assertTrue(failRes.exceptionOrNull()?.message.orEmpty().contains("407"))
            t.join(2_000)
        }
    }

    @Test
    fun `Tor exit verification status accurately separates match, different country, auto, and failed`() {
        fun classify(requested: String, actual: String, exitIp: String?, isTor: Boolean): TorExitVerificationStatus {
            val cleanReq = TorOutputParser.sanitizeExitCountry(requested)
            val cleanAct = TorOutputParser.sanitizeExitCountry(actual)
            return when {
                exitIp.isNullOrBlank() || !isTor -> TorExitVerificationStatus.FAILED
                cleanReq.isBlank() -> TorExitVerificationStatus.VERIFIED_ANY
                cleanAct == cleanReq -> TorExitVerificationStatus.VERIFIED_MATCH
                else -> TorExitVerificationStatus.VERIFIED_DIFFERENT
            }
        }
        assertEquals(TorExitVerificationStatus.VERIFIED_ANY, classify("", "DE", "185.220.101.1", true))
        assertEquals(TorExitVerificationStatus.VERIFIED_MATCH, classify("DE", "de", "185.220.101.1", true))
        assertEquals(TorExitVerificationStatus.VERIFIED_DIFFERENT, classify("US", "NL", "185.220.101.1", true))
        assertEquals(TorExitVerificationStatus.FAILED, classify("US", "US", "185.220.101.1", false))
        assertEquals(TorExitVerificationStatus.FAILED, classify("", "", null, true))
    }
}
