package com.cybermux.vpn.engines

import android.content.Context
import ca.psiphon.PsiphonTunnel
import com.cybermux.core.model.PsiphonStatus
import com.cybermux.core.model.PsiphonTransportStrategy
import com.cybermux.core.security.SecretRedactor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URI

/**
 * Pure-Kotlin builder & validator for the official `psiphon-tunnel-core` configuration JSON
 * consumed by `PsiphonTunnel.HostService.getPsiphonConfig()`.
 *
 * Verified against upstream `Psiphon-Labs/psiphon-tunnel-core/psiphon/config.go` lines 1760–1765:
 * - `PropagationChannelId` (REQUIRED by upstream LoadConfig)
 * - `SponsorId` (REQUIRED by upstream LoadConfig)
 * - `EgressRegion` (optional 2-letter ISO code; omitted for Auto)
 * - `LimitTunnelProtocols` (optional list of official protocol constants: Direct OSSH, CDN Domain Fronting Meek, Unfronted Meek, TapDance/Conjure)
 * - `UpstreamProxyURL` (optional validated `http://` or `socks5://` proxy URL)
 * - `EstablishTunnelTimeoutSeconds` (bounded startup timeout)
 * - `DataStoreDirectory`, `EmitBytesTransferred`, `EmitDiagnosticNotices`
 */
object PsiphonConfigBuilder {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val validIdRegex = Regex("^[A-Za-z0-9_\\-]{1,64}$")

    data class ImportedPsiphonConfig(
        val sponsorId: String,
        val propagationChannelId: String,
        val egressRegion: String = "",
        val upstreamProxyUrl: String = ""
    )

    fun validateUpstreamProxyUrl(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return ""
        val uri = runCatching { URI(clean) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme !in setOf("http", "https", "socks5", "socks4a", "socks")) return null
        val host = uri.host?.trim().orEmpty()
        if (host.isBlank() || uri.port !in 1..65535) return null
        return clean
    }

