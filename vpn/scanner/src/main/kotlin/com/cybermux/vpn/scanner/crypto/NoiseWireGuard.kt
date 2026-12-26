package com.cybermux.vpn.scanner.crypto

import java.security.SecureRandom

/**
 * Genuine WireGuard Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s protocol handshake and transport framing.
 * Used both for cryptographic endpoint verification (not ping!) and CyberMux's direct WARP data plane.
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

    private val CONSTRUCTION = "Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s".toByteArray()
    private val IDENTIFIER = "WireGuard v1 zx2c4 Jason@zx2c4.com".toByteArray()
    private val LABEL_MAC1 = "mac1----".toByteArray()
    private val LABEL_COOKIE = "cookie--".toByteArray()
    private val PSK = ByteArray(KEY_LEN)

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
        val receiveCounter: Long = -1L
    )

    enum class ResponseKind { HANDSHAKE_RESPONSE, COOKIE_REPLY, MALFORMED, MISMATCH }

    data class ProbeReply(
        val kind: ResponseKind,
        val peerEphemeral: ByteArray? = null,
        val session: Session? = null,
        val peerSenderIndex: Int? = null,
        val cookie: ByteArray? = null
    )

    fun tai64n(millis: Long = System.currentTimeMillis()): ByteArray {
        val nsTotal = millis * 1_000_000L
        val sec = nsTotal / 1_000_000_000L
        val nsec = nsTotal % 1_000_000_000L
        val packed = ((nsec shl 2) and 0x3f00000000000000L) or (sec and 0x3fffffffffffffffL)
        val out = ByteArray(12)
        var v = packed
        for (i in 0 until 8) {
            out[i] = (v and 0xff).toByte()
            v = v ushr 8
        }
        val hi = (nsec ushr 62).toInt()
        out[8] = hi.toByte(); out[9] = (hi ushr 8).toByte()
        out[10] = (hi ushr 16).toByte(); out[11] = (hi ushr 24).toByte()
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

    fun buildInitiation(
        localStaticPrivate: ByteArray,
        localStaticPublic: ByteArray,
        remoteStaticPublic: ByteArray,
        senderIndex: Int,
        lastCookie: ByteArray? = null,
        ephPrivate: ByteArray? = null,
        timestamp: ByteArray? = null,
        random: SecureRandom = WgCrypto.random
    ): Initiation {
        require(localStaticPrivate.size == KEY_LEN && localStaticPublic.size == KEY_LEN && remoteStaticPublic.size == KEY_LEN)

        var ck = Blake2s.hash(CONSTRUCTION)
        var h = Blake2s.hash(ck + IDENTIFIER)
        h = Blake2s.hash(h + remoteStaticPublic)

        val ephPriv = ephPrivate ?: ByteArray(KEY_LEN).also { random.nextBytes(it) }
        val ephPub = WgCrypto.publicOf(ephPriv)

        val buf = ByteArray(INITIATION_LEN)
        WgCrypto.le32(TYPE_INITIATION).copyInto(buf, 0)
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
        peerStaticPublic: ByteArray? = null
    ): ProbeReply {
        if (packet.size == COOKIE_MSG_LEN && WgCrypto.readLe32(packet, 0) == TYPE_COOKIE) {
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
        if (packet.size != RESPONSE_LEN || WgCrypto.readLe32(packet, 0) != TYPE_RESPONSE) {
            return ProbeReply(ResponseKind.MALFORMED)
        }
        val peerSenderIndex = WgCrypto.readLe32(packet, 4)
        val receiverIndex = WgCrypto.readLe32(packet, 8)
        if (receiverIndex != initiation.state.senderIndex) return ProbeReply(ResponseKind.MISMATCH)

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
        temp = Blake2s.hmac(ck, PSK)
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
        dataLength: Int = data.size
    ): Pair<ByteArray, Session> {
        val out = ByteArray(32 + dataLength)
        WgCrypto.le32(TYPE_TRANSPORT).copyInto(out, 0)
        WgCrypto.le32(receiverIndex).copyInto(out, 4)
        putLe64(out, 8, session.sendCounter)
        val nonce = ByteArray(12).also { putLe64(it, 4, session.sendCounter) }
        WgCrypto.chacha20Poly1305Seal(session.sendKey, nonce, data, WgCrypto.EMPTY_AAD, dataLength).copyInto(out, 16)
        return out to session.copy(sendCounter = session.sendCounter + 1)
    }

    fun openTransport(packet: ByteArray, receiverIndex: Int, session: Session): Pair<ByteArray, Session>? {
        if (packet.size < 32 || WgCrypto.readLe32(packet, 0) != TYPE_TRANSPORT) return null
        if (WgCrypto.readLe32(packet, 4) != receiverIndex) return null
        val counter = WgCrypto.readLe64(packet, 8)
        if (counter <= session.receiveCounter) return null
        val nonce = ByteArray(12).also { putLe64(it, 4, counter) }
        val data = packet.copyOfRange(16, packet.size)
        val plain = WgCrypto.chacha20Poly1305Open(session.receiveKey, nonce, data, WgCrypto.EMPTY_AAD) ?: return null
        return plain to session.copy(receiveCounter = counter)
    }
}
