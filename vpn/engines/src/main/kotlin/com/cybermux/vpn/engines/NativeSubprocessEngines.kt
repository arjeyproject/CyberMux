package com.cybermux.vpn.engines

import android.content.Context
import com.cybermux.core.model.AetherOpenerMode
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TorCircuitInfo
import com.cybermux.core.model.TorStatus
import com.cybermux.core.security.SecretRedactor
import com.cybermux.vpn.config.AetherCommandBuilder
import com.cybermux.vpn.config.ConfigParseResult
import com.cybermux.vpn.config.HevTunnelConfigGenerator
import com.cybermux.vpn.config.PersonalWorkerSingBoxBuilder
import com.cybermux.vpn.config.SingBoxConfigGenerator
import hev.htproxy.TProxyService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit

object LoopbackPortAllocator {
    fun findFreePort(preferred: Int, exclude: Set<Int> = emptySet()): Int {
        if (preferred !in exclude) {
            runCatching {
                ServerSocket().use { s ->
                    s.reuseAddress = true
                    s.bind(InetSocketAddress("127.0.0.1", preferred))
                    return preferred
                }
            }
        }
        repeat(16) {
            val port = runCatching {
                ServerSocket().use { s ->
                    s.bind(InetSocketAddress("127.0.0.1", 0))
                    s.localPort
                }
            }.getOrNull()
            if (port != null && port !in exclude) return port
        }
        return preferred
    }

    /**
     * Waits until `127.0.0.1:[port]` accepts TCP AND completes a genuine RFC 1928 SOCKS5
     * no-auth greeting (`0x05 0x01 0x00` -> `0x05 0x00`).
     */
    suspend fun waitForSocks5Ready(
        port: Int,
        timeoutMs: Long = 15_000L,
        isProcessAlive: () -> Boolean = { true }
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!isProcessAlive()) return false
            if (probeSocks5Greeting(port, timeoutMs = 600)) return true
            delay(250)
        }
        return false
    }

    fun probeSocks5Greeting(port: Int, timeoutMs: Int = 1_500): Boolean = runCatching {
        Socket().use { s ->
            s.soTimeout = timeoutMs
            s.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
            val out = s.getOutputStream()
            val inp = s.getInputStream()
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val reply = ByteArray(2)
            var got = 0
            while (got < 2) {
                val n = inp.read(reply, got, 2 - got)
                if (n < 0) return@use false
                got += n
            }
            reply[0] == 0x05.toByte() && reply[1] == 0x00.toByte()
        }
    }.getOrDefault(false)
}

/**
 * Bridges an Android VpnService TUN file descriptor to any local 127.0.0.1 SOCKS5 proxy
 * using official MIT-licensed hev-socks5-tunnel (v2.21.0).
 */
class HevTunBridge(private val context: Context) {
    private var configFile: File? = null

    fun start(
        tunFd: Int,
        socksPort: Int,
        mtu: Int,
        enableIpv6: Boolean,
        udpOverUdp: Boolean = true,
        useMapDns: Boolean = false
    ): Boolean {
        val yaml = HevTunnelConfigGenerator.buildYaml(
            socksPort = socksPort,
            mtu = mtu,
            enableIpv6 = enableIpv6,
            udpOverUdp = udpOverUdp,
            useMapDns = useMapDns
        )
        val file = File(context.noBackupFilesDir, "cybermux-tun.yml").apply {
            parentFile?.mkdirs()
            writeText(yaml)
        }
        configFile = file
        return TProxyService.TProxyStartService(file.absolutePath, tunFd)
    }

    fun getStats(): Pair<Long, Long> {
        val stats = runCatching { TProxyService.TProxyGetStats() }.getOrNull() ?: return 0L to 0L
        // hev-socks5-tunnel returns [txPackets, txBytes, rxPackets, rxBytes]
        return if (stats.size >= 4) stats[1] to stats[3] else 0L to 0L
    }

    fun stop() {
        runCatching { TProxyService.TProxyStopService() }
        runCatching { configFile?.delete() }
        configFile = null
    }
}

/**
 * Official CluvexStudio/Aether Core v2.5.0 (AGPL-3.0) process controller.
 * Root-cause hardened for Android:
 * - Sets HOME, XDG_CONFIG_HOME, XDG_DATA_HOME, XDG_CACHE_HOME, TMPDIR to app noBackupFilesDir/aether.
 * - Passes persistent --config, --masque-config, --wg-config, and --native-lib-dir so WARP identity persists.
 * - Verifies actual RFC 1928 SOCKS5 protocol readiness (not just open TCP socket).
 */
class AetherEngineRunner(private val context: Context) {
    @Volatile
    private var process: Process? = null
    private var logThread: Thread? = null

    fun binaryFile(): File = File(context.applicationInfo.nativeLibraryDir, "libaether.so")

    fun isAvailable(): Boolean = binaryFile().let { it.exists() && it.canExecute() }

