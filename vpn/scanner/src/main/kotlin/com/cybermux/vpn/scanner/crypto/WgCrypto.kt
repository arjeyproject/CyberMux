package com.cybermux.vpn.scanner.crypto

import org.bouncycastle.crypto.engines.ChaCha7539Engine
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * RFC 7693 BLAKE2s (unkeyed hash, 16-byte keyed MAC for WireGuard mac1/mac2, and HMAC-BLAKE2s-256).
 * Derived from MIT-licensed WarpScout core (see THIRD_PARTY_NOTICES.md).
 */
class Blake2s(private val digestLength: Int = 32, key: ByteArray? = null) {
    private val h = IntArray(8)
    private val block = ByteArray(BLOCK_BYTES)
    private var blockLen = 0
    private var counter = 0L

    init {
        require(digestLength in 1..32)
        val keyLen = key?.size ?: 0
        require(keyLen <= 32)
        IV.copyInto(h)
        h[0] = h[0] xor (0x01010000 or (keyLen shl 8) or digestLength)
        if (key != null && keyLen > 0) {
            key.copyInto(block, 0, 0, keyLen)
            blockLen = BLOCK_BYTES
        }
    }

    fun update(input: ByteArray, offset: Int = 0, length: Int = input.size - offset) {
        var off = offset
        var left = length
        while (left > 0) {
            if (blockLen == BLOCK_BYTES) {
                counter += BLOCK_BYTES
                compress(last = false)
                blockLen = 0
            }
            val take = minOf(BLOCK_BYTES - blockLen, left)
            input.copyInto(block, blockLen, off, off + take)
            blockLen += take
            off += take
            left -= take
        }
    }

    fun digest(input: ByteArray): ByteArray {
        update(input)
        counter += blockLen
        for (i in blockLen until BLOCK_BYTES) block[i] = 0
        compress(last = true)
        return ByteArray(digestLength) { i ->
            (h[i ushr 2] ushr (8 * (i and 3))).toByte()
        }
    }

    private fun compress(last: Boolean) {
        val m = IntArray(16) { i ->
            (block[i * 4].toInt() and 0xff) or
                ((block[i * 4 + 1].toInt() and 0xff) shl 8) or
                ((block[i * 4 + 2].toInt() and 0xff) shl 16) or
                ((block[i * 4 + 3].toInt() and 0xff) shl 24)
        }
        val v = IntArray(16)
        h.copyInto(v, 0, 0, 8)
        IV.copyInto(v, 8, 0, 8)
        v[12] = v[12] xor (counter and 0xffffffffL).toInt()
        v[13] = v[13] xor ((counter ushr 32) and 0xffffffffL).toInt()
        if (last) v[14] = v[14] xor -1

        for (r in 0 until ROUNDS) {
            val s = SIGMA[r % 10]
            g(v, 0, 4, 8, 12, m[s[0]], m[s[1]])
            g(v, 1, 5, 9, 13, m[s[2]], m[s[3]])
            g(v, 2, 6, 10, 14, m[s[4]], m[s[5]])
            g(v, 3, 7, 11, 15, m[s[6]], m[s[7]])
            g(v, 0, 5, 10, 15, m[s[8]], m[s[9]])
            g(v, 1, 6, 11, 12, m[s[10]], m[s[11]])
            g(v, 2, 7, 8, 13, m[s[12]], m[s[13]])
            g(v, 3, 4, 9, 14, m[s[14]], m[s[15]])
        }
        for (i in 0 until 8) h[i] = h[i] xor v[i] xor v[i + 8]
    }

    private inline fun g(v: IntArray, a: Int, b: Int, c: Int, d: Int, x: Int, y: Int) {
        v[a] = v[a] + v[b] + x
        v[d] = Integer.rotateRight(v[d] xor v[a], 16)
        v[c] = v[c] + v[d]
        v[b] = Integer.rotateRight(v[b] xor v[c], 12)
        v[a] = v[a] + v[b] + y
        v[d] = Integer.rotateRight(v[d] xor v[a], 8)
        v[c] = v[c] + v[d]
        v[b] = Integer.rotateRight(v[b] xor v[c], 7)
    }

