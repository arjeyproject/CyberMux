package com.cybermux.vpn.scanner.crypto

import java.security.SecureRandom

/**
 * Genuine WireGuard Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s protocol handshake and transport framing.
 * Includes RFC-compliant big-endian TAI64N timestamps, RFC 6479 2048-bit sliding anti-replay window
 * for out-of-order UDP tolerance, PresharedKey support, WARP 3-byte client_id reserved header bytes,
 * and IPv4/IPv6 packet unpadding before TUN delivery.
 * Derived from MIT-licensed WarpScout core (see THIRD_PARTY_NOTICES.md).
 */
object NoiseWireGuard {
    const val TYPE_INITIATION = 1
    const val TYPE_RESPONSE = 2
    const val TYPE_COOKIE = 3
    const val TYPE_TRANSPORT = 4

    const val INITIATION_LEN = 148
    const val RESPONSE_LEN = 92
    const val COOKIE_MSG_LEN = 64
    const val COOKIE_VALUE_LEN = 16
    const val KEY_LEN = 32

    /** Official Cloudflare WARP static WireGuard responder public key. */
    const val CLOUDFLARE_WARP_PUBLIC_KEY = "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo="

    private const val TAI64_BASE = 0x400000000000000AL // 2^62 + 10s WireGuard TAI64 epoch
    private val CONSTRUCTION = "Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s".toByteArray()
    private val IDENTIFIER = "WireGuard v1 zx2c4 Jason@zx2c4.com".toByteArray()
    private val LABEL_MAC1 = "mac1----".toByteArray()
    private val LABEL_COOKIE = "cookie--".toByteArray()
    private val ZERO_PSK = ByteArray(KEY_LEN)

    private val taiLock = Any()
    private var lastTaiSec: Long = 0L
    private var lastTaiNsec: Int = 0

    /**
     * RFC 6479 2048-bit sliding anti-replay window allowing out-of-order mobile UDP packets
     * while strictly rejecting duplicate/replayed or expired nonces.
     */
    class ReplayWindow {
        private val bitmap = LongArray(WORDS)
        private var initialized = false
        var maxCounter: Long = -1L
            private set

        fun isAcceptable(counter: Long): Boolean {
            if (counter < 0L) return false
            if (!initialized || counter > maxCounter) return true
            val diff = maxCounter - counter
            if (diff >= WINDOW_BITS) return false
            val wordIdx = ((counter ushr 6) and WORD_MASK).toInt()
            val bitMask = 1L shl (counter.toInt() and 63)
            return (bitmap[wordIdx] and bitMask) == 0L
        }

        fun recordAccepted(counter: Long) {
            if (counter < 0L) return
            if (!initialized) {
                initialized = true
                maxCounter = counter
                bitmap[((counter ushr 6) and WORD_MASK).toInt()] = 1L shl (counter.toInt() and 63)
                return
            }
            if (counter > maxCounter) {
                val curWord = maxCounter ushr 6
                val nextWord = counter ushr 6
                val wordDiff = nextWord - curWord
                if (wordDiff >= WORDS) {
                    bitmap.fill(0L)
                } else {
                    var w = curWord + 1
                    while (w <= nextWord) {
                        bitmap[(w and WORD_MASK).toInt()] = 0L
                        w++
                    }
                }
                maxCounter = counter
            }
            val wordIdx = ((counter ushr 6) and WORD_MASK).toInt()
            val bitMask = 1L shl (counter.toInt() and 63)
            bitmap[wordIdx] = bitmap[wordIdx] or bitMask
        }

        companion object {
            private const val WORDS = 32 // 32 * 64 = 2048 packets
            private const val WORD_MASK = 31L
            const val WINDOW_BITS = WORDS * 64L
        }
    }

    data class HandshakeState(
        val chainingKey: ByteArray,
        val hash: ByteArray,
        val localStaticPrivate: ByteArray,
        val localStaticPublic: ByteArray,
        val localEphemeralPrivate: ByteArray,
        val senderIndex: Int
    )

    data class Initiation(
        val packet: ByteArray,
        val state: HandshakeState,
        val mac1Key: ByteArray
    )