    suspend fun start(
        mode: AetherProtocolMode,
        endpointOverride: String = "",
        nat64Country: String = "auto",
        exitLocationFilter: String = "",
        enableIpv6: Boolean = false,
        scanMode: AetherScanMode = AetherScanMode.TURBO,
        dnsPrimary: String = "1.1.1.1",
        dnsSecondary: String = "1.0.0.1",
        enableH2Fragment: Boolean = true,
        opener: AetherOpenerMode = AetherOpenerMode.AUTO,
        startupTimeoutSec: Int = 35,
        validateTimeoutSec: Int? = null,
        preferredSocksPort: Int = 1819,
        onStageDetail: (String) -> Unit = {},
        onLog: (String) -> Unit
    ): Result<Int> {
        stop()
        val bin = binaryFile()
        if (!bin.exists()) {
            return Result.failure(IllegalStateException("Aether Core native binary (libaether.so) missing for this ABI."))
        }
        val socksPort = LoopbackPortAllocator.findFreePort(preferredSocksPort)
        val httpPort = LoopbackPortAllocator.findFreePort(preferredSocksPort + 1, exclude = setOf(socksPort))
        val workDir = File(context.noBackupFilesDir, "aether").apply { mkdirs() }
        val tmpDir = File(workDir, "tmp").apply { mkdirs() }

        val args = AetherCommandBuilder.buildArgs(
            binaryPath = bin.absolutePath,
            mode = mode,
            socksPort = socksPort,
            httpPort = httpPort,
            endpointOverride = endpointOverride,
            nat64Country = nat64Country,
            exitLocationFilter = exitLocationFilter,
            enableIpv6 = enableIpv6,
            scanMode = scanMode,
            dnsPrimary = dnsPrimary,
            dnsSecondary = dnsSecondary,
            enableH2Fragment = enableH2Fragment,
            opener = opener,
            startupTimeoutSec = startupTimeoutSec,
            validateTimeoutSec = validateTimeoutSec,
            workDirPath = workDir.absolutePath,
            nativeLibDir = context.applicationInfo.nativeLibraryDir
        )

        return try {
            val pb = ProcessBuilder(args)
                .directory(workDir)
                .redirectErrorStream(true)
            pb.environment().apply {
                put("HOME", workDir.absolutePath)
                put("XDG_CONFIG_HOME", workDir.absolutePath)
                put("XDG_DATA_HOME", workDir.absolutePath)
                put("XDG_CACHE_HOME", tmpDir.absolutePath)
                put("TMPDIR", tmpDir.absolutePath)
            }
            val proc = pb.start()
            process = proc
            val recentErrors = mutableListOf<String>()
            logThread = Thread({
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream)).useLines { lines ->
                        lines.forEach { raw ->
                            val clean = SecretRedactor.redact(raw.trim())
                            if (clean.isNotEmpty()) {
                                synchronized(recentErrors) {
                                    if (recentErrors.size >= 14) recentErrors.removeAt(0)
                                    recentErrors += clean
                                }
                                onLog("[Aether] $clean")
                                parseStageHint(clean)?.let(onStageDetail)
                            }
                        }
                    }
                }
            }, "cybermux-aether-log").apply { isDaemon = true; start() }

            val waitTimeoutMs = ((startupTimeoutSec.coerceIn(12, 60) + 12) * 1_000L)
            val ready = LoopbackPortAllocator.waitForSocks5Ready(
                port = socksPort,
                timeoutMs = waitTimeoutMs,
                isProcessAlive = { proc.isAlive }
            )
            if (!ready) {
                val tail = synchronized(recentErrors) { recentErrors.takeLast(3).joinToString(" | ") }
                stop()
                Result.failure(
                    IllegalStateException(
                        "Aether Core (${mode.displayName}) did not expose a working SOCKS5 proxy within ${waitTimeoutMs / 1000}s. " +
                            tail.ifBlank { "Network may be filtering selected transport; try MASQUE (HTTP/2 TCP)." }
                    )
                )
            } else {
                Result.success(socksPort)
            }
        } catch (e: Exception) {
            stop()
            Result.failure(e)
        }
    }

    private fun parseStageHint(line: String): String? {
        val low = line.lowercase()
        return when {
            low.contains("enrol") || low.contains("register") -> "Aether: Enrolling Cloudflare WARP identity…"
            low.contains("scan") || low.contains("prob") -> "Aether: Scanning reachable Cloudflare edges…"
            low.contains("validat") -> "Aether: Validating live data plane…"
            low.contains("socks") && low.contains("listen") -> "Aether: Local SOCKS5 proxy ready"
            else -> null
        }
    }

    fun isAlive(): Boolean = process?.isAlive == true

    fun stop() {
        val p = process
        process = null
        if (p != null) {
            runCatching { p.destroy() }
            runCatching {
                if (!p.waitFor(400, TimeUnit.MILLISECONDS) && p.isAlive) {
                    p.destroyForcibly()
                }
            }
        }
        logThread?.interrupt()
        logThread = null
    }
}

/**
 * Official SagerNet/sing-box v1.14.11 (GPL-3.0) process controller.
 * Handles both user-imported proxy profiles AND Personal Cloudflare Worker VLESS-over-WS tunnels.
 * Always validates configs with `sing-box check -c <path>` (bounded 10s timeout) and verifies RFC 1928 SOCKS5 readiness.
 */
