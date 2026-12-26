package com.cybermux.vpn.engines

import com.cybermux.vpn.scanner.crypto.NoiseWireGuard
import com.cybermux.vpn.scanner.crypto.WgCrypto
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure-Kotlin userspace WireGuard Noise_IKpsk2 data plane bridging an Android VpnService TUN
 * stream directly to a protected UDP socket. Supports cryptographic handshake verification,
 * cookie replies, automatic 120s rekeying, 25s persistent keepalive, and live traffic counters.
 * Derived from MIT-licensed WarpScout core (see THIRD_PARTY_NOTICES.md).
 */
class DirectWarpDataPlane(
    private val socket: DatagramSocket,
    private val endpointHost: String,
    private val endpointPort: Int,
    private val localPrivateKeyBase64: String,
    private val peerPublicKeyBase64: String,
    private val tunInput: InputStream,
    private val tunOutput: OutputStream,
    private val mtu: Int = 1280,
    private val keepaliveSec: Int = 25,
    private val onHandshakeVerified: (latencyMs: Int) -> Unit = {},
    private val onLog: (String) -> Unit = {},
    private val onFatalError: (String) -> Unit = {}
) {
    private val stopped = AtomicBoolean(false)
    val bytesUp = AtomicLong(0L)
    val bytesDown = AtomicLong(0L)

    @Volatile
    var sessionStartedAtMs: Long = 0L
        private set

    @Volatile
    var lastFailureReason: String? = null
        private set

    private val lock = Any()
    private var session: NoiseWireGuard.Session? = null
    private var peerIndex: Int = 0
    private var localIndex: Int = 0
    private val handshakeInbox = LinkedBlockingQueue<ByteArray>(16)

    @Volatile
    private var lastOutboundMs: Long = 0L

    fun runBlocking(): Boolean {
        val localPriv = runCatching { WgCrypto.unBase64(localPrivateKeyBase64) }.getOrNull()
            ?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
            ?: return fail("Invalid local WireGuard PrivateKey.")
        val localPub = WgCrypto.publicOf(localPriv)
        val peerPub = runCatching { WgCrypto.unBase64(peerPublicKeyBase64) }.getOrNull()
            ?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
            ?: return fail("Invalid peer WireGuard PublicKey.")

        try {
            val addr = InetAddress.getByName(endpointHost)
            socket.soTimeout = 1500
            socket.connect(InetSocketAddress(addr, endpointPort))
        } catch (e: Exception) {
            return fail("Unable to bind UDP endpoint $endpointHost:$endpointPort (${e.message})")
        }

        val readerThread = Thread({ readerLoop() }, "cybermux-wg-rx").apply { isDaemon = true; start() }

        val handshakeLatency = negotiate(localPriv, localPub, peerPub)
        if (handshakeLatency < 0) {
            stop()
            readerThread.join(800)
            return false
        }

        onLog("WireGuard Noise_IKpsk2 handshake verified in ${handshakeLatency}ms")
        onHandshakeVerified(handshakeLatency)

        val timerThread = Thread({ timerLoop(localPriv, localPub, peerPub) }, "cybermux-wg-timer").apply {
            isDaemon = true
            start()
        }
        val senderThread = Thread({ tunToUdpLoop() }, "cybermux-wg-tx").apply { isDaemon = true; start() }

        readerThread.join()
        senderThread.join(1000)
        timerThread.interrupt()
        return true
    }

    fun stop() {
        if (stopped.compareAndSet(false, true)) {
            runCatching { socket.close() }
            runCatching { tunInput.close() }
            runCatching { tunOutput.close() }
        }
    }

    private fun negotiate(localPriv: ByteArray, localPub: ByteArray, peerPub: ByteArray): Int {
        val startedAt = System.currentTimeMillis()
        val outstanding = LinkedHashMap<Int, NoiseWireGuard.Initiation>()
        val maxAttempts = 5
        val spacingMs = 450L
        var sent = 0
        var nextSendAt = startedAt

        fun sendOne(cookie: ByteArray? = null) {
            val idx = WgCrypto.random.nextInt()
            val init = NoiseWireGuard.buildInitiation(localPriv, localPub, peerPub, idx, lastCookie = cookie)
            outstanding[idx] = init
            runCatching { socket.send(DatagramPacket(init.packet, init.packet.size)) }
            lastOutboundMs = System.currentTimeMillis()
            sent++
        }

        sendOne()
        nextSendAt = startedAt + spacingMs
        val deadline = startedAt + 5_000L

        while (!stopped.get() && System.currentTimeMillis() < deadline) {
            val now = System.currentTimeMillis()
            if (sent < maxAttempts && now >= nextSendAt) {
                sendOne()
                nextSendAt = now + spacingMs
            }
            val waitMs = minOf(deadline - now, (nextSendAt - now).coerceAtLeast(25L))
            val reply = try {
                handshakeInbox.poll(waitMs.coerceAtLeast(1L), TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                return -1
            } ?: continue

            val type = if (reply.size >= 4) WgCrypto.readLe32(reply, 0) else -1
            val ourIdx = when (type) {
                NoiseWireGuard.TYPE_RESPONSE -> if (reply.size >= 12) WgCrypto.readLe32(reply, 8) else -1
                NoiseWireGuard.TYPE_COOKIE -> if (reply.size >= 8) WgCrypto.readLe32(reply, 4) else -1
                else -> -1
            }
            val init = outstanding[ourIdx] ?: continue
            val parsed = NoiseWireGuard.consumeResponse(reply, init, peerPub)
            when (parsed.kind) {
                NoiseWireGuard.ResponseKind.HANDSHAKE_RESPONSE -> {
                    val s = parsed.session ?: continue
                    val pIdx = parsed.peerSenderIndex ?: continue
                    synchronized(lock) {
                        session = s
                        peerIndex = pIdx
                        localIndex = init.state.senderIndex
                        sessionStartedAtMs = System.currentTimeMillis()
                    }
                    handshakeInbox.clear()
                    sendKeepalive()
                    return (System.currentTimeMillis() - startedAt).toInt().coerceAtLeast(1)
                }
                NoiseWireGuard.ResponseKind.COOKIE_REPLY -> {
                    val cookie = parsed.cookie ?: continue
                    outstanding.clear()
                    sendOne(cookie)
                    nextSendAt = System.currentTimeMillis() + spacingMs
                }
                else -> continue
            }
        }
        if (lastFailureReason == null) {
            lastFailureReason = "Endpoint $endpointHost:$endpointPort did not respond to WireGuard handshake ($sent attempts)."
        }
        return -1
    }

    private fun readerLoop() {
        val buf = ByteArray(4096)
        val pkt = DatagramPacket(buf, buf.size)
        while (!stopped.get()) {
            try {
                pkt.length = buf.size
                socket.receive(pkt)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: PortUnreachableException) {
                if (!stopped.get()) {
                    lastFailureReason = "UDP port $endpointPort unreachable (ICMP port unreachable)."
                    onFatalError(lastFailureReason!!)
                }
                stopped.set(true)
                return
            } catch (_: Exception) {
                return
            }
            val len = pkt.length
            if (len < 4) continue
            val data = buf.copyOfRange(0, len)
            when (WgCrypto.readLe32(data, 0)) {
                NoiseWireGuard.TYPE_RESPONSE, NoiseWireGuard.TYPE_COOKIE -> handshakeInbox.offer(data)
                NoiseWireGuard.TYPE_TRANSPORT -> deliverTransport(data)
            }
        }
    }

    private fun deliverTransport(packet: ByteArray) {
        val plain = synchronized(lock) {
            val s = session ?: return
            val opened = NoiseWireGuard.openTransport(packet, localIndex, s) ?: return
            session = opened.second
            opened.first
        }
        if (plain.isEmpty()) return
        try {
            tunOutput.write(plain)
            tunOutput.flush()
            bytesDown.addAndGet(plain.size.toLong())
        } catch (_: Exception) {
            stop()
        }
    }

    private fun tunToUdpLoop() {
        val buf = ByteArray(mtu.coerceIn(576, 1480))
        var consecutiveErrors = 0
        while (!stopped.get()) {
            val n = try {
                tunInput.read(buf)
            } catch (_: Exception) {
                -1
            }
            if (n < 0) break
            if (n == 0) {
                runCatching { Thread.sleep(15) }
                continue
            }
            val transport = synchronized(lock) {
                val s = session ?: return@synchronized null
                val (built, next) = NoiseWireGuard.buildTransport(peerIndex, s, buf, n)
                session = next
                built
            } ?: continue
            try {
                socket.send(DatagramPacket(transport, transport.size))
                lastOutboundMs = System.currentTimeMillis()
                bytesUp.addAndGet(n.toLong())
                consecutiveErrors = 0
            } catch (e: Exception) {
                consecutiveErrors++
                if (consecutiveErrors >= 6 && !stopped.get()) {
                    onFatalError("Underlying network send error (${e.javaClass.simpleName})")
                    break
                }
            }
        }
        stop()
    }

    private fun timerLoop(localPriv: ByteArray, localPub: ByteArray, peerPub: ByteArray) {
        val rekeyAfterMs = 120_000L
        val keepaliveMs = (keepaliveSec.coerceAtLeast(10)) * 1_000L
        while (!stopped.get()) {
            try {
                Thread.sleep(5_000L)
            } catch (_: InterruptedException) {
                return
            }
            val now = System.currentTimeMillis()
            if (sessionStartedAtMs > 0 && now - sessionStartedAtMs >= rekeyAfterMs) {
                val rekeyLatency = negotiate(localPriv, localPub, peerPub)
                if (rekeyLatency >= 0) {
                    onLog("WireGuard session rekeyed (${rekeyLatency}ms)")
                } else if (now - sessionStartedAtMs >= 180_000L) {
                    onFatalError("WireGuard session expired and rekey failed.")
                    stop()
                    return
                }
            } else if (now - lastOutboundMs >= keepaliveMs) {
                sendKeepalive()
            }
        }
    }

    private fun sendKeepalive() {
        val pkt = synchronized(lock) {
            val s = session ?: return
            val (built, next) = NoiseWireGuard.buildTransport(peerIndex, s, ByteArray(0), 0)
            session = next
            built
        }
        runCatching {
            socket.send(DatagramPacket(pkt, pkt.size))
            lastOutboundMs = System.currentTimeMillis()
        }
    }

    private fun fail(reason: String): Boolean {
        lastFailureReason = reason
        onLog(reason)
        return false
    }
}
