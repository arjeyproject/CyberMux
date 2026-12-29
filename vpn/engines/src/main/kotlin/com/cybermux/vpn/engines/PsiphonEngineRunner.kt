package com.cybermux.vpn.engines

import android.content.Context
import ca.psiphon.PsiphonTunnel
import com.cybermux.core.model.PsiphonConfigSource
import com.cybermux.core.model.PsiphonStatus
import com.cybermux.core.model.PsiphonTransportStrategy
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.core.security.SecretRedactor
import com.cybermux.core.security.SecureVault
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URI
import java.util.Base64

/**
 * Resolved authorized Psiphon partner configuration (never exposes SponsorId/PropagationChannelId in logs or UI).
 */
data class ResolvedPsiphonPartnerBundle(
    val source: PsiphonConfigSource,
    val baseConfigJson: String,
    val embeddedServerEntries: String = ""
) {
    override fun toString(): String = "ResolvedPsiphonPartnerBundle(source=$source, hasEmbeddedServers=${embeddedServerEntries.isNotBlank()})"
}

/**
 * Resolves MuxVpn's Psiphon partner configuration cleanly without ever forcing ordinary users
 * to type a Sponsor ID, Propagation Channel ID, or activation string:
 *
 * 1. Build-time embedded Psiphon Forge partner bundle (`MUXVPN_PSIPHON_CONFIG_B64` / `MUXVPN_PSIPHON_EMBEDDED_SERVERS_B64`)
 * 2. Encrypted Android Keystore imported partner JSON (`KEY_PSIPHON_AUTHORIZED_CONFIG_JSON`, loaded only via collapsed Advanced Diagnostics)
 * 3. Otherwise `UNCONFIGURED` (honestly surfaced by [EngineRegistry] as `BLOCKED_BY_PROVIDER`).
 */
object PsiphonPartnerConfigProvider {