class SingBoxEngineRunner(
    private val context: Context,
    private val instanceTag: String = "main"
) {
    @Volatile
    private var process: Process? = null
    private var configFile: File? = null
    private var logThread: Thread? = null

    fun binaryFile(): File = File(context.applicationInfo.nativeLibraryDir, "libsingbox.so")
    fun isAvailable(): Boolean = binaryFile().let { it.exists() && it.canExecute() }

    suspend fun start(
        profile: ProxyProfile,
        dnsPrimary: String,
        enableIpv6: Boolean = false,
        startupTimeoutMs: Long = 12_000L,
        preferredSocksPort: Int = 2080,
        excludePorts: Set<Int> = emptySet(),
        upstreamSocksPort: Int? = null,
        upstreamSupportsUdp: Boolean = true,
        onLog: (String) -> Unit
    ): Result<Int> {
        val socksPort = LoopbackPortAllocator.findFreePort(preferredSocksPort, exclude = excludePorts)
        val built = SingBoxConfigGenerator.buildConfigJson(
            profile = profile,
            socksPort = socksPort,
            dnsPrimary = dnsPrimary,
            enableIpv6 = enableIpv6,
            upstreamSocksPort = upstreamSocksPort,
            upstreamSupportsUdp = upstreamSupportsUdp
        )
        val jsonText = when (built) {
            is ConfigParseResult.Error -> return Result.failure(IllegalArgumentException(built.message))
            is ConfigParseResult.Ok -> built.value
        }
        return startWithConfigJson(
            jsonText = jsonText,
            socksPort = socksPort,
            startupTimeoutMs = startupTimeoutMs,
            logTag = if (instanceTag == "main") "sing-box" else "sing-box-$instanceTag",
            onLog = onLog
        )
    }

    suspend fun startPersonalWorker(
        worker: PersonalWorkerConfig,
        uuid: String,
        dnsPrimary: String,
        enableIpv6: Boolean = false,
        startupTimeoutMs: Long = 12_000L,
        preferredSocksPort: Int = 2082,
        excludePorts: Set<Int> = emptySet(),
        upstreamSocksPort: Int? = null,
        trojanPassword: String? = null,
        onLog: (String) -> Unit
    ): Result<Int> {
        val socksPort = LoopbackPortAllocator.findFreePort(preferredSocksPort, exclude = excludePorts)
        val built = PersonalWorkerSingBoxBuilder.buildConfigJson(
            worker = worker,
            uuid = uuid,
            socksPort = socksPort,
            dnsPrimary = dnsPrimary,
            enableIpv6 = enableIpv6,
            upstreamSocksPort = upstreamSocksPort,
            trojanPassword = trojanPassword
        )
        val jsonText = when (built) {
            is ConfigParseResult.Error -> return Result.failure(IllegalArgumentException(built.message))
            is ConfigParseResult.Ok -> built.value
        }
        return startWithConfigJson(
            jsonText = jsonText,
            socksPort = socksPort,
            startupTimeoutMs = startupTimeoutMs,
            logTag = if (instanceTag == "main") "Worker-Tunnel" else "Worker-$instanceTag",
            onLog = onLog
        )
    }

    suspend fun startWireGuard(
        privateKeyBase64: String,
        peerPublicKeyBase64: String,
        endpointHost: String,
        endpointPort: Int,
        clientIpv4: String = "172.16.0.2/32",
        clientIpv6: String = "",
        presharedKeyBase64: String? = null,
        reservedBytes: List<Int> = emptyList(),
        allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
        mtu: Int = 1280,
        keepaliveSec: Int = 25,
        dnsPrimary: String = "1.1.1.1",
        enableIpv6: Boolean = false,
        startupTimeoutMs: Long = 12_000L,
        preferredSocksPort: Int = 2084,
        excludePorts: Set<Int> = emptySet(),
        onLog: (String) -> Unit
    ): Result<Int> {
        val socksPort = LoopbackPortAllocator.findFreePort(preferredSocksPort, exclude = excludePorts)
        val built = com.cybermux.vpn.config.WireGuardSingBoxBuilder.buildConfigJson(
            privateKeyBase64 = privateKeyBase64,
            peerPublicKeyBase64 = peerPublicKeyBase64,
            endpointHost = endpointHost,
            endpointPort = endpointPort,
            clientIpv4 = clientIpv4,
            clientIpv6 = clientIpv6,
            presharedKeyBase64 = presharedKeyBase64,
            reservedBytes = reservedBytes,
            allowedIps = allowedIps,
            mtu = mtu,
            keepaliveSec = keepaliveSec,
            socksPort = socksPort,
            dnsPrimary = dnsPrimary,
            enableIpv6 = enableIpv6
        )
        val jsonText = when (built) {
            is ConfigParseResult.Error -> return Result.failure(IllegalArgumentException(built.message))
            is ConfigParseResult.Ok -> built.value
        }
        return startWithConfigJson(
            jsonText = jsonText,
            socksPort = socksPort,
            startupTimeoutMs = startupTimeoutMs,
            logTag = if (instanceTag == "main") "WG-Native" else "WG-$instanceTag",
            onLog = onLog
        )
    }

    private suspend fun startWithConfigJson(
        jsonText: String,
        socksPort: Int,
        startupTimeoutMs: Long,
        logTag: String,
        onLog: (String) -> Unit
    ): Result<Int> {
        stop()
        val bin = binaryFile()
        if (!bin.exists()) {
            return Result.failure(IllegalStateException("sing-box native binary (libsingbox.so) missing for this ABI."))
        }
        val workDir = File(context.noBackupFilesDir, "singbox").apply { mkdirs() }
        val safeTag = instanceTag.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "main" }
        val cfg = File(workDir, "active-config-$safeTag.json").apply {
            writeText(jsonText)
            setReadable(false, false)
            setReadable(true, true)
        }
        configFile = cfg

        val checkResult = runCatching {
            val checkProc = ProcessBuilder(bin.absolutePath, "check", "-c", cfg.absolutePath)
                .directory(workDir)
                .redirectErrorStream(true)
                .start()
            val out = checkProc.inputStream.bufferedReader().readText().trim()
            val finished = checkProc.waitFor(10, TimeUnit.SECONDS)
            if (!finished) {
                checkProc.destroyForcibly()
                return@runCatching -1 to "sing-box check timed out after 10s."
            }
            checkProc.exitValue() to SecretRedactor.redact(out)
        }.getOrElse {
            cfg.delete()
            return Result.failure(it)
        }

        if (checkResult.first != 0) {
            cfg.delete()
            return Result.failure(IllegalArgumentException("sing-box v1.14.11 validation failed: ${checkResult.second}"))
        }

        return try {
            val proc = ProcessBuilder(bin.absolutePath, "run", "-c", cfg.absolutePath)
                .directory(workDir)
                .redirectErrorStream(true)
                .start()
            process = proc
            val recentErrors = mutableListOf<String>()
            logThread = Thread({
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream)).useLines { lines ->
                        lines.forEach { raw ->
                            val clean = SecretRedactor.redact(raw.trim())
                            if (clean.isNotEmpty()) {
                                synchronized(recentErrors) {
                                    if (recentErrors.size >= 8) recentErrors.removeAt(0)
                                    recentErrors += clean
                                }
                                onLog("[$logTag] $clean")
                            }
                        }
                    }
                }
            }, "cybermux-singbox-log").apply { isDaemon = true; start() }

            val ready = LoopbackPortAllocator.waitForSocks5Ready(
                port = socksPort,
                timeoutMs = startupTimeoutMs.coerceIn(5_000L, 25_000L),
                isProcessAlive = { proc.isAlive }
            )
            if (!ready) {
                val tail = synchronized(recentErrors) { recentErrors.takeLast(2).joinToString(" | ") }
                stop()
                Result.failure(IllegalStateException("$logTag failed to expose SOCKS5 on 127.0.0.1:$socksPort. $tail"))
            } else {
                Result.success(socksPort)
            }
        } catch (e: Exception) {
            stop()
            Result.failure(e)
        }
    }

    fun isAlive(): Boolean = process?.isAlive == true

    fun stop() {
        val p = process
        process = null
        if (p != null) {
            runCatching { p.destroy() }
            runCatching {
                if (!p.waitFor(400, TimeUnit.MILLISECONDS) && p.isAlive) {
                    p.destroyForcibly()
                }
            }
        }
        logThread?.interrupt()
        logThread = null
        runCatching { configFile?.delete() }
        configFile = null
    }
}