    companion object {
        private const val BLOCK_BYTES = 64
        private const val ROUNDS = 10
        private val EMPTY = ByteArray(0)
        private val IV = intArrayOf(
            0x6A09E667, 0xBB67AE85.toInt(), 0x3C6EF372, 0xA54FF53A.toInt(),
            0x510E527F, 0x9B05688C.toInt(), 0x1F83D9AB, 0x5BE0CD19
        )
        private val SIGMA = arrayOf(
            intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
            intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
            intArrayOf(11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4),
            intArrayOf(7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8),
            intArrayOf(9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13),
            intArrayOf(2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9),
            intArrayOf(12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11),
            intArrayOf(13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10),
            intArrayOf(6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5),
            intArrayOf(10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0)
        )

        fun hash(data: ByteArray, digestLength: Int = 32): ByteArray = Blake2s(digestLength).digest(data)
        fun mac(key: ByteArray, data: ByteArray, outLength: Int = 16): ByteArray = Blake2s(outLength, key).digest(data)
        fun hmac(keyIn: ByteArray, data: ByteArray, digestLength: Int = 32): ByteArray {
            var key = keyIn
            if (key.size > BLOCK_BYTES) key = Blake2s(BLOCK_BYTES, key).digest(EMPTY)
            val padded = ByteArray(BLOCK_BYTES)
            key.copyInto(padded, 0, 0, minOf(key.size, BLOCK_BYTES))
            val ipad = ByteArray(BLOCK_BYTES) { (padded[it].toInt() xor 0x36).toByte() }
            val opad = ByteArray(BLOCK_BYTES) { (padded[it].toInt() xor 0x5c).toByte() }
            val inner = Blake2s(digestLength).digest(ipad + data)
            return Blake2s(digestLength).digest(opad + inner)
        }
    }
}

data class CurveKeyPair(val privateKey: ByteArray, val publicKey: ByteArray) {
    val privateBase64: String get() = WgCrypto.base64(privateKey)
    val publicBase64: String get() = WgCrypto.base64(publicKey)
}

/**
 * X25519, ChaCha20-Poly1305, and XChaCha20-Poly1305 cryptographic primitives for WireGuard Noise_IKpsk2.
 * Derived from MIT-licensed WarpScout core (see THIRD_PARTY_NOTICES.md).
 */
object WgCrypto {
    val random = SecureRandom()
    val EMPTY_AAD = ByteArray(0)
    private val openCipherPerThread = ThreadLocal.withInitial { ChaCha20Poly1305() }

    fun base64(data: ByteArray): String = java.util.Base64.getEncoder().encodeToString(data)
    fun unBase64(text: String): ByteArray = java.util.Base64.getDecoder().decode(text.filter { !it.isWhitespace() })