    /**
     * Parses a user-supplied official Psiphon JSON config file/snippet so users with a partner
     * `psiphon_config.json` can import SponsorId + PropagationChannelId in one tap.
     */
    fun parseOfficialConfigJson(rawJson: String): Result<ImportedPsiphonConfig> = runCatching {
        val obj: JsonObject = json.parseToJsonElement(rawJson.trim()).jsonObject
        val sponsor = obj["SponsorId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val propChannel = obj["PropagationChannelId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val region = obj["EgressRegion"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase().orEmpty()
            .takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }.orEmpty()
        val upstream = obj["UpstreamProxyURL"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        require(sponsor.isNotBlank()) { "Psiphon config JSON is missing required 'SponsorId'." }
        require(propChannel.isNotBlank()) { "Psiphon config JSON is missing required 'PropagationChannelId'." }
        ImportedPsiphonConfig(
            sponsorId = sponsor,
            propagationChannelId = propChannel,
            egressRegion = region,
            upstreamProxyUrl = validateUpstreamProxyUrl(upstream).orEmpty()
        )
    }

    fun build(
        sponsorId: String,
        propagationChannelId: String = "",
        egressRegion: String = "",
        dataStoreDirPath: String,
        transportStrategy: PsiphonTransportStrategy = PsiphonTransportStrategy.AUTO,
        upstreamProxyUrl: String = "",
        establishTunnelTimeoutSec: Int = 60,
        emitBytesTransferred: Boolean = true,
        emitDiagnosticNotices: Boolean = true
    ): String {
        val cleanSponsor = sponsorId.trim()
        require(cleanSponsor.isNotBlank() && validIdRegex.matches(cleanSponsor)) {
            "Psiphon Sponsor ID is missing or invalid — configure your authorized Sponsor ID before connecting."
        }
        val cleanPropChannel = propagationChannelId.trim().ifBlank { DEFAULT_EMBEDDED_PROPAGATION_CHANNEL_ID }
        require(validIdRegex.matches(cleanPropChannel)) {
            "Psiphon Propagation Channel ID contains unsupported characters."
        }
        val cleanRegion = egressRegion.trim().uppercase()
        val safeProxy = validateUpstreamProxyUrl(upstreamProxyUrl)
        require(safeProxy != null) {
            "Invalid Psiphon upstream proxy URL. Use http://host:port or socks5://host:port."
        }

        return buildJsonObject {
            put("PropagationChannelId", JsonPrimitive(cleanPropChannel))
            put("SponsorId", JsonPrimitive(cleanSponsor))
            if (cleanRegion.length == 2 && cleanRegion.all { it in 'A'..'Z' }) {
                put("EgressRegion", JsonPrimitive(cleanRegion))
            }
            if (transportStrategy.limitTunnelProtocols.isNotEmpty()) {
                put("LimitTunnelProtocols", buildJsonArray {
                    transportStrategy.limitTunnelProtocols.forEach { add(JsonPrimitive(it)) }
                })
            }
            if (safeProxy.isNotBlank()) {
                put("UpstreamProxyURL", JsonPrimitive(safeProxy))
            }
            put("EstablishTunnelTimeoutSeconds", JsonPrimitive(establishTunnelTimeoutSec.coerceIn(20, 180)))
            put("DataStoreDirectory", JsonPrimitive(dataStoreDirPath))
            put("EmitBytesTransferred", JsonPrimitive(emitBytesTransferred))
            put("EmitDiagnosticNotices", JsonPrimitive(emitDiagnosticNotices))
        }.toString()
    }

    /**
     * Fallback PropagationChannelId (`0`) when a user provides only a SponsorId; upstream
     * `psiphon/config.go:1760` strictly requires a non-empty `PropagationChannelId`. Users with
     * an official Psiphon partner config can specify their exact PropagationChannelId explicitly.
     */
    const val DEFAULT_EMBEDDED_PROPAGATION_CHANNEL_ID = "0"
}

/**
 * Official Psiphon-Labs `psiphon-tunnel-core` v2.0.44 engine runner (GPL-3.0, SHA-256-pinned AAR).
 *
 * Repairs over v2.4.0:
 * 1. Supplies required `PropagationChannelId` alongside `SponsorId` (upstream `config.go:1760`).
 * 2. Passes clean `embeddedServerEntries` string (default `""`, never invalid `"[]"`).
 * 3. Exposes official `LimitTunnelProtocols` strategies (Auto, Direct OSSH/QUIC, CDN Domain Fronting Meek,
 *    Unfronted Meek, TapDance/Conjure) and optional `UpstreamProxyURL`.
 * 4. Wires `bindToDevice(fd)` (protecting sockets against Android VPN routing loops),
 *    `onAvailableEgressRegions`, `onConnectedServerRegion`, `onBytesTransferred`, and `onUpstreamProxyError`.
 * 5. Awaits BOTH local SOCKS5 port readiness AND genuine `onConnected()` tunnel establishment before reporting ready.
 */
class PsiphonEngineRunner(private val context: Context) {

    private val _status = MutableStateFlow(PsiphonStatus())
    val status: StateFlow<PsiphonStatus> = _status.asStateFlow()

    @Volatile
    private var tunnel: PsiphonTunnel? = null

    @Volatile
    private var started: Boolean = false

    @Volatile
    private var currentConfigJson: String = ""

    @Volatile
    private var protectSocketCallback: ((Int) -> Boolean)? = null

    fun setSocketProtector(callback: ((Int) -> Boolean)?) {
        protectSocketCallback = callback
    }

    suspend fun start(
        sponsorId: String,
        propagationChannelId: String = "",
        egressRegion: String = "",
        transportStrategy: PsiphonTransportStrategy = PsiphonTransportStrategy.AUTO,
        upstreamProxyUrl: String = "",
        embeddedServerEntries: String = "",
        timeoutSec: Int = 90,
        onLog: (String) -> Unit = {}
    ): Result<Int> {
        stop()
        if (sponsorId.isBlank()) {
            val msg = "Psiphon Sponsor ID is not configured. Enter your authorized Psiphon Sponsor ID " +
                "(or import an official psiphon_config.json) on the Psiphon configuration screen."
            _status.value = PsiphonStatus(lastError = msg, phase = "Needs Sponsor ID configuration")
            return Result.failure(IllegalStateException(msg))
        }

        val dataStoreDir = File(context.noBackupFilesDir, "psiphon_data").apply { mkdirs() }
        val boundedTimeoutSec = timeoutSec.coerceIn(45, 150)
        currentConfigJson = try {
            PsiphonConfigBuilder.build(
                sponsorId = sponsorId,
                propagationChannelId = propagationChannelId,
                egressRegion = egressRegion,
                dataStoreDirPath = dataStoreDir.absolutePath,
                transportStrategy = transportStrategy,
                upstreamProxyUrl = upstreamProxyUrl,
                establishTunnelTimeoutSec = boundedTimeoutSec
            )
        } catch (e: Exception) {
            val msg = SecretRedactor.redact(e.message ?: "Invalid Psiphon configuration")
            _status.value = PsiphonStatus(lastError = msg, phase = "Configuration error")
            return Result.failure(IllegalArgumentException(msg))
        }

        val socksPortDeferred = CompletableDeferred<Int>()
        val connectedDeferred = CompletableDeferred<Boolean>()
        val host = object : PsiphonTunnel.HostService {
            override fun getContext(): Context = context

            override fun getPsiphonConfig(): String = currentConfigJson

            override fun bindToDevice(fileDescriptor: Long) {
                val protector = protectSocketCallback ?: return
                val ok = runCatching { protector(fileDescriptor.toInt()) }.getOrDefault(false)
                if (!ok) {
                    onLog("[Psiphon] Warning: VpnService.protect($fileDescriptor) returned false.")
                }
            }

            override fun onListeningSocksProxyPort(port: Int) {
                socksPortDeferred.complete(port)
                _status.value = _status.value.copy(
                    socksPort = port,
                    socksReady = true,
                    phase = "Local SOCKS5 listening on 127.0.0.1:$port — establishing tunnel…"
                )
                onLog("[Psiphon] $PORT_READY_PREFIX 127.0.0.1:$port")
            }

            override fun onConnecting() {
                _status.value = _status.value.copy(
                    isRunning = true,
                    connected = false,
                    phase = "Negotiating Psiphon tunnel (${transportStrategy.displayName})…"
                )
                onLog("[Psiphon] Negotiating tunnel (${transportStrategy.displayName})…")
            }

            override fun onConnected() {
                connectedDeferred.complete(true)
                _status.value = _status.value.copy(
                    connected = true,
                    isRunning = true,
                    phase = "Connected to Psiphon network"
                )
                onLog("[Psiphon] Tunnel connected.")
            }

            override fun onAvailableEgressRegions(regions: MutableList<String>?) {
                val sorted = regions?.map { it.trim().uppercase() }?.filter { it.length == 2 }?.distinct()?.sorted().orEmpty()
                if (sorted.isNotEmpty()) {
                    _status.value = _status.value.copy(availableRegions = sorted)
                    onLog("[Psiphon] Available regions updated: ${sorted.size} region(s).")
                }
            }

            override fun onConnectedServerRegion(region: String?) {
                val clean = region?.trim()?.uppercase().orEmpty()
                if (clean.isNotBlank()) {
                    _status.value = _status.value.copy(connectedRegion = clean)
                    onLog("[Psiphon] Connected server region: $clean")
                }
            }

            override fun onBytesTransferred(sent: Long, received: Long) {
                _status.value = _status.value.copy(
                    bytesSent = _status.value.bytesSent + sent.coerceAtLeast(0L),
                    bytesReceived = _status.value.bytesReceived + received.coerceAtLeast(0L)
                )
            }

            override fun onUpstreamProxyError(message: String?) {
                val redacted = SecretRedactor.redact(message.orEmpty())
                if (redacted.isNotBlank()) {
                    onLog("[Psiphon] Upstream proxy error: $redacted")
                    _status.value = _status.value.copy(lastError = "Upstream proxy error: $redacted")
                }
            }

            override fun onStartedWaitingForNetworkConnectivity() {
                _status.value = _status.value.copy(phase = "Waiting for network connectivity…")
                onLog("[Psiphon] Waiting for network connectivity…")
            }

            override fun onStoppedWaitingForNetworkConnectivity() {
                _status.value = _status.value.copy(phase = "Network restored — reconnecting…")
                onLog("[Psiphon] Network connectivity restored.")
            }

            override fun onExiting() {
                if (!connectedDeferred.isCompleted) connectedDeferred.complete(false)
                onLog("[Psiphon] Tunnel core exited.")
            }

            override fun onDiagnosticMessage(diagnosticMessage: String) {
                val redacted = SecretRedactor.redact(diagnosticMessage)
                if (redacted.isNotBlank()) {
                    onLog("[Psiphon] $redacted")
                    if (!_status.value.connected) {
                        _status.value = _status.value.copy(phase = redacted.take(160))
                    }
                }
            }
        }

        _status.value = PsiphonStatus(
            isRunning = true,
            transportStrategy = transportStrategy.displayName,
            phase = "Starting psiphon-tunnel-core v2.0.44…"
        )
        onLog("[Psiphon] Starting psiphon-tunnel-core v2.0.44 (${transportStrategy.displayName})…")

        return try {
            val t = PsiphonTunnel.newPsiphonTunnel(host)
            tunnel = t
            started = true
            // Embedded server entries are newline-delimited hex lines or empty string "" (NEVER "[]").
            t.startTunneling(embeddedServerEntries.trim())

            val port = withTimeoutOrNull(25_000L) { socksPortDeferred.await() }
            if (port == null || port !in 1..65535) {
                val msg = "psiphon-tunnel-core did not bind a local SOCKS5 port within 25s. " +
                    "Verify your Sponsor ID and Propagation Channel ID."
                _status.value = _status.value.copy(isRunning = false, lastError = msg, phase = "SOCKS5 startup failed")
                stop()
                return Result.failure(IllegalStateException(msg))
            }

            val socksAlive = LoopbackPortAllocator.waitForSocks5Ready(
                port = port,
                timeoutMs = 8_000L,
                isProcessAlive = { started }
            )
            if (!socksAlive) {
                val msg = "Psiphon bound port $port but did not answer a SOCKS5 greeting."
                _status.value = _status.value.copy(isRunning = false, lastError = msg, phase = "SOCKS5 verification failed")
                stop()
                return Result.failure(IllegalStateException(msg))
            }

            // Wait for genuine tunnel establishment (`onConnected`) before declaring ready.
            val connected = withTimeoutOrNull(boundedTimeoutSec * 1_000L) { connectedDeferred.await() } == true
            if (!connected) {
                val msg = "Psiphon did not establish a tunnel within ${boundedTimeoutSec}s. " +
                    "Ensure you provided valid Psiphon server entries / partner config, or try Auto / CDN Domain Fronting."
                _status.value = _status.value.copy(isRunning = false, lastError = msg, phase = "Connection timed out")
                stop()
                Result.failure(IllegalStateException(msg))
            } else {
                _status.value = _status.value.copy(
                    socksReady = true,
                    connected = true,
                    phase = "Tunnel established — verifying live traffic…"
                )
                Result.success(port)
            }
        } catch (e: Exception) {
            val msg = SecretRedactor.redact(e.message ?: e.javaClass.simpleName)
            _status.value = PsiphonStatus(lastError = msg, phase = "Failed")
            stop()
            Result.failure(IllegalStateException(msg))
        }
    }

    fun reconnect(): Boolean = runCatching {
        tunnel?.reconnectPsiphon()
        true
    }.getOrDefault(false)

    fun isAlive(): Boolean = started && tunnel != null

    fun updateExitDetails(
        exitIp: String?,
        countryCode: String,
        countryName: String,
        isp: String
    ) {
        _status.value = _status.value.copy(
            exitIp = exitIp?.takeIf { it.isNotBlank() },
            exitCountryCode = countryCode.trim().uppercase(),
            exitCountryName = countryName.trim(),
            exitIsp = isp.trim()
        )
    }

    fun stop() {
        started = false
        val t = tunnel
        tunnel = null
        if (t != null) {
            runCatching { t.stop() }
        }
        _status.value = PsiphonStatus()
    }

    companion object {
        private const val PORT_READY_PREFIX = "SOCKS5 proxy ready at"
    }
}