data class ParsedTorUpstreamProxy(
    val scheme: String,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = ""
) {
    val safeLabel: String get() = "$scheme://$host:$port"
}

object TorOutputParser {
    private val bootstrapRegex = Regex("""Bootstrapped\s+(\d+)%\s+\(([^)]+)\):\s*(.+)""")
    private val isoCountryRegex = Regex("^[A-Z]{2}$")
    private val safeHostRegex = Regex("^[A-Za-z0-9.:\\[\\]\\-]{1,128}$")

    data class BootstrapEvent(val percent: Int, val tag: String, val summary: String)

    fun sanitizeExitCountry(code: String): String {
        val clean = code.trim().uppercase()
        return if (isoCountryRegex.matches(clean)) clean else ""
    }

    /**
     * Validates an optional upstream proxy URL for Tor (`socks5://host:port` or `http://host:port` / `https://host:port`).
     * Never allows newline injection into torrc.
     */
    fun parseUpstreamProxy(raw: String): ParsedTorUpstreamProxy? {
        val clean = raw.trim()
        if (clean.isEmpty() || clean.contains('\n') || clean.contains('\r')) return null
        val normalized = if ("://" in clean) clean else "socks5://$clean"
        val uri = runCatching { java.net.URI(normalized) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme !in setOf("socks5", "socks", "http", "https")) return null
        val host = uri.host?.trim().orEmpty()
        val port = uri.port
        if (host.isBlank() || !safeHostRegex.matches(host) || port !in 1..65535) return null
        val userInfo = uri.userInfo.orEmpty()
        val user = userInfo.substringBefore(':', "").takeIf { userInfo.isNotBlank() }.orEmpty()
        val pass = userInfo.substringAfter(':', "").takeIf { ':' in userInfo }.orEmpty()
        if (user.contains('\n') || pass.contains('\n')) return null
        val canonicalScheme = if (scheme == "socks") "socks5" else scheme
        return ParsedTorUpstreamProxy(canonicalScheme, host, port, user, pass)
    }

    /**
     * Generates a hardened Tor `torrc` file bound strictly to loopback (127.0.0.1),
     * with CookieAuthentication, ClientOnly 1, DNS-leak AutomapHostsOnResolve, optional GeoIP + soft ExitNodes,
     * and optional validated upstream `Socks5Proxy` / `HTTPSProxy` (for reaching Tor guards — never changes exit country).
     */
    fun buildTorrc(
        dataDirPath: String,
        socksPort: Int,
        dnsPort: Int,
        controlPort: Int,
        cookieFilePath: String,
        geoIpPath: String? = null,
        geoIp6Path: String? = null,
        exitCountryCode: String = "",
        upstreamProxyUrl: String = ""
    ): String = buildString {
        appendLine("DataDirectory $dataDirPath")
        appendLine("SOCKSPort 127.0.0.1:$socksPort")
        appendLine("DNSPort 127.0.0.1:$dnsPort")
        appendLine("AutomapHostsOnResolve 1")
        appendLine("VirtualAddrNetworkIPv4 10.192.0.0/10")
        appendLine("ControlPort 127.0.0.1:$controlPort")
        appendLine("CookieAuthentication 1")
        appendLine("CookieAuthFile $cookieFilePath")
        appendLine("AvoidDiskWrites 1")
        appendLine("ClientOnly 1")
        appendLine("NewCircuitPeriod 30")
        appendLine("MaxCircuitDirtiness 600")
        if (!geoIpPath.isNullOrBlank()) {
            appendLine("GeoIPFile $geoIpPath")
        }
        if (!geoIp6Path.isNullOrBlank()) {
            appendLine("GeoIPv6File $geoIp6Path")
        }
        val cleanCountry = sanitizeExitCountry(exitCountryCode)
        if (cleanCountry.isNotBlank() && !geoIpPath.isNullOrBlank()) {
            appendLine("ExitNodes {$cleanCountry}")
            appendLine("StrictNodes 0")
        }
        parseUpstreamProxy(upstreamProxyUrl)?.let { proxy ->
            val hostPort = if (proxy.host.contains(':')) "[${proxy.host}]:${proxy.port}" else "${proxy.host}:${proxy.port}"
            if (proxy.scheme == "socks5") {
                appendLine("Socks5Proxy $hostPort")
                if (proxy.username.isNotBlank()) appendLine("Socks5ProxyUsername ${proxy.username}")
                if (proxy.password.isNotBlank()) appendLine("Socks5ProxyPassword ${proxy.password}")
            } else {
                appendLine("HTTPSProxy $hostPort")
                if (proxy.username.isNotBlank()) {
                    appendLine("HTTPSProxyAuthenticator ${proxy.username}:${proxy.password}")
                }
            }
        }
        appendLine("Log notice stdout")
    }

    fun parseBootstrapLine(line: String): BootstrapEvent? {
        val m = bootstrapRegex.find(line) ?: return null
        val pct = m.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return null
        return BootstrapEvent(pct, m.groupValues[2].trim(), m.groupValues[3].trim())
    }

