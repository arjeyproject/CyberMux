package studio.cluvex.aether.cybermux

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket

data class Hop(val host: String, val port: Int, val proto: String = "socks5")

/** Dials target through N proxies in order (SOCKS5 or HTTP CONNECT), tunnelling each hop through the previous one. */
object SocksChain {
    fun connect(hops: List<Hop>, host: String, port: Int, timeout: Int = 8000): Socket {
        val s = Socket()
        if (hops.isEmpty()) { s.connect(InetSocketAddress(host, port), timeout); return s }
        try {
            s.connect(InetSocketAddress(hops[0].host, hops[0].port), timeout); s.soTimeout = timeout
            for (i in hops.indices) {
                val (h, p) = if (i + 1 < hops.size) hops[i + 1].host to hops[i + 1].port else host to port
                negotiate(s, hops[i], h, p)
            }
            s.soTimeout = 0
            return s
        } catch (e: Exception) { s.close(); throw e }
    }

    private fun negotiate(s: Socket, hop: Hop, host: String, port: Int) {
        val o = s.getOutputStream(); val i = DataInputStream(s.getInputStream())
        if (hop.proto == "http") {
            o.write("CONNECT $host:$port HTTP/1.1\r\nHost: $host:$port\r\n\r\n".toByteArray()); o.flush()
            val sb = StringBuilder()
            while (!sb.endsWith("\r\n\r\n")) { val b = i.read(); if (b < 0) error("closed"); sb.append(b.toChar()); if (sb.length > 8192) error("bad reply") }
            if (!sb.startsWith("HTTP/1.") || !sb.substring(9, 12).startsWith("2")) error("http connect refused")
            return
        }
        o.write(byteArrayOf(5, 1, 0)); o.flush()
        val g = ByteArray(2); i.readFully(g)
        if (g[0] != 5.toByte() || g[1] != 0.toByte()) error("proxy needs auth")
        val hb = host.toByteArray()
        val req = ByteArrayOutputStream()
        req.write(byteArrayOf(5, 1, 0, 3, hb.size.toByte())); req.write(hb); req.write(port shr 8); req.write(port and 255)
        o.write(req.toByteArray()); o.flush()
        val r = ByteArray(4); i.readFully(r)
        if (r[1] != 0.toByte()) error("connect failed ${r[1]}")
        when (r[3].toInt()) { 1 -> i.readFully(ByteArray(6)); 4 -> i.readFully(ByteArray(18)); 3 -> i.readFully(ByteArray(i.readUnsignedByte() + 2)) }
    }
}
