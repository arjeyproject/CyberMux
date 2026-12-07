package studio.cluvex.aether.cybermux

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

object Net {
    fun tcp(host: String, port: Int, timeout: Int = 3000): Int = try {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(host, port), timeout) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (e: Exception) { -1 }

    fun get(url: String, timeout: Int = 8000, headers: Map<String, String> = emptyMap()): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeout; c.readTimeout = timeout
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.inputStream.bufferedReader().use { it.readText() }
    } catch (e: Exception) { null }

    /** HTTPS GET through a hop chain; returns the trimmed body or null. Use for plain-text endpoints. */
    fun getVia(hops: List<Hop>, host: String, path: String = "/"): String? = try {
        val raw = SocksChain.connect(hops, host, 443, 10000); raw.soTimeout = 10000
        val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, host, 443, true) as SSLSocket
        ssl.startHandshake()
        ssl.outputStream.write("GET $path HTTP/1.1\r\nHost: $host\r\nConnection: close\r\nUser-Agent: CyberMux\r\n\r\n".toByteArray())
        ssl.outputStream.flush()
        val txt = ssl.inputStream.bufferedReader().readText(); ssl.close()
        txt.substringAfter("\r\n\r\n", "").trim().ifEmpty { null }
    } catch (e: Exception) { null }

    fun doh(name: String): List<String> {
        val r = get("https://1.1.1.1/dns-query?name=$name&type=A", 5000, mapOf("accept" to "application/dns-json")) ?: return emptyList()
        return Regex("\"data\":\"(\\d+\\.\\d+\\.\\d+\\.\\d+)\"").findAll(r).map { it.groupValues[1] }.toList()
    }
    fun system(name: String): List<String> = try {
        InetAddress.getAllByName(name).filter { it.address.size == 4 }.mapNotNull { it.hostAddress }
    } catch (e: Exception) { emptyList() }

    fun isBogon(ip: String): Boolean {
        val p = ip.split("."); val b = p.getOrNull(1)?.toIntOrNull() ?: 0
        return ip.startsWith("10.") || ip.startsWith("127.") || ip.startsWith("192.168.") || ip.startsWith("0.") || (p[0] == "172" && b in 16..31)
    }
}