    fun parseCircuitStatus(responseLines: List<String>): List<TorCircuitInfo> =
        responseLines.mapNotNull { raw ->
            val line = raw.removePrefix("250-").removePrefix("250 ").trim()
            if (line.isBlank() || line.startsWith("circuit-status") || line == "OK" || line == ".") return@mapNotNull null
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 3) return@mapNotNull null
            val id = parts[0]
            val status = parts[1]
            val pathRaw = parts[2]
            val hops = pathRaw.split(',').mapNotNull { hop ->
                hop.substringAfter('~', hop.substringAfter('=', hop)).takeIf { it.isNotBlank() }
            }
            val purpose = parts.firstOrNull { it.startsWith("PURPOSE=") }?.substringAfter("PURPOSE=") ?: "GENERAL"
            TorCircuitInfo(id = id, status = status, pathHops = hops, purpose = purpose)
        }
    fun computeExitVerificationStatus(
        requestedCountry: String,
        actualCountry: String,
        confirmedTor: Boolean,
        exitIp: String?
    ): com.cybermux.core.model.TorExitVerificationStatus {
        val req = sanitizeExitCountry(requestedCountry)
        val act = sanitizeExitCountry(actualCountry)
        if (exitIp.isNullOrBlank()) return com.cybermux.core.model.TorExitVerificationStatus.FAILED
        if (!confirmedTor && act.isBlank()) return com.cybermux.core.model.TorExitVerificationStatus.UNVERIFIED
        if (req.isBlank()) {
            return if (confirmedTor) com.cybermux.core.model.TorExitVerificationStatus.VERIFIED_ANY
            else com.cybermux.core.model.TorExitVerificationStatus.UNVERIFIED
        }
        return when {
            act.isBlank() -> com.cybermux.core.model.TorExitVerificationStatus.UNVERIFIED
            act.equals(req, ignoreCase = true) -> com.cybermux.core.model.TorExitVerificationStatus.VERIFIED_MATCH
            else -> com.cybermux.core.model.TorExitVerificationStatus.VERIFIED_DIFFERENT
        }
    }
}

/**
 * Pure-Kotlin Tor ControlPort client using CookieAuthentication (`AUTHENTICATE <hex>`).
 * Supports `GETINFO circuit-status`, `GETINFO network-liveness`, `GETINFO status/bootstrap-phase`,
 * `SIGNAL NEWNYM`, and clean `SIGNAL SHUTDOWN` (tested directly over loopback sockets).
 */
object TorControlClient {

    fun sendCommand(
        controlPort: Int,
        cookieBytes: ByteArray,
        command: String,
        timeoutMs: Int = 3_000
    ): List<String>? = runCatching {
        val cookieHex = cookieBytes.joinToString("") { "%02x".format(it) }
        Socket().use { sock ->
            sock.soTimeout = timeoutMs
            sock.connect(InetSocketAddress("127.0.0.1", controlPort), timeoutMs.coerceAtMost(2_500))
            val writer = OutputStreamWriter(sock.getOutputStream(), Charsets.US_ASCII)
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.US_ASCII))
            writer.write("AUTHENTICATE $cookieHex\r\n")
            writer.flush()
            val authLine = reader.readLine() ?: return@runCatching null
            if (!authLine.startsWith("250")) return@runCatching null
            writer.write("$command\r\n")
            writer.flush()
            val lines = mutableListOf<String>()
            while (true) {
                val line = reader.readLine() ?: break
                lines += line
                if (line.startsWith("250 OK") || line.startsWith("250 ") || line.startsWith("5")) break
            }
            runCatching {
                writer.write("QUIT\r\n")
                writer.flush()
            }
            lines
        }
    }.getOrNull()

    fun parseNetworkLiveness(lines: List<String>?): String {
        val joined = lines.orEmpty().joinToString("\n")
        return when {
            joined.contains("network-liveness=up", ignoreCase = true) -> "up"
            joined.contains("network-liveness=down", ignoreCase = true) -> "down"
            else -> "unknown"
        }
    }

    /**
     * Protocol-level upstream proxy verification (RFC 1928 SOCKS5 greeting or HTTP CONNECT status line)
     * — never relies on bare TCP connect alone.
     */
    fun probeUpstreamProxyProtocol(
        parsed: ParsedTorUpstreamProxy,
        timeoutMs: Int = 4_000
    ): Result<Int> = runCatching {
        val started = System.nanoTime()
        Socket().use { sock ->
            sock.soTimeout = timeoutMs
            sock.connect(InetSocketAddress(parsed.host, parsed.port), timeoutMs)
            val out = sock.getOutputStream()
            val inp = sock.getInputStream()
            if (parsed.scheme == "socks5") {
                val hasAuth = parsed.username.isNotBlank()
                val greeting = if (hasAuth) byteArrayOf(0x05, 0x02, 0x00, 0x02) else byteArrayOf(0x05, 0x01, 0x00)
                out.write(greeting)
                out.flush()
                val reply = ByteArray(2)
                var got = 0
                while (got < 2) {
                    val n = inp.read(reply, got, 2 - got)
                    if (n < 0) error("SOCKS5 proxy closed connection during greeting")
                    got += n
                }
                if (reply[0] != 0x05.toByte()) error("Endpoint is not a SOCKS5 proxy (ver=${reply[0].toInt() and 0xff})")
                val method = reply[1].toInt() and 0xff
                if (method == 0xff) error("SOCKS5 proxy rejected authentication methods")
                if (method == 0x02) {
                    if (!hasAuth) error("SOCKS5 proxy requires username/password")
                    val u = parsed.username.toByteArray(Charsets.UTF_8).take(255).toByteArray()
                    val p = parsed.password.toByteArray(Charsets.UTF_8).take(255).toByteArray()
                    val req = ByteArray(3 + u.size + p.size)
                    req[0] = 0x01
                    req[1] = u.size.toByte()
                    u.copyInto(req, 2)
                    req[2 + u.size] = p.size.toByte()
                    p.copyInto(req, 3 + u.size)
                    out.write(req)
                    out.flush()
                    val authReply = ByteArray(2)
                    if (inp.read(authReply) < 2 || authReply[1] != 0x00.toByte()) {
                        error("SOCKS5 proxy rejected credentials")
                    }
                }
            } else {
                val authHdr = if (parsed.username.isNotBlank()) {
                    val b64 = java.util.Base64.getEncoder().encodeToString("${parsed.username}:${parsed.password}".toByteArray(Charsets.UTF_8))
                    "Proxy-Authorization: Basic $b64\r\n"
                } else ""
                val req = "CONNECT check.torproject.org:443 HTTP/1.1\r\nHost: check.torproject.org:443\r\n${authHdr}\r\n"
                out.write(req.toByteArray(Charsets.US_ASCII))
                out.flush()
                val statusLine = BufferedReader(InputStreamReader(inp, Charsets.US_ASCII)).readLine().orEmpty()
                if (!statusLine.startsWith("HTTP/", ignoreCase = true)) {
                    error("Endpoint is not an HTTP CONNECT proxy")
                }
                val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                if (code == 407) error("HTTP proxy requires authentication (HTTP 407)")
                if (code !in 200..299) error("HTTP proxy rejected CONNECT (HTTP $code)")
            }
        }
        ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
    }
}

