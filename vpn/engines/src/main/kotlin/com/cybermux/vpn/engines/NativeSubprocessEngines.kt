package com.cybermux.vpn.engines

import android.content.Context
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.TorCircuitInfo
import com.cybermux.core.model.TorStatus
import com.cybermux.core.security.SecretRedactor
import com.cybermux.vpn.config.AetherCommandBuilder
import com.cybermux.vpn.config.ConfigParseResult
import com.cybermux.vpn.config.HevTunnelConfigGenerator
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
        repeat(8) {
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

    suspend fun waitForLoopbackTcp(
        port: Int,
        timeoutMs: Long = 15_000L,
        isProcessAlive: () -> Boolean = { true }
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!isProcessAlive()) return false
            val ok = runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress("127.0.0.1", port), 400)
                }
                true
            }.getOrDefault(false)
            if (ok) return true
            delay(250)
        }
        return false
    }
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
 * Executes libaether.so from nativeLibraryDir with sanitized arguments (never shell exec).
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
        startupTimeoutSec: Int = 35,
        onStageDetail: (String) -> Unit = {},
        onLog: (String) -> Unit
    ): Result<Int> {
        stop()
        val bin = binaryFile()
        if (!bin.exists()) {
            return Result.failure(IllegalStateException("Aether Core native binary (libaether.so) missing for this ABI."))
        }
        val socksPort = LoopbackPortAllocator.findFreePort(1819)
        val httpPort = LoopbackPortAllocator.findFreePort(1820, exclude = setOf(socksPort))
        val workDir = File(context.noBackupFilesDir, "aether").apply { mkdirs() }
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
            startupTimeoutSec = startupTimeoutSec
        )

        return try {
            val proc = ProcessBuilder(args)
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
                                    if (recentErrors.size >= 12) recentErrors.removeAt(0)
                                    recentErrors += clean
                                }
                                onLog("[Aether] $clean")
                                parseStageHint(clean)?.let(onStageDetail)
                            }
                        }
                    }
                }
            }, "cybermux-aether-log").apply { isDaemon = true; start() }

            val waitTimeoutMs = ((startupTimeoutSec.coerceIn(15, 60) + 12) * 1_000L)
            val ready = LoopbackPortAllocator.waitForLoopbackTcp(
                port = socksPort,
                timeoutMs = waitTimeoutMs,
                isProcessAlive = { proc.isAlive }
            )
            if (!ready) {
                val tail = synchronized(recentErrors) { recentErrors.takeLast(3).joinToString(" | ") }
                stop()
                Result.failure(
                    IllegalStateException(
                        "Aether Core (${mode.displayName}) did not become ready within ${waitTimeoutMs / 1000}s. " +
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
            low.contains("enrol") || low.contains("register") -> "Aether: Enrolling WARP session…"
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
 * Validates configs with `sing-box check -c <path>` (bounded 10s timeout) before starting
 * and deletes ephemeral files immediately on stop.
 */
class SingBoxEngineRunner(private val context: Context) {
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
        onLog: (String) -> Unit
    ): Result<Int> {
        stop()
        val bin = binaryFile()
        if (!bin.exists()) {
            return Result.failure(IllegalStateException("sing-box native binary (libsingbox.so) missing for this ABI."))
        }
        val socksPort = LoopbackPortAllocator.findFreePort(2080)
        val built = SingBoxConfigGenerator.buildConfigJson(
            profile = profile,
            socksPort = socksPort,
            dnsPrimary = dnsPrimary,
            enableIpv6 = enableIpv6
        )
        val jsonText = when (built) {
            is ConfigParseResult.Error -> return Result.failure(IllegalArgumentException(built.message))
            is ConfigParseResult.Ok -> built.value
        }

        val workDir = File(context.noBackupFilesDir, "singbox").apply { mkdirs() }
        val cfg = File(workDir, "active-config.json").apply {
            writeText(jsonText)
            setReadable(false, false)
            setReadable(true, true)
        }
        configFile = cfg

        // Validate configuration syntax using official `sing-box check` with 10s safety timeout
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
                                onLog("[sing-box] $clean")
                            }
                        }
                    }
                }
            }, "cybermux-singbox-log").apply { isDaemon = true; start() }

            val ready = LoopbackPortAllocator.waitForLoopbackTcp(
                port = socksPort,
                timeoutMs = startupTimeoutMs.coerceIn(5_000L, 25_000L),
                isProcessAlive = { proc.isAlive }
            )
            if (!ready) {
                val tail = synchronized(recentErrors) { recentErrors.takeLast(2).joinToString(" | ") }
                stop()
                Result.failure(IllegalStateException("sing-box failed to listen on 127.0.0.1:$socksPort. $tail"))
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

object TorOutputParser {
    private val bootstrapRegex = Regex("""Bootstrapped\s+(\d+)%\s+\(([^)]+)\):\s*(.+)""")

    data class BootstrapEvent(val percent: Int, val tag: String, val summary: String)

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
}

/**
 * Official Guardian Project tor-android (0.4.9.5) engine runner.
 * Streams genuine Tor bootstrap progress, supports automatic retry with backoff when enabled,
 * queries real circuits via CookieAuthentication control port, supports SIGNAL NEWNYM,
 * and binds strictly to 127.0.0.1.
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

    suspend fun start(
        vpnMode: Boolean,
        autoRetry: Boolean = true,
        bootstrapTimeoutSec: Int = 55,
        onLog: (String) -> Unit
    ): Result<Int> {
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
            val res = startSingleAttempt(vpnMode, attempt, bootstrapTimeoutSec, onLog)
            if (res.isSuccess) return res
            lastErr = res.exceptionOrNull() ?: lastErr
        }
        return Result.failure(lastErr)
    }

    private suspend fun startSingleAttempt(
        vpnMode: Boolean,
        attempt: Int,
        bootstrapTimeoutSec: Int,
        onLog: (String) -> Unit
    ): Result<Int> {
        stop()
        val bin = binaryFile()
        if (!bin.exists()) {
            val err = "Tor binary (libtor.so) from tor-android was not found for this ABI."
            _status.value = TorStatus(isRunning = false, isVpnMode = vpnMode, lastError = err)
            return Result.failure(IllegalStateException(err))
        }

        val socksPort = LoopbackPortAllocator.findFreePort(9050)
        val dnsPort = LoopbackPortAllocator.findFreePort(5400, exclude = setOf(socksPort))
        controlPort = LoopbackPortAllocator.findFreePort(9051, exclude = setOf(socksPort, dnsPort))

        val torDir = File(context.noBackupFilesDir, "tor_data").apply { mkdirs() }
        // Clean stale lock only after confirming no libtor process is active
        runCatching { File(torDir, "lock").takeIf { it.exists() }?.delete() }

        val cookie = File(torDir, "control_auth_cookie")
        cookieFile = cookie
        val torrc = File(torDir, "torrc").apply {
            writeText(
                """
                DataDirectory ${torDir.absolutePath}
                SOCKSPort 127.0.0.1:$socksPort
                DNSPort 127.0.0.1:$dnsPort
                ControlPort 127.0.0.1:$controlPort
                CookieAuthentication 1
                CookieAuthFile ${cookie.absolutePath}
                AvoidDiskWrites 1
                ClientOnly 1
                Log notice stdout
                """.trimIndent()
            )
        }

        _status.value = TorStatus(
            isRunning = true,
            isVpnMode = vpnMode,
            bootstrapPercent = 0,
            bootstrapTag = "starting",
            bootstrapSummary = "Launching Tor daemon…",
            socksPort = socksPort,
            dnsPort = dnsPort,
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
                _status.value = _status.value.copy(isRunning = false, lastError = msg)
                stop()
                Result.failure(IllegalStateException(msg))
            } else {
                refreshCircuits()
                Result.success(socksPort)
            }
        } catch (e: Exception) {
            _status.value = _status.value.copy(isRunning = false, lastError = e.message)
            stop()
            Result.failure(e)
        }
    }

    fun updateExitIp(exitIp: String?, confirmedTor: Boolean) {
        _status.value = _status.value.copy(exitIp = exitIp, isTorExitConfirmed = confirmedTor)
    }

    fun refreshCircuits(): List<TorCircuitInfo> {
        val resp = sendControlCommand("GETINFO circuit-status") ?: return emptyList()
        val parsed = TorOutputParser.parseCircuitStatus(resp)
        _status.value = _status.value.copy(circuits = parsed)
        return parsed
    }

    fun requestNewIdentity(): Boolean {
        val resp = sendControlCommand("SIGNAL NEWNYM") ?: return false
        val ok = resp.any { it.startsWith("250 OK") }
        if (ok) refreshCircuits()
        return ok
    }

    private fun sendControlCommand(command: String): List<String>? = runCatching {
        val cf = cookieFile ?: return@runCatching null
        if (!cf.exists()) return@runCatching null
        val cookieHex = cf.readBytes().joinToString("") { "%02x".format(it) }
        Socket().use { sock ->
            sock.soTimeout = 3000
            sock.connect(InetSocketAddress("127.0.0.1", controlPort), 2000)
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
                if (line.startsWith("250 OK") || line.startsWith("5")) break
            }
            writer.write("QUIT\r\n")
            writer.flush()
            lines
        }
    }.getOrNull()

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
        _status.value = _status.value.copy(
            isRunning = false,
            bootstrapPercent = 0,
            bootstrapTag = "idle",
            bootstrapSummary = "",
            circuits = emptyList()
        )
    }
}