    data class Session(
        val receiveKey: ByteArray,
        val sendKey: ByteArray,
        val sendCounter: Long = 0L,
        val receiveCounter: Long = -1L,
        val replayWindow: ReplayWindow = ReplayWindow()
    )

    enum class ResponseKind { HANDSHAKE_RESPONSE, COOKIE_REPLY, MALFORMED, MISMATCH }

    data class ProbeReply(
        val kind: ResponseKind,
        val peerEphemeral: ByteArray? = null,
        val session: Session? = null,
        val peerSenderIndex: Int? = null,
        val cookie: ByteArray? = null
    )

    /**
     * Generates a strictly monotonic, RFC-compliant 12-byte big-endian TAI64N timestamp:
     * bytes 0..7 = 64-bit BE (2^62 + 10 + unixSeconds), bytes 8..11 = 32-bit BE nanoseconds.
     */
    fun tai64n(millis: Long = System.currentTimeMillis()): ByteArray {
        val rawSec = (millis / 1_000L) + TAI64_BASE
        val rawNsec = ((millis % 1_000L).coerceAtLeast(0L) * 1_000_000L).toInt()
        val sec: Long
        val nsec: Int
        synchronized(taiLock) {
            if (rawSec > lastTaiSec || (rawSec == lastTaiSec && rawNsec > lastTaiNsec)) {
                sec = rawSec
                nsec = rawNsec
            } else {
                val bumped = lastTaiNsec + 1_000
                if (bumped >= 1_000_000_000) {
                    sec = lastTaiSec + 1L
                    nsec = bumped - 1_000_000_000
                } else {
                    sec = lastTaiSec
                    nsec = bumped
                }
            }
            lastTaiSec = sec
            lastTaiNsec = nsec
        }
        val out = ByteArray(12)
        for (i in 0 until 8) {
            out[i] = ((sec ushr ((7 - i) * 8)) and 0xffL).toByte()
        }
        out[8] = ((nsec ushr 24) and 0xff).toByte()
        out[9] = ((nsec ushr 16) and 0xff).toByte()
        out[10] = ((nsec ushr 8) and 0xff).toByte()
        out[11] = (nsec and 0xff).toByte()
        return out
    }

    private fun zeroNonce(): ByteArray = ByteArray(12)

    private fun putLe64(dst: ByteArray, off: Int, value: Long) {
        var v = value
        for (i in 0 until 8) {
            dst[off + i] = (v and 0xff).toByte()
            v = v ushr 8
        }
    }

    fun messageType(packet: ByteArray): Int =
        if (packet.isEmpty()) -1 else (packet[0].toInt() and 0xFF)

    fun buildInitiation(
        localStaticPrivate: ByteArray,
        localStaticPublic: ByteArray,
        remoteStaticPublic: ByteArray,
        senderIndex: Int,
        lastCookie: ByteArray? = null,
        ephPrivate: ByteArray? = null,
        timestamp: ByteArray? = null,
        reserved: ByteArray? = null,
        random: SecureRandom = WgCrypto.random
    ): Initiation {
        require(localStaticPrivate.size == KEY_LEN && localStaticPublic.size == KEY_LEN && remoteStaticPublic.size == KEY_LEN)

        var ck = Blake2s.hash(CONSTRUCTION)
        var h = Blake2s.hash(ck + IDENTIFIER)
        h = Blake2s.hash(h + remoteStaticPublic)

        val ephPriv = ephPrivate ?: ByteArray(KEY_LEN).also { random.nextBytes(it) }
        val ephPub = WgCrypto.publicOf(ephPriv)

        val buf = ByteArray(INITIATION_LEN)
        buf[0] = TYPE_INITIATION.toByte()
        if (reserved != null && reserved.size == 3) {
            buf[1] = reserved[0]
            buf[2] = reserved[1]
            buf[3] = reserved[2]
        }
        WgCrypto.le32(senderIndex).copyInto(buf, 4)
        ephPub.copyInto(buf, 8)
        h = Blake2s.hash(h + ephPub)

        var temp = Blake2s.hmac(ck, ephPub)
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        temp = Blake2s.hmac(ck, WgCrypto.dh(ephPriv, remoteStaticPublic))
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        var key = Blake2s.hmac(temp, ck + byteArrayOf(0x02))

        val encryptedStatic = WgCrypto.chacha20Poly1305Seal(key, zeroNonce(), localStaticPublic, h)
        encryptedStatic.copyInto(buf, 40)
        h = Blake2s.hash(h + encryptedStatic)

        temp = Blake2s.hmac(ck, WgCrypto.dh(localStaticPrivate, remoteStaticPublic))
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        key = Blake2s.hmac(temp, ck + byteArrayOf(0x02))

        val ts = timestamp ?: tai64n()
        val encryptedTimestamp = WgCrypto.chacha20Poly1305Seal(key, zeroNonce(), ts, h)
        encryptedTimestamp.copyInto(buf, 88)
        h = Blake2s.hash(h + encryptedTimestamp)

        val mac1Key = Blake2s.hash(LABEL_MAC1 + remoteStaticPublic)
        val mac1 = Blake2s.mac(mac1Key, buf.copyOfRange(0, 116))
        mac1.copyInto(buf, 116)
        if (lastCookie != null && lastCookie.size == 16) {
            Blake2s.mac(lastCookie, buf.copyOfRange(0, 132)).copyInto(buf, 132)
        }

        return Initiation(
            buf,
            HandshakeState(ck, h, localStaticPrivate, localStaticPublic, ephPriv, senderIndex),
            mac1Key
        )
    }

