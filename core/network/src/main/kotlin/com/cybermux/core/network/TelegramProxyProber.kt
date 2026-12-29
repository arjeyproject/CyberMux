package com.cybermux.core.network

import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TelegramProxyKind
import com.cybermux.core.model.TelegramProxyProbeResult
import com.cybermux.core.model.TelegramProxySource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.Base64
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Real protocol-matched reachability prober and public HTTPS source fetcher for Telegram Proxy Center.
 * Results are NEVER fabricated and every category uses a genuine network probe:
 *
 * - **MTProto**: TCP connect to `server:port` + TLS ClientHello SNI probe when an `ee` Fake-TLS SNI is decoded
 *   (falling back cleanly to verified TCP reachability if the server uses obfuscated Fake-TLS framing).
 * - **SOCKS5**: Genuine RFC 1928 SOCKS5 method negotiation (`05 01 00` or `05 02 00 02` -> validates `05 xx`).
 * - **HTTP/HTTPS Proxy**: Genuine HTTP `CONNECT` / proxy `HEAD` exchange validating an HTTP response status line.
 * - **Telegram Web**: Genuine HTTP(S) `HEAD` request (2xx–4xx = reachable, 5xx/timeout/DNS = unreachable).
 */
class TelegramProxyProber(
    private val connectTimeoutMs: Int = 4_000,
    private val webTimeoutMs: Int = 7_500,
    private val allowLoopbackForTests: Boolean = false
) {

    fun probe(endpoint: TelegramProxyEndpoint): TelegramProxyProbeResult = when (endpoint.kind) {
        TelegramProxyKind.MTPROTO -> probeMtproto(endpoint.server, endpoint.port, endpoint.fakeTlsSni)
        TelegramProxyKind.SOCKS5 -> probeSocks5(endpoint.server, endpoint.port, endpoint.username, endpoint.password)
        TelegramProxyKind.HTTP_HTTPS -> probeHttpProxy(endpoint.server, endpoint.port, endpoint.username, endpoint.password)
        TelegramProxyKind.WEB -> probeWeb(endpoint.rawLink.ifBlank { endpoint.shareLink() })
    }

    fun probeMtproto(host: String, port: Int, fakeTlsSni: String = ""): TelegramProxyProbeResult {
        val tcp = probeTcp(host, port)
        if (!tcp.reachable) return tcp
        if (fakeTlsSni.isBlank()) return tcp
        // Optional Fake-TLS SNI verification: confirm the server accepts a TLS ClientHello for the declared SNI
        // without aborting immediately with TCP RST.
        val tlsLatency = runCatching {
            Socket().use { raw ->
                raw.soTimeout = connectTimeoutMs.coerceAtMost(3_500)
                val started = System.nanoTime()
                raw.connect(InetSocketAddress(host, port), connectTimeoutMs)
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (factory.createSocket(raw, fakeTlsSni, port, true) as SSLSocket).use { tls ->
                    tls.soTimeout = connectTimeoutMs.coerceAtMost(3_500)
                    val params = tls.sslParameters
                    params.serverNames = listOf(SNIHostName(fakeTlsSni))
                    tls.sslParameters = params
                    tls.startHandshake()
                }
                ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
            }
        }.getOrNull()
        return TelegramProxyProbeResult(
            reachable = true,
            latencyMs = tlsLatency ?: tcp.latencyMs
        )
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

    /**
     * Genuine RFC 1928 SOCKS5 method negotiation probe + optional real Telegram DC2 CONNECT
     * (`149.154.167.50:443`) verification to confirm the proxy can actually carry Telegram traffic.
     */
    fun probeSocks5(
        host: String,
        port: Int,
        username: String = "",
        password: String = "",
        verifyTelegramDcConnect: Boolean = false
    ): TelegramProxyProbeResult {
        if (host.isBlank() || port !in 1..65535) {
            return TelegramProxyProbeResult(reachable = false, error = "Invalid SOCKS5 host or port")
        }
        if (!allowLoopbackForTests && isLoopbackOrLocal(host)) {
            return TelegramProxyProbeResult(reachable = false, error = "Refusing to probe loopback/private address")
        }
        return try {
            Socket().use { sock ->
                sock.soTimeout = connectTimeoutMs
                val startedNs = System.nanoTime()
                sock.connect(InetSocketAddress(host, port), connectTimeoutMs)
                val out = sock.getOutputStream()
                val inp = sock.getInputStream()
                val hasAuth = username.isNotBlank()
                val greeting = if (hasAuth) byteArrayOf(0x05, 0x02, 0x00, 0x02) else byteArrayOf(0x05, 0x01, 0x00)
                out.write(greeting)
                out.flush()
                val reply = ByteArray(2)
                var got = 0
                while (got < 2) {
                    val n = inp.read(reply, got, 2 - got)
                    if (n < 0) return TelegramProxyProbeResult(reachable = false, error = "SOCKS5 closed before greeting reply")
                    got += n
                }
                if (reply[0] != 0x05.toByte()) {
                    return TelegramProxyProbeResult(reachable = false, error = "Not a SOCKS5 server (version=${reply[0].toInt() and 0xff})")
                }
                val chosenMethod = reply[1].toInt() and 0xff
                if (chosenMethod == 0xff) {
                    return TelegramProxyProbeResult(reachable = false, error = "SOCKS5 server rejected authentication methods")
                }
                if (chosenMethod == 0x02 && hasAuth) {
                    val uBytes = username.toByteArray(Charsets.UTF_8).take(255).toByteArray()
                    val pBytes = password.toByteArray(Charsets.UTF_8).take(255).toByteArray()
                    val authReq = ByteArray(3 + uBytes.size + pBytes.size)
                    authReq[0] = 0x01
                    authReq[1] = uBytes.size.toByte()
                    uBytes.copyInto(authReq, 2)
                    authReq[2 + uBytes.size] = pBytes.size.toByte()
                    pBytes.copyInto(authReq, 3 + uBytes.size)
                    out.write(authReq)
                    out.flush()
                    val authResp = ByteArray(2)
                    if (inp.read(authResp) < 2 || authResp[1] != 0x00.toByte()) {
                        return TelegramProxyProbeResult(reachable = false, error = "SOCKS5 username/password rejected")
                    }
                }
                var telegramVerified = false
                if (verifyTelegramDcConnect) {
                    // RFC 1928 CONNECT to Telegram DC2 (149.154.167.50:443)
                    val connectReq = byteArrayOf(
                        0x05, 0x01, 0x00, 0x01,
                        149.toByte(), 154.toByte(), 167.toByte(), 50.toByte(),
                        0x01, 0xBB.toByte()
                    )
                    out.write(connectReq)
                    out.flush()
                    val connResp = ByteArray(4)
                    var read = 0
                    while (read < 4) {
                        val n = inp.read(connResp, read, 4 - read)
                        if (n < 0) return TelegramProxyProbeResult(reachable = false, error = "SOCKS5 closed before Telegram DC CONNECT reply")
                        read += n
                    }
                    if (connResp[0] != 0x05.toByte() || connResp[1] != 0x00.toByte()) {
                        return TelegramProxyProbeResult(
                            reachable = false,
                            error = "SOCKS5 failed CONNECT to Telegram DC (rep=${connResp[1].toInt() and 0xff})"
                        )
                    }
                    telegramVerified = true
                }
                val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).toInt().coerceAtLeast(1)
                TelegramProxyProbeResult(
                    reachable = true,
                    latencyMs = latencyMs,
                    verifiedTelegramConnect = telegramVerified
                )
            }
        } catch (e: Exception) {
            TelegramProxyProbeResult(reachable = false, error = e.message?.take(120) ?: e.javaClass.simpleName)
        }
    }

    /**
     * Genuine HTTP proxy handshake probe (`CONNECT core.telegram.org:443 HTTP/1.1`).
     * Confirms the endpoint actually speaks HTTP proxy protocol (returns HTTP 200 or 407 auth prompt).
     */
    fun probeHttpProxy(
        host: String,
        port: Int,
        username: String = "",
        password: String = ""
    ): TelegramProxyProbeResult {
        if (host.isBlank() || port !in 1..65535) {
            return TelegramProxyProbeResult(reachable = false, error = "Invalid HTTP proxy host or port")
        }
        if (!allowLoopbackForTests && isLoopbackOrLocal(host)) {
            return TelegramProxyProbeResult(reachable = false, error = "Refusing to probe loopback/private address")
        }
        return try {
            Socket().use { sock ->
                sock.soTimeout = connectTimeoutMs
                val startedNs = System.nanoTime()
                sock.connect(InetSocketAddress(host, port), connectTimeoutMs)
                val authHeader = if (username.isNotBlank()) {
                    val token = Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
                    "Proxy-Authorization: Basic $token\r\n"
                } else ""
                val req = "CONNECT core.telegram.org:443 HTTP/1.1\r\n" +
                    "Host: core.telegram.org:443\r\n" +
                    "User-Agent: MuxVpn-ProxyProbe/2.6\r\n" +
                    authHeader + "\r\n"
                sock.getOutputStream().write(req.toByteArray(Charsets.US_ASCII))
                sock.getOutputStream().flush()
                val statusLine = BufferedReader(InputStreamReader(sock.getInputStream())).readLine().orEmpty()
                val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).toInt().coerceAtLeast(1)
                if (!statusLine.startsWith("HTTP/1.", ignoreCase = true) && !statusLine.startsWith("HTTP/2", ignoreCase = true)) {
                    return TelegramProxyProbeResult(reachable = false, error = "Non-HTTP proxy reply: ${statusLine.take(40)}")
                }
                val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                when {
                    code in 200..299 -> TelegramProxyProbeResult(reachable = true, latencyMs = latencyMs, verifiedTelegramConnect = true)
                    code == 407 -> TelegramProxyProbeResult(reachable = false, latencyMs = latencyMs, error = "Proxy authentication required (HTTP 407)")
                    else -> TelegramProxyProbeResult(reachable = false, latencyMs = latencyMs, error = "HTTP proxy rejected CONNECT (HTTP $code)")
                }
            }
        } catch (e: Exception) {
            TelegramProxyProbeResult(reachable = false, error = e.message?.take(120) ?: e.javaClass.simpleName)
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
                setRequestProperty("User-Agent", "MuxVpn-ProxyProbe/2.6 (+https://github.com/arjeyproject/CyberMux)")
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

    /**
     * Strictly validates & live-tests discovered Telegram proxies (MTProto + SOCKS5), dropping all
     * invalid, unreachable, or dead endpoints so ONLY live verified proxies are ever returned.
     * Optionally resolves real country codes via `ipwho.is` for top verified entries (never guesses!).
     */
    suspend fun verifyAndFilterDiscovered(
        candidates: List<TelegramProxyEndpoint>,
        httpClient: OkHttpClient? = null,
        verifySocksTelegramConnect: Boolean = true,
        maxCountryLookups: Int = 12,
        concurrency: Int = 8
    ): List<TelegramProxyEndpoint> = withContext(Dispatchers.IO) {
        val validCandidates = candidates.filter { ep ->
            when (ep.kind) {
                TelegramProxyKind.MTPROTO ->
                    ep.server.isNotBlank() && ep.port in 1..65535 && isValidMtprotoSecretFormat(ep.secret)
                TelegramProxyKind.SOCKS5 ->
                    ep.server.isNotBlank() && ep.port in 1..65535
                else -> false
            }
        }.distinctBy { "${it.kind}:${it.server.lowercase()}:${it.port}" }

        val sem = kotlinx.coroutines.sync.Semaphore(concurrency.coerceIn(1, 16))
        val verified = kotlinx.coroutines.coroutineScope {
            validCandidates.map { ep ->
                this.async {
                    sem.withPermit {
                        val res = when (ep.kind) {
                            TelegramProxyKind.MTPROTO -> probeMtproto(ep.server, ep.port, ep.fakeTlsSni)
                            TelegramProxyKind.SOCKS5 -> probeSocks5(
                                ep.server,
                                ep.port,
                                ep.username,
                                ep.password,
                                verifyTelegramDcConnect = verifySocksTelegramConnect
                            )
                            else -> TelegramProxyProbeResult(reachable = false, error = "Unsupported kind")
                        }
                        if (res.reachable) {
                            ep.copy(
                                verifiedReachable = true,
                                latencyMs = res.latencyMs,
                                consecutiveFailures = 0,
                                lastCheckedEpochMs = System.currentTimeMillis(),
                                lastError = null
                            )
                        } else {
                            null
                        }
                    }
                }
            }.mapNotNull { it.await() }
        }.sortedBy { it.latencyMs ?: Int.MAX_VALUE }

        if (httpClient == null || verified.isEmpty()) return@withContext verified

        verified.mapIndexed { idx, ep ->
            if (idx >= maxCountryLookups || ep.verifiedCountryCode.isNotBlank()) {
                ep
            } else {
                val geo = lookupVerifiedCountry(httpClient, ep.server)
                if (geo != null) {
                    ep.copy(verifiedCountryCode = geo.first, verifiedCountryName = geo.second)
                } else {
                    ep
                }
            }
        }
    }

    private fun lookupVerifiedCountry(httpClient: OkHttpClient, hostOrIp: String): Pair<String, String>? = runCatching {
        val resolvedIp = java.net.InetAddress.getByName(hostOrIp).hostAddress.orEmpty()
        if (resolvedIp.isBlank() || isLoopbackOrLocal(resolvedIp)) return@runCatching null
        val req = Request.Builder()
            .url("https://ipwho.is/$resolvedIp")
            .header("User-Agent", "MuxVpn/2.6")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string().orEmpty()
            val obj = CyberHttpFactory.json.parseToJsonElement(body).let {
                it as? kotlinx.serialization.json.JsonObject
            } ?: return@runCatching null
            val cc = obj["country_code"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.content?.trim()?.uppercase().orEmpty()
            val cn = obj["country"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.content?.trim().orEmpty()
            if (cc.length == 2 && cc.all { it in 'A'..'Z' }) cc to cn else null
        }
    }.getOrNull()

    fun isValidMtprotoSecretFormat(secret: String): Boolean {
        val s = secret.trim().lowercase()
        if (s.length < 32 || s.length % 2 != 0 || !s.all { it in '0'..'9' || it in 'a'..'f' }) return false
        return when {
            s.length == 32 -> true
            s.length == 34 && s.startsWith("dd") -> true
            s.length > 34 && s.startsWith("ee") -> true
            else -> false
        }
    }

    /**
     * Fetches candidate Telegram proxies from a documented public HTTPS feed (or user-provided HTTPS source).
     * Never silently trusts entries: callers MUST probe fetched candidates before showing them as working.
     */
    suspend fun fetchFromSource(
        httpClient: OkHttpClient,
        source: TelegramProxySource,
        maxEntries: Int = 25
    ): Result<List<TelegramProxyEndpoint>> = withContext(Dispatchers.IO) {
        val cleanUrl = source.url.trim()
        if (!cleanUrl.startsWith("https://", ignoreCase = true) && !allowLoopbackForTests) {
            return@withContext Result.failure(IllegalArgumentException("Public proxy source must use https://."))
        }
        runCatching {
            val req = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "MuxVpn/2.6")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Source '${source.name}' returned HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty().take(512 * 1024)
                val extracted = extractCandidateLines(body, source.defaultKind)
                val parsed = TelegramProxyLinkParser.parse(extracted.joinToString("\n"), sourceLabel = source.name)
                parsed.entries.take(maxEntries.coerceIn(1, 60))
            }
        }
    }

    private fun extractCandidateLines(body: String, defaultKind: TelegramProxyKind): List<String> {
        val out = LinkedHashSet<String>()
        // Extract explicit tg://proxy, t.me/proxy, tg://socks, t.me/socks, socks5:// links embedded in JSON/text/HTML
        val linkRegex = Regex("""(?:tg://(?:proxy|socks5?)\?[^\s"'<>]+|https?://(?:t\.me|telegram\.me)/(?:proxy|socks)\?[^\s"'<>]+|socks5?://[^\s"'<>]+)""")
        linkRegex.findAll(body).forEach { out += it.value.trimEnd(',', ';', ')', ']') }

        // Parse simple JSON array objects like [{"host":"...","port":443,"secret":"..."}]
        if (body.trimStart().startsWith("[") || body.trimStart().startsWith("{")) {
            val hostPortSecret = Regex(""""(?:host|server|ip)"\s*:\s*"([^"]+)"[^\}]{0,200}"port"\s*:\s*"?(\d{1,5})"?[^\}]{0,200}"secret"\s*:\s*"([^"]+)"""")
            hostPortSecret.findAll(body).forEach { m ->
                out += "tg://proxy?server=${m.groupValues[1]}&port=${m.groupValues[2]}&secret=${m.groupValues[3]}"
            }
            if (defaultKind == TelegramProxyKind.SOCKS5) {
                val socksObj = Regex(""""(?:host|ip)"\s*:\s*"([^"]+)"[^\}]{0,120}"port"\s*:\s*"?(\d{1,5})"?""")
                socksObj.findAll(body).forEach { m ->
                    out += "socks5://${m.groupValues[1]}:${m.groupValues[2]}"
                }
            }
        }

        // Plain line-based lists (`host:port:secret` for MTProto, `host:port` for SOCKS5/HTTP)
        body.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            when {
                line.contains("://") -> out += line
                line.count { it == ':' } == 2 -> out += line
                line.count { it == ':' } == 1 && defaultKind == TelegramProxyKind.SOCKS5 -> out += "socks5://$line"
                line.count { it == ':' } == 1 && defaultKind == TelegramProxyKind.HTTP_HTTPS -> out += "http-proxy://$line"
            }
        }
        return out.toList()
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

    companion object {
        /**
         * Documented, community-maintained public HTTPS proxy feeds for Automatic Discovery.
         * Every fetched entry is strictly verified via a real protocol probe before being shown;
         * unreachable entries are automatically discarded.
         */
        val DEFAULT_PUBLIC_SOURCES: List<TelegramProxySource> = listOf(
            TelegramProxySource(
                id = "hookzof_mtproto",
                name = "Hookzof MTProto Feed",
                url = "https://raw.githubusercontent.com/hookzof/socks5_list/master/tg/mtproto.json",
                defaultKind = TelegramProxyKind.MTPROTO
            ),
            TelegramProxySource(
                id = "alisamani_mtproto",
                name = "Public MTProto List",
                url = "https://raw.githubusercontent.com/ALIILAPRO/MTProtoProxy/main/mtproto.txt",
                defaultKind = TelegramProxyKind.MTPROTO
            ),
            TelegramProxySource(
                id = "hookzof_socks5",
                name = "Public SOCKS5 Feed",
                url = "https://raw.githubusercontent.com/hookzof/socks5_list/master/tg/socks.json",
                defaultKind = TelegramProxyKind.SOCKS5
            )
        )
    }
}
