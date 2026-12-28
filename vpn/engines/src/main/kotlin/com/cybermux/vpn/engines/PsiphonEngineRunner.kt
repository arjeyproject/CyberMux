package com.cybermux.vpn.engines

import android.content.Context
import ca.psiphon.PsiphonTunnel
import com.cybermux.core.model.PsiphonStatus
import com.cybermux.core.security.SecretRedactor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.File

/**
 * Pure-Kotlin builder for the psiphon-tunnel-core configuration JSON consumed by
 * `PsiphonTunnel.HostService.getPsiphonConfig()`.
 *
 * Keys follow the documented embedded-client config schema:
 * - `SponsorId` (required): sponsor identity obtained from Psiphon per their client terms.
 * - `EgressRegion` (optional, soft preference; omitted for AUTO/blank/two-letter-invalid).
 * - `DataStoreDirectory`: persistent tunnel-core datastore under app private storage.
 * - `EmitBytesTransferred` / `EmitDiagnosticNotices`: honest diagnostics surface.
 *
 * This object is deliberately pure (no Android imports) so its JSON contract is covered
 * by a plain JVM unit test.
 */
object PsiphonConfigBuilder {

    fun build(
        sponsorId: String,
        egressRegion: String,
        dataStoreDirPath: String,
        emitBytesTransferred: Boolean = true,
        emitDiagnosticNotices: Boolean = true
    ): String {
        val cleanSponsor = sponsorId.trim()
        require(cleanSponsor.isNotBlank()) {
            "Psiphon Sponsor ID must not be blank — the engine stays disabled-with-reason without one."
        }
        val cleanRegion = egressRegion.trim().uppercase()
        return buildJsonObject {
            put("SponsorId", JsonPrimitive(cleanSponsor))
            if (cleanRegion.length == 2 && cleanRegion.all { it in 'A'..'Z' }) {
                put("EgressRegion", JsonPrimitive(cleanRegion))
            }
            put("DataStoreDirectory", JsonPrimitive(dataStoreDirPath))
            put("EmitBytesTransferred", JsonPrimitive(emitBytesTransferred))
            put("EmitDiagnosticNotices", JsonPrimitive(emitDiagnosticNotices))
        }.toString()
    }
}

/**
 * Official Psiphon-Labs psiphon-tunnel-core v2.0.44 engine runner (GPL-3.0, SHA-256-pinned
 * prebuilt AAR fetched by `scripts/fetch-native-engines.sh` — same trust model as the
 * hev-socks5-tunnel / libaether / libsingbox / libtor artifacts).
 *
 * The engine runs as a local loopback SOCKS5 proxy (PsiphonTunnel reports the bound port
 * via `onListeningSocksProxyPort`) and is bridged to the Android TUN through the existing
 * hev-socks5-tunnel pipeline in [CyberMuxVpnService] — the identical shape used for Tor.
 *
 * Honest-disabled policy: tunnel-core requires a `SponsorId`. When the user has not
 * configured one, `start()` fails immediately with an explicit reason and the UI shows a
 * "Needs Sponsor ID" state — the engine is never presented as available with a fake
 * sponsor identity.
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

    suspend fun start(
        sponsorId: String,
        egressRegion: String,
        timeoutSec: Int = 90,
        onLog: (String) -> Unit = {}
    ): Result<Int> {
        stop()
        if (sponsorId.isBlank()) {
            val msg = "Psiphon Sponsor ID is not configured. Set it on the Psiphon screen before connecting " +
                "(CyberMux never ships a fake sponsor identity)."
            _status.value = PsiphonStatus(lastError = msg, phase = "Disabled — Sponsor ID missing")
            return Result.failure(IllegalStateException(msg))
        }

        val dataStoreDir = File(context.noBackupFilesDir, "psiphon_data").apply { mkdirs() }
        currentConfigJson = PsiphonConfigBuilder.build(
            sponsorId = sponsorId,
            egressRegion = egressRegion,
            dataStoreDirPath = dataStoreDir.absolutePath
        )

        val socksPortDeferred = CompletableDeferred<Int>()
        val host = object : PsiphonTunnel.HostService {
            override fun getContext(): Context = context

            override fun getPsiphonConfig(): String = currentConfigJson

            override fun onListeningSocksProxyPort(port: Int) {
                socksPortDeferred.complete(port)
                _status.value = _status.value.copy(
                    socksPort = port,
                    socksReady = true,
                    phase = "Local SOCKS5 proxy listening on 127.0.0.1:$port"
                )
                onLog("[Psiphon] $PORT_READY_PREFIX 127.0.0.1:$port")
            }

            override fun onConnected() {
                _status.value = _status.value.copy(
                    connected = true,
                    isRunning = true,
                    phase = "Connected to the Psiphon network"
                )
                onLog("[Psiphon] Connected to the Psiphon network.")
            }

            override fun onDiagnosticMessage(diagnosticMessage: String) {
                val redacted = SecretRedactor.redact(diagnosticMessage)
                if (redacted.isNotBlank()) {
                    onLog("[Psiphon] $redacted")
                    _status.value = _status.value.copy(phase = redacted.take(160))
                }
            }
        }

        _status.value = PsiphonStatus(isRunning = true, phase = "Starting psiphon-tunnel-core…")
        onLog("[Psiphon] Starting psiphon-tunnel-core v2.0.44…")

        return try {
            val t = PsiphonTunnel.newPsiphonTunnel(host)
            tunnel = t
            started = true
            // tunnel-core v2.0.44 API: embedded server entries are passed as a JSON array
            // string; an empty array means "no embedded server entries".
            t.startTunneling("[]")

            val boundedTimeoutSec = timeoutSec.coerceIn(45, 150)
            val port = withTimeoutOrNull(boundedTimeoutSec * 1_000L) { socksPortDeferred.await() }
            if (port == null) {
                val msg = "psiphon-tunnel-core did not expose a local SOCKS5 proxy within ${boundedTimeoutSec}s. " +
                    "The Psiphon network may be unreachable from your current ISP."
                _status.value = PsiphonStatus(lastError = msg, phase = "Startup timed out")
                stop()
                Result.failure(IllegalStateException(msg))
            } else {
                // Verify the reported port actually speaks RFC 1928 before trusting it.
                val ready = LoopbackPortAllocator.waitForSocks5Ready(
                    port = port,
                    timeoutMs = 10_000L,
                    isProcessAlive = { started }
                )
                if (!ready) {
                    val msg = "Psiphon reported SOCKS5 on 127.0.0.1:$port but the port did not answer a SOCKS5 greeting."
                    _status.value = PsiphonStatus(lastError = msg, phase = "SOCKS5 verification failed")
                    stop()
                    Result.failure(IllegalStateException(msg))
                } else {
                    _status.value = _status.value.copy(socksReady = true, phase = "SOCKS5 verified — attaching TUN…")
                    Result.success(port)
                }
            }
        } catch (e: Exception) {
            val msg = SecretRedactor.redact(e.message ?: e.javaClass.simpleName)
            _status.value = PsiphonStatus(lastError = msg, phase = "Failed")
            stop()
            Result.failure(IllegalStateException(msg))
        }
    }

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