    fun le32(v: Int): ByteArray =
        byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())

    fun readLe32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or ((b[off + 1].toInt() and 0xff) shl 8) or
            ((b[off + 2].toInt() and 0xff) shl 16) or ((b[off + 3].toInt() and 0xff) shl 24)

    fun readLe64(b: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (b[off + i].toLong() and 0xff)
        return v
    }

    fun generateKeyPair(): CurveKeyPair {
        val priv = X25519PrivateKeyParameters(random)
        return CurveKeyPair(priv.encoded.copyOf(32), priv.generatePublicKey().encoded)
    }

    fun publicOf(privateKey: ByteArray): ByteArray =
        X25519PrivateKeyParameters(privateKey, 0).generatePublicKey().encoded

    fun dh(privateKey: ByteArray, peerPublicKey: ByteArray): ByteArray {
        val out = ByteArray(32)
        X25519PrivateKeyParameters(privateKey, 0)
            .generateSecret(X25519PublicKeyParameters(peerPublicKey, 0), out, 0)
        return out
    }

    fun chacha20Poly1305Seal(
        key: ByteArray,
        nonce: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray,
        length: Int = plaintext.size
    ): ByteArray = chachaPoly(true, key, nonce, plaintext, aad, length)

    fun chacha20Poly1305Open(
        key: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
        aad: ByteArray
    ): ByteArray? = try {
        chachaPoly(false, key, nonce, ciphertext, aad, ciphertext.size)
    } catch (_: Exception) {
        null
    }

    private fun chachaPoly(
        encrypt: Boolean,
        key: ByteArray,
        nonce: ByteArray,
        input: ByteArray,
        aad: ByteArray,
        length: Int
    ): ByteArray {
        val c = if (encrypt) ChaCha20Poly1305() else (openCipherPerThread.get() ?: ChaCha20Poly1305())
        c.init(encrypt, AEADParameters(KeyParameter(key), 128, nonce, aad))
        val out = ByteArray(c.getOutputSize(length))
        var n = c.processBytes(input, 0, length, out, 0)
        n += c.doFinal(out, n)
        return if (n == out.size) out else out.copyOf(n)
    }

    fun hChaCha20(key: ByteArray, nonce16: ByteArray): ByteArray {
        val s = IntArray(16)
        intArrayOf(0x61707865, 0x3320646e, 0x79622d32, 0x6b206574).copyInto(s, 0)
        for (i in 0 until 8) s[4 + i] = readLe32(key, i * 4)
        for (i in 0 until 4) s[12 + i] = readLe32(nonce16, i * 4)
        fun rot(v: Int, n: Int) = (v shl n) or (v ushr (32 - n))
        fun qr(a: Int, b: Int, c: Int, d: Int) {
            s[a] += s[b]; s[d] = rot(s[d] xor s[a], 16)
            s[c] += s[d]; s[b] = rot(s[b] xor s[c], 12)
            s[a] += s[b]; s[d] = rot(s[d] xor s[a], 8)
            s[c] += s[d]; s[b] = rot(s[b] xor s[c], 7)
        }
        repeat(10) {
            qr(0, 4, 8, 12); qr(1, 5, 9, 13); qr(2, 6, 10, 14); qr(3, 7, 11, 15)
            qr(0, 5, 10, 15); qr(1, 6, 11, 12); qr(2, 7, 8, 13); qr(3, 4, 9, 14)
        }
        val out = ByteArray(32)
        for (i in 0 until 4) le32(s[i]).copyInto(out, i * 4)
        for (i in 0 until 4) le32(s[12 + i]).copyInto(out, 16 + i * 4)
        return out
    }

    fun xChaCha20Poly1305Open(key: ByteArray, nonce24: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray? {
        if (ciphertext.size < 16) return null
        val ct = ciphertext.copyOfRange(0, ciphertext.size - 16)
        val tag = ciphertext.copyOfRange(ciphertext.size - 16, ciphertext.size)
        val sub = hChaCha20(key, nonce24.copyOfRange(0, 16))
        val iv = ByteArray(4) + nonce24.copyOfRange(16, 24)
        val eng = ChaCha7539Engine()
        eng.init(false, ParametersWithIV(KeyParameter(sub), iv))
        val block0 = ByteArray(64)
        eng.processBytes(ByteArray(64), 0, 64, block0, 0)
        val ks = ByteArray(ct.size)
        eng.processBytes(ByteArray(ks.size), 0, ks.size, ks, 0)
        if (!MessageDigest.isEqual(poly1305(block0.copyOfRange(0, 32), aad, ct), tag)) return null
        return ByteArray(ct.size) { i -> (ct[i].toInt() xor ks[i].toInt()).toByte() }
    }

    private fun poly1305(polyKey: ByteArray, aad: ByteArray, ct: ByteArray): ByteArray {
        val block = ArrayList<Byte>(aad.size + ct.size + 32)
        fun pad(b: ByteArray) {
            b.forEach { block.add(it) }
            val rem = b.size % 16
            if (rem != 0) repeat(16 - rem) { block.add(0) }
        }
        pad(aad); pad(ct)
        var v = aad.size.toLong()
        repeat(8) { block.add((v and 0xff).toByte()); v = v ushr 8 }
        v = ct.size.toLong()
        repeat(8) { block.add((v and 0xff).toByte()); v = v ushr 8 }
        val arr = block.toByteArray()
        val mac = Poly1305()
        mac.init(KeyParameter(polyKey))
        mac.update(arr, 0, arr.size)
        return ByteArray(16).also { mac.doFinal(it, 0) }
    }
}
