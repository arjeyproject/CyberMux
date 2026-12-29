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
 * stream directly to a protected UDP socket.
 *
 * Repaired architecture:
 * - Accepts pre-resolved [resolvedEndpoint] so hostname endpoints never deadlock inside TUN.
 * - Supports standard WireGuard PresharedKey and Cloudflare WARP 3-byte client_id reserved bytes.
 * - Uses RFC 6479 2048-bit replay window + IP packet unpadding via [NoiseWireGuard.openTransport].
 * - Non-blocking [startAndAwaitHandshake] enables end-to-end tunnel connectivity verification
 *   before CyberMux reports Connected.
 * - Active TX-without-RX stall detector triggers rekey and clean failover if the path breaks silently.
 */
class DirectWarpDataPlane(
    private val socket: DatagramSocket,
    private val endpointHost: String,
    private val resolvedEndpoint: InetAddress,
    private val endpointPort: Int,
    private val localPrivateKeyBase64: String,
    private val peerPublicKeyBase64: String,
    private val tunInput: InputStream,
    private val tunOutput: OutputStream,
    private val mtu: Int = 1280,
    private val keepaliveSec: Int = 25,
    private val presharedKeyBase64: String? = null,
    private val reservedBytes: ByteArray? = null,
    private val amneziaJc: Int = 0,
    private val amneziaJmin: Int = 20,
    private val amneziaJmax: Int = 80,
    private val handshakeTimeoutMs: Long = 7_500L,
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
    var lastInboundMs: Long = 0L
        private set

    @Volatile
    var lastFailureReason: String? = null
        private set

    private val lock = Any()
    private var session: NoiseWireGuard.Session? = null
    private var peerIndex: Int = 0
    private var localIndex: Int = 0
    private var presharedKeyBytes: ByteArray? = null
    private val handshakeInbox = LinkedBlockingQueue<ByteArray>(16)

    @Volatile
    private var lastOutboundMs: Long = 0L

    private var readerThread: Thread? = null
    private var senderThread: Thread? = null
    private var timerThread: Thread? = null

    fun isAlive(): Boolean = !stopped.get() && readerThread?.isAlive == true

    /**
     * Connects the protected UDP socket, negotiates the Noise_IKpsk2 handshake (with optional
     * AmneziaWG WARP Pro junk packets), starts RX/TX/Timer worker threads, and returns the
     * verified handshake latency in ms (or -1 on failure).
     */
    fun startAndAwaitHandshake(): Int {
        val localPriv = runCatching { WgCrypto.unBase64(localPrivateKeyBase64) }.getOrNull()
            ?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
            ?: return failInt("Invalid local WireGuard PrivateKey.")
        val localPub = WgCrypto.publicOf(localPriv)
        val peerPub = runCatching { WgCrypto.unBase64(peerPublicKeyBase64) }.getOrNull()
            ?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
            ?: return failInt("Invalid peer WireGuard PublicKey.")
        presharedKeyBytes = presharedKeyBase64?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { WgCrypto.unBase64(raw) }.getOrNull()?.takeIf { it.size == NoiseWireGuard.KEY_LEN }
        }

        try {
            socket.soTimeout = 1500
            runCatching { socket.sendBufferSize = 512 * 1024 }
            runCatching { socket.receiveBufferSize = 512 * 1024 }
            socket.connect(InetSocketAddress(resolvedEndpoint, endpointPort))
        } catch (e: Exception) {
            return failInt("Unable to connect UDP socket to $endpointHost:$endpointPort (${e.message})")
        }

        val rx = Thread({ readerLoop() }, "cybermux-wg-rx").apply { isDaemon = true; start() }
        readerThread = rx

        val handshakeLatency = negotiate(localPriv, localPub, peerPub)
        if (handshakeLatency < 0) {
            stop()
            runCatching { rx.join(600) }
            return -1
        }

        onLog("WireGuard Noise_IKpsk2 handshake verified in ${handshakeLatency}ms")
        lastInboundMs = System.currentTimeMillis()

        timerThread = Thread({ timerLoop(localPriv, localPub, peerPub) }, "cybermux-wg-timer").apply {
            isDaemon = true
            start()
        }
        senderThread = Thread({ tunToUdpLoop() }, "cybermux-wg-tx").apply {
            isDaemon = true
            start()
        }
        return handshakeLatency
    }

    fun stop() {
        if (stopped.compareAndSet(false, true)) {
            runCatching { socket.close() }
            runCatching { tunInput.close() }
            runCatching { tunOutput.close() }
            timerThread?.interrupt()
            senderThread?.interrupt()
            readerThread?.interrupt()
        }
    }

    private fun negotiate(localPriv: ByteArray, localPub: ByteArray, peerPub: ByteArray): Int {
        val startedAt = System.currentTimeMillis()
        val outstanding = LinkedHashMap<Int, NoiseWireGuard.Initiation>()
        val maxAttempts = 6
        val spacingMs = 550L
        var sent = 0
        var nextSendAt = startedAt

        fun sendJunkBurstIfConfigured() {
            val count = amneziaJc.coerceIn(0, 12)
            if (count <= 0) return
            val minSize = amneziaJmin.coerceIn(8, 200)
            val maxSize = amneziaJmax.coerceIn(minSize, 400)
            for (i in 0 until count) {
                val len = if (maxSize > minSize) minSize + WgCrypto.random.nextInt(maxSize - minSize + 1) else minSize
                val junk = ByteArray(len).also { WgCrypto.random.nextBytes(it) }
                // Avoid colliding with valid WireGuard message types 1..4
                if ((junk[0].toInt() and 0xFF) in 1..4) junk[0] = (junk[0].toInt() xor 0x5A).toByte()
                runCatching { socket.send(DatagramPacket(junk, junk.size)) }
            }
        }

        fun sendOne(cookie: ByteArray? = null) {
            if (cookie == null && amneziaJc > 0) {
                sendJunkBurstIfConfigured()
            }
            val idx = WgCrypto.random.nextInt()
            val init = NoiseWireGuard.buildInitiation(
                localStaticPrivate = localPriv,
                localStaticPublic = localPub,
                remoteStaticPublic = peerPub,
                senderIndex = idx,
                lastCookie = cookie,
                reserved = reservedBytes
            )
            outstanding[idx] = init
            runCatching { socket.send(DatagramPacket(init.packet, init.packet.size)) }
            lastOutboundMs = System.currentTimeMillis()
            sent++
        }

        sendOne()
        nextSendAt = startedAt + spacingMs
        val deadline = startedAt + handshakeTimeoutMs.coerceIn(3_000L, 15_000L)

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

            val type = NoiseWireGuard.messageType(reply)
            val ourIdx = when (type) {
                NoiseWireGuard.TYPE_RESPONSE -> if (reply.size >= 12) WgCrypto.readLe32(reply, 8) else -1
                NoiseWireGuard.TYPE_COOKIE -> if (reply.size >= 8) WgCrypto.readLe32(reply, 4) else -1
                else -> -1
            }
            val init = outstanding[ourIdx] ?: continue
            val parsed = NoiseWireGuard.consumeResponse(
                packet = reply,
                initiation = init,
                peerStaticPublic = peerPub,
                presharedKey = presharedKeyBytes
            )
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
                stop()
                return
            } catch (_: Exception) {
                return
            }
            val len = pkt.length
            if (len < 4) continue
            val data = buf.copyOfRange(0, len)
            when (NoiseWireGuard.messageType(data)) {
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
        lastInboundMs = System.currentTimeMillis()
        if (plain.isEmpty()) return // WireGuard keepalive frame
        try {
            tunOutput.write(plain)
            bytesDown.addAndGet(plain.size.toLong())
        } catch (_: Exception) {
            stop()
        }
    }

    private fun tunToUdpLoop() {
        val buf = ByteArray(mtu.coerceIn(576, 1480) + 64)
        var consecutiveErrors = 0
        while (!stopped.get()) {
            val n = try {
                tunInput.read(buf)
            } catch (_: Exception) {
                -1
            }
            if (n < 0) break
            if (n == 0) {
                runCatching { Thread.sleep(10) }
                continue
            }
            val transport = synchronized(lock) {
                val s = session ?: return@synchronized null
                val (built, next) = NoiseWireGuard.buildTransport(
                    receiverIndex = peerIndex,
                    session = s,
                    data = buf,
                    dataLength = n,
                    reserved = reservedBytes
                )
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
        var prevTxForStall = 0L
        var prevRxForStall = 0L
        var stallChecks = 0

        while (!stopped.get()) {
            try {
                Thread.sleep(5_000L)
            } catch (_: InterruptedException) {
                return
            }
            val now = System.currentTimeMillis()

            // Stall detection: if app is actively sending traffic (TX rising) with 0 RX for 25s, force rekey
            val curTx = bytesUp.get()
            val curRx = bytesDown.get()
            if (curTx > prevTxForStall + 1024 && curRx == prevRxForStall) {
                stallChecks++
            } else {
                stallChecks = 0
            }
            prevTxForStall = curTx
            prevRxForStall = curRx

            if (stallChecks >= 5) {
                stallChecks = 0
                onLog("WireGuard path stalled (TX without RX) — attempting rekey…")
                val rekeyLatency = negotiate(localPriv, localPub, peerPub)
                if (rekeyLatency < 0) {
                    onFatalError("WireGuard path stalled and rekey failed on $endpointHost:$endpointPort.")
                    stop()
                    return
                }
                onLog("WireGuard stall recovered via rekey (${rekeyLatency}ms)")
            } else if (sessionStartedAtMs > 0 && now - sessionStartedAtMs >= rekeyAfterMs) {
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
            val (built, next) = NoiseWireGuard.buildTransport(
                receiverIndex = peerIndex,
                session = s,
                data = ByteArray(0),
                dataLength = 0,
                reserved = reservedBytes
            )
            session = next
            built
        }
        runCatching {
            socket.send(DatagramPacket(pkt, pkt.size))
            lastOutboundMs = System.currentTimeMillis()
        }
    }

    private fun failInt(reason: String): Int {
        lastFailureReason = reason
        onLog(reason)
        return -1
    }
}