    fun decodeBase64Utf8OrNull(rawB64: String): String? {
        val clean = rawB64.trim()
        if (clean.isEmpty()) return null
        return runCatching {
            val std = clean.replace('-', '+').replace('_', '/').let { s ->
                val rem = s.length % 4
                if (rem == 0) s else s + "=".repeat(4 - rem)
            }
            String(Base64.getDecoder().decode(std), Charsets.UTF_8).trim()
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun resolve(
        buildConfigB64: String,
        buildEmbeddedServersB64: String,
        vault: SecureVault?
    ): ResolvedPsiphonPartnerBundle? {
        val buildJson = decodeBase64Utf8OrNull(buildConfigB64)
        if (!buildJson.isNullOrBlank() && PsiphonConfigBuilder.parseOfficialConfigJson(buildJson).isSuccess) {
            return ResolvedPsiphonPartnerBundle(
                source = PsiphonConfigSource.BUILD_EMBEDDED,
                baseConfigJson = buildJson,
                embeddedServerEntries = decodeBase64Utf8OrNull(buildEmbeddedServersB64).orEmpty()
            )
        }
        val vaultJson = vault?.getSecret(KeystoreSecureVault.KEY_PSIPHON_AUTHORIZED_CONFIG_JSON)?.trim().orEmpty()
        if (vaultJson.isNotBlank() && PsiphonConfigBuilder.parseOfficialConfigJson(vaultJson).isSuccess) {
            val vaultServers = vault?.getSecret(KeystoreSecureVault.KEY_PSIPHON_EMBEDDED_SERVERS)?.trim().orEmpty()
            return ResolvedPsiphonPartnerBundle(
                source = PsiphonConfigSource.IMPORTED_PARTNER_JSON,
                baseConfigJson = vaultJson,
                embeddedServerEntries = vaultServers
            )
        }
        return null
    }

    fun currentSource(
        buildConfigB64: String,
        buildEmbeddedServersB64: String,
        vault: SecureVault?
    ): PsiphonConfigSource = resolve(buildConfigB64, buildEmbeddedServersB64, vault)?.source ?: PsiphonConfigSource.UNCONFIGURED
}

/**
 * Pure-Kotlin builder & validator for the official `Psiphon-Labs/psiphon-tunnel-core` v2.0.44 configuration JSON
 * consumed by `PsiphonTunnel.HostService.getPsiphonConfig()`.
 *
 * Audited directly against upstream `psiphon/config.go` lines 1755–1800:
 * - `DataRootDirectory` (REQUIRED — directory must exist on disk)
 * - `PropagationChannelId` (REQUIRED — supplied by Psiphon Forge partner config)
 * - `SponsorId` (REQUIRED — supplied by Psiphon Forge partner config)
 * - `ClientVersion` (REQUIRED — numeric string parsed with `strconv.Atoi(config.ClientVersion)`)
 * - Preserves ALL official partner fields (`RemoteServerListURLs`, `RemoteServerListSignaturePublicKey`,
 *   `ObfuscatedServerListRootURLs`, `ServerEntrySignaturePublicKey`, `ServerEntryExchangeObfuscationKey`,
 *   `AdditionalParameters`, `EstablishTunnelTimeoutSeconds`) instead of stripping them!
 * - Overlays runtime `EgressRegion`, `LimitTunnelProtocols`, `UpstreamProxyURL` (for chaining!),
 *   `LocalSocksProxyPort`, `LocalHttpProxyPort`, `EmitBytesTransferred`, `EmitDiagnosticNotices`.
 */
object PsiphonConfigBuilder {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val validIdRegex = Regex("^[A-Za-z0-9_\\-]{1,64}$")
    private val numericVersionRegex = Regex("^\\d{1,10}$")

    data class ImportedPsiphonConfig(
        val sponsorId: String,
        val propagationChannelId: String,
        val clientVersion: String = DEFAULT_CLIENT_VERSION,
        val egressRegion: String = "",
        val upstreamProxyUrl: String = "",
        val hasRemoteServerList: Boolean = false,
        val hasObfuscatedServerList: Boolean = false,
        val embeddedServerEntries: String = "",
        val normalizedJson: String = ""
    )

    fun validateUpstreamProxyUrl(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return ""
        val uri = runCatching { URI(clean) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        // Audited against Psiphon-Labs/psiphon-tunnel-core/psiphon/upstreamproxy/README.md:
        // supported schemes are `http`, `socks5`, `socks4a` (plus `https`/`socks` normalized).
        if (scheme !in setOf("http", "https", "socks5", "socks4a", "socks")) return null
        val host = uri.host?.trim().orEmpty()
        if (host.isBlank() || uri.port !in 1..65535) return null
        return clean
    }

    /**
     * Parses and validates an official Psiphon partner / `psiphond` JSON configuration while
     * preserving ALL official discovery/signature fields (`RemoteServerListURLs`,
     * `RemoteServerListSignaturePublicKey`, `ObfuscatedServerListRootURLs`, `AdditionalParameters`, etc.).
     */
    fun parseOfficialConfigJson(rawJson: String): Result<ImportedPsiphonConfig> = runCatching {
        val trimmed = rawJson.trim()
        val obj: JsonObject = json.parseToJsonElement(trimmed).jsonObject
        val sponsor = obj["SponsorId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val propChannel = obj["PropagationChannelId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val clientVerRaw = obj["ClientVersion"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val clientVer = if (numericVersionRegex.matches(clientVerRaw)) clientVerRaw else DEFAULT_CLIENT_VERSION
        val region = obj["EgressRegion"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase().orEmpty()
            .takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }.orEmpty()
        val upstream = obj["UpstreamProxyURL"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val embedded = obj["EmbeddedServerEntries"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val hasRemoteList = obj.containsKey("RemoteServerListURLs") &&
            obj["RemoteServerListSignaturePublicKey"]?.jsonPrimitive?.contentOrNull?.isNotBlank() == true
        val hasOsl = obj.containsKey("ObfuscatedServerListRootURLs") &&
            obj["RemoteServerListSignaturePublicKey"]?.jsonPrimitive?.contentOrNull?.isNotBlank() == true

        require(sponsor.isNotBlank() && validIdRegex.matches(sponsor)) {
            "Official Psiphon config JSON is missing a valid 'SponsorId'."
        }
        require(propChannel.isNotBlank() && validIdRegex.matches(propChannel)) {
            "Official Psiphon config JSON is missing a valid 'PropagationChannelId'."
        }
        if (obj.containsKey("RemoteServerListURLs") || obj.containsKey("ObfuscatedServerListRootURLs")) {
            val sigKey = obj["RemoteServerListSignaturePublicKey"]?.jsonPrimitive?.contentOrNull.orEmpty()
            require(sigKey.isNotBlank()) {
                "Psiphon config defines RemoteServerListURLs/ObfuscatedServerListRootURLs without RemoteServerListSignaturePublicKey."
            }
        }
        ImportedPsiphonConfig(
            sponsorId = sponsor,
            propagationChannelId = propChannel,
            clientVersion = clientVer,
            egressRegion = region,
            upstreamProxyUrl = validateUpstreamProxyUrl(upstream).orEmpty(),
            hasRemoteServerList = hasRemoteList,
            hasObfuscatedServerList = hasOsl,
            embeddedServerEntries = embedded,
            normalizedJson = json.encodeToString(JsonObject.serializer(), obj)
        )
    }

    /**
     * Merges a full official Psiphon partner JSON config with MuxVpn's runtime directory,
     * numeric ClientVersion, transport strategy, egress region, upstream proxy (for chaining),
     * and deterministic local SOCKS5/HTTP ports.
     */
    fun buildFromPartnerJson(
        partnerConfigJson: String,
        dataRootDirPath: String,
        clientVersion: String = DEFAULT_CLIENT_VERSION,
        egressRegion: String = "",
        transportStrategy: PsiphonTransportStrategy = PsiphonTransportStrategy.AUTO,
        upstreamProxyUrl: String = "",
        preferredSocksPort: Int = 0,
        preferredHttpPort: Int = 0,
        establishTunnelTimeoutSec: Int = 60,
        emitBytesTransferred: Boolean = true,
        emitDiagnosticNotices: Boolean = true
    ): String {
        val parsed = parseOfficialConfigJson(partnerConfigJson).getOrThrow()
        val baseObj = json.parseToJsonElement(parsed.normalizedJson).jsonObject
        val cleanRegion = egressRegion.trim().uppercase()
        val safeProxy = validateUpstreamProxyUrl(upstreamProxyUrl)
        require(safeProxy != null) {
            "Invalid Psiphon upstream proxy URL. Use http://host:port or socks5://host:port."
        }
        val cleanVersion = if (numericVersionRegex.matches(clientVersion.trim())) {
            clientVersion.trim()
        } else {
            parsed.clientVersion
        }

        val merged = LinkedHashMap<String, JsonElement>(baseObj.size + 12)
        // Preserve ALL official Psiphon partner fields (RemoteServerListURLs, Signature keys, OSL, AdditionalParameters, etc.)
        baseObj.forEach { (k, v) ->
            if (k != "EmbeddedServerEntries") merged[k] = v
        }
        merged["DataRootDirectory"] = JsonPrimitive(dataRootDirPath)
        merged["ClientVersion"] = JsonPrimitive(cleanVersion)
        merged["PropagationChannelId"] = JsonPrimitive(parsed.propagationChannelId)
        merged["SponsorId"] = JsonPrimitive(parsed.sponsorId)
        if (cleanRegion.length == 2 && cleanRegion.all { it in 'A'..'Z' }) {
            merged["EgressRegion"] = JsonPrimitive(cleanRegion)
        } else {
            merged.remove("EgressRegion")
        }
        if (transportStrategy.limitTunnelProtocols.isNotEmpty()) {
            merged["LimitTunnelProtocols"] = buildJsonArray {
                transportStrategy.limitTunnelProtocols.forEach { add(JsonPrimitive(it)) }
            }
        } else {
            merged.remove("LimitTunnelProtocols")
        }
        if (safeProxy.isNotBlank()) {
            merged["UpstreamProxyURL"] = JsonPrimitive(safeProxy)
        } else {
            merged.remove("UpstreamProxyURL")
        }
        if (preferredSocksPort in 1024..65535) {
            merged["LocalSocksProxyPort"] = JsonPrimitive(preferredSocksPort)
        }
        if (preferredHttpPort in 1024..65535 && preferredHttpPort != preferredSocksPort) {
            merged["LocalHttpProxyPort"] = JsonPrimitive(preferredHttpPort)
        }
        merged["EstablishTunnelTimeoutSeconds"] = JsonPrimitive(establishTunnelTimeoutSec.coerceIn(20, 180))
        merged["EmitBytesTransferred"] = JsonPrimitive(emitBytesTransferred)
        merged["EmitDiagnosticNotices"] = JsonPrimitive(emitDiagnosticNotices)
        return json.encodeToString(JsonObject.serializer(), JsonObject(merged))
    }

    /**
     * Backward-compatible builder when discrete SponsorId + PropagationChannelId are supplied
     * (e.g. unit tests or self-hosted `psiphond` configs). Always emits required `ClientVersion`
     * and `DataRootDirectory` per upstream `psiphon/config.go:1755-1775`.
     */
    fun build(
        sponsorId: String,
        propagationChannelId: String = "",
        egressRegion: String = "",
        dataStoreDirPath: String,
        transportStrategy: PsiphonTransportStrategy = PsiphonTransportStrategy.AUTO,
        upstreamProxyUrl: String = "",
        establishTunnelTimeoutSec: Int = 60,
        emitBytesTransferred: Boolean = true,
        emitDiagnosticNotices: Boolean = true,
        clientVersion: String = DEFAULT_CLIENT_VERSION,
        preferredSocksPort: Int = 0,
        preferredHttpPort: Int = 0
    ): String {
        val cleanSponsor = sponsorId.trim()
        require(cleanSponsor.isNotBlank() && validIdRegex.matches(cleanSponsor)) {
            "Psiphon Sponsor ID is missing or invalid."
        }
        val cleanPropChannel = propagationChannelId.trim().ifBlank { DEFAULT_EMBEDDED_PROPAGATION_CHANNEL_ID }
        require(validIdRegex.matches(cleanPropChannel)) {
            "Psiphon Propagation Channel ID contains unsupported characters."
        }
        val baseJson = buildJsonObject {
            put("PropagationChannelId", JsonPrimitive(cleanPropChannel))
            put("SponsorId", JsonPrimitive(cleanSponsor))
            put("ClientVersion", JsonPrimitive(clientVersion.takeIf { numericVersionRegex.matches(it) } ?: DEFAULT_CLIENT_VERSION))
        }.toString()
        return buildFromPartnerJson(
            partnerConfigJson = baseJson,
            dataRootDirPath = dataStoreDirPath,
            clientVersion = clientVersion,
            egressRegion = egressRegion,
            transportStrategy = transportStrategy,
            upstreamProxyUrl = upstreamProxyUrl,
            preferredSocksPort = preferredSocksPort,
            preferredHttpPort = preferredHttpPort,
            establishTunnelTimeoutSec = establishTunnelTimeoutSec,
            emitBytesTransferred = emitBytesTransferred,
            emitDiagnosticNotices = emitDiagnosticNotices
        )
    }

    const val DEFAULT_EMBEDDED_PROPAGATION_CHANNEL_ID = "0"
    const val DEFAULT_CLIENT_VERSION = "20500"
}

/**
 * Official Psiphon-Labs `psiphon-tunnel-core` v2.0.44 native Android engine runner (GPL-3.0, SHA-256-pinned AAR).
 *
 * Root-cause fixes implemented after auditing `PsiphonTunnel.java` & `psiphon/config.go`:
 * 1. Supplies mandatory numeric `ClientVersion` (fixes `strconv.Atoi` failure in `config.go:1767`).
 * 2. Supplies `DataRootDirectory` (official key per `config.go:1756`) and creates directory before startup.
 * 3. Preserves ALL official Psiphon partner JSON fields (`RemoteServerListURLs`, signature keys, OSL, tactics).
 * 4. Calls `tunnel.setVpnMode(vpnMode)` BEFORE `startTunneling()` so `getNetworkID()` and socket binding behave properly under Android `VpnService`.
 * 5. Wires BOTH `onListeningSocksProxyPort` AND `onListeningHttpProxyPort`, plus `onClientRegion`,
 *    `onAvailableEgressRegions`, `onConnectedServerRegion`, `onBytesTransferred`, `onUpstreamProxyError`, and `bindToDevice(fd)`.
 * 6. Awaits BOTH RFC 1928 SOCKS5 readiness AND genuine `onConnected()` before reporting connected.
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
        partnerConfigJson: String = "",
        configSource: PsiphonConfigSource = PsiphonConfigSource.UNCONFIGURED,
        sponsorId: String = "",
        propagationChannelId: String = "",
        egressRegion: String = "",
        transportStrategy: PsiphonTransportStrategy = PsiphonTransportStrategy.AUTO,
        upstreamProxyUrl: String = "",
        embeddedServerEntries: String = "",
        vpnMode: Boolean = true,
        preferredSocksPort: Int = 0,
        preferredHttpPort: Int = 0,
        clientVersion: String = PsiphonConfigBuilder.DEFAULT_CLIENT_VERSION,
        timeoutSec: Int = 90,
        onLog: (String) -> Unit = {}
    ): Result<Int> {
        stop()

        val hasPartnerJson = partnerConfigJson.isNotBlank()
        if (!hasPartnerJson && sponsorId.isBlank()) {
            val msg = "Psiphon network partner authorization is not yet embedded in this build. " +
                "MuxVpn never fabricates Psiphon Sponsor IDs or bypasses Psiphon network authorization. " +
                "Once Psiphon Forge approves MuxVpn, partner credentials embed automatically at build time."
            _status.value = PsiphonStatus(
                configSource = PsiphonConfigSource.UNCONFIGURED,
                lastError = msg,
                phase = "Awaiting Psiphon Forge partner provisioning"
            )
            return Result.failure(IllegalStateException(msg))
        }

        val dataRootDir = File(context.noBackupFilesDir, "psiphon_data").apply { mkdirs() }
        val boundedTimeoutSec = timeoutSec.coerceIn(45, 150)

        var resolvedEmbeddedServers = embeddedServerEntries.trim()
        currentConfigJson = try {
            if (hasPartnerJson) {
                val parsed = PsiphonConfigBuilder.parseOfficialConfigJson(partnerConfigJson).getOrThrow()
                if (resolvedEmbeddedServers.isBlank() && parsed.embeddedServerEntries.isNotBlank()) {
                    resolvedEmbeddedServers = parsed.embeddedServerEntries
                }
                PsiphonConfigBuilder.buildFromPartnerJson(
                    partnerConfigJson = partnerConfigJson,
                    dataRootDirPath = dataRootDir.absolutePath,
                    clientVersion = clientVersion,
                    egressRegion = egressRegion,
                    transportStrategy = transportStrategy,
                    upstreamProxyUrl = upstreamProxyUrl,
                    preferredSocksPort = preferredSocksPort,
                    preferredHttpPort = preferredHttpPort,
                    establishTunnelTimeoutSec = boundedTimeoutSec
                )
            } else {
                PsiphonConfigBuilder.build(
                    sponsorId = sponsorId,
                    propagationChannelId = propagationChannelId,
                    egressRegion = egressRegion,
                    dataStoreDirPath = dataRootDir.absolutePath,
                    transportStrategy = transportStrategy,
                    upstreamProxyUrl = upstreamProxyUrl,
                    establishTunnelTimeoutSec = boundedTimeoutSec,
                    clientVersion = clientVersion,
                    preferredSocksPort = preferredSocksPort,
                    preferredHttpPort = preferredHttpPort
                )
            }
        } catch (e: Exception) {
            val msg = SecretRedactor.redact(e.message ?: "Invalid Psiphon configuration")
            _status.value = PsiphonStatus(configSource = configSource, lastError = msg, phase = "Configuration error")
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
                    phase = "Local SOCKS5 ready on 127.0.0.1:$port — establishing tunnel…"
                )
                onLog("[Psiphon] $PORT_READY_PREFIX 127.0.0.1:$port")
            }

            override fun onListeningHttpProxyPort(port: Int) {
                _status.value = _status.value.copy(httpPort = port)
                onLog("[Psiphon] HTTP proxy ready at 127.0.0.1:$port")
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

            override fun onClientRegion(region: String?) {
                val clean = region?.trim()?.uppercase().orEmpty()
                if (clean.isNotBlank()) {
                    _status.value = _status.value.copy(clientRegion = clean)
                }
            }

            override fun onAvailableEgressRegions(regions: MutableList<String>?) {
                val sorted = regions?.map { it.trim().uppercase() }?.filter { it.length == 2 }?.distinct()?.sorted().orEmpty()
                if (sorted.isNotEmpty()) {
                    _status.value = _status.value.copy(availableRegions = sorted)
                    onLog("[Psiphon] Engine confirmed ${sorted.size} available egress region(s).")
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
            vpnModeActive = vpnMode,
            configSource = configSource,
            transportStrategy = transportStrategy.displayName,
            phase = "Starting psiphon-tunnel-core v2.0.44…"
        )
        onLog("[Psiphon] Starting psiphon-tunnel-core v2.0.44 (${transportStrategy.displayName}, vpnMode=$vpnMode, source=${configSource.label})…")

        return try {
            val t = PsiphonTunnel.newPsiphonTunnel(host)
            // CRITICAL fix: inform PsiphonTunnel of Android VpnService mode BEFORE startTunneling()
            t.setVpnMode(vpnMode)
            tunnel = t
            started = true
            t.startTunneling(resolvedEmbeddedServers)

            val port = withTimeoutOrNull(25_000L) { socksPortDeferred.await() }
            if (port == null || port !in 1..65535) {
                val msg = "psiphon-tunnel-core did not bind a local SOCKS5 port within 25s. " +
                    "Verify the partner configuration bundle."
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

            val connected = withTimeoutOrNull(boundedTimeoutSec * 1_000L) { connectedDeferred.await() } == true
            if (!connected) {
                val msg = "Psiphon did not establish a tunnel within ${boundedTimeoutSec}s. " +
                    "Try Auto or CDN Domain Fronting, or check your network / partner server list."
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
            _status.value = PsiphonStatus(configSource = configSource, lastError = msg, phase = "Failed")
            stop()
            Result.failure(IllegalStateException(msg))
        }
    }

    fun reconnect(): Boolean = runCatching {
        tunnel?.reconnectPsiphon()
        true
    }.getOrDefault(false)

    fun notifyAppResumed() {
        runCatching { tunnel?.appResumed() }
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
        protectSocketCallback = null
        val t = tunnel
        tunnel = null
        if (t != null) {
            runCatching { t.stop() }
        }
        val prevSource = _status.value.configSource
        _status.value = PsiphonStatus(configSource = prevSource)
    }

    companion object {
        private const val PORT_READY_PREFIX = "SOCKS5 proxy ready at"
    }
}