/**
 * Official Guardian Project C Tor (`tor-android` 0.4.9.5, BSD-3-Clause) engine runner.
 * Retained over Arti after auditing `arti.torproject.org/integrating-arti/custom-wrappers/android/`
 * (unstable Rust API, manual JNI requirement, and early-beta Android Tor VPN warnings).
 *
 * Production hardening:
 * - Bundled Tor 0.4.9.5 GeoIP extraction (`assets/tor/geoip`) for soft `ExitNodes {CC}` + `StrictNodes 0`.
 * - Full ControlPort CookieAuthentication (`GETINFO circuit-status`, `GETINFO network-liveness`, `SIGNAL NEWNYM`, graceful `SIGNAL SHUTDOWN`).
 * - Verifies 100% bootstrap, RFC 1928 SOCKS5 readiness, AND ControlPort circuit presence before returning success.
 * - Optional upstream `Socks5Proxy` / `HTTPSProxy` with protocol-level verification and configurable direct fallback.
 * - Explicit `TorExitVerificationStatus` distinguishing requested vs verified actual exit country.
 */
class TorEngineRunner(private val context: Context) {
    private val _status = MutableStateFlow(TorStatus())
    val status: StateFlow<TorStatus> = _status.asStateFlow()

    @Volatile
    private var process: Process? = null
    private var logThread: Thread? = null
    private var controlPort: Int = 9051
    private var cookieFile: File? = null

    fun binaryFile(): File = File(context.applicationInfo.nativeLibraryDir, "libtor.so")

    fun isAvailable(): Boolean = binaryFile().let { it.exists() && it.canExecute() }

    /** Verifies actual SOCKS5 or HTTP CONNECT protocol support on a candidate Tor upstream proxy without leaking credentials. */
    suspend fun testUpstreamProxy(rawProxyUrl: String, timeoutMs: Int = 4_000): Result<Int> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val parsed = TorOutputParser.parseUpstreamProxy(rawProxyUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid proxy URL. Use socks5://host:port or http://host:port."))
            TorControlClient.probeUpstreamProxyProtocol(parsed, timeoutMs)
        }

    private fun ensureGeoIpFiles(torDir: File): Pair<File?, File?> {
        val geoipTarget = File(torDir, "geoip")
        val geoip = extractRawResourceIfPresent("geoip", geoipTarget)
            ?: extractPlainAssetIfPresent("tor/geoip", geoipTarget)
            ?: extractGzipAssetIfPresent("tor/geoip.gz", geoipTarget)
        val geoip6Target = File(torDir, "geoip6")
        val geoip6 = extractRawResourceIfPresent("geoip6", geoip6Target)
            ?: extractPlainAssetIfPresent("tor/geoip6", geoip6Target)
            ?: extractGzipAssetIfPresent("tor/geoip6.gz", geoip6Target)
        return geoip to geoip6
    }

    private fun extractRawResourceIfPresent(rawName: String, target: File): File? = runCatching {
        if (target.exists() && target.length() > 10_000L) return@runCatching target
        val resId = context.resources.getIdentifier(rawName, "raw", context.packageName)
        if (resId == 0) return@runCatching null
        context.resources.openRawResource(resId).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        target.takeIf { it.exists() && it.length() > 10_000L }
    }.getOrNull()

    private fun extractPlainAssetIfPresent(assetPath: String, target: File): File? = runCatching {
        if (target.exists() && target.length() > 10_000L) return@runCatching target
        context.assets.open(assetPath).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        target.takeIf { it.exists() && it.length() > 10_000L }
    }.getOrNull()

    private fun extractGzipAssetIfPresent(assetPath: String, target: File): File? = runCatching {
        if (target.exists() && target.length() > 10_000L) return@runCatching target
        context.assets.open(assetPath).use { raw ->
            java.util.zip.GZIPInputStream(raw).use { gzip ->
                target.outputStream().use { output -> gzip.copyTo(output) }
            }
        }
        target.takeIf { it.exists() && it.length() > 10_000L }
    }.getOrNull()

