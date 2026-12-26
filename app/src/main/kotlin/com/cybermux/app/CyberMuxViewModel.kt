package com.cybermux.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cybermux.core.database.toDomain
import com.cybermux.core.database.toEntity
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.AdminSession
import com.cybermux.core.model.AiConnectivityResult
import com.cybermux.core.model.AiProbeStatus
import com.cybermux.core.model.AiServiceTarget
import com.cybermux.core.model.AppLanguage
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.AppThemeMode
import com.cybermux.core.model.CloudflareWorkerSummary
import com.cybermux.core.model.DnsPreset
import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.NetworkDiagnosticsReport
import com.cybermux.core.model.NetworkEnvironmentInfo
import com.cybermux.core.model.NetworkTransportType
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.ScanProgress
import com.cybermux.core.model.ScanSessionSummary
import com.cybermux.core.model.ScannedEndpoint
import com.cybermux.core.model.SplitTunnelMode
import com.cybermux.core.model.TorStatus
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.model.WorkerTemplateKind
import com.cybermux.core.network.AdminApiResult
import com.cybermux.core.network.CloudflareApiResult
import com.cybermux.core.network.CloudflareErrorDiagnostics
import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.feature.admin.AdminUiState
import com.cybermux.feature.cloudflare.CloudflareUiState
import com.cybermux.vpn.config.ConfigParseResult
import com.cybermux.vpn.config.ProfileBundleManager
import com.cybermux.vpn.config.ProxyUriParser
import com.cybermux.vpn.config.WireGuardConfigParser
import com.cybermux.vpn.engines.CyberMuxVpnRuntime
import com.cybermux.vpn.engines.CyberMuxVpnService
import com.cybermux.vpn.engines.VpnStartRequest
import com.cybermux.vpn.scanner.RealWarpHandshakeProber
import com.cybermux.vpn.scanner.ScanEvent
import com.cybermux.vpn.scanner.WarpEndpointPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class CyberMuxViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CyberMuxApplication
    private val c = app.container

    val tunnelState: StateFlow<TunnelState> = CyberMuxVpnRuntime.stateMachine.state
    val engineLogs: StateFlow<List<String>> = CyberMuxVpnRuntime.stateMachine.logs
    val torStatus: StateFlow<TorStatus> = c.torRunner.status

    private val _preferencesLoaded = MutableStateFlow(false)
    val preferencesLoaded: StateFlow<Boolean> = _preferencesLoaded.asStateFlow()

    val preferences: StateFlow<AppPreferences> = c.preferences.preferences
        .onEach { prefs ->
            _preferencesLoaded.value = true
            _cloudflareState.value = _cloudflareState.value.copy(
                activeWorkerName = prefs.connectedWorkerName,
                activeWorkerUrl = prefs.connectedWorkerUrl
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppPreferences()
        )

    private val _networkEnv = MutableStateFlow(c.transportInspector.currentEnvironment())
    val networkEnvironment: StateFlow<NetworkEnvironmentInfo> = _networkEnv.asStateFlow()

    private val _ipIntelligence = MutableStateFlow(IpIntelligence())
    val ipIntelligence: StateFlow<IpIntelligence> = _ipIntelligence.asStateFlow()

    private val _isRefreshingIp = MutableStateFlow(false)
    val isRefreshingIp: StateFlow<Boolean> = _isRefreshingIp.asStateFlow()

    private val _activeIspFingerprint = MutableStateFlow("AS_UNKNOWN|isp_unknown|unknown")
    val activeIspFingerprint: StateFlow<String> = _activeIspFingerprint.asStateFlow()

    private val _pingResult = MutableStateFlow(PingTestResult())
    val pingResult: StateFlow<PingTestResult> = _pingResult.asStateFlow()

    private val _diagnosticsReport = MutableStateFlow(NetworkDiagnosticsReport())
    val diagnosticsReport: StateFlow<NetworkDiagnosticsReport> = _diagnosticsReport.asStateFlow()

    val allEndpoints: StateFlow<List<ScannedEndpoint>> = c.database.endpointDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteEndpoints: StateFlow<List<ScannedEndpoint>> = c.database.endpointDao().observeFavorites()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recommendedForIsp: StateFlow<List<ScannedEndpoint>> = _activeIspFingerprint
        .flatMapLatest { fp -> c.database.endpointDao().observeRecommendedForIsp(fp) }
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scanHistory: StateFlow<List<ScanSessionSummary>> = c.database.scanSessionDao().observeHistory()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val profiles: StateFlow<List<ProxyProfile>> = c.database.proxyProfileDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _scanProgress = MutableStateFlow(ScanProgress())
    val scanProgress: StateFlow<ScanProgress> = _scanProgress.asStateFlow()

    private val _cloudflareState = MutableStateFlow(CloudflareUiState())
    val cloudflareState: StateFlow<CloudflareUiState> = _cloudflareState.asStateFlow()

    private val _aiResults = MutableStateFlow(
        c.aiTester.defaultTargets.map { AiConnectivityResult(target = it, status = AiProbeStatus.UNTESTED) }
    )
    val aiResults: StateFlow<List<AiConnectivityResult>> = _aiResults.asStateFlow()

    private val _isTestingAllAi = MutableStateFlow(false)
    val isTestingAllAi: StateFlow<Boolean> = _isTestingAllAi.asStateFlow()

    private val _adminState = MutableStateFlow(AdminUiState())
    val adminState: StateFlow<AdminUiState> = _adminState.asStateFlow()

    private val _profileFeedback = MutableStateFlow<String?>(null)
    val profileFeedback: StateFlow<String?> = _profileFeedback.asStateFlow()

    private val _settingsFeedback = MutableStateFlow<String?>(null)
    val settingsFeedback: StateFlow<String?> = _settingsFeedback.asStateFlow()

    private val _updateStatus = MutableStateFlow<String?>(null)
    val updateStatus: StateFlow<String?> = _updateStatus.asStateFlow()

    private val _isCheckingUpdates = MutableStateFlow(false)
    val isCheckingUpdates: StateFlow<Boolean> = _isCheckingUpdates.asStateFlow()

    private var scanJob: Job? = null
    private var torProxyJob: Job? = null
    private var pingJob: Job? = null
    private var diagJob: Job? = null

    /** Pending VPN request held briefly while awaiting Android VpnService.prepare() consent. */
    var pendingVpnRequest: VpnStartRequest? = null

    init {
        observeNetworkTransitions()
        refreshIpIntelligence()
        restoreCloudflareAccountIfStored()
        restoreAdminSessionIfValid()
    }

    // ------------------------------------------------------------------ Network Transitions & IP Detection

    private fun observeNetworkTransitions() {
        viewModelScope.launch {
            var lastTransport: NetworkTransportType? = null
            c.transportInspector.observeEnvironment().collect { env ->
                _networkEnv.value = env
                val changed = lastTransport != null && lastTransport != env.transportType
                lastTransport = env.transportType
                if (changed && env.transportType != NetworkTransportType.OFFLINE) {
                    refreshIpIntelligence()
                }
            }
        }
    }

    fun refreshIpIntelligence() {
        viewModelScope.launch {
            _isRefreshingIp.value = true
            val env = c.transportInspector.currentEnvironment()
            _networkEnv.value = env
            val socksPort = (tunnelState.value as? TunnelState.Connected)?.localSocksPort
            val intel = c.ipDetector.detectCurrentIp(localSocksPort = socksPort)
            _ipIntelligence.value = intel
            if (intel.isAvailable) {
                _activeIspFingerprint.value = intel.ispFingerprint(env.transportKey)
            } else {
                _activeIspFingerprint.value = "AS_UNKNOWN|isp_unknown|${env.transportKey}"
            }
            _isRefreshingIp.value = false
        }
    }

    // ------------------------------------------------------------------ Real Ping & Full Network Diagnostics

    fun testHomePing() {
        pingJob?.cancel()
        pingJob = viewModelScope.launch {
            val connected = tunnelState.value as? TunnelState.Connected
            val prefs = preferences.value

            if (connected != null) {
                val label = "${connected.protocolLabel} (${connected.endpointLabel})"
                _pingResult.value = PingTestResult(status = PingTestStatus.TESTING, targetLabel = label)
                _pingResult.value = c.pingTester.measureHttpsRtt(
                    localSocksPort = connected.localSocksPort,
                    targetLabel = connected.endpointLabel
                )
                return@launch
            }

            if (prefs.selectedEngine == VpnEngineType.SING_BOX) {
                val activeProfile = resolveActiveSingBoxProfile()
                if (activeProfile != null && activeProfile.host.isNotBlank() && activeProfile.port in 1..65535) {
                    _pingResult.value = PingTestResult(
                        status = PingTestStatus.TESTING,
                        targetLabel = "${activeProfile.name} (${activeProfile.host}:${activeProfile.port})"
                    )
                    val res = c.pingTester.measureTcp(
                        host = activeProfile.host,
                        port = activeProfile.port,
                        targetLabel = activeProfile.name
                    )
                    _pingResult.value = res
                    c.database.proxyProfileDao().updateLatency(activeProfile.id, res.latencyMs)
                    return@launch
                }
            }

            val candidateAddr = prefs.selectedEndpointAddress.ifBlank {
                recommendedForIsp.value.firstOrNull()?.address.orEmpty()
            }
            val parsedPair = WireGuardConfigParser.splitHostPort(candidateAddr)
            if (parsedPair != null && (prefs.selectedEngine == VpnEngineType.WARP_WIREGUARD || prefs.selectedEngine == VpnEngineType.AUTO_BEST)) {
                _pingResult.value = PingTestResult(
                    status = PingTestStatus.TESTING,
                    targetLabel = candidateAddr
                )
                val cachedWarp = c.warpEnrollment.loadCached()
                val ep = c.scanner.probeSingle(
                    ip = parsedPair.first,
                    port = parsedPair.second,
                    ispFingerprint = _activeIspFingerprint.value,
                    timeoutMs = prefs.scannerTimeoutMs,
                    probes = 2,
                    localPrivateKeyBase64 = cachedWarp?.privateKeyBase64
                )
                _pingResult.value = if (ep.medianLatencyMs != null) {
                    PingTestResult(
                        status = PingTestStatus.SUCCESS,
                        targetLabel = candidateAddr,
                        latencyMs = ep.medianLatencyMs,
                        methodLabel = "WARP Noise",
                        testedAtEpochMs = System.currentTimeMillis()
                    )
                } else {
                    PingTestResult(
                        status = PingTestStatus.FAILED,
                        targetLabel = candidateAddr,
                        methodLabel = "WARP Noise",
                        errorMessage = ep.errorReason ?: "Handshake timed out",
                        testedAtEpochMs = System.currentTimeMillis()
                    )
                }
                return@launch
            }

            _pingResult.value = PingTestResult(
                status = PingTestStatus.TESTING,
                targetLabel = "Cloudflare Edge"
            )
            _pingResult.value = c.pingTester.measureHttpsRtt(targetLabel = "Cloudflare Edge")
        }
    }

    fun runFullNetworkDiagnostics() {
        diagJob?.cancel()
        diagJob = viewModelScope.launch {
            val connected = tunnelState.value as? TunnelState.Connected
            val socksPort = connected?.localSocksPort
            val prefs = preferences.value
            _diagnosticsReport.value = _diagnosticsReport.value.copy(isRunning = true, lastError = null)

            val dualStack = c.diagnosticsRunner.runDualStackCheck(localSocksPort = socksPort)
            _diagnosticsReport.value = _diagnosticsReport.value.copy(dualStack = dualStack)

            val dnsCheck = c.diagnosticsRunner.runDnsDiagnostic(
                configuredDohUrl = prefs.dnsPreset.dohUrl,
                isVpnConnected = connected != null,
                isTorActive = connected?.engine == VpnEngineType.TOR || torStatus.value.isRunning,
                localSocksPort = socksPort
            )
            _diagnosticsReport.value = _diagnosticsReport.value.copy(dnsCheck = dnsCheck)

            val stability = c.diagnosticsRunner.runStabilityTest(samples = 5, localSocksPort = socksPort)
            _diagnosticsReport.value = _diagnosticsReport.value.copy(
                isRunning = false,
                stability = stability
            )
        }
    }

    fun pingScannedEndpoint(endpoint: ScannedEndpoint) {
        viewModelScope.launch {
            val prefs = preferences.value
            val cachedWarp = c.warpEnrollment.loadCached()
            val refreshed = c.scanner.probeSingle(
                ip = endpoint.ip,
                port = endpoint.port,
                ispFingerprint = _activeIspFingerprint.value,
                timeoutMs = prefs.scannerTimeoutMs,
                probes = 3,
                localPrivateKeyBase64 = cachedWarp?.privateKeyBase64
            ).copy(isFavorite = endpoint.isFavorite)
            c.database.endpointDao().upsert(refreshed.toEntity())
        }
    }

    // ------------------------------------------------------------------ VPN Control

    fun resolveActiveSingBoxProfile(): ProxyProfile? {
        val sbProfiles = profiles.value.filter { it.engineType == VpnEngineType.SING_BOX }
        if (sbProfiles.isEmpty()) return null
        val activeId = preferences.value.activeSingBoxProfileId
        return sbProfiles.firstOrNull { it.id == activeId } ?: sbProfiles.first()
    }

    fun buildStartRequest(
        engineOverride: VpnEngineType? = null,
        endpointOverride: String? = null,
        aetherModeOverride: AetherProtocolMode? = null,
        nat64Country: String = "auto",
        exitLocationFilter: String = "",
        profile: ProxyProfile? = null
    ): VpnStartRequest {
        val prefs = preferences.value
        val engine = engineOverride ?: profile?.engineType ?: prefs.selectedEngine
        val effectiveProfile = profile ?: when (engine) {
            VpnEngineType.SING_BOX, VpnEngineType.AUTO_BEST -> resolveActiveSingBoxProfile()
            else -> null
        }
        val bestSavedEndpoint = recommendedForIsp.value.firstOrNull()?.address
            ?: prefs.selectedEndpointAddress
        return VpnStartRequest(
            engine = engine,
            endpointAddress = endpointOverride ?: effectiveProfile?.endpointOverride?.takeIf { it.isNotBlank() } ?: bestSavedEndpoint,
            aetherMode = aetherModeOverride ?: effectiveProfile?.aetherMode ?: prefs.selectedAetherMode,
            aetherScanMode = prefs.aetherScanMode,
            aetherFragmentH2 = prefs.aetherFragmentH2,
            nat64Country = nat64Country,
            exitLocationFilter = exitLocationFilter,
            profileJson = effectiveProfile?.let { CyberHttpFactory.json.encodeToString(ProxyProfile.serializer(), it) }.orEmpty(),
            dnsPrimary = prefs.activeDnsPrimary,
            dnsSecondary = prefs.activeDnsSecondary,
            mtu = prefs.mtu,
            enableIpv6 = prefs.enableIpv6,
            autoReconnect = prefs.autoReconnect,
            connectionTimeoutSec = prefs.connectionTimeoutSec,
            torAutoRetry = prefs.torAutoRetry,
            privacyMinimalLogs = prefs.privacyMinimalLogs,
            splitTunnelMode = prefs.splitTunnelMode,
            splitTunnelPackages = prefs.splitTunnelPackages.toList(),
            notificationsEnabled = prefs.notificationsEnabled
        )
    }

    fun startVpnNow(request: VpnStartRequest) {
        pendingVpnRequest = null
        CyberMuxVpnService.start(app, request)
    }

    fun disconnectVpn() {
        torProxyJob?.cancel()
        torProxyJob = null
        c.torRunner.stop()
        CyberMuxVpnService.stop(app)
    }

    // ------------------------------------------------------------------ Clean IP Scanner

    fun startEndpointScan(deep: Boolean) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val prefs = preferences.value
            val env = c.transportInspector.currentEnvironment()
            _networkEnv.value = env

            if (env.transportType == NetworkTransportType.OFFLINE) {
                _scanProgress.value = ScanProgress(
                    isScanning = false,
                    statusMessage = "Offline — connect to Wi-Fi or Mobile Data to scan."
                )
                return@launch
            }

            val count = if (deep) 140 else 56
            if (!_ipIntelligence.value.isAvailable) {
                val intel = c.ipDetector.detectCurrentIp()
                _ipIntelligence.value = intel
            }

            val fp = _ipIntelligence.value.ispFingerprint(env.transportKey)
            _activeIspFingerprint.value = fp
            val ispName = listOfNotNull(
                _ipIntelligence.value.isp.takeIf { it.isNotBlank() },
                env.transportType.name
            ).joinToString(" • ").ifBlank { fp }
            val startedAt = System.currentTimeMillis()

            val preferredPrefixes = recommendedForIsp.value
                .map { it.ip.substringBeforeLast('.') }
                .distinct()
                .take(4)

            val candidates = WarpEndpointPool.generateStratified(
                count = count,
                preferredPrefixes = preferredPrefixes
            )
            val cachedWarp = c.warpEnrollment.loadCached()
            val favoritesMap = favoriteEndpoints.value.associateBy { it.id }
            val batch = mutableListOf<ScannedEndpoint>()
            val prober = RealWarpHandshakeProber(
                probesPerEndpoint = prefs.scannerProbesPerEndpoint,
                timeoutMs = prefs.scannerTimeoutMs,
                fastFailOnFirstTimeout = true
            )

            try {
                c.scanner.scan(
                    candidates = candidates,
                    ispFingerprint = fp,
                    localPrivateKeyBase64 = cachedWarp?.privateKeyBase64,
                    concurrencyOverride = prefs.scannerConcurrency,
                    proberOverride = prober
                ).collect { ev ->
                    when (ev) {
                        is ScanEvent.Progress -> _scanProgress.value = ev.progress
                        is ScanEvent.EndpointTested -> {
                            val preserved = ev.endpoint.copy(
                                isFavorite = favoritesMap.containsKey(ev.endpoint.id),
                                countryCode = _ipIntelligence.value.countryCode
                            )
                            batch += preserved
                            if (batch.size >= 6) {
                                c.database.endpointDao().upsertAll(batch.map { it.toEntity() })
                                batch.clear()
                            }
                        }
                        is ScanEvent.Completed -> {
                            if (batch.isNotEmpty()) {
                                c.database.endpointDao().upsertAll(batch.map { it.toEntity() })
                                batch.clear()
                            }
                            val best = ev.results.firstOrNull { it.status == EndpointStatus.VERIFIED }
                            if (best != null && preferences.value.selectedEndpointAddress.isBlank()) {
                                c.preferences.setSelectedEndpointAddress(best.address)
                            }
                            val summary = ScanSessionSummary(
                                id = UUID.randomUUID().toString(),
                                startedAtEpochMs = startedAt,
                                completedAtEpochMs = System.currentTimeMillis(),
                                ispFingerprint = fp,
                                ispDisplayName = ispName,
                                totalTested = ev.results.size,
                                verifiedCount = ev.results.count { it.status == EndpointStatus.VERIFIED },
                                bestEndpointAddress = best?.address,
                                bestLatencyMs = best?.medianLatencyMs,
                                bestScore = best?.qualityScore
                            )
                            c.database.scanSessionDao().insert(summary.toEntity())
                            _scanProgress.value = _scanProgress.value.copy(isScanning = false)
                        }
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    if (batch.isNotEmpty()) {
                        c.database.endpointDao().upsertAll(batch.map { it.toEntity() })
                        batch.clear()
                    }
                    if (_scanProgress.value.isScanning) {
                        _scanProgress.value = _scanProgress.value.copy(isScanning = false)
                    }
                }
            }
        }
    }

    fun stopEndpointScan() {
        scanJob?.cancel()
        scanJob = null
        _scanProgress.value = _scanProgress.value.copy(isScanning = false, statusMessage = "Scan stopped")
    }

    fun toggleEndpointFavorite(endpoint: ScannedEndpoint) {
        viewModelScope.launch {
            c.database.endpointDao().setFavorite(endpoint.id, !endpoint.isFavorite)
        }
    }

    fun selectEndpointAddress(address: String) {
        viewModelScope.launch { c.preferences.setSelectedEndpointAddress(address) }
    }

    // ------------------------------------------------------------------ Profiles (sing-box, WireGuard, Backup & Restore)

    fun saveValidatedProfile(profile: ProxyProfile) {
        viewModelScope.launch {
            val duplicate = ProfileBundleManager.findDuplicate(profile, profiles.value)
            c.database.proxyProfileDao().upsert(profile.toEntity())
            if (profile.engineType == VpnEngineType.SING_BOX) {
                c.preferences.setActiveSingBoxProfileId(profile.id)
            }
            _profileFeedback.value = if (duplicate != null) {
                "Saved '${profile.name}' (note: duplicate of '${duplicate.name}')."
            } else {
                "Saved profile: ${profile.name} (${profile.protocol.name})"
            }
        }
    }

    fun importProfile(name: String, rawConfig: String) {
        viewModelScope.launch {
            when (val parsed = ProxyUriParser.parseProfile(rawConfig, fallbackName = name)) {
                is ConfigParseResult.Error -> _profileFeedback.value = parsed.message
                is ConfigParseResult.Ok -> {
                    val duplicate = ProfileBundleManager.findDuplicate(parsed.value, profiles.value)
                    c.database.proxyProfileDao().upsert(parsed.value.toEntity())
                    if (parsed.value.engineType == VpnEngineType.SING_BOX) {
                        c.preferences.setActiveSingBoxProfileId(parsed.value.id)
                    }
                    _profileFeedback.value = if (duplicate != null) {
                        "Saved '${parsed.value.name}' (similar to '${duplicate.name}')."
                    } else {
                        "Saved profile: ${parsed.value.name} (${parsed.value.protocol.name})"
                    }
                }
            }
        }
    }

    fun updateProfile(existing: ProxyProfile, newName: String, newRawConfig: String) {
        viewModelScope.launch {
            when (val parsed = ProxyUriParser.parseProfile(newRawConfig, fallbackName = newName)) {
                is ConfigParseResult.Error -> _profileFeedback.value = parsed.message
                is ConfigParseResult.Ok -> {
                    val updated = parsed.value.copy(
                        id = existing.id,
                        createdAtEpochMs = existing.createdAtEpochMs,
                        isFavorite = existing.isFavorite
                    )
                    c.database.proxyProfileDao().upsert(updated.toEntity())
                    _profileFeedback.value = "Updated profile: ${updated.name}"
                }
            }
        }
    }

    fun exportProfilesBackupJson(): String {
        val current = profiles.value
        _profileFeedback.value = "Exported ${current.size} profile(s) to JSON backup."
        return ProfileBundleManager.exportToJson(current)
    }

    fun restoreProfilesFromBackupJson(rawJson: String) {
        viewModelScope.launch {
            when (val res = ProfileBundleManager.importFromJson(rawJson, existing = profiles.value)) {
                is ConfigParseResult.Error -> _profileFeedback.value = res.message
                is ConfigParseResult.Ok -> {
                    val result = res.value
                    result.imported.forEach { p -> c.database.proxyProfileDao().upsert(p.toEntity()) }
                    if (preferences.value.activeSingBoxProfileId.isBlank()) {
                        result.imported.firstOrNull { it.engineType == VpnEngineType.SING_BOX }?.let {
                            c.preferences.setActiveSingBoxProfileId(it.id)
                        }
                    }
                    _profileFeedback.value = "Restored ${result.imported.size} profile(s)" +
                        if (result.skippedDuplicates > 0) " (${result.skippedDuplicates} duplicates skipped)." else "."
                }
            }
        }
    }

    fun setActiveSingBoxProfile(profileId: String) {
        viewModelScope.launch {
            c.preferences.setActiveSingBoxProfileId(profileId)
        }
    }

    fun deleteProfile(id: String) {
        viewModelScope.launch {
            c.database.proxyProfileDao().deleteById(id)
            if (preferences.value.activeSingBoxProfileId == id) {
                c.preferences.setActiveSingBoxProfileId("")
            }
            _profileFeedback.value = "Profile deleted."
        }
    }

    fun testProfileLatency(profile: ProxyProfile) {
        viewModelScope.launch {
            val res = c.pingTester.measureTcp(
                host = profile.host,
                port = profile.port,
                targetLabel = profile.name
            )
            c.database.proxyProfileDao().updateLatency(profile.id, res.latencyMs)
            _profileFeedback.value = if (res.status == PingTestStatus.SUCCESS) {
                "${profile.name}: TCP reachable in ${res.latencyMs}ms"
            } else {
                "${profile.name}: ${res.errorMessage ?: "TCP timed out"}"
            }
        }
    }

    // ------------------------------------------------------------------ Tor Controls

    fun startTorProxyOnly() {
        torProxyJob?.cancel()
        torProxyJob = viewModelScope.launch {
            val prefs = preferences.value
            val res = c.torRunner.start(
                vpnMode = false,
                autoRetry = prefs.torAutoRetry,
                bootstrapTimeoutSec = prefs.connectionTimeoutSec.coerceAtLeast(45)
            ) { line ->
                CyberMuxVpnRuntime.stateMachine.appendLog(line)
            }
            res.onSuccess { socksPort ->
                val (exitIp, isTor) = c.ipDetector.verifyTorExit(socksPort)
                c.torRunner.updateExitIp(exitIp, isTor)
            }
        }
    }

    fun stopTor() {
        torProxyJob?.cancel()
        torProxyJob = null
        c.torRunner.stop()
        if ((tunnelState.value as? TunnelState.Connected)?.engine == VpnEngineType.TOR ||
            (tunnelState.value as? TunnelState.Connecting)?.engine == VpnEngineType.TOR
        ) {
            CyberMuxVpnService.stop(app)
        }
    }

    fun requestTorNewIdentity() {
        viewModelScope.launch(Dispatchers.IO) {
            c.torRunner.requestNewIdentity()
            verifyTorExitIp()
        }
    }

    fun verifyTorExitIp() {
        viewModelScope.launch {
            val port = torStatus.value.socksPort
            val (ip, isTor) = c.ipDetector.verifyTorExit(port)
            c.torRunner.updateExitIp(ip, isTor)
            c.torRunner.refreshCircuits()
        }
    }

    // ------------------------------------------------------------------ Self-Service Cloudflare Worker Manager

    private fun restoreCloudflareAccountIfStored() {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        connectCloudflareToken(token, silent = true)
    }

    fun connectCloudflareToken(rawToken: String, silent: Boolean = false) {
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null, statusMessage = null)
            when (val res = c.cloudflareApi.verifyAndFetchAccount(rawToken)) {
                is CloudflareApiResult.Failure -> {
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        errorMessage = if (silent) null else res.message
                    )
                }
                is CloudflareApiResult.Success -> {
                    c.vault.putSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN, rawToken.trim())
                    c.vault.putSecret(KeystoreSecureVault.KEY_CLOUDFLARE_ACCOUNT_ID, res.data.accountId)
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        account = res.data,
                        statusMessage = if (silent) null else "Connected to ${res.data.accountName} (Scoped Token verified)."
                    )
                    refreshCloudflareWorkers()
                }
            }
        }
    }

    fun disconnectCloudflareToken() {
        c.vault.removeSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN)
        c.vault.removeSecret(KeystoreSecureVault.KEY_CLOUDFLARE_ACCOUNT_ID)
        viewModelScope.launch {
            c.preferences.setConnectedWorker("", "")
        }
        _cloudflareState.value = CloudflareUiState(statusMessage = "Cloudflare account disconnected and token removed from Android Keystore.")
    }

    fun refreshCloudflareWorkers() {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.listWorkers(token, acct.accountId, acct.workersSubdomain)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, workers = res.data)
            }
        }
    }

    fun createMyCloudflareWorker(customName: String, template: WorkerTemplateKind) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        val finalName = customName.trim().lowercase().ifBlank {
            c.cloudflareApi.generateUniqueWorkerName(template.defaultNamePrefix)
        }
        deployOrUpdateWorker(token, acct.accountId, acct.workersSubdomain, finalName, template, isUpdate = false)
    }

    fun updateCloudflareWorker(worker: CloudflareWorkerSummary, template: WorkerTemplateKind) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        deployOrUpdateWorker(token, acct.accountId, acct.workersSubdomain, worker.name, template, isUpdate = true)
    }

    private fun deployOrUpdateWorker(
        token: String,
        accountId: String,
        subdomain: String?,
        scriptName: String,
        template: WorkerTemplateKind,
        isUpdate: Boolean
    ) {
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null, statusMessage = null)
            when (val res = c.cloudflareApi.deployWorker(
                token = token,
                accountId = accountId,
                scriptName = scriptName,
                templateKind = template,
                subdomain = subdomain,
                verifyHealthAfterDeploy = true
            )) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    errorMessage = res.message,
                    analyzedDiagnostic = res.diagnostic ?: _cloudflareState.value.analyzedDiagnostic
                )
                is CloudflareApiResult.Success -> {
                    val deployed = res.data
                    val deployedUrl = deployed.subdomainUrl.orEmpty()
                    if (deployedUrl.isNotBlank()) {
                        c.preferences.setConnectedWorker(deployed.name, deployedUrl)
                    }
                    val healthNote = when (deployed.lastHealthOk) {
                        true -> " • /health OK (${deployed.lastHealthLatencyMs ?: 0}ms)"
                        false -> " • deployed (propagating or health warning)"
                        null -> ""
                    }
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        activeWorkerName = deployed.name,
                        activeWorkerUrl = deployedUrl,
                        analyzedDiagnostic = deployed.lastDiagnostic ?: _cloudflareState.value.analyzedDiagnostic,
                        statusMessage = (if (isUpdate) "Updated" else "Created & deployed") + " '${deployed.name}'$healthNote"
                    )
                    refreshCloudflareWorkers()
                }
            }
        }
    }

    fun connectExistingWorker(name: String, rawUrl: String) {
        val normalizedUrl = rawUrl.trim().trimEnd('/')
        if (!normalizedUrl.startsWith("https://", ignoreCase = true)) {
            _cloudflareState.value = _cloudflareState.value.copy(
                errorMessage = "Worker URL must start with https://"
            )
            return
        }
        val workerName = name.trim().ifBlank { "custom-worker" }
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null, statusMessage = null)
            when (val res = c.cloudflareApi.testWorkerHealth(normalizedUrl)) {
                is CloudflareApiResult.Failure -> {
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                }
                is CloudflareApiResult.Success -> {
                    val (ok, latency, diag) = res.data
                    c.preferences.setConnectedWorker(workerName, normalizedUrl)
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        activeWorkerName = workerName,
                        activeWorkerUrl = normalizedUrl,
                        analyzedDiagnostic = diag ?: _cloudflareState.value.analyzedDiagnostic,
                        statusMessage = if (ok) {
                            "Connected to '$workerName' (/health OK in ${latency}ms)."
                        } else {
                            "Saved '$workerName', but /health returned an issue (${diag?.errorCode ?: "check URL"})."
                        }
                    )
                }
            }
        }
    }

    fun deleteCloudflareWorker(scriptName: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.deleteWorker(token, acct.accountId, scriptName)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    if (_cloudflareState.value.activeWorkerName == scriptName) {
                        c.preferences.setConnectedWorker("", "")
                    }
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Deleted Worker '$scriptName'.")
                    refreshCloudflareWorkers()
                }
            }
        }
    }

    fun testCloudflareWorkerHealth(worker: CloudflareWorkerSummary) {
        val url = worker.subdomainUrl ?: run {
            _cloudflareState.value = _cloudflareState.value.copy(errorMessage = "No workers.dev subdomain detected for ${worker.name}.")
            return
        }
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.testWorkerHealth(url)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    val (ok, latency, diag) = res.data
                    val updated = _cloudflareState.value.workers.map { w ->
                        if (w.name == worker.name) w.copy(lastHealthOk = ok, lastHealthLatencyMs = latency, lastDiagnostic = diag) else w
                    }
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        workers = updated,
                        analyzedDiagnostic = diag ?: _cloudflareState.value.analyzedDiagnostic,
                        statusMessage = if (ok) "${worker.name} /health OK (${latency}ms)" else null,
                        errorMessage = if (!ok) "${worker.name} health check failed (${diag?.errorCode ?: "HTTP error"})" else null
                    )
                }
            }
        }
    }

    fun analyzeCloudflareErrorCode(code: String) {
        val report = CloudflareErrorDiagnostics.diagnose(code)
        _cloudflareState.value = _cloudflareState.value.copy(analyzedDiagnostic = report)
    }

    // ------------------------------------------------------------------ AI & Connection Diagnostics

    fun runAllAiConnectivityTests() {
        viewModelScope.launch {
            _isTestingAllAi.value = true
            val socksPort = (tunnelState.value as? TunnelState.Connected)?.localSocksPort
            val ip = c.ipDetector.detectCurrentIp(socksPort).ip.takeIf { it.isNotBlank() }
                ?: _ipIntelligence.value.ip.takeIf { it.isNotBlank() }
            val updated = _aiResults.value.toMutableList()
            for (i in updated.indices) {
                updated[i] = updated[i].copy(status = AiProbeStatus.TESTING)
                _aiResults.value = updated.toList()
                updated[i] = c.aiTester.testTarget(updated[i].target, observedPublicIp = ip, localSocksPort = socksPort)
                _aiResults.value = updated.toList()
            }
            _isTestingAllAi.value = false
        }
    }

    fun runSingleAiConnectivityTest(target: AiServiceTarget) {
        viewModelScope.launch {
            val socksPort = (tunnelState.value as? TunnelState.Connected)?.localSocksPort
            _aiResults.value = _aiResults.value.map {
                if (it.target.id == target.id) it.copy(status = AiProbeStatus.TESTING) else it
            }
            val result = c.aiTester.testTarget(target, localSocksPort = socksPort)
            _aiResults.value = _aiResults.value.map {
                if (it.target.id == target.id) result else it
            }
        }
    }

    // ------------------------------------------------------------------ Owner Admin Console

    private fun restoreAdminSessionIfValid() {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_ADMIN_SESSION_TOKEN) ?: return
        val exp = c.vault.getSecret(KeystoreSecureVault.KEY_ADMIN_SESSION_EXPIRES)?.toLongOrNull() ?: return
        val owner = c.vault.getSecret(KeystoreSecureVault.KEY_ADMIN_OWNER_LABEL) ?: "Owner"
        val session = AdminSession(
            sessionToken = token,
            ownerLabel = owner,
            expiresAtEpochMs = exp,
            workerBaseUrl = preferences.value.adminWorkerUrl
        )
        if (!session.isExpired()) {
            _adminState.value = _adminState.value.copy(session = session)
        }
    }

    fun authenticateAdmin(workerUrl: String, accessCode: String) {
        viewModelScope.launch {
            c.preferences.setAdminWorkerUrl(workerUrl)
            _adminState.value = _adminState.value.copy(isLoading = true, errorMessage = null, statusMessage = null)
            when (val res = c.adminApi.authenticate(workerUrl, accessCode)) {
                is AdminApiResult.Error -> _adminState.value = _adminState.value.copy(isLoading = false, errorMessage = res.message)
                is AdminApiResult.Success -> {
                    c.vault.putSecret(KeystoreSecureVault.KEY_ADMIN_SESSION_TOKEN, res.data.sessionToken)
                    c.vault.putSecret(KeystoreSecureVault.KEY_ADMIN_SESSION_EXPIRES, res.data.expiresAtEpochMs.toString())
                    c.vault.putSecret(KeystoreSecureVault.KEY_ADMIN_OWNER_LABEL, res.data.ownerLabel)
                    _adminState.value = _adminState.value.copy(
                        isLoading = false,
                        session = res.data,
                        statusMessage = "Authenticated with server."
                    )
                    refreshAdminDashboard()
                }
            }
        }
    }

    fun refreshAdminDashboard() {
        val session = _adminState.value.session ?: return
        viewModelScope.launch {
            _adminState.value = _adminState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.adminApi.fetchDashboard(session)) {
                is AdminApiResult.Error -> {
                    if (res.code == 401) signOutAdmin()
                    _adminState.value = _adminState.value.copy(isLoading = false, errorMessage = res.message)
                }
                is AdminApiResult.Success -> _adminState.value = _adminState.value.copy(isLoading = false, dashboard = res.data)
            }
        }
    }

    fun updateAdminRemoteConfig(
        maintenanceMode: Boolean,
        scannerEnabled: Boolean,
        featureFlags: Map<String, Boolean>,
        protocolAvailability: Map<String, Boolean>
    ) {
        val session = _adminState.value.session ?: return
        viewModelScope.launch {
            _adminState.value = _adminState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.adminApi.updateConfig(session, maintenanceMode, scannerEnabled, featureFlags, protocolAvailability)) {
                is AdminApiResult.Error -> _adminState.value = _adminState.value.copy(isLoading = false, errorMessage = res.message)
                is AdminApiResult.Success -> _adminState.value = _adminState.value.copy(
                    isLoading = false,
                    dashboard = res.data,
                    statusMessage = "Remote configuration updated & audit logged."
                )
            }
        }
    }

    fun signOutAdmin() {
        c.vault.removeSecret(KeystoreSecureVault.KEY_ADMIN_SESSION_TOKEN)
        c.vault.removeSecret(KeystoreSecureVault.KEY_ADMIN_SESSION_EXPIRES)
        c.vault.removeSecret(KeystoreSecureVault.KEY_ADMIN_OWNER_LABEL)
        _adminState.value = AdminUiState(statusMessage = "Signed out.")
    }

    // ------------------------------------------------------------------ Settings, Cache & Updates

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            c.preferences.setLanguage(language)
            AppLocaleManager.applyAppLanguage(language)
        }
    }

    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch { c.preferences.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { c.preferences.setDynamicColor(enabled) }
    fun setAutoReconnect(enabled: Boolean) = viewModelScope.launch { c.preferences.setAutoReconnect(enabled) }
    fun setConnectionTimeoutSec(sec: Int) = viewModelScope.launch { c.preferences.setConnectionTimeoutSec(sec) }
    fun setAutoConnectOnLaunch(enabled: Boolean) = viewModelScope.launch { c.preferences.setAutoConnectOnLaunch(enabled) }
    fun setAutoScanOnNetworkChange(enabled: Boolean) = viewModelScope.launch { c.preferences.setAutoScanOnNetworkChange(enabled) }
    fun setEnableIpv6(enabled: Boolean) = viewModelScope.launch { c.preferences.setEnableIpv6(enabled) }
    fun setMtu(mtu: Int) = viewModelScope.launch { c.preferences.setMtu(mtu) }
    fun setDnsPreset(preset: DnsPreset) = viewModelScope.launch { c.preferences.setDnsPreset(preset) }
    fun setCustomDns(p: String, s: String) = viewModelScope.launch { c.preferences.setCustomDns(p, s) }
    fun setSplitTunnelMode(mode: SplitTunnelMode) = viewModelScope.launch {
        c.preferences.setSplitTunnel(mode, preferences.value.splitTunnelPackages)
    }
    fun setScannerConfig(timeoutMs: Int, concurrency: Int, probes: Int) = viewModelScope.launch {
        c.preferences.setScannerConfig(timeoutMs, concurrency, probes)
    }
    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch { c.preferences.setNotificationsEnabled(enabled) }
    fun setPrivacyMinimalLogs(enabled: Boolean) = viewModelScope.launch { c.preferences.setPrivacyMinimalLogs(enabled) }
    fun dismissOnboarding() = viewModelScope.launch { c.preferences.setOnboardingDismissed(true) }
    fun setSelectedEngine(engine: VpnEngineType) = viewModelScope.launch { c.preferences.setSelectedEngine(engine) }
    fun setSelectedAetherMode(mode: AetherProtocolMode) = viewModelScope.launch { c.preferences.setSelectedAetherMode(mode) }
    fun setAetherScanMode(mode: AetherScanMode) = viewModelScope.launch { c.preferences.setAetherScanMode(mode) }
    fun setAetherFragmentH2(enabled: Boolean) = viewModelScope.launch { c.preferences.setAetherFragmentH2(enabled) }
    fun setTorVpnMode(vpnMode: Boolean) = viewModelScope.launch { c.preferences.setTorVpnMode(vpnMode) }
    fun setTorAutoRetry(enabled: Boolean) = viewModelScope.launch { c.preferences.setTorAutoRetry(enabled) }

    fun resetWarpIdentity() {
        c.vault.removeSecret(KeystoreSecureVault.KEY_WARP_ACCOUNT_JSON)
        _profileFeedback.value = "Cached WARP keys cleared. A fresh identity will enroll on next connect."
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.endpointDao().clearNonFavorites()
            c.database.scanSessionDao().clearAll()
            runCatching {
                File(app.cacheDir, "cybermux_tmp").deleteRecursively()
                app.cacheDir.listFiles()?.forEach { f ->
                    if (f.name.endsWith(".json") || f.name.endsWith(".yaml")) f.delete()
                }
            }
            _settingsFeedback.value = "Scan cache and temporary engine files cleared."
        }
    }

    fun resetPreferences() {
        viewModelScope.launch {
            c.preferences.resetToDefaults(keepOnboarding = true)
            _settingsFeedback.value = "Preferences reset to defaults."
        }
    }

    fun clearEncryptedVault() {
        c.vault.clearAll()
        viewModelScope.launch { c.preferences.setConnectedWorker("", "") }
        _cloudflareState.value = CloudflareUiState()
        _adminState.value = AdminUiState()
        _settingsFeedback.value = "Encrypted vault wiped."
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _isCheckingUpdates.value = true
            _updateStatus.value = "Checking latest CyberMux release…"
            val status = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url("https://api.github.com/repos/arjeyproject/CyberMux/releases/latest")
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "CyberMux/${BuildConfig.VERSION_NAME}")
                        .get()
                        .build()
                    c.httpClient.newCall(req).execute().use { resp ->
                        when (resp.code) {
                            200 -> {
                                val body = resp.body?.string().orEmpty()
                                val tag = CyberHttpFactory.json.parseToJsonElement(body).jsonObject["tag_name"]
                                    ?.jsonPrimitive?.contentOrNull.orEmpty()
                                if (tag.isNotBlank() && tag.removePrefix("v") != BuildConfig.VERSION_NAME) {
                                    "Update available: $tag (installed: v${BuildConfig.VERSION_NAME})"
                                } else {
                                    "You are running the latest version (v${BuildConfig.VERSION_NAME})."
                                }
                            }
                            404 -> "Installed v${BuildConfig.VERSION_NAME}. Follow @Cyber_Mux on Telegram or @CyberMux on YouTube for release updates."
                            else -> "Update check unavailable (HTTP ${resp.code})."
                        }
                    }
                }.getOrElse {
                    "Update check failed — check internet connection."
                }
            }
            _updateStatus.value = status
            _isCheckingUpdates.value = false
        }
    }
}
