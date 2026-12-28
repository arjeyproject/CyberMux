package com.cybermux.core.network

import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TelegramProxyKind
import com.cybermux.core.model.TelegramProxyProbeResult
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import javax.net.ssl.HttpsURLConnection

/**
 * Real reachability prober for Telegram Proxy Center entries. Results are never fabricated.
 *
 * - MTProto: a genuine TCP connection to `server:port` with measured latency. MTProto
 *   proxy servers do not announce a banner protocol on accept, so an accepted TCP
 *   connection is the honest reachability signal available without implementing a full
 *   MTProto obfuscated-transport client handshake. This matches the storage model's
 *   documented contract ("real TCP/TLS probe").
 * - Web: an HTTP HEAD request (HTTPS where applicable, redirects followed); any status
 *   below 500 counts as reachable, 5xx/timeouts/DNS failures count as unreachable.
 *
 * Loopback/link-local targets are always refused (probing them is meaningless and only
 * produces misleading "verified" badges). The `allowLoopbackForTests` flag exists purely
 * for JVM unit tests that spin up a local [java.net.ServerSocket].
 */
class TelegramProxyProber(
    private val connectTimeoutMs: Int = 4_000,
    private val webTimeoutMs: Int = 8_000,
    private val allowLoopbackForTests: Boolean = false
) {

    fun probe(endpoint: TelegramProxyEndpoint): TelegramProxyProbeResult = when (endpoint.kind) {
        TelegramProxyKind.MTPROTO -> probeTcp(endpoint.server, endpoint.port)
        TelegramProxyKind.WEB -> probeWeb(endpoint.rawLink.ifBlank { endpoint.shareLink() })
    }

    fun probeTcp(host: String, port: Int): TelegramProxyProbeResult {
        if (host.isBlank() || port !in 1..65535) {
            return TelegramProxyProbeResult(reachable = false, error = "Invalid host or port")
        }
        if (!allowLoopbackForTests && isLoopbackOrLocal(host)) {
            return TelegramProxyProbeResult(reachable = false, error = "Refusing to probe loopback/private address")
        }
        val socket = Socket()
        return try {
            val startedNs = System.nanoTime()
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).toInt().coerceAtLeast(1)
            TelegramProxyProbeResult(reachable = true, latencyMs = latencyMs)
        } catch (e: Exception) {
            TelegramProxyProbeResult(reachable = false, error = e.message?.take(120) ?: e.javaClass.simpleName)
        } finally {
            runCatching { socket.close() }
        }
    }

    fun probeWeb(url: String): TelegramProxyProbeResult {
        val clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            return TelegramProxyProbeResult(reachable = false, error = "Not an HTTP(S) URL")
        }
        val uri = runCatching { URI(clean) }.getOrNull()
            ?: return TelegramProxyProbeResult(reachable = false, error = "Malformed URL")
        val host = uri.host.orEmpty()
        if (host.isBlank() || (!allowLoopbackForTests && isLoopbackOrLocal(host))) {
            return TelegramProxyProbeResult(reachable = false, error = "Refusing to probe loopback/private address")
        }
        var conn: HttpURLConnection? = null
        return try {
            val startedNs = System.nanoTime()
            conn = (uri.toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = webTimeoutMs
                readTimeout = webTimeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "CyberMux-ProxyProbe/2.3 (+https://github.com/arjeyproject/CyberMux)")
            }
            conn.connect()
            val code = conn.responseCode
            val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).toInt().coerceAtLeast(1)
            if (code in 200..499) {
                TelegramProxyProbeResult(reachable = true, latencyMs = latencyMs)
            } else {
                TelegramProxyProbeResult(reachable = false, latencyMs = latencyMs, error = "HTTP $code")
            }
        } catch (e: Exception) {
            TelegramProxyProbeResult(reachable = false, error = e.message?.take(120) ?: e.javaClass.simpleName)
        } finally {
            runCatching { (conn as? HttpsURLConnection)?.disconnect() }
            runCatching { conn?.disconnect() }
        }
    }

    private fun isLoopbackOrLocal(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h == "localhost" || h == "::1" || h == "0.0.0.0" || h.endsWith(".local")) return true
        val parts = h.split('.')
        val o1 = parts.getOrNull(0)?.toIntOrNull()
        val o2 = parts.getOrNull(1)?.toIntOrNull()
        return when {
            o1 == 127 -> true
            o1 == 10 -> true
            o1 == 192 && o2 == 168 -> true
            o1 == 172 && o2 != null && o2 in 16..31 -> true
            o1 == 169 && o2 == 254 -> true
            else -> false
        }
    }
}
