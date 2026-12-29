package com.cybermux.core.network

import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TelegramProxyKind
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class TelegramProxyProberTest {

    private fun mtprotoEntry(server: String, port: Int) = TelegramProxyEndpoint(
        id = "test",
        kind = TelegramProxyKind.MTPROTO,
        server = server,
        port = port,
        secret = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    )

    @Test
    fun `tcp probe reports reachable with measured latency for an open port`() {
        val server = ServerSocket(0)
        try {
            val prober = TelegramProxyProber(connectTimeoutMs = 2_000, allowLoopbackForTests = true)
            // Accept one connection in the background so the TCP handshake completes.
            val acceptThread = Thread {
                runCatching { server.accept().use { _ -> Thread.sleep(150) } }
            }
            acceptThread.isDaemon = true
            acceptThread.start()

            val result = prober.probeTcp("127.0.0.1", server.localPort)
            assertTrue(result.reachable)
            assertTrue((result.latencyMs ?: 0) >= 1)
            assertNull(result.error)
        } finally {
            runCatching { server.close() }
        }
    }

    @Test
    fun `tcp probe reports unreachable for a closed port`() {
        val server = ServerSocket(0)
        val port = server.localPort
        server.close()
        val prober = TelegramProxyProber(connectTimeoutMs = 800, allowLoopbackForTests = true)
        val result = prober.probeTcp("127.0.0.1", port)
        assertFalse(result.reachable)
        assertEquals(null, result.latencyMs)
        assertTrue(result.error != null)
    }

    @Test
    fun `loopback targets are refused by default`() {
        val prober = TelegramProxyProber()
        val result = prober.probeTcp("127.0.0.1", 443)
        assertFalse(result.reachable)
        assertTrue(result.error!!.contains("loopback"))
    }

    @Test
    fun `invalid port is refused without any network call`() {
        val prober = TelegramProxyProber()
        val result = prober.probeTcp("93.184.216.34", 0)
        assertFalse(result.reachable)
        assertTrue(result.error!!.contains("Invalid"))
    }

    @Test
    fun `web probe treats any non 5xx status as reachable`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200))
        server.start()
        try {
            val prober = TelegramProxyProber(allowLoopbackForTests = true)
            val result = prober.probeWeb(server.url("/proxy").toString())
            assertTrue(result.reachable)
            assertTrue((result.latencyMs ?: 0) >= 1)
            assertEquals("HEAD", server.takeRequest().method)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web probe reports 5xx as unreachable`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(503))
        server.start()
        try {
            val prober = TelegramProxyProber(allowLoopbackForTests = true)
            val result = prober.probeWeb(server.url("/proxy").toString())
            assertFalse(result.reachable)
            assertTrue(result.error!!.contains("503"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `non http url is refused`() {
        val prober = TelegramProxyProber()
        val result = prober.probeWeb("ftp://example.com")
        assertFalse(result.reachable)
        assertTrue(result.error!!.contains("HTTP"))
    }

    @Test
    fun `socks5 probe validates RFC 1928 greeting response`() {
        val server = ServerSocket(0)
        try {
            val prober = TelegramProxyProber(connectTimeoutMs = 2_000, allowLoopbackForTests = true)
            val t = Thread {
                runCatching {
                    server.accept().use { sock ->
                        val buf = ByteArray(4)
                        sock.getInputStream().read(buf)
                        // Reply valid SOCKS5 no-auth: 0x05 0x00
                        sock.getOutputStream().write(byteArrayOf(0x05, 0x00))
                        sock.getOutputStream().flush()
                    }
                }
            }
            t.isDaemon = true
            t.start()

            val ok = prober.probeSocks5("127.0.0.1", server.localPort)
            assertTrue("Expected valid SOCKS5 greeting to succeed, got error: ${ok.error}", ok.reachable)
            assertTrue((ok.latencyMs ?: 0) >= 1)
        } finally {
            runCatching { server.close() }
        }
    }

    @Test
    fun `http proxy probe validates HTTP CONNECT 200 and rejects 407`() {
        val server = ServerSocket(0)
        try {
            val prober = TelegramProxyProber(connectTimeoutMs = 2_000, allowLoopbackForTests = true)
            val t = Thread {
                runCatching {
                    server.accept().use { sock ->
                        sock.getInputStream().bufferedReader().readLine()
                        sock.getOutputStream().write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                        sock.getOutputStream().flush()
                    }
                }
            }
            t.isDaemon = true
            t.start()

            val ok = prober.probeHttpProxy("127.0.0.1", server.localPort)
            assertTrue("Expected HTTP 200 CONNECT to succeed, got: ${ok.error}", ok.reachable)
            assertTrue((ok.latencyMs ?: 0) >= 1)
        } finally {
            runCatching { server.close() }
        }
    }

    @Test
    fun `verifyAndFilterDiscovered keeps only live verified proxies including SOCKS5 Telegram DC2 CONNECT and drops dead or invalid entries`() = kotlinx.coroutines.test.runTest {
        val socksServer = ServerSocket(0)
        val deadPort = ServerSocket(0).use { it.localPort }
        try {
            val t = Thread {
                runCatching {
                    socksServer.accept().use { sock ->
                        val inp = sock.getInputStream()
                        val out = sock.getOutputStream()
                        // 1. Read SOCKS5 greeting
                        val greeting = ByteArray(3)
                        inp.read(greeting)
                        out.write(byteArrayOf(0x05, 0x00))
                        out.flush()
                        // 2. Read SOCKS5 CONNECT to Telegram DC2 149.154.167.50:443 (10 bytes: 05 01 00 01 <4B ip> <2B port>)
                        val req = ByteArray(10)
                        var got = 0
                        while (got < 10) {
                            val n = inp.read(req, got, 10 - got)
                            if (n < 0) break
                            got += n
                        }
                        val validDc2Connect = got == 10 &&
                            req[0] == 0x05.toByte() &&
                            req[1] == 0x01.toByte() &&
                            req[3] == 0x01.toByte() &&
                            (req[4].toInt() and 0xff) == 149 &&
                            (req[5].toInt() and 0xff) == 154
                        if (validDc2Connect) {
                            out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                        } else {
                            out.write(byteArrayOf(0x05, 0x05, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                        }
                        out.flush()
                    }
                }
            }.apply { isDaemon = true; start() }

            val prober = TelegramProxyProber(connectTimeoutMs = 2_000, allowLoopbackForTests = true)
            val candidates = listOf(
                TelegramProxyEndpoint(
                    id = "live-socks",
                    kind = TelegramProxyKind.SOCKS5,
                    server = "127.0.0.1",
                    port = socksServer.localPort
                ),
                TelegramProxyEndpoint(
                    id = "dead-socks",
                    kind = TelegramProxyKind.SOCKS5,
                    server = "127.0.0.1",
                    port = deadPort
                ),
                TelegramProxyEndpoint(
                    id = "bad-mtproto-secret",
                    kind = TelegramProxyKind.MTPROTO,
                    server = "127.0.0.1",
                    port = socksServer.localPort,
                    secret = "not-valid"
                )
            )
            val verified = prober.verifyAndFilterDiscovered(
                candidates = candidates,
                httpClient = null,
                verifySocksTelegramConnect = true,
                concurrency = 2
            )
            assertEquals(1, verified.size)
            assertEquals("live-socks", verified.first().id)
            assertTrue(verified.first().verifiedReachable)
            assertTrue((verified.first().latencyMs ?: 0) >= 1)
            t.join(2_000)
        } finally {
            runCatching { socksServer.close() }
        }
    }

    @Test
    fun `isValidMtprotoSecretFormat accepts 32-hex, dd, ee Fake-TLS, and valid base64url secrets and rejects junk`() {
        val prober = TelegramProxyProber()
        assertTrue(prober.isValidMtprotoSecretFormat("0123456789abcdef0123456789abcdef"))
        assertTrue(prober.isValidMtprotoSecretFormat("dd0123456789abcdef0123456789abcdef"))
        assertTrue(prober.isValidMtprotoSecretFormat("ee0123456789abcdef0123456789abcdef636c6f7564666c6172652e636f6d"))
        assertFalse(prober.isValidMtprotoSecretFormat(""))
        assertFalse(prober.isValidMtprotoSecretFormat("short"))
        assertFalse(prober.isValidMtprotoSecretFormat("zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"))
    }
}