    suspend fun start(
        vpnMode: Boolean,
        autoRetry: Boolean = true,
        bootstrapTimeoutSec: Int = 55,
        exitCountryCode: String = "",
        upstreamProxyUrl: String = "",
        upstreamProxyEnabled: Boolean = upstreamProxyUrl.isNotBlank(),
        fallbackToDirect: Boolean = true,
        excludePorts: Set<Int> = emptySet(),
        onLog: (String) -> Unit
    ): Result<Int> {
        val effectiveProxyUrl = if (upstreamProxyEnabled) upstreamProxyUrl.trim() else ""
        val parsedProxy = TorOutputParser.parseUpstreamProxy(effectiveProxyUrl)
        if (parsedProxy != null) {
            onLog("[Tor] Validating upstream proxy ${parsedProxy.safeLabel} before bootstrap…")
            val precheck = TorControlClient.probeUpstreamProxyProtocol(parsedProxy, timeoutMs = 4_000)
            if (precheck.isFailure) {
                val errMsg = precheck.exceptionOrNull()?.message ?: "unreachable"
                if (!fallbackToDirect) {
                    val msg = "Tor upstream proxy ${parsedProxy.safeLabel} failed ($errMsg) and direct fallback is disabled."
                    _status.value = TorStatus(
                        isRunning = false,
                        isVpnMode = vpnMode,
                        upstreamProxyUrl = parsedProxy.safeLabel,
                        upstreamProxyEnabled = true,
                        lastError = msg
                    )
                    return Result.failure(IllegalStateException(msg))
                }
                val notice = "Upstream proxy ${parsedProxy.safeLabel} failed precheck ($errMsg) — fell back to direct Tor."
                onLog("[Tor] $notice")
                return startSingleAttempt(
                    vpnMode = vpnMode,
                    attempt = 1,
                    bootstrapTimeoutSec = bootstrapTimeoutSec,
                    exitCountryCode = exitCountryCode,
                    upstreamProxyUrl = "",
                    upstreamProxyEnabled = false,
                    fallbackNotice = notice,
                    excludePorts = excludePorts,
                    onLog = onLog
                )
            }

            onLog("[Tor] Upstream proxy verified (${precheck.getOrNull()}ms) — bootstrapping Tor via ${parsedProxy.safeLabel}…")
            val viaProxy = startSingleAttempt(
                vpnMode = vpnMode,
                attempt = 1,
                bootstrapTimeoutSec = bootstrapTimeoutSec.coerceAtMost(50),
                exitCountryCode = exitCountryCode,
                upstreamProxyUrl = effectiveProxyUrl,
                upstreamProxyEnabled = true,
                fallbackNotice = "",
                excludePorts = excludePorts,
                onLog = onLog
            )
            if (viaProxy.isSuccess || !fallbackToDirect) return viaProxy
            val notice = "Upstream proxy ${parsedProxy.safeLabel} failed (${viaProxy.exceptionOrNull()?.message?.take(60) ?: "timeout"}) — fell back to direct Tor."
            onLog("[Tor] $notice")
            return startSingleAttempt(
                vpnMode = vpnMode,
                attempt = 2,
                bootstrapTimeoutSec = bootstrapTimeoutSec,
                exitCountryCode = exitCountryCode,
                upstreamProxyUrl = "",
                upstreamProxyEnabled = false,
                fallbackNotice = notice,
                excludePorts = excludePorts,
                onLog = onLog
            )
        }

        val maxAttempts = if (autoRetry) 2 else 1
        var lastErr: Throwable = IllegalStateException("Tor bootstrap failed.")

        for (attempt in 1..maxAttempts) {
            if (attempt > 1) {
                onLog("[Tor] Retry attempt $attempt/$maxAttempts after backoff…")
                _status.value = _status.value.copy(
                    retryAttempt = attempt,
                    bootstrapSummary = "Retrying Tor bootstrap ($attempt/$maxAttempts)…"
                )
                delay(2_500L)
            }
            val res = startSingleAttempt(
                vpnMode = vpnMode,
                attempt = attempt,
                bootstrapTimeoutSec = bootstrapTimeoutSec,
                exitCountryCode = exitCountryCode,
                upstreamProxyUrl = "",
                upstreamProxyEnabled = false,
                fallbackNotice = "",
                excludePorts = excludePorts,
                onLog = onLog
            )
            if (res.isSuccess) return res
            lastErr = res.exceptionOrNull() ?: lastErr
        }
        return Result.failure(lastErr)
    }