    fun consumeResponse(
        packet: ByteArray,
        initiation: Initiation,
        peerStaticPublic: ByteArray? = null,
        presharedKey: ByteArray? = null
    ): ProbeReply {
        val msgType = messageType(packet)
        if (packet.size == COOKIE_MSG_LEN && msgType == TYPE_COOKIE) {
            if (WgCrypto.readLe32(packet, 4) != initiation.state.senderIndex) return ProbeReply(ResponseKind.MISMATCH)
            val cookie = peerStaticPublic?.let { peer ->
                WgCrypto.xChaCha20Poly1305Open(
                    Blake2s.hash(LABEL_COOKIE + peer),
                    packet.copyOfRange(8, 32),
                    packet.copyOfRange(32, 64),
                    initiation.packet.copyOfRange(116, 132)
                )?.takeIf { it.size == COOKIE_VALUE_LEN }
            }
            return ProbeReply(ResponseKind.COOKIE_REPLY, cookie = cookie)
        }
        if (packet.size != RESPONSE_LEN || msgType != TYPE_RESPONSE) {
            return ProbeReply(ResponseKind.MALFORMED)
        }
        val peerSenderIndex = WgCrypto.readLe32(packet, 4)
        val receiverIndex = WgCrypto.readLe32(packet, 8)
        if (receiverIndex != initiation.state.senderIndex) return ProbeReply(ResponseKind.MISMATCH)

        val effectivePsk = if (presharedKey != null && presharedKey.size == KEY_LEN) presharedKey else ZERO_PSK

        var ck = initiation.state.chainingKey
        var h = initiation.state.hash
        val respEph = packet.copyOfRange(12, 44)
        h = Blake2s.hash(h + respEph)
        var temp = Blake2s.hmac(ck, respEph)
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        temp = Blake2s.hmac(ck, WgCrypto.dh(initiation.state.localEphemeralPrivate, respEph))
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        temp = Blake2s.hmac(ck, WgCrypto.dh(initiation.state.localStaticPrivate, respEph))
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        temp = Blake2s.hmac(ck, effectivePsk)
        ck = Blake2s.hmac(temp, byteArrayOf(0x01))
        val temp2 = Blake2s.hmac(temp, ck + byteArrayOf(0x02))
        val key = Blake2s.hmac(temp, temp2 + byteArrayOf(0x03))
        h = Blake2s.hash(h + temp2)

        val encryptedNothing = packet.copyOfRange(44, 60)
        val plain = WgCrypto.chacha20Poly1305Open(key, zeroNonce(), encryptedNothing, h)
            ?: return ProbeReply(ResponseKind.MISMATCH)
        if (plain.isNotEmpty()) return ProbeReply(ResponseKind.MALFORMED)

        val expectedMac1 = Blake2s.mac(
            Blake2s.hash(LABEL_MAC1 + initiation.state.localStaticPublic),
            packet.copyOfRange(0, 60)
        )
        if (!expectedMac1.contentEquals(packet.copyOfRange(60, 76))) return ProbeReply(ResponseKind.MISMATCH)

        val t1 = Blake2s.hmac(ck, ByteArray(0))
        val t2 = Blake2s.hmac(t1, byteArrayOf(0x01))
        val t3 = Blake2s.hmac(t1, t2 + byteArrayOf(0x02))
        return ProbeReply(ResponseKind.HANDSHAKE_RESPONSE, respEph, Session(t3, t2), peerSenderIndex)
    }

