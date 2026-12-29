package com.cybermux.app

import android.app.Application
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cybermux.core.database.toDomain
import com.cybermux.core.database.toEntity
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.model.AetherOpenerMode
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.AdminSession
import com.cybermux.core.model.AiConnectivityResult
import com.cybermux.core.model.AiProbeStatus
import com.cybermux.core.model.AiServiceTarget
import com.cybermux.core.model.AppLanguage
import com.cybermux.core.model.AppPreferences
import com.cybermux.core.model.AppThemeMode
import com.cybermux.core.model.ChannelUpdateSnapshot
import com.cybermux.core.model.CloudflareWorkerSummary
import com.cybermux.core.model.ConnectionMemoryRecord
import com.cybermux.core.model.ConnectionMode
import com.cybermux.core.model.DistributionChannel
import com.cybermux.core.model.DnsPreset
import com.cybermux.core.model.EndpointScanMode
import com.cybermux.core.model.EndpointStatus
import com.cybermux.core.model.IpIntelligence
import com.cybermux.core.model.NetworkDiagnosticsReport
import com.cybermux.core.model.NetworkEnvironmentInfo
import com.cybermux.core.model.NetworkTransportType
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.PingTestResult
import com.cybermux.core.model.PingTestStatus
import com.cybermux.core.model.ProtocolDiscoveryState
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.PsiphonStatus
import com.cybermux.core.model.PsiphonTransportStrategy
import com.cybermux.core.model.PublicProxyEndpoint
import com.cybermux.core.model.ScanProgress
import com.cybermux.core.model.ScanSessionSummary
import com.cybermux.core.model.ScannedEndpoint
import com.cybermux.core.model.SplitTunnelMode
import com.cybermux.core.model.TelegramProxyEndpoint
import com.cybermux.core.model.TorStatus
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.model.WarpDiagnosticsReport
import com.cybermux.core.model.WarpTransportMode
import com.cybermux.core.model.WorkerDeploymentRecord
import com.cybermux.core.model.WorkerTemplateKind
import com.cybermux.core.network.AdminApiResult
import com.cybermux.core.network.CloudflareApiResult
import com.cybermux.core.network.CloudflareErrorDiagnostics
import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.core.network.PersonalWorkerDeployOptions
import com.cybermux.core.network.PublicProxyValidator
import com.cybermux.core.network.TelegramProxyLinkParser
import com.cybermux.core.network.TelegramProxyProber
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.feature.admin.AdminUiState
import com.cybermux.feature.cloudflare.CloudflareUiState
import com.cybermux.vpn.config.ConfigParseResult
import com.cybermux.vpn.config.PersonalWorkerSingBoxBuilder
import com.cybermux.vpn.config.ProfileBundleManager
import com.cybermux.vpn.config.ProxyUriParser
import com.cybermux.vpn.config.WireGuardConfigParser
import com.cybermux.vpn.config.WireGuardSingBoxBuilder
import com.cybermux.vpn.engines.AetherProtocolDiscoveryEngine
import com.cybermux.vpn.engines.CyberMuxVpnRuntime
import com.cybermux.vpn.engines.CyberMuxVpnService
import com.cybermux.vpn.engines.PsiphonConfigBuilder
import com.cybermux.vpn.engines.SmartConnectMemoryPolicy
import com.cybermux.vpn.engines.TorOutputParser
import com.cybermux.vpn.engines.VpnStartRequest
import com.cybermux.vpn.scanner.CleanEndpointScanner
import com.cybermux.vpn.scanner.CloudflareEdgeTlsProber
import com.cybermux.vpn.scanner.MultiFactorEndpointProber
import com.cybermux.vpn.scanner.RealWarpHandshakeProber
import com.cybermux.vpn.scanner.ScanEvent
import com.cybermux.vpn.scanner.WarpEndpointPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.net.URI
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class CyberMuxViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CyberMuxApplication
    private val c = app.container

    val tunnelState: StateFlow<TunnelState> = CyberMuxVpnRuntime.stateMachine.state
    val discoveryState: StateFlow<ProtocolDiscoveryState> = CyberMuxVpnRuntime.stateMachine.discoveryState
    val engineLogs: StateFlow<List<String>> = CyberMuxVpnRuntime.stateMachine.logs
    val torStatus: StateFlow<TorStatus> = c.torRunner.status
    val psiphonStatus: StateFlow<PsiphonStatus> = c.psiphonRunner.status

    private val _preferencesLoaded = MutableStateFlow(false)
    val preferencesLoaded: StateFlow<Boolean> = _preferencesLoaded.asStateFlow()

    val preferences: StateFlow<AppPreferences> = c.preferences.preferences
        .onEach { prefs ->
            _preferencesLoaded.value = true
            _cloudflareState.value = _cloudflareState.value.copy(
                activeWorkerName = prefs.connectedWorkerName,
                activeWorkerUrl = prefs.connectedWorkerUrl,
                activePersonalWorkerId = prefs.activePersonalWorkerId
            )
            if (!autoUpdateChecked) {
                autoUpdateChecked = true
                checkForUpdates(userInitiated = false)
            }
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
        .onEach { list ->
            val bestEdge = list.firstOrNull {
                it.protocol.equals("CF-Edge-TLS", ignoreCase = true) && it.status == EndpointStatus.VERIFIED
            }?.ip.orEmpty()
            if (bestEdge != _cloudflareState.value.bestScannedEdgeIp) {
                _cloudflareState.value = _cloudflareState.value.copy(bestScannedEdgeIp = bestEdge)
            }
        }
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

    val connectionMemory: StateFlow<List<ConnectionMemoryRecord>> = c.database.connectionMemoryDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val personalWorkers: StateFlow<List<PersonalWorkerConfig>> = c.database.personalWorkerDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .onEach { list ->
            _cloudflareState.value = _cloudflareState.value.copy(personalWorkers = list)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val publicProxies: StateFlow<List<PublicProxyEndpoint>> = c.database.publicProxyDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val telegramProxies: StateFlow<List<TelegramProxyEndpoint>> = c.database.telegramProxyDao().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isProbingTelegram = MutableStateFlow(false)
    val isProbingTelegram: StateFlow<Boolean> = _isProbingTelegram.asStateFlow()

    val rememberedWinnerLabel: StateFlow<String?> = combine(
        connectionMemory,
        _networkEnv,
        _activeIspFingerprint
    ) { mem, env, fp ->
        val key = SmartConnectMemoryPolicy.buildNetworkKey(env.transportKey, fp)
        val winner = mem.firstOrNull {
            it.networkKey == key && SmartConnectMemoryPolicy.isEligibleWarmWinner(it)
        }
        winner?.protocolLabel
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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

    private val _torAiResults = MutableStateFlow<List<AiConnectivityResult>>(emptyList())
    val torAiResults: StateFlow<List<AiConnectivityResult>> = _torAiResults.asStateFlow()

    private val _isTestingTorAi = MutableStateFlow(false)
    val isTestingTorAi: StateFlow<Boolean> = _isTestingTorAi.asStateFlow()

    private val _isVerifyingProxies = MutableStateFlow(false)
    val isVerifyingProxies: StateFlow<Boolean> = _isVerifyingProxies.asStateFlow()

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

    val distributionChannel: DistributionChannel = c.updateController.channel
    val channelUpdateSnapshot: StateFlow<ChannelUpdateSnapshot> = c.updateController.snapshot

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _warpDiagnostics = MutableStateFlow<WarpDiagnosticsReport?>(null)
    val warpDiagnostics: StateFlow<WarpDiagnosticsReport?> = _warpDiagnostics.asStateFlow()

    private val _isRunningWarpDiagnostics = MutableStateFlow(false)
    val isRunningWarpDiagnostics: StateFlow<Boolean> = _isRunningWarpDiagnostics.asStateFlow()

    private val _isImportingSub = MutableStateFlow(false)
    val isImportingSub: StateFlow<Boolean> = _isImportingSub.asStateFlow()

    private val _torUpstreamFeedback = MutableStateFlow<String?>(null)
    val torUpstreamFeedback: StateFlow<String?> = _torUpstreamFeedback.asStateFlow()

    private val _psiphonConfigSource = MutableStateFlow(
        com.cybermux.vpn.engines.PsiphonPartnerConfigProvider.currentSource(
            buildConfigB64 = BuildConfig.PSIPHON_PARTNER_CONFIG_B64,
            buildEmbeddedServersB64 = BuildConfig.PSIPHON_EMBEDDED_SERVERS_B64,
            vault = c.vault
        )
    )
    val psiphonConfigSource: StateFlow<com.cybermux.core.model.PsiphonConfigSource> = _psiphonConfigSource.asStateFlow()

    private val _wireGuardScanReport = MutableStateFlow<com.cybermux.core.model.WireGuardSmartScanReport?>(null)
    val wireGuardScanReport: StateFlow<com.cybermux.core.model.WireGuardSmartScanReport?> = _wireGuardScanReport.asStateFlow()

    val engineDescriptors: StateFlow<List<com.cybermux.core.model.EngineDescriptor>> = combine(
        combine(tunnelState, profiles, personalWorkers) { st, profs, workers -> Triple(st, profs, workers) },
        combine(_psiphonConfigSource, torStatus, psiphonStatus) { src, tor, psi -> Triple(src, tor, psi) }
    ) { (st, profs, workers), (src, tor, psi) ->
        com.cybermux.vpn.engines.EngineRegistry.inspectAndroid(
            context = app,
            psiphonConfigSource = src,
            hasSingBoxProfile = profs.any { it.engineType == VpnEngineType.SING_BOX },
            hasPersonalWorker = workers.any { it.isTunnelCapable },
            tunnelState = st,
            activeUnderlyingEngine = CyberMuxVpnRuntime.activeUnderlyingEngine,
            torLastError = tor.lastError,
            psiphonLastError = psi.lastError
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var scanJob: Job? = null
    private var wgScanJob: Job? = null
    private var updateActionJob: Job? = null
    private var torProxyJob: Job? = null
    private var pingJob: Job? = null
    private var diagJob: Job? = null
    private var warpDiagJob: Job? = null
    private var discoveryJob: Job? = null
    private var proxyVerifyJob: Job? = null
    private var telegramProbeJob: Job? = null
    private var autoUpdateChecked: Boolean = false

    /** Pending VPN request held briefly while awaiting Android VpnService.prepare() consent. */
    var pendingVpnRequest: VpnStartRequest? = null

    init {
        observeNetworkTransitions()
        observeTunnelTransitions()
        refreshIpIntelligence()
        restoreCloudflareAccountIfStored()
        restoreAdminSessionIfValid()
    }

    // ------------------------------------------------------------------ Network & Tunnel Transitions + Dual-Stack IP Detection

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

    private fun observeTunnelTransitions() {
        viewModelScope.launch {
            var wasConnected = false
            var lastExitIp: String? = null
            tunnelState.collect { st ->
                when (st) {
                    is TunnelState.Connected -> {
                        val exitChanged = st.exitIp != null && st.exitIp != lastExitIp
                        if (!wasConnected || exitChanged) {
                            wasConnected = true
                            lastExitIp = st.exitIp
                            refreshIpIntelligence()
                        }
                    }
                    TunnelState.Disconnected -> {
                        if (wasConnected) {
                            wasConnected = false
                            lastExitIp = null
                            refreshIpIntelligence()
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun refreshIpIntelligence() {
        viewModelScope.launch {
            _isRefreshingIp.value = true
            val env = c.transportInspector.currentEnvironment()
            _networkEnv.value = env
            val previousIp = _ipIntelligence.value.ip.takeIf { it.isNotBlank() }.orEmpty()
            val socksPort = (tunnelState.value as? TunnelState.Connected)?.localSocksPort
            val intel = c.ipDetector.detectCurrentIp(
                localSocksPort = socksPort,
                previousIp = previousIp
            )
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

            if (prefs.selectedEngine == VpnEngineType.PERSONAL_WORKER) {
                val worker = personalWorkers.value.firstOrNull { it.id == prefs.activePersonalWorkerId }
                    ?: personalWorkers.value.firstOrNull { it.isTunnelCapable }
                if (worker != null) {
                    val hostTarget = worker.cleanEdgeIp.ifBlank { worker.workerHost }
                    _pingResult.value = PingTestResult(
                        status = PingTestStatus.TESTING,
                        targetLabel = worker.workerHost
                    )
                    val res = c.pingTester.measureTcp(
                        host = hostTarget,
                        port = 443,
                        targetLabel = worker.workerHost
                    )
                    _pingResult.value = res
                    return@launch
                }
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
                recommendedForIsp.value.firstOrNull { it.protocol != "CF-Edge-TLS" }?.address.orEmpty()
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
                    protocol = "WARP-WG",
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
                protocol = endpoint.protocol,
                ispFingerprint = _activeIspFingerprint.value,
                timeoutMs = prefs.scannerTimeoutMs,
                probes = 3,
                localPrivateKeyBase64 = cachedWarp?.privateKeyBase64
            ).copy(isFavorite = endpoint.isFavorite)
            c.database.endpointDao().upsert(refreshed.toEntity())
        }
    }

    // ------------------------------------------------------------------ Aether Protocol Discovery & Smart Connect Memory

    fun discoverAetherProtocols() {
        if (tunnelState.value is TunnelState.Connected || tunnelState.value is TunnelState.Connecting) {
            CyberMuxVpnRuntime.stateMachine.updateDiscoveryState(
                discoveryState.value.copy(
                    isDiscovering = false,
                    summaryMessage = "Disconnect the active VPN tunnel before running standalone protocol discovery."
                )
            )
            return
        }
        discoveryJob?.cancel()
        discoveryJob = viewModelScope.launch {
            val prefs = preferences.value
            val env = c.transportInspector.currentEnvironment()
            _networkEnv.value = env
            val networkKey = SmartConnectMemoryPolicy.buildNetworkKey(env.transportKey, _activeIspFingerprint.value)
            val ispDisplay = listOfNotNull(
                _ipIntelligence.value.isp.takeIf { it.isNotBlank() },
                _ipIntelligence.value.asn.takeIf { it.isNotBlank() }
            ).joinToString(" • ").ifBlank { env.transportKey }

            val discoveryEngine = AetherProtocolDiscoveryEngine(app, c.database)
            val finalState = discoveryEngine.discoverAndRank(
                networkKey = networkKey,
                networkTransport = env.transportKey,
                ispDisplay = ispDisplay,
                dnsPrimary = prefs.activeDnsPrimary,
                dnsSecondary = prefs.activeDnsSecondary,
                enableIpv6 = prefs.enableIpv6,
                maxCandidates = 5,
                onProgress = { st -> CyberMuxVpnRuntime.stateMachine.updateDiscoveryState(st) },
                onLog = { line -> CyberMuxVpnRuntime.stateMachine.appendLog(line) }
            )
            CyberMuxVpnRuntime.stateMachine.updateDiscoveryState(finalState)
            finalState.winnerId?.let { winnerId ->
                com.cybermux.vpn.config.AetherCapabilityRegistry.byId(winnerId)?.let { cap ->
                    c.preferences.setSelectedAetherMode(cap.mode)
                    c.preferences.setAetherOpener(cap.opener)
                    c.preferences.setAetherFragmentH2(cap.defaultEnableFragment)
                }
            }
        }
    }

    fun clearConnectionMemory() {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.connectionMemoryDao().clearAll()
            CyberMuxVpnRuntime.stateMachine.updateDiscoveryState(ProtocolDiscoveryState())
            _settingsFeedback.value = "Smart Connect memory cleared. Next Smart Auto connect will run fresh discovery."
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
        profile: ProxyProfile? = null,
        personalWorkerIdOverride: String? = null,
        forceRediscover: Boolean = false
    ): VpnStartRequest {
        val prefs = preferences.value
        val engine = engineOverride ?: profile?.engineType ?: prefs.selectedEngine
        val effectiveProfile = profile ?: when (engine) {
            VpnEngineType.SING_BOX, VpnEngineType.AUTO_BEST -> resolveActiveSingBoxProfile()
            else -> null
        }
        val bestSavedEndpoint = recommendedForIsp.value
            .firstOrNull { it.protocol != "CF-Edge-TLS" }?.address
            ?: prefs.selectedEndpointAddress
        val env = _networkEnv.value
        val networkKey = SmartConnectMemoryPolicy.buildNetworkKey(env.transportKey, _activeIspFingerprint.value)
        val ispDisplay = listOfNotNull(
            _ipIntelligence.value.isp.takeIf { it.isNotBlank() },
            _ipIntelligence.value.asn.takeIf { it.isNotBlank() }
        ).joinToString(" • ")

        val resolvedWorkerId = personalWorkerIdOverride?.takeIf { it.isNotBlank() }
            ?: prefs.activePersonalWorkerId.takeIf { it.isNotBlank() }
            ?: personalWorkers.value.firstOrNull { it.isTunnelCapable }?.id.orEmpty()

        val psiphonBundle = com.cybermux.vpn.engines.PsiphonPartnerConfigProvider.resolve(
            buildConfigB64 = BuildConfig.PSIPHON_PARTNER_CONFIG_B64,
            buildEmbeddedServersB64 = BuildConfig.PSIPHON_EMBEDDED_SERVERS_B64,
            vault = c.vault
        )
        val useChain = prefs.chainEnabled && engineOverride == null && profile == null && !forceRediscover

        return VpnStartRequest(
            engine = engine,
            endpointAddress = endpointOverride ?: effectiveProfile?.endpointOverride?.takeIf { it.isNotBlank() } ?: bestSavedEndpoint,
            warpTransportMode = prefs.warpTransportMode,
            warpAmneziaJc = prefs.warpAmneziaJc,
            warpAmneziaJmin = prefs.warpAmneziaJmin,
            warpAmneziaJmax = prefs.warpAmneziaJmax,
            aetherMode = aetherModeOverride ?: effectiveProfile?.aetherMode ?: prefs.selectedAetherMode,
            aetherScanMode = prefs.aetherScanMode,
            aetherOpener = prefs.aetherOpener,
            aetherFragmentH2 = prefs.aetherFragmentH2,
            nat64Country = nat64Country,
            exitLocationFilter = exitLocationFilter,
            profileJson = effectiveProfile?.let { CyberHttpFactory.json.encodeToString(ProxyProfile.serializer(), it) }.orEmpty(),
            personalWorkerId = resolvedWorkerId,
            dnsPrimary = prefs.activeDnsPrimary,
            dnsSecondary = prefs.activeDnsSecondary,
            mtu = prefs.mtu,
            enableIpv6 = prefs.enableIpv6,
            autoReconnect = prefs.autoReconnect,
            connectionTimeoutSec = prefs.connectionTimeoutSec,
            torAutoRetry = prefs.torAutoRetry,
            torExitCountryCode = prefs.torExitCountryCode,
            torUpstreamProxy = prefs.torUpstreamProxy,
            torUpstreamProxyEnabled = prefs.torUpstreamProxyEnabled,
            torUpstreamFallbackToDirect = prefs.torUpstreamFallbackToDirect,
            chainEnabled = useChain,
            chainHop1 = prefs.chainHop1,
            chainHop2 = prefs.chainHop2,
            psiphonPartnerConfigJson = psiphonBundle?.baseConfigJson.orEmpty(),
            psiphonConfigSource = psiphonBundle?.source ?: com.cybermux.core.model.PsiphonConfigSource.UNCONFIGURED,
            psiphonClientVersion = BuildConfig.VERSION_CODE.toString(),
            psiphonSponsorId = prefs.psiphonSponsorId,
            psiphonPropagationChannelId = prefs.psiphonPropagationChannelId,
            psiphonEgressRegion = prefs.psiphonEgressRegion,
            psiphonTransportStrategy = prefs.psiphonTransportStrategy,
            psiphonUpstreamProxy = prefs.psiphonUpstreamProxy,
            psiphonEmbeddedServers = psiphonBundle?.embeddedServerEntries?.ifBlank { prefs.psiphonEmbeddedServers } ?: prefs.psiphonEmbeddedServers,
            privacyMinimalLogs = prefs.privacyMinimalLogs,
            splitTunnelMode = prefs.splitTunnelMode,
            splitTunnelPackages = prefs.splitTunnelPackages.toList(),
            notificationsEnabled = prefs.notificationsEnabled,
            networkKey = networkKey,
            networkTransport = env.transportKey,
            ispDisplay = ispDisplay,
            rememberWinner = prefs.smartConnectRememberWinners,
            forceRediscover = forceRediscover,
            proxyOnly = prefs.connectionMode == ConnectionMode.PROXY_ONLY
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

    fun stopTunnelOrScan() {
        if (_scanProgress.value.isScanning) {
            stopEndpointScan()
        }
        disconnectVpn()
    }

    fun clearEngineLogs() {
        CyberMuxVpnRuntime.stateMachine.clearLogs()
    }

    fun runWarpDiagnostics() {
        warpDiagJob?.cancel()
        warpDiagJob = viewModelScope.launch {
            _isRunningWarpDiagnostics.value = true
            val endpoint = preferences.value.selectedEndpointAddress
                .ifBlank { recommendedForIsp.value.firstOrNull { it.protocol != "CF-Edge-TLS" }?.address.orEmpty() }
                .ifBlank { "engage.cloudflareclient.com:2408" }
            val tunnelActive = tunnelState.value is TunnelState.Connected
            val report = c.warpDiagnosticsRunner.run(
                endpointAddress = endpoint,
                tunnelActive = tunnelActive,
                onLog = { line -> CyberMuxVpnRuntime.stateMachine.appendLog(line) }
            )
            _warpDiagnostics.value = report
            _isRunningWarpDiagnostics.value = false
        }
    }

    fun smartScanWireGuardProfile(profile: ProxyProfile, alternateEndpointsRaw: String) {
        wgScanJob?.cancel()
        wgScanJob = viewModelScope.launch {
            val parsed = WireGuardConfigParser.parse(profile.rawConfig)
            if (parsed !is ConfigParseResult.Ok) {
                _profileFeedback.value = (parsed as? ConfigParseResult.Error)?.message ?: "Invalid WireGuard .conf profile."
                return@launch
            }
            val wg = parsed.value
            val env = c.transportInspector.currentEnvironment()
            val networkKey = SmartConnectMemoryPolicy.buildNetworkKey(env.transportKey, _activeIspFingerprint.value)
            val alternates = com.cybermux.vpn.scanner.WireGuardEndpointScanner.parseAlternateEndpoints(
                alternateEndpointsRaw,
                defaultPort = wg.endpointPort
            )
            _wireGuardScanReport.value = com.cybermux.core.model.WireGuardSmartScanReport(
                isScanning = true,
                profileId = profile.id,
                profileName = profile.name,
                networkKey = networkKey
            )
            val report = c.wireGuardScanner.scanProfileEndpoints(
                profileId = profile.id,
                profileName = profile.name,
                networkKey = networkKey,
                localPrivateKeyBase64 = wg.privateKey,
                peerPublicKeyBase64 = wg.peerPublicKey,
                presharedKeyBase64 = wg.presharedKey,
                reservedBytes = wg.reservedBytes,
                primaryEndpointHost = wg.endpointHost,
                primaryEndpointPort = wg.endpointPort,
                alternateEndpoints = alternates,
                includeIpv6 = preferences.value.enableIpv6
            )
            _wireGuardScanReport.value = report
            report.bestVerified?.let { best ->
                c.database.proxyProfileDao().updateLatency(profile.id, best.medianLatencyMs)
                _profileFeedback.value = "WireGuard Smart Scan authenticated ${best.address} (${best.medianLatencyMs}ms, loss ${best.packetLossPercent.toInt()}%)."
            } ?: run {
                _profileFeedback.value = report.errorMessage ?: "No WireGuard endpoint completed Noise_IKpsk2 handshake on this network."
            }
        }
    }

    fun applyVerifiedWireGuardEndpoint(
        profile: ProxyProfile,
        verifiedResult: com.cybermux.core.model.WireGuardEndpointTestResult
    ) {
        viewModelScope.launch {
            com.cybermux.vpn.scanner.WireGuardEndpointScanner.replaceVerifiedEndpoint(
                originalConf = profile.rawConfig,
                verifiedResult = verifiedResult
            ).onFailure { err ->
                _profileFeedback.value = err.message ?: "Endpoint replacement rejected."
            }.onSuccess { updatedConf ->
                val newHost = verifiedResult.resolvedIp.ifBlank { verifiedResult.endpointHost }
                val updated = profile.copy(
                    host = newHost,
                    port = verifiedResult.port,
                    rawConfig = updatedConf,
                    lastLatencyMs = verifiedResult.medianLatencyMs
                )
                c.database.proxyProfileDao().upsert(updated.toEntity())
                _profileFeedback.value = "Updated '${profile.name}' endpoint to verified ${verifiedResult.address} (keys & crypto config preserved)."
            }
        }
    }

    // ------------------------------------------------------------------ Multi-Factor Clean IP Scanner

    fun startEndpointScan(mode: EndpointScanMode = EndpointScanMode.COMBINED, deep: Boolean = false) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val prefs = preferences.value
            val env = c.transportInspector.currentEnvironment()
            _networkEnv.value = env

            if (env.transportType == NetworkTransportType.OFFLINE) {
                _scanProgress.value = ScanProgress(
                    isScanning = false,
                    scanMode = mode,
                    statusMessage = "Offline — connect to Wi-Fi or Mobile Data to scan."
                )
                return@launch
            }

            val needsIpv6Check = mode == EndpointScanMode.IPV6_WARP ||
                (mode == EndpointScanMode.COMBINED && prefs.enableIpv6)
            val ipv6Routable = if (needsIpv6Check) {
                _scanProgress.value = ScanProgress(
                    isScanning = true,
                    scanMode = mode,
                    statusMessage = "Verifying real IPv6 routing…"
                )
                CleanEndpointScanner.probeIpv6RoutingAvailable()
            } else {
                false
            }
            if (mode == EndpointScanMode.IPV6_WARP && !ipv6Routable) {
                _scanProgress.value = ScanProgress(
                    isScanning = false,
                    scanMode = mode,
                    statusMessage = "IPv6 routing unavailable on this network (probe to [2606:4700:4700::1111]:443 failed). Use WARP UDP or Combined."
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

            val candidates = WarpEndpointPool.generateForMode(
                mode = mode,
                count = count,
                preferredPrefixes = preferredPrefixes,
                includeIpv6InCombined = ipv6Routable && prefs.enableIpv6
            )
            val cachedWarp = c.warpEnrollment.loadCached()
            val favoritesMap = favoriteEndpoints.value.associateBy { it.id }
            val batch = mutableListOf<ScannedEndpoint>()
            val prober = MultiFactorEndpointProber(
                warpProber = RealWarpHandshakeProber(
                    probesPerEndpoint = prefs.scannerProbesPerEndpoint,
                    timeoutMs = prefs.scannerTimeoutMs,
                    fastFailOnFirstTimeout = true
                ),
                edgeTlsProber = CloudflareEdgeTlsProber(
                    timeoutMs = (prefs.scannerTimeoutMs + 800).coerceIn(1500, 3500)
                )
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
                        is ScanEvent.Progress -> _scanProgress.value = ev.progress.copy(scanMode = mode)
                        is ScanEvent.EndpointTested -> {
                            val preserved = ev.endpoint.copy(
                                isFavorite = favoritesMap.containsKey(ev.endpoint.id),
                                countryCode = ev.endpoint.countryCode.ifBlank { _ipIntelligence.value.countryCode }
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
                            val bestWarp = ev.results.firstOrNull {
                                it.status == EndpointStatus.VERIFIED && it.protocol != "CF-Edge-TLS"
                            }
                            if (bestWarp != null && preferences.value.selectedEndpointAddress.isBlank()) {
                                c.preferences.setSelectedEndpointAddress(bestWarp.address)
                            }
                            val bestAny = ev.results.firstOrNull { it.status == EndpointStatus.VERIFIED }
                            val summary = ScanSessionSummary(
                                id = UUID.randomUUID().toString(),
                                startedAtEpochMs = startedAt,
                                completedAtEpochMs = System.currentTimeMillis(),
                                ispFingerprint = fp,
                                ispDisplayName = "$ispName (${mode.displayName})",
                                totalTested = ev.results.size,
                                verifiedCount = ev.results.count { it.status == EndpointStatus.VERIFIED },
                                bestEndpointAddress = bestAny?.address,
                                bestLatencyMs = bestAny?.medianLatencyMs,
                                bestScore = bestAny?.qualityScore
                            )
                            c.database.scanSessionDao().insert(summary.toEntity())
                            _scanProgress.value = _scanProgress.value.copy(isScanning = false, scanMode = mode)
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

    fun applyScannedEdgeIpToActiveWorker(endpoint: ScannedEndpoint): Boolean {
        val active = personalWorkers.value.firstOrNull { it.id == preferences.value.activePersonalWorkerId }
            ?: personalWorkers.value.firstOrNull { it.isTunnelCapable }
            ?: return false
        setPersonalWorkerCleanEdgeIp(active.id, endpoint.ip)
        return true
    }

    // ------------------------------------------------------------------ Profiles & Public Proxy Manager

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

    fun importSubscriptionUrl(url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _isImportingSub.value = true
            try {
                val res = c.subscriptionFetcher.fetchSubscription(clean)
                res.onFailure { err ->
                    _profileFeedback.value = err.message ?: "Subscription fetch failed."
                }.onSuccess { body ->
                    val parsed = ProxyUriParser.parseMultipleProfiles(body)
                    if (parsed.profiles.isEmpty()) {
                        _profileFeedback.value = "Subscription fetched, but no supported sing-box/WireGuard links were found."
                    } else {
                        saveBatchProfilesInternal(parsed.profiles, sourceLabel = "subscription")
                    }
                }
            } finally {
                _isImportingSub.value = false
            }
        }
    }

    fun saveBatchProfiles(list: List<ProxyProfile>) {
        if (list.isEmpty()) return
        viewModelScope.launch {
            saveBatchProfilesInternal(list, sourceLabel = "batch")
        }
    }

    private suspend fun saveBatchProfilesInternal(list: List<ProxyProfile>, sourceLabel: String) {
        val existing = profiles.value.toMutableList()
        var savedCount = 0
        var skippedDuplicates = 0
        var firstSingBoxId: String? = null
        for (p in list) {
            if (ProfileBundleManager.findDuplicate(p, existing) != null) {
                skippedDuplicates++
                continue
            }
            c.database.proxyProfileDao().upsert(p.toEntity())
            existing += p
            savedCount++
            if (firstSingBoxId == null && p.engineType == VpnEngineType.SING_BOX) {
                firstSingBoxId = p.id
            }
        }
        if (firstSingBoxId != null && preferences.value.activeSingBoxProfileId.isBlank()) {
            c.preferences.setActiveSingBoxProfileId(firstSingBoxId)
        }
        _profileFeedback.value = "Imported $savedCount profile(s) from $sourceLabel" +
            if (skippedDuplicates > 0) " ($skippedDuplicates duplicate(s) skipped)." else "."
    }

    fun selectFastestProfile() {
        viewModelScope.launch {
            val candidates = profiles.value.filter { it.host.isNotBlank() && it.port in 1..65535 }
            if (candidates.isEmpty()) {
                _profileFeedback.value = "No saved profiles with a testable host and port."
                return@launch
            }
            _profileFeedback.value = "Probing ${candidates.size} profile(s) for lowest latency…"
            val sem = Semaphore(6)
            val measured = coroutineScope {
                candidates.map { profile ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            val res = c.pingTester.measureTcp(
                                host = profile.host,
                                port = profile.port,
                                timeoutMs = 2_800,
                                targetLabel = profile.name
                            )
                            c.database.proxyProfileDao().updateLatency(profile.id, res.latencyMs)
                            profile to res
                        }
                    }
                }.awaitAll()
            }
            val fastest = measured
                .filter { it.second.status == PingTestStatus.SUCCESS && it.second.latencyMs != null }
                .minByOrNull { it.second.latencyMs!! }
            if (fastest != null) {
                if (fastest.first.engineType == VpnEngineType.SING_BOX) {
                    c.preferences.setActiveSingBoxProfileId(fastest.first.id)
                }
                _profileFeedback.value = "Selected fastest profile: ${fastest.first.name} (${fastest.second.latencyMs}ms TCP)."
            } else {
                _profileFeedback.value = "None of the ${candidates.size} profile(s) responded to TCP probe on this network."
            }
        }
    }

    fun importPublicProxies(rawText: String, sourceLabel: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val parsed = c.publicProxyValidator.parseProxyLines(rawText, sourceLabel = sourceLabel)
            if (parsed.isEmpty()) {
                _profileFeedback.value = "No valid public proxies found (use socks5://ip:port, http://ip:port, or ip:port)."
                return@launch
            }
            c.database.publicProxyDao().upsertAll(parsed.map { it.toEntity() })
            _profileFeedback.value = "Imported ${parsed.size} proxy endpoint(s). Tap Verify All before connecting."
        }
    }

    fun verifyAllPublicProxies() {
        proxyVerifyJob?.cancel()
        proxyVerifyJob = viewModelScope.launch(Dispatchers.IO) {
            val list = publicProxies.value
            if (list.isEmpty()) return@launch
            _isVerifyingProxies.value = true
            var okCount = 0
            try {
                for (ep in list) {
                    val checked = c.publicProxyValidator.verifyEndpoint(ep, checkAiReachability = true)
                    if (checked.verifiedReachable) okCount++
                    c.database.publicProxyDao().upsert(checked.toEntity())
                }
                _profileFeedback.value = "Verified ${list.size} public proxies: $okCount reachable."
            } finally {
                _isVerifyingProxies.value = false
            }
        }
    }

    fun pruneDeadPublicProxies() {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.publicProxyDao().pruneDead(maxFailures = 2)
            _profileFeedback.value = "Removed dead public proxies."
        }
    }

    fun deletePublicProxy(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.publicProxyDao().deleteById(id)
        }
    }

    fun buildProfileForPublicProxy(ep: PublicProxyEndpoint): ProxyProfile =
        ProxyProfile(
            id = "pub_${ep.id}",
            name = "${ep.protocol.name} ${ep.host}:${ep.port}",
            protocol = ep.protocol,
            engineType = VpnEngineType.SING_BOX,
            host = ep.host,
            port = ep.port,
            rawConfig = ep.rawUri,
            createdAtEpochMs = System.currentTimeMillis(),
            lastLatencyMs = ep.latencyMs
        )

    // ------------------------------------------------------------------ Telegram Proxy Center

    fun importTelegramProxies(rawText: String, sourceLabel: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val parsed = TelegramProxyLinkParser.parse(rawText, sourceLabel = sourceLabel)
            if (parsed.entries.isEmpty()) {
                _profileFeedback.value = parsed.firstError
                    ?: "No valid Telegram proxy links found (use tg://proxy or https://t.me/proxy?server=…&port=…&secret=… links)."
                return@launch
            }
            val now = System.currentTimeMillis()
            val entities = parsed.entries.map { ep ->
                ep.copy(id = "tg_" + UUID.randomUUID().toString(), addedAtEpochMs = now).toEntity()
            }
            c.database.telegramProxyDao().upsertAll(entities)
            _profileFeedback.value = "Imported ${parsed.entries.size} Telegram proxy link(s)" +
                if (parsed.errorCount > 0) " (${parsed.errorCount} invalid line(s) skipped)." else "."
        }
    }

    fun probeTelegramProxy(endpoint: TelegramProxyEndpoint) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = if (endpoint.kind == com.cybermux.core.model.TelegramProxyKind.SOCKS5) {
                c.telegramProxyProber.probeSocks5(
                    endpoint.server,
                    endpoint.port,
                    endpoint.username,
                    endpoint.password,
                    verifyTelegramDcConnect = true
                )
            } else {
                c.telegramProxyProber.probe(endpoint)
            }
            if (result.reachable) {
                c.database.telegramProxyDao().recordProbeResult(
                    id = endpoint.id,
                    ok = true,
                    latencyMs = result.latencyMs,
                    failures = 0,
                    checkedAt = System.currentTimeMillis(),
                    lastError = null
                )
                _profileFeedback.value = "Verified ${endpoint.server}:${endpoint.port} (${result.latencyMs ?: 0}ms)."
            } else {
                c.database.telegramProxyDao().deleteById(endpoint.id)
                _profileFeedback.value = "Removed unavailable proxy ${endpoint.server}:${endpoint.port} (${result.error ?: "unreachable"})."
            }
        }
    }

    fun probeAllTelegramProxies() {
        telegramProbeJob?.cancel()
        telegramProbeJob = viewModelScope.launch(Dispatchers.IO) {
            val list = telegramProxies.value
            if (list.isEmpty()) return@launch
            _isProbingTelegram.value = true
            try {
                val verified = c.telegramProxyProber.verifyAndFilterDiscovered(
                    candidates = list,
                    httpClient = c.httpClient,
                    verifySocksTelegramConnect = true,
                    maxCountryLookups = 12,
                    concurrency = 8
                )
                c.database.telegramProxyDao().clearAll()
                if (verified.isNotEmpty()) {
                    c.database.telegramProxyDao().upsertAll(verified.map { it.toEntity() })
                }
                val removed = (list.size - verified.size).coerceAtLeast(0)
                _profileFeedback.value = "Re-tested ${list.size} proxies: ${verified.size} live verified, $removed unavailable removed."
            } finally {
                _isProbingTelegram.value = false
            }
        }
    }

    fun pruneDeadTelegramProxies() {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.telegramProxyDao().deleteUnverified()
            _profileFeedback.value = "Removed all unavailable or untested Telegram proxies."
        }
    }

    fun toggleTelegramProxyFavorite(endpoint: TelegramProxyEndpoint) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.telegramProxyDao().setFavorite(endpoint.id, !endpoint.isFavorite)
        }
    }

    fun deleteTelegramProxy(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            c.database.telegramProxyDao().deleteById(id)
        }
    }

    fun autoScanTelegramProxies() {
        telegramProbeJob?.cancel()
        telegramProbeJob = viewModelScope.launch(Dispatchers.IO) {
            _isProbingTelegram.value = true
            try {
                val fetchedCandidates = mutableListOf<TelegramProxyEndpoint>()
                var feedsOk = 0
                val now = System.currentTimeMillis()
                for (src in TelegramProxyProber.DEFAULT_PUBLIC_SOURCES) {
                    val res = c.telegramProxyProber.fetchFromSource(c.httpClient, src, maxEntries = 18)
                    res.onSuccess { list ->
                        feedsOk++
                        list.forEach { ep ->
                            fetchedCandidates += ep.copy(
                                id = "tg_" + UUID.randomUUID().toString(),
                                addedAtEpochMs = now
                            )
                        }
                    }
                }
                val existingFavorites = telegramProxies.value.filter { it.isFavorite }
                val pool = (existingFavorites + fetchedCandidates).take(48)
                val verified = c.telegramProxyProber.verifyAndFilterDiscovered(
                    candidates = pool,
                    httpClient = c.httpClient,
                    verifySocksTelegramConnect = true,
                    maxCountryLookups = 14,
                    concurrency = 8
                )
                c.database.telegramProxyDao().clearAll()
                if (verified.isNotEmpty()) {
                    c.database.telegramProxyDao().upsertAll(verified.map { it.toEntity() })
                }
                _profileFeedback.value = if (pool.isEmpty()) {
                    "Public proxy discovery feeds unreachable on this network ($feedsOk/${TelegramProxyProber.DEFAULT_PUBLIC_SOURCES.size} responded). Try again with a VPN or check internet."
                } else {
                    "Automatic Discovery: scanned ${pool.size} candidate(s) from $feedsOk feed(s) → ${verified.size} live verified (dead proxies automatically removed)."
                }
            } finally {
                _isProbingTelegram.value = false
            }
        }
    }

    // ------------------------------------------------------------------ Tor Controls & AI Diagnostics

    fun startTorProxyOnly() {
        torProxyJob?.cancel()
        torProxyJob = viewModelScope.launch {
            val prefs = preferences.value
            val res = c.torRunner.start(
                vpnMode = false,
                autoRetry = prefs.torAutoRetry,
                bootstrapTimeoutSec = prefs.connectionTimeoutSec.coerceAtLeast(45),
                exitCountryCode = prefs.torExitCountryCode,
                upstreamProxyUrl = prefs.torUpstreamProxy,
                upstreamProxyEnabled = prefs.torUpstreamProxyEnabled && prefs.torUpstreamProxy.isNotBlank(),
                fallbackToDirect = prefs.torUpstreamFallbackToDirect
            ) { line ->
                CyberMuxVpnRuntime.stateMachine.appendLog(line)
            }
            res.onSuccess { socksPort ->
                resolveAndUpdateTorExit(socksPort)
            }
        }
    }

    fun setTorUpstreamProxy(rawProxyUrl: String) {
        viewModelScope.launch {
            val trimmed = rawProxyUrl.trim()
            if (trimmed.isNotEmpty() && TorOutputParser.parseUpstreamProxy(trimmed) == null) {
                _torUpstreamFeedback.value = "Invalid upstream proxy format. Use socks5://host:port or http://host:port."
                return@launch
            }
            c.preferences.setTorUpstreamProxy(trimmed)
            c.preferences.setTorUpstreamProxyEnabled(trimmed.isNotEmpty())
            _torUpstreamFeedback.value = if (trimmed.isEmpty()) {
                "Tor upstream proxy cleared (will connect directly)."
            } else {
                "Saved & enabled Tor upstream proxy (note: upstream proxy never sets the Tor exit country)."
            }
        }
    }

    fun setTorUpstreamProxyEnabled(enabled: Boolean) {
        viewModelScope.launch {
            c.preferences.setTorUpstreamProxyEnabled(enabled)
        }
    }

    fun setTorUpstreamFallbackToDirect(enabled: Boolean) {
        viewModelScope.launch {
            c.preferences.setTorUpstreamFallbackToDirect(enabled)
        }
    }

    fun testTorUpstreamProxy(rawProxyUrl: String) {
        viewModelScope.launch {
            val trimmed = rawProxyUrl.trim()
            if (trimmed.isEmpty()) {
                _torUpstreamFeedback.value = "Enter a socks5:// or http:// upstream proxy first."
                return@launch
            }
            _torUpstreamFeedback.value = "Testing upstream proxy protocol handshake…"
            val res = c.torRunner.testUpstreamProxy(trimmed)
            res.onSuccess { ms ->
                _torUpstreamFeedback.value = "Upstream proxy verified (${ms}ms handshake). Note: upstream proxies never change the Tor exit country."
            }.onFailure { err ->
                _torUpstreamFeedback.value = "Upstream proxy test failed: ${err.message ?: "unreachable"}"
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
            resolveAndUpdateTorExit(port)
            c.torRunner.refreshCircuits()
        }
    }

    private suspend fun resolveAndUpdateTorExit(socksPort: Int) {
        val (exitIp, isTor) = c.ipDetector.verifyTorExit(socksPort)
        val intel = c.ipDetector.detectCurrentIp(localSocksPort = socksPort)
        val resolvedIp = exitIp ?: intel.ip.takeIf { it.isNotBlank() }
        c.torRunner.updateExitDetails(
            exitIp = resolvedIp,
            countryCode = intel.countryCode,
            countryName = intel.countryName,
            isp = intel.isp,
            confirmedTor = isTor
        )
    }

    fun testAiServicesViaTor() {
        val status = torStatus.value
        if (!status.isRunning || !status.socksReachable) return
        viewModelScope.launch {
            _isTestingTorAi.value = true
            val targets = c.aiTester.defaultTargets
            val exitIp = status.exitIp
            val current = targets.map { AiConnectivityResult(target = it, status = AiProbeStatus.UNTESTED) }.toMutableList()
            _torAiResults.value = current.toList()
            for (i in current.indices) {
                current[i] = current[i].copy(status = AiProbeStatus.TESTING)
                _torAiResults.value = current.toList()
                current[i] = c.aiTester.testTarget(
                    target = current[i].target,
                    observedPublicIp = exitIp,
                    localSocksPort = status.socksPort
                )
                _torAiResults.value = current.toList()
            }
            _isTestingTorAi.value = false
        }
    }

    // ------------------------------------------------------------------ Self-Service Personal Cloudflare Worker Manager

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
        _cloudflareState.value = _cloudflareState.value.copy(
            isLoading = false,
            account = null,
            workers = emptyList(),
            activeWorkerName = "",
            activeWorkerUrl = "",
            usageSnapshot = null,
            errorMessage = null,
            statusMessage = "Cloudflare account disconnected and API token removed from Android Keystore."
        )
    }

    fun refreshCloudflareWorkers() {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            val usage = runCatching { c.cloudflareApi.fetchWorkerUsage24h(token, acct.accountId) }.getOrNull()
            when (val res = c.cloudflareApi.listWorkers(token, acct.accountId, acct.workersSubdomain)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    usageSnapshot = usage ?: _cloudflareState.value.usageSnapshot,
                    errorMessage = res.message
                )
                is CloudflareApiResult.Success -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    workers = res.data,
                    usageSnapshot = usage ?: _cloudflareState.value.usageSnapshot
                )
            }
        }
    }

    fun createMyCloudflareWorker(
        customName: String,
        template: WorkerTemplateKind,
        wsPath: String = "/ws",
        cleanEdgeIp: String = "",
        proxyFallback: String = "",
        dohUpstream: String = "https://cloudflare-dns.com/dns-query",
        enableTlsFragment: Boolean = true,
        cleanEdgeIps: String = "",
        nat64Prefix: String = "",
        blockAdsRouting: Boolean = false,
        enableTrojan: Boolean = true
    ) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        val finalName = customName.trim().lowercase().ifBlank {
            c.cloudflareApi.generateUniqueWorkerName(template.defaultNamePrefix)
        }
        deployOrUpdateWorker(
            token = token,
            accountId = acct.accountId,
            subdomain = acct.workersSubdomain,
            scriptName = finalName,
            template = template,
            wsPath = wsPath,
            cleanEdgeIp = cleanEdgeIp,
            proxyFallback = proxyFallback,
            dohUpstream = dohUpstream,
            enableTlsFragment = enableTlsFragment,
            cleanEdgeIps = cleanEdgeIps,
            nat64Prefix = nat64Prefix,
            blockAdsRouting = blockAdsRouting,
            enableTrojan = enableTrojan,
            isUpdate = false
        )
    }

    fun updateCloudflareWorker(worker: CloudflareWorkerSummary, template: WorkerTemplateKind) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        val existingPw = personalWorkers.value.firstOrNull { it.scriptName == worker.name }
        deployOrUpdateWorker(
            token = token,
            accountId = acct.accountId,
            subdomain = acct.workersSubdomain,
            scriptName = worker.name,
            template = template,
            wsPath = existingPw?.wsPath ?: "/ws",
            cleanEdgeIp = existingPw?.cleanEdgeIp.orEmpty(),
            proxyFallback = existingPw?.proxyIpFallback.orEmpty(),
            dohUpstream = existingPw?.dohUpstream ?: "https://cloudflare-dns.com/dns-query",
            enableTlsFragment = existingPw?.enableTlsFragment ?: true,
            cleanEdgeIps = existingPw?.cleanEdgeIp.orEmpty(),
            nat64Prefix = existingPw?.nat64Prefix.orEmpty(),
            blockAdsRouting = existingPw?.blockAdsRouting ?: false,
            enableTrojan = existingPw?.enableTrojan ?: true,
            isUpdate = true
        )
    }

    fun redeployPersonalWorker(worker: PersonalWorkerConfig) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        deployOrUpdateWorker(
            token = token,
            accountId = acct.accountId,
            subdomain = acct.workersSubdomain,
            scriptName = worker.scriptName,
            template = worker.templateKind,
            wsPath = worker.wsPath,
            cleanEdgeIp = worker.cleanEdgeIp,
            proxyFallback = worker.proxyIpFallback,
            dohUpstream = worker.dohUpstream,
            enableTlsFragment = worker.enableTlsFragment,
            cleanEdgeIps = worker.cleanEdgeIp,
            nat64Prefix = worker.nat64Prefix,
            blockAdsRouting = worker.blockAdsRouting,
            enableTrojan = worker.enableTrojan,
            isUpdate = true
        )
    }

    private fun deployOrUpdateWorker(
        token: String,
        accountId: String,
        subdomain: String?,
        scriptName: String,
        template: WorkerTemplateKind,
        wsPath: String,
        cleanEdgeIp: String,
        proxyFallback: String,
        dohUpstream: String,
        enableTlsFragment: Boolean,
        cleanEdgeIps: String = "",
        nat64Prefix: String = "",
        blockAdsRouting: Boolean = false,
        enableTrojan: Boolean = true,
        isUpdate: Boolean
    ) {
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null, statusMessage = null)

            val existingLocal = c.database.personalWorkerDao().getByScriptName(scriptName)?.toDomain()
            val workerId = existingLocal?.id ?: UUID.randomUUID().toString()
            val personalOptions = if (template.supportsVpnTunnel) {
                val existingUuid = c.vault.getSecret(KeystoreSecureVault.workerUuidKey(workerId))
                val uuid = existingUuid?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                c.vault.putSecret(KeystoreSecureVault.workerUuidKey(workerId), uuid)
                PersonalWorkerDeployOptions(
                    uuid = uuid,
                    wsPath = wsPath.trim().ifBlank { "/ws" },
                    proxyIpFallback = proxyFallback.trim(),
                    dohUpstream = dohUpstream.trim().ifBlank { "https://cloudflare-dns.com/dns-query" },
                    cleanEdgeIps = cleanEdgeIps.trim(),
                    nat64Prefix = nat64Prefix.trim(),
                    blockAdsRouting = blockAdsRouting,
                    enableTrojan = enableTrojan
                )
            } else {
                null
            }

            when (val res = c.cloudflareApi.deployWorker(
                token = token,
                accountId = accountId,
                scriptName = scriptName,
                templateKind = template,
                subdomain = subdomain,
                verifyHealthAfterDeploy = true,
                personalOptions = personalOptions
            )) {
                is CloudflareApiResult.Failure -> {
                    appendDeployHistory(
                        WorkerDeploymentRecord(
                            timestampEpochMs = System.currentTimeMillis(),
                            scriptName = scriptName,
                            action = if (isUpdate) "Redeploy" else "Create",
                            templateKind = template,
                            succeeded = false,
                            detail = res.message.take(120)
                        )
                    )
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        errorMessage = res.message,
                        analyzedDiagnostic = res.diagnostic ?: _cloudflareState.value.analyzedDiagnostic
                    )
                }
                is CloudflareApiResult.Success -> {
                    val deployed = res.data
                    val deployedUrl = deployed.subdomainUrl.orEmpty()
                    if (deployedUrl.isNotBlank()) {
                        c.preferences.setConnectedWorker(deployed.name, deployedUrl)
                    }
                    if (template.supportsVpnTunnel && deployedUrl.isNotBlank()) {
                        val host = runCatching { URI(deployedUrl).host.orEmpty() }.getOrDefault("")
                        val now = System.currentTimeMillis()
                        val config = PersonalWorkerConfig(
                            id = workerId,
                            displayName = existingLocal?.displayName?.ifBlank { deployed.name } ?: deployed.name,
                            scriptName = deployed.name,
                            accountId = accountId,
                            workerHost = host,
                            workerUrl = deployedUrl,
                            wsPath = personalOptions?.wsPath ?: "/ws",
                            templateKind = template,
                            cleanEdgeIp = cleanEdgeIp.trim().ifBlank { cleanEdgeIps.trim() },
                            proxyIpFallback = proxyFallback.trim(),
                            dohUpstream = dohUpstream.trim().ifBlank { "https://cloudflare-dns.com/dns-query" },
                            enableTlsFragment = enableTlsFragment,
                            enableTrojan = enableTrojan,
                            blockAdsRouting = blockAdsRouting,
                            nat64Prefix = nat64Prefix.trim(),
                            createdAtEpochMs = existingLocal?.createdAtEpochMs ?: now,
                            updatedAtEpochMs = now,
                            lastConnectedEpochMs = existingLocal?.lastConnectedEpochMs ?: 0L,
                            lastHealthOk = deployed.lastHealthOk,
                            lastHealthLatencyMs = deployed.lastHealthLatencyMs,
                            lastHealthColo = deployed.lastHealthColo,
                            deploymentHistorySummary = "${if (isUpdate) "Updated" else "Deployed"} @ $now"
                        )
                        c.database.personalWorkerDao().upsert(config.toEntity())
                        c.preferences.setActivePersonalWorkerId(workerId)
                    }

                    val healthNote = when (deployed.lastHealthOk) {
                        true -> " • /health OK (${deployed.lastHealthLatencyMs ?: 0}ms${if (deployed.lastHealthColo.isNotBlank()) " ${deployed.lastHealthColo}" else ""})"
                        false -> " • deployed (propagating or health warning)"
                        null -> ""
                    }
                    appendDeployHistory(
                        WorkerDeploymentRecord(
                            timestampEpochMs = System.currentTimeMillis(),
                            scriptName = deployed.name,
                            action = if (isUpdate) "Redeploy" else "Create",
                            templateKind = template,
                            succeeded = true,
                            latencyMs = deployed.lastHealthLatencyMs,
                            detail = deployedUrl.ifBlank { "Deployed" } + healthNote
                        )
                    )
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

    private fun appendDeployHistory(rec: WorkerDeploymentRecord) {
        val updated = (listOf(rec) + _cloudflareState.value.deploymentHistory).take(20)
        _cloudflareState.value = _cloudflareState.value.copy(deploymentHistory = updated)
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
            when (val res = c.cloudflareApi.probeWorkerHealthDetailed(normalizedUrl)) {
                is CloudflareApiResult.Failure -> {
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                }
                is CloudflareApiResult.Success -> {
                    val h = res.data
                    c.preferences.setConnectedWorker(workerName, normalizedUrl)
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        activeWorkerName = workerName,
                        activeWorkerUrl = normalizedUrl,
                        analyzedDiagnostic = h.diagnostic ?: _cloudflareState.value.analyzedDiagnostic,
                        statusMessage = if (h.ok) {
                            "Connected to '$workerName' (/health OK in ${h.latencyMs}ms${if (h.colo.isNotBlank()) " • ${h.colo}" else ""})."
                        } else {
                            "Saved '$workerName', but /health returned an issue (${h.diagnostic?.errorCode ?: "HTTP ${h.statusCode ?: "err"}"})."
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
                    c.database.personalWorkerDao().getByScriptName(scriptName)?.let { pw ->
                        c.vault.removeSecret(KeystoreSecureVault.workerUuidKey(pw.id))
                        c.database.personalWorkerDao().deleteById(pw.id)
                        if (preferences.value.activePersonalWorkerId == pw.id) {
                            c.preferences.setActivePersonalWorkerId("")
                        }
                    }
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Deleted Worker '$scriptName'.")
                    refreshCloudflareWorkers()
                }
            }
        }
    }

    fun deletePersonalWorker(worker: PersonalWorkerConfig) {
        viewModelScope.launch {
            val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN)
            val acct = _cloudflareState.value.account
            if (token != null && acct != null) {
                c.cloudflareApi.deleteWorker(token, acct.accountId, worker.scriptName)
            }
            c.vault.removeSecret(KeystoreSecureVault.workerUuidKey(worker.id))
            c.database.personalWorkerDao().deleteById(worker.id)
            if (preferences.value.activePersonalWorkerId == worker.id) {
                c.preferences.setActivePersonalWorkerId("")
            }
            if (_cloudflareState.value.activeWorkerName == worker.scriptName) {
                c.preferences.setConnectedWorker("", "")
            }
            _cloudflareState.value = _cloudflareState.value.copy(
                statusMessage = "Removed personal Worker '${worker.scriptName}' and wiped its UUID from Android Keystore."
            )
            refreshCloudflareWorkers()
        }
    }

    fun testPersonalWorkerHealth(worker: PersonalWorkerConfig) {
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.probeWorkerHealthDetailed(worker.workerUrl)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    val h = res.data
                    c.database.personalWorkerDao().updateHealth(worker.id, h.ok, h.latencyMs, h.colo)
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        analyzedDiagnostic = h.diagnostic ?: _cloudflareState.value.analyzedDiagnostic,
                        statusMessage = if (h.ok) {
                            "${worker.scriptName} /health OK (${h.latencyMs}ms${if (h.colo.isNotBlank()) " • ${h.colo}" else ""})"
                        } else null,
                        errorMessage = if (!h.ok) {
                            "${worker.scriptName} health check failed (${h.diagnostic?.errorCode ?: "HTTP ${h.statusCode ?: "err"}"})"
                        } else null
                    )
                }
            }
        }
    }

    fun setPersonalWorkerCleanEdgeIp(workerId: String, cleanEdgeIp: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = c.database.personalWorkerDao().getById(workerId)?.toDomain() ?: return@launch
            val updated = existing.copy(
                cleanEdgeIp = cleanEdgeIp.trim(),
                updatedAtEpochMs = System.currentTimeMillis()
            )
            c.database.personalWorkerDao().upsert(updated.toEntity())
            _cloudflareState.value = _cloudflareState.value.copy(
                statusMessage = "Bound Clean Edge IP ${cleanEdgeIp.trim()} to '${existing.scriptName}'."
            )
        }
    }

    fun togglePersonalWorkerTrojan(workerId: String, useTrojan: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = c.database.personalWorkerDao().getById(workerId)?.toDomain() ?: return@launch
            val updated = existing.copy(
                useTrojanClient = useTrojan,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            c.database.personalWorkerDao().upsert(updated.toEntity())
            _cloudflareState.value = _cloudflareState.value.copy(
                statusMessage = "'${existing.scriptName}' client protocol switched to ${if (useTrojan) "Trojan-WS" else "VLESS-WS"}."
            )
        }
    }

    fun updatePersonalWorkerCustomDomain(workerId: String, customDomain: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = c.database.personalWorkerDao().getById(workerId)?.toDomain() ?: return@launch
            val clean = customDomain.trim().removePrefix("https://").removePrefix("http://").substringBefore('/')
            val updated = existing.copy(
                customDomain = clean,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            c.database.personalWorkerDao().upsert(updated.toEntity())
            _cloudflareState.value = _cloudflareState.value.copy(
                statusMessage = if (clean.isNotBlank()) {
                    "Set Custom Domain SNI '$clean' on '${existing.scriptName}'."
                } else {
                    "Cleared Custom Domain on '${existing.scriptName}' (using workers.dev host)."
                }
            )
        }
    }

    fun copyPersonalWorkerUri(worker: PersonalWorkerConfig, useTrojan: Boolean): String? {
        val uuid = c.vault.getSecret(KeystoreSecureVault.workerUuidKey(worker.id))
            ?.takeIf { it.isNotBlank() }
            ?: run {
                _cloudflareState.value = _cloudflareState.value.copy(
                    errorMessage = "Worker UUID not found in Android Keystore. Redeploy '${worker.scriptName}' to regenerate it."
                )
                return null
            }
        val uri = if (useTrojan) {
            PersonalWorkerSingBoxBuilder.buildShareableTrojanUri(worker, uuid)
        } else {
            PersonalWorkerSingBoxBuilder.buildShareableVlessUri(worker, uuid)
        }
        _cloudflareState.value = _cloudflareState.value.copy(
            statusMessage = "Ready: ${if (useTrojan) "Trojan-WS" else "VLESS-WS"} config for '${worker.scriptName}'."
        )
        return uri
    }

    fun importPersonalWorkerToSingBox(worker: PersonalWorkerConfig, useTrojan: Boolean) {
        val uri = copyPersonalWorkerUri(worker, useTrojan) ?: return
        val label = "${worker.displayName.ifBlank { worker.scriptName }} (${if (useTrojan) "Trojan-WS" else "VLESS-WS"})"
        importProfile(label, uri)
        _cloudflareState.value = _cloudflareState.value.copy(
            statusMessage = "Imported '$label' into sing-box Profiles and set it as active."
        )
    }

    fun regeneratePersonalWorkerCredentials(worker: PersonalWorkerConfig) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            val freshUuid = UUID.randomUUID().toString()
            c.vault.putSecret(KeystoreSecureVault.workerUuidKey(worker.id), freshUuid)
            deployOrUpdateWorker(
                token = token,
                accountId = acct.accountId,
                subdomain = acct.workersSubdomain,
                scriptName = worker.scriptName,
                template = worker.templateKind,
                wsPath = worker.wsPath,
                cleanEdgeIp = worker.cleanEdgeIp,
                proxyFallback = worker.proxyIpFallback,
                dohUpstream = worker.dohUpstream,
                enableTlsFragment = worker.enableTlsFragment,
                cleanEdgeIps = worker.cleanEdgeIp,
                nat64Prefix = worker.nat64Prefix,
                blockAdsRouting = worker.blockAdsRouting,
                enableTrojan = worker.enableTrojan,
                isUpdate = true
            )
        }
    }

    fun openCloudflareWorkerDashboard(scriptName: String, workerUrl: String?, wsPath: String, cleanEdgeIp: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(
                isLoading = true,
                errorMessage = null,
                activeTailInfo = null,
                diagnosticsJson = null,
                wsProbeStatus = null
            )
            val detailsRes = c.cloudflareApi.getWorkerDetails(token, acct.accountId, scriptName)
            val zonesRes = c.cloudflareApi.listZones(token, acct.accountId)
            val zones = (zonesRes as? CloudflareApiResult.Success)?.data.orEmpty()
            val firstZoneRoutes = zones.firstOrNull()?.let { z ->
                (c.cloudflareApi.listZoneRoutes(token, z.id) as? CloudflareApiResult.Success)?.data.orEmpty()
            }.orEmpty()
            when (detailsRes) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    accountZones = zones,
                    zoneRoutes = firstZoneRoutes,
                    errorMessage = detailsRes.message
                )
                is CloudflareApiResult.Success -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    selectedWorkerDetails = detailsRes.data,
                    accountZones = zones,
                    zoneRoutes = firstZoneRoutes
                )
            }
        }
    }

    fun setCloudflareWorkerPlainTextVar(scriptName: String, key: String, value: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.updateWorkerPlainTextVar(token, acct.accountId, scriptName, key, value)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Saved env var '$key' on '$scriptName'.")
                    openCloudflareWorkerDashboard(scriptName, null, "/ws", "")
                }
            }
        }
    }

    fun setCloudflareWorkerSecret(scriptName: String, key: String, value: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.putWorkerSecret(token, acct.accountId, scriptName, key, value)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Encrypted secret '$key' updated on '$scriptName'.")
                    openCloudflareWorkerDashboard(scriptName, null, "/ws", "")
                }
            }
        }
    }

    fun deleteCloudflareWorkerSecret(scriptName: String, key: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.deleteWorkerSecret(token, acct.accountId, scriptName, key)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Deleted secret '$key' from '$scriptName'.")
                    openCloudflareWorkerDashboard(scriptName, null, "/ws", "")
                }
            }
        }
    }

    fun attachCloudflareWorkerDomain(scriptName: String, zoneId: String, hostname: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.attachWorkerDomain(token, acct.accountId, zoneId, hostname, scriptName)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    personalWorkers.value.firstOrNull { it.scriptName == scriptName }?.let { pw ->
                        updatePersonalWorkerCustomDomain(pw.id, res.data.hostname)
                    }
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Attached custom domain '${res.data.hostname}' to '$scriptName'.")
                    openCloudflareWorkerDashboard(scriptName, null, "/ws", "")
                }
            }
        }
    }

    fun deleteCloudflareWorkerDomain(scriptName: String, domainId: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.deleteWorkerDomain(token, acct.accountId, domainId)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Detached custom domain from '$scriptName'.")
                    openCloudflareWorkerDashboard(scriptName, null, "/ws", "")
                }
            }
        }
    }

    fun loadCloudflareZoneRoutes(zoneId: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        viewModelScope.launch {
            when (val res = c.cloudflareApi.listZoneRoutes(token, zoneId)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(errorMessage = res.message)
                is CloudflareApiResult.Success -> _cloudflareState.value = _cloudflareState.value.copy(zoneRoutes = res.data)
            }
        }
    }

    fun createCloudflareZoneRoute(zoneId: String, pattern: String, scriptName: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.createZoneRoute(token, zoneId, pattern, scriptName)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Added route '${res.data.pattern}' → '$scriptName'.")
                    loadCloudflareZoneRoutes(zoneId)
                }
            }
        }
    }

    fun deleteCloudflareZoneRoute(zoneId: String, routeId: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.deleteZoneRoute(token, zoneId, routeId)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, statusMessage = "Removed Worker route.")
                    loadCloudflareZoneRoutes(zoneId)
                }
            }
        }
    }

    fun startCloudflareWorkerTail(scriptName: String) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.createWorkerTail(token, acct.accountId, scriptName)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    activeTailInfo = res.data,
                    statusMessage = "Opened Cloudflare Workers Tail session (${res.data.id.take(10)}…)."
                )
            }
        }
    }

    fun fetchCloudflareWorkerDiagnostics(workerUrl: String) {
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.fetchWorkerDiagnostics(workerUrl)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    errorMessage = res.message,
                    analyzedDiagnostic = res.diagnostic ?: _cloudflareState.value.analyzedDiagnostic
                )
                is CloudflareApiResult.Success -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    diagnosticsJson = res.data
                )
            }
        }
    }

    fun testCloudflareWorkerWebSocket101(dialHost: String, sniHost: String, wsPath: String) {
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null, wsProbeStatus = "Testing TLS + WebSocket 101…")
            when (val res = c.cloudflareApi.testWorkerWebSocketHandshake(dialHost, sniHost, wsPath)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    wsProbeStatus = "WebSocket probe failed: ${res.message}",
                    errorMessage = res.message,
                    analyzedDiagnostic = res.diagnostic ?: _cloudflareState.value.analyzedDiagnostic
                )
                is CloudflareApiResult.Success -> _cloudflareState.value = _cloudflareState.value.copy(
                    isLoading = false,
                    wsProbeStatus = "HTTP/1.1 101 Switching Protocols OK in ${res.data}ms ($dialHost -> $sniHost$wsPath)",
                    statusMessage = "WebSocket 101 verified in ${res.data}ms!"
                )
            }
        }
    }

    fun exportPersonalWorkerJson(worker: PersonalWorkerConfig): String {
        _cloudflareState.value = _cloudflareState.value.copy(
            statusMessage = "Copied non-secret JSON backup for '${worker.scriptName}' (UUID & API token excluded)."
        )
        return PersonalWorkerSingBoxBuilder.exportNonSecretConfigJson(worker)
    }

    fun testCloudflareWorkerHealth(worker: CloudflareWorkerSummary) {
        val url = worker.subdomainUrl ?: run {
            _cloudflareState.value = _cloudflareState.value.copy(errorMessage = "No workers.dev subdomain detected for ${worker.name}.")
            return
        }
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null)
            when (val res = c.cloudflareApi.probeWorkerHealthDetailed(url)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    val h = res.data
                    val updated = _cloudflareState.value.workers.map { w ->
                        if (w.name == worker.name) {
                            w.copy(
                                lastHealthOk = h.ok,
                                lastHealthLatencyMs = h.latencyMs,
                                lastHealthColo = h.colo,
                                supportsTunnel = h.supportsTunnel,
                                lastDiagnostic = h.diagnostic
                            )
                        } else w
                    }
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        workers = updated,
                        analyzedDiagnostic = h.diagnostic ?: _cloudflareState.value.analyzedDiagnostic,
                        statusMessage = if (h.ok) "${worker.name} /health OK (${h.latencyMs}ms${if (h.colo.isNotBlank()) " • ${h.colo}" else ""})" else null,
                        errorMessage = if (!h.ok) "${worker.name} health check failed (${h.diagnostic?.errorCode ?: "HTTP error"})" else null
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
    fun setSmartConnectRememberWinners(enabled: Boolean) = viewModelScope.launch {
        c.preferences.setSmartConnectRememberWinners(enabled)
    }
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
    fun setChainEnabled(enabled: Boolean) = viewModelScope.launch {
        val cur = preferences.value
        c.preferences.setEngineChain(enabled, cur.chainHop1, cur.chainHop2)
    }
    fun setChainHops(hop1: VpnEngineType, hop2: VpnEngineType) = viewModelScope.launch {
        c.preferences.setEngineChain(preferences.value.chainEnabled, hop1, hop2)
    }
    fun setConnectionMode(mode: ConnectionMode) = viewModelScope.launch { c.preferences.setConnectionMode(mode) }
    fun setSelectedAetherMode(mode: AetherProtocolMode) = viewModelScope.launch { c.preferences.setSelectedAetherMode(mode) }
    fun setAetherScanMode(mode: AetherScanMode) = viewModelScope.launch { c.preferences.setAetherScanMode(mode) }
    fun setAetherOpener(opener: AetherOpenerMode) = viewModelScope.launch { c.preferences.setAetherOpener(opener) }
    fun setAetherFragmentH2(enabled: Boolean) = viewModelScope.launch { c.preferences.setAetherFragmentH2(enabled) }
    fun setActivePersonalWorkerId(id: String) = viewModelScope.launch { c.preferences.setActivePersonalWorkerId(id) }
    fun setTorVpnMode(vpnMode: Boolean) = viewModelScope.launch { c.preferences.setTorVpnMode(vpnMode) }
    fun setTorAutoRetry(enabled: Boolean) = viewModelScope.launch { c.preferences.setTorAutoRetry(enabled) }
    fun setTorExitCountry(code: String) = viewModelScope.launch { c.preferences.setTorExitCountryCode(code) }
    fun setWarpTransportMode(mode: WarpTransportMode) = viewModelScope.launch { c.preferences.setWarpTransportMode(mode) }
    fun setWarpAmneziaParams(jc: Int, jmin: Int, jmax: Int) = viewModelScope.launch {
        c.preferences.setWarpAmneziaParams(jc, jmin, jmax)
    }

    fun exportWarpConf(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val prefs = preferences.value
            val endpoint = prefs.selectedEndpointAddress
                .ifBlank { recommendedForIsp.value.firstOrNull { it.protocol != "CF-Edge-TLS" }?.address.orEmpty() }
                .ifBlank { "162.159.192.1:2408" }
            val enrollRes = withContext(Dispatchers.IO) { c.warpEnrollment.getOrEnroll() }
            enrollRes.onFailure { err ->
                _profileFeedback.value = "WARP enrollment failed: ${err.message ?: "check internet connectivity"}"
            }.onSuccess { acct ->
                val conf = WireGuardSingBoxBuilder.generateWarpQuickConf(
                    privateKeyBase64 = acct.privateKeyBase64,
                    peerPublicKeyBase64 = acct.peerPublicKeyBase64,
                    clientIpv4 = acct.clientIpv4,
                    clientIpv6 = acct.clientIpv6,
                    endpointAddress = endpoint,
                    dns = prefs.activeDnsPrimary,
                    mtu = prefs.mtu,
                    isWarpProAmnezia = prefs.warpTransportMode == WarpTransportMode.WARP_PRO_AMNEZIA,
                    amneziaJc = prefs.warpAmneziaJc,
                    amneziaJmin = prefs.warpAmneziaJmin,
                    amneziaJmax = prefs.warpAmneziaJmax
                )
                onReady(conf)
                _profileFeedback.value = "Copied Cloudflare WARP WireGuard .conf to clipboard (endpoint $endpoint)."
            }
        }
    }

    fun setPsiphonSponsorId(sponsorId: String) = viewModelScope.launch { c.preferences.setPsiphonSponsorId(sponsorId) }
    fun setPsiphonPropagationChannelId(channelId: String) = viewModelScope.launch {
        c.preferences.setPsiphonPropagationChannelId(channelId)
    }
    fun setPsiphonEgressRegion(region: String) = viewModelScope.launch { c.preferences.setPsiphonEgressRegion(region) }
    fun setPsiphonTransportStrategy(strategy: PsiphonTransportStrategy) = viewModelScope.launch {
        c.preferences.setPsiphonTransportStrategy(strategy)
    }
    fun setPsiphonUpstreamProxy(proxyUrl: String) = viewModelScope.launch {
        val trimmed = proxyUrl.trim()
        val validated = PsiphonConfigBuilder.validateUpstreamProxyUrl(trimmed)
        if (validated == null) {
            _profileFeedback.value = "Invalid Psiphon upstream proxy URL. Use http://host:port or socks5://host:port."
            return@launch
        }
        c.preferences.setPsiphonUpstreamProxy(validated)
        _profileFeedback.value = if (validated.isEmpty()) {
            "Cleared Psiphon upstream proxy."
        } else {
            "Saved Psiphon upstream proxy."
        }
    }

    fun importPsiphonConfigJson(rawJson: String) {
        viewModelScope.launch {
            PsiphonConfigBuilder.parseOfficialConfigJson(rawJson)
                .onFailure { err ->
                    _profileFeedback.value = err.message ?: "Invalid psiphon_config.json."
                    CyberMuxVpnRuntime.stateMachine.appendLog("[Psiphon] Partner config import rejected: ${err.message}")
                }
                .onSuccess { imported ->
                    c.vault.putSecret(KeystoreSecureVault.KEY_PSIPHON_AUTHORIZED_CONFIG_JSON, imported.normalizedJson)
                    if (imported.embeddedServerEntries.isNotBlank()) {
                        c.vault.putSecret(KeystoreSecureVault.KEY_PSIPHON_EMBEDDED_SERVERS, imported.embeddedServerEntries)
                    }
                    if (imported.egressRegion.isNotBlank()) {
                        c.preferences.setPsiphonEgressRegion(imported.egressRegion)
                    }
                    if (imported.upstreamProxyUrl.isNotBlank()) {
                        c.preferences.setPsiphonUpstreamProxy(imported.upstreamProxyUrl)
                    }
                    refreshPsiphonPartnerSource()
                    _profileFeedback.value = "Loaded authorized Psiphon partner configuration securely into Android Keystore."
                    CyberMuxVpnRuntime.stateMachine.appendLog("[Psiphon] Loaded partner configuration bundle cleanly.")
                }
        }
    }

    fun clearImportedPsiphonConfig() {
        c.vault.removeSecret(KeystoreSecureVault.KEY_PSIPHON_AUTHORIZED_CONFIG_JSON)
        c.vault.removeSecret(KeystoreSecureVault.KEY_PSIPHON_EMBEDDED_SERVERS)
        refreshPsiphonPartnerSource()
        _profileFeedback.value = "Cleared imported Psiphon partner bundle from Android Keystore."
    }

    private fun refreshPsiphonPartnerSource() {
        _psiphonConfigSource.value = com.cybermux.vpn.engines.PsiphonPartnerConfigProvider.currentSource(
            buildConfigB64 = BuildConfig.PSIPHON_PARTNER_CONFIG_B64,
            buildEmbeddedServersB64 = BuildConfig.PSIPHON_EMBEDDED_SERVERS_B64,
            vault = c.vault
        )
    }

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
        viewModelScope.launch {
            c.preferences.setConnectedWorker("", "")
            c.preferences.setActivePersonalWorkerId("")
        }
        _cloudflareState.value = CloudflareUiState(personalWorkers = personalWorkers.value)
        _adminState.value = AdminUiState()
        _settingsFeedback.value = "Encrypted vault wiped (Cloudflare tokens, Worker UUIDs, WARP keys, Admin session)."
    }

    fun openUpdateDialog() {
        val snap = channelUpdateSnapshot.value
        if (snap.isUpdateAvailable || snap.phase == com.cybermux.core.model.UpdateInstallPhase.READY_TO_INSTALL) {
            _showUpdateDialog.value = true
        }
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun remindMeLaterForUpdate() {
        val tag = channelUpdateSnapshot.value.releaseTag
        _showUpdateDialog.value = false
        if (tag.isNotBlank()) {
            val snoozeUntil = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
            viewModelScope.launch {
                c.preferences.snoozeUpdateRelease(tag = tag, untilEpochMs = snoozeUntil)
            }
        }
    }

    fun checkForUpdates(userInitiated: Boolean = true) {
        viewModelScope.launch {
            _isCheckingUpdates.value = true
            c.updateController.checkForUpdates(userInitiated = userInitiated)
            val snap = channelUpdateSnapshot.value
            _updateStatus.value = when {
                snap.isUpdateAvailable -> snap.statusMessage
                !snap.errorMessage.isNullOrBlank() -> if (userInitiated) snap.errorMessage else _updateStatus.value
                else -> snap.statusMessage
            }

            if (snap.isUpdateAvailable || snap.phase == com.cybermux.core.model.UpdateInstallPhase.READY_TO_INSTALL) {
                val prefs = preferences.value
                val now = System.currentTimeMillis()
                val isSnoozed = !userInitiated &&
                    snap.releaseTag.isNotBlank() &&
                    prefs.snoozedReleaseTag == snap.releaseTag &&
                    prefs.updateSnoozedUntilEpochMs > now
                val isConnecting = tunnelState.value is TunnelState.Connecting ||
                    tunnelState.value is TunnelState.Reconnecting
                if (userInitiated || (!isSnoozed && !isConnecting)) {
                    _showUpdateDialog.value = true
                }
            }
            _isCheckingUpdates.value = false
        }
    }

    fun startPrimaryUpdateAction(
        context: Context,
        playLauncher: ActivityResultLauncher<IntentSenderRequest>? = null
    ) {
        updateActionJob?.cancel()
        updateActionJob = viewModelScope.launch {
            c.updateController.startPrimaryUpdateAction(context, playLauncher)
            val snap = channelUpdateSnapshot.value
            _updateStatus.value = snap.errorMessage ?: snap.statusMessage
        }
    }

    fun completeFlexibleUpdate() {
        c.updateController.completeFlexibleUpdate()
    }

    fun onPlayUpdateActivityResult(resultCode: Int) {
        c.updateController.onPlayUpdateActivityResult(resultCode)
        val snap = channelUpdateSnapshot.value
        _updateStatus.value = snap.errorMessage ?: snap.statusMessage
    }

    fun onHostResume(playLauncher: ActivityResultLauncher<IntentSenderRequest>?) {
        viewModelScope.launch {
            c.updateController.onHostResume(playLauncher)
        }
    }

    fun openOfficialChannelPage(context: Context) {
        c.updateController.openOfficialChannelPage(context)
    }

    fun openUnknownSourcesSettings(context: Context) {
        c.updateController.openUnknownSourcesSettings(context)
    }

    fun cancelActiveUpdateDownload() {
        updateActionJob?.cancel()
        updateActionJob = null
        c.updateController.cancelActiveDownload()
    }

    override fun onCleared() {
        super.onCleared()
        c.updateController.dispose()
    }
}