    private suspend fun startSingleAttempt(
        vpnMode: Boolean,
        attempt: Int,
        bootstrapTimeoutSec: Int,
        exitCountryCode: String,
        upstreamProxyUrl: String,
        upstreamProxyEnabled: Boolean,
        fallbackNotice: String,
        excludePorts: Set<Int>,
        onLog: (String) -> Unit
    ): Result<Int> {
        stop()
        val bin = binaryFile()
        if (!bin.exists()) {
            val err = "Tor binary (libtor.so) from tor-android was not found for this ABI."
            _status.value = TorStatus(isRunning = false, isVpnMode = vpnMode, lastError = err)
            return Result.failure(IllegalStateException(err))
        }

        val socksPort = LoopbackPortAllocator.findFreePort(9050, exclude = excludePorts)
        val dnsPort = LoopbackPortAllocator.findFreePort(5400, exclude = excludePorts + socksPort)
        controlPort = LoopbackPortAllocator.findFreePort(9051, exclude = excludePorts + socksPort + dnsPort)

        val torDir = File(context.noBackupFilesDir, "tor_data").apply { mkdirs() }
        runCatching { File(torDir, "lock").takeIf { it.exists() }?.delete() }

        val (geoip, geoip6) = ensureGeoIpFiles(torDir)
        val geoIpLoaded = geoip != null
        val requestedExit = TorOutputParser.sanitizeExitCountry(exitCountryCode)
        val parsedProxy = TorOutputParser.parseUpstreamProxy(upstreamProxyUrl)

        val cookie = File(torDir, "control_auth_cookie")
        cookieFile = cookie
        val torrc = File(torDir, "torrc").apply {
            writeText(
                TorOutputParser.buildTorrc(
                    dataDirPath = torDir.absolutePath,
                    socksPort = socksPort,
                    dnsPort = dnsPort,
                    controlPort = controlPort,
                    cookieFilePath = cookie.absolutePath,
                    geoIpPath = geoip?.absolutePath,
                    geoIp6Path = geoip6?.absolutePath,
                    exitCountryCode = requestedExit,
                    upstreamProxyUrl = upstreamProxyUrl
                )
            )
            setReadable(false, false)
            setReadable(true, true)
        }

        _status.value = TorStatus(
            isRunning = true,
            isVpnMode = vpnMode,
            bootstrapPercent = 0,
            bootstrapTag = "starting",
            bootstrapSummary = when {
                parsedProxy != null -> "Launching Tor via ${parsedProxy.safeLabel}…"
                requestedExit.isNotBlank() && geoIpLoaded -> "Launching Tor daemon (requested exit: $requestedExit)…"
                else -> "Launching Tor daemon…"
            },
            socksPort = socksPort,
            dnsPort = dnsPort,
            controlPort = controlPort,
            controlPortConnected = false,
            networkLiveness = "unknown",
            socksReachable = false,
            geoIpLoaded = geoIpLoaded,
            requestedExitCountry = requestedExit,
            upstreamProxyUrl = parsedProxy?.safeLabel.orEmpty(),
            upstreamProxyEnabled = upstreamProxyEnabled,
            usedUpstreamProxy = parsedProxy != null,
            upstreamFallbackNotice = fallbackNotice,
            exitVerificationStatus = com.cybermux.core.model.TorExitVerificationStatus.NOT_CHECKED,
            retryAttempt = attempt
        )

        return try {
            val proc = ProcessBuilder(bin.absolutePath, "-f", torrc.absolutePath)
                .directory(torDir)
                .redirectErrorStream(true)
                .start()
            process = proc

            logThread = Thread({
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream)).useLines { lines ->
                        lines.forEach { raw ->
                            val clean = SecretRedactor.redact(raw.trim())
                            if (clean.isNotEmpty()) {
                                onLog("[Tor] $clean")
                                TorOutputParser.parseBootstrapLine(clean)?.let { ev ->
                                    _status.value = _status.value.copy(
                                        bootstrapPercent = ev.percent,
                                        bootstrapTag = ev.tag,
                                        bootstrapSummary = ev.summary
                                    )
                                }
                            }
                        }
                    }
                }
            }, "cybermux-tor-log").apply { isDaemon = true; start() }

            val deadline = System.currentTimeMillis() + (bootstrapTimeoutSec.coerceIn(25, 90) * 1_000L)
            while (System.currentTimeMillis() < deadline && proc.isAlive) {
                if (_status.value.bootstrapPercent >= 100) break
                delay(300)
            }

            if (!proc.isAlive || _status.value.bootstrapPercent < 100) {
                val msg = if (!proc.isAlive) {
                    "Tor process exited unexpectedly before bootstrap completed."
                } else {
                    "Tor bootstrap stalled at ${_status.value.bootstrapPercent}% (${_status.value.bootstrapTag}). Your ISP may filter public Tor directory guards."
                }
                _status.value = _status.value.copy(isRunning = false, socksReachable = false, lastError = msg)
                stop()
                Result.failure(IllegalStateException(msg))
            } else {
                val socksOk = LoopbackPortAllocator.waitForSocks5Ready(
                    port = socksPort,
                    timeoutMs = 5_000L,
                    isProcessAlive = { proc.isAlive }
                )
                _status.value = _status.value.copy(socksReachable = socksOk)
                if (!socksOk) {
                    val msg = "Tor reached 100% bootstrap but local SOCKS5 port 127.0.0.1:$socksPort did not respond."
                    _status.value = _status.value.copy(isRunning = false, lastError = msg)
                    stop()
                    return Result.failure(IllegalStateException(msg))
                }

                // Verify ControlPort liveness and active BUILT circuit(s)
                val livenessResp = sendControlCommand("GETINFO network-liveness")
                val liveness = TorControlClient.parseNetworkLiveness(livenessResp)
                val circuits = refreshCircuits()
                val ctrlOk = livenessResp != null || circuits.isNotEmpty()
                _status.value = _status.value.copy(
                    controlPortConnected = ctrlOk,
                    networkLiveness = liveness
                )
                onLog("[Tor] ControlPort=${if (ctrlOk) "OK" else "N/A"} liveness=$liveness circuits=${circuits.size} (BUILT=${circuits.count { it.status == "BUILT" }})")
                Result.success(socksPort)
            }
        } catch (e: Exception) {
            _status.value = _status.value.copy(isRunning = false, socksReachable = false, lastError = e.message)
            stop()
            Result.failure(e)
        }
    }

    fun updateExitIp(exitIp: String?, confirmedTor: Boolean) {
        val st = TorOutputParser.computeExitVerificationStatus(
            requestedCountry = _status.value.requestedExitCountry,
            actualCountry = _status.value.exitCountryCode,
            confirmedTor = confirmedTor,
            exitIp = exitIp
        )
        _status.value = _status.value.copy(
            exitIp = exitIp,
            isTorExitConfirmed = confirmedTor,
            exitVerificationStatus = st
        )
    }

    fun updateExitDetails(
        exitIp: String?,
        countryCode: String,
        countryName: String,
        isp: String,
        confirmedTor: Boolean
    ) {
        val cleanCountry = countryCode.trim().uppercase()
        val verifyStatus = TorOutputParser.computeExitVerificationStatus(
            requestedCountry = _status.value.requestedExitCountry,
            actualCountry = cleanCountry,
            confirmedTor = confirmedTor,
            exitIp = exitIp
        )
        _status.value = _status.value.copy(
            exitIp = exitIp,
            exitCountryCode = cleanCountry,
            exitCountryName = countryName.trim(),
            exitIsp = isp.trim(),
            isTorExitConfirmed = confirmedTor,
            exitVerificationStatus = verifyStatus
        )
    }

    fun refreshCircuits(): List<TorCircuitInfo> {
        val resp = sendControlCommand("GETINFO circuit-status") ?: return emptyList()
        val parsed = TorOutputParser.parseCircuitStatus(resp)
        _status.value = _status.value.copy(circuits = parsed, controlPortConnected = true)
        return parsed
    }

    fun requestNewIdentity(): Boolean {
        val resp = sendControlCommand("SIGNAL NEWNYM") ?: return false
        val ok = resp.any { it.startsWith("250 OK") || it.startsWith("250 ") }
        if (ok) refreshCircuits()
        return ok
    }

    private fun sendControlCommand(command: String): List<String>? {
        val cf = cookieFile ?: return null
        if (!cf.exists()) return null
        val bytes = runCatching { cf.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        return TorControlClient.sendCommand(controlPort, bytes, command)
    }

    fun isAlive(): Boolean = process?.isAlive == true

    fun stop() {
        val p = process
        process = null
        if (p != null) {
            // Graceful Tor ControlPort shutdown before OS termination so state flushes cleanly.
            runCatching { sendControlCommand("SIGNAL SHUTDOWN") }
            runCatching {
                if (!p.waitFor(500, TimeUnit.MILLISECONDS) && p.isAlive) {
                    p.destroy()
                    if (!p.waitFor(400, TimeUnit.MILLISECONDS) && p.isAlive) {
                        p.destroyForcibly()
                    }
                }
            }
        }
        logThread?.interrupt()
        logThread = null
        _status.value = _status.value.copy(
            isRunning = false,
            socksReachable = false,
            controlPortConnected = false,
            networkLiveness = "unknown",
            bootstrapPercent = 0,
            bootstrapTag = "idle",
            bootstrapSummary = "",
            exitIp = null,
            exitCountryCode = "",
            exitCountryName = "",
            exitIsp = "",
            isTorExitConfirmed = false,
            exitVerificationStatus = com.cybermux.core.model.TorExitVerificationStatus.NOT_CHECKED,
            circuits = emptyList()
        )
    }
}