    fun buildTransport(
        receiverIndex: Int,
        session: Session,
        data: ByteArray,
        dataLength: Int = data.size,
        reserved: ByteArray? = null
    ): Pair<ByteArray, Session> {
        // WireGuard spec §5.4.6: pad non-empty transport plaintext with trailing 0x00 bytes to a 16-byte multiple.
        val paddedLen = if (dataLength == 0) 0 else ((dataLength + 15) and 15.inv())
        val plaintext = if (paddedLen == dataLength) {
            data
        } else {
            ByteArray(paddedLen).also { data.copyInto(it, 0, 0, dataLength) }
        }
        val out = ByteArray(32 + paddedLen)
        out[0] = TYPE_TRANSPORT.toByte()
        if (reserved != null && reserved.size == 3) {
            out[1] = reserved[0]
            out[2] = reserved[1]
            out[3] = reserved[2]
        }
        WgCrypto.le32(receiverIndex).copyInto(out, 4)
        putLe64(out, 8, session.sendCounter)
        val nonce = ByteArray(12).also { putLe64(it, 4, session.sendCounter) }
        WgCrypto.chacha20Poly1305Seal(session.sendKey, nonce, plaintext, WgCrypto.EMPTY_AAD, paddedLen).copyInto(out, 16)
        return out to session.copy(sendCounter = session.sendCounter + 1)
    }

    fun openTransport(packet: ByteArray, receiverIndex: Int, session: Session): Pair<ByteArray, Session>? {
        if (packet.size < 32 || messageType(packet) != TYPE_TRANSPORT) return null
        if (WgCrypto.readLe32(packet, 4) != receiverIndex) return null
        val counter = WgCrypto.readLe64(packet, 8)
        if (!session.replayWindow.isAcceptable(counter)) return null
        val nonce = ByteArray(12).also { putLe64(it, 4, counter) }
        val data = packet.copyOfRange(16, packet.size)
        val plain = WgCrypto.chacha20Poly1305Open(session.receiveKey, nonce, data, WgCrypto.EMPTY_AAD) ?: return null
        // Advance replay window strictly AFTER AEAD authentication succeeds
        session.replayWindow.recordAccepted(counter)
        val trimmed = trimIpPacketPadding(plain)
        return trimmed to session.copy(receiveCounter = session.replayWindow.maxCounter)
    }

    /**
     * WireGuard transport packets may include trailing 0x00 padding to a 16-byte boundary.
     * Strips trailing padding using IPv4 Total Length or IPv6 Payload Length before writing to Android TUN.
     */
    fun trimIpPacketPadding(plain: ByteArray): ByteArray {
        if (plain.isEmpty()) return plain
        val version = (plain[0].toInt() ushr 4) and 0x0F
        if (version == 4 && plain.size >= 20) {
            val totalLen = ((plain[2].toInt() and 0xFF) shl 8) or (plain[3].toInt() and 0xFF)
            if (totalLen in 20 until plain.size) return plain.copyOf(totalLen)
        } else if (version == 6 && plain.size >= 40) {
            val payloadLen = ((plain[4].toInt() and 0xFF) shl 8) or (plain[5].toInt() and 0xFF)
            val totalLen = 40 + payloadLen
            if (totalLen in 40 until plain.size) return plain.copyOf(totalLen)
        }
        return plain
    }
}
