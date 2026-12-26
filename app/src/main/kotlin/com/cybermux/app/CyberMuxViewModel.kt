package com.cybermux.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cybermux.core.database.toDomain
import com.cybermux.core.database.toEntity
import com.cybermux.core.localization.AppLocaleManager
import com.cybermux.core.model.AetherProtocolMode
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
import com.cybermux.vpn.config.ProxyUriParser
import com.cybermux.vpn.engines.CyberMuxVpnRuntime
import com.cybermux.vpn.engines.CyberMuxVpnService
import com.cybermux.vpn.engines.VpnStartRequest
import com.cybermux.vpn.scanner.ScanEvent
import com.cybermux.vpn.scanner.WarpEndpointPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class CyberMuxViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CyberMuxApplication
    private val c = app.container

    val tunnelState: StateFlow<TunnelState> = CyberMuxVpnRuntime.stateMachine.state
    val engineLogs: StateFlow<List<String>> = CyberMuxVpnRuntime.stateMachine.logs
    val torStatus: StateFlow<TorStatus> = c.torRunner.status

    val preferences: StateFlow<AppPreferences> = c.preferences.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppPreferences()
    )

    private val _ipIntelligence = MutableStateFlow(IpIntelligence())
    val ipIntelligence: StateFlow<IpIntelligence> = _ipIntelligence.asStateFlow()

    private val _isRefreshingIp = MutableStateFlow(false)
    val isRefreshingIp: StateFlow<Boolean> = _isRefreshingIp.asStateFlow()

    private val _activeIspFingerprint = MutableStateFlow("AS_UNKNOWN|isp_unknown|unknown")
    val activeIspFingerprint: StateFlow<String> = _activeIspFingerprint.asStateFlow()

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

    private var scanJob: Job? = null
    private var torProxyJob: Job? = null

    /** Pending VPN request held briefly while awaiting Android VpnService.prepare() consent. */
    var pendingVpnRequest: VpnStartRequest? = null

    init {
        refreshIpIntelligence()
        restoreCloudflareAccountIfStored()
        restoreAdminSessionIfValid()
    }

    // ------------------------------------------------------------------ IP & ISP Detection

    fun refreshIpIntelligence() {
        viewModelScope.launch {
            _isRefreshingIp.value = true
            val socksPort = (tunnelState.value as? TunnelState.Connected)?.localSocksPort
            val intel = c.ipDetector.detectCurrentIp(localSocksPort = socksPort)
            _ipIntelligence.value = intel
            if (intel.isAvailable) {
                val transport = c.transportInspector.activeTransportLabel()
                _activeIspFingerprint.value = intel.ispFingerprint(transport)
            }
            _isRefreshingIp.value = false
        }
    }

    // ------------------------------------------------------------------ VPN Control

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
        val bestSavedEndpoint = recommendedForIsp.value.firstOrNull()?.address
            ?: prefs.selectedEndpointAddress
        return VpnStartRequest(
            engine = engine,
            endpointAddress = endpointOverride ?: profile?.endpointOverride?.takeIf { it.isNotBlank() } ?: bestSavedEndpoint,
            aetherMode = aetherModeOverride ?: profile?.aetherMode ?: prefs.selectedAetherMode,
            nat64Country = nat64Country,
            exitLocationFilter = exitLocationFilter,
            profileJson = profile?.let { CyberHttpFactory.json.encodeToString(ProxyProfile.serializer(), it) }.orEmpty(),
            dnsPrimary = prefs.activeDnsPrimary,
            dnsSecondary = prefs.activeDnsSecondary,
            mtu = prefs.mtu,
            enableIpv6 = prefs.enableIpv6,
            autoReconnect = prefs.autoReconnect,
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
            val count = if (deep) 140 else 48
            if (!_ipIntelligence.value.isAvailable) {
                refreshIpIntelligence()
            }
            val transport = c.transportInspector.activeTransportLabel()
            val fp = _ipIntelligence.value.ispFingerprint(transport)
            _activeIspFingerprint.value = fp
            val ispName = _ipIntelligence.value.isp.ifBlank { fp }
            val startedAt = System.currentTimeMillis()
            val candidates = WarpEndpointPool.generateStratified(count = count)
            val cachedWarp = c.warpEnrollment.loadCached()
            val favoritesMap = favoriteEndpoints.value.associateBy { it.id }
            val batch = mutableListOf<ScannedEndpoint>()

            c.scanner.scan(
                candidates = candidates,
                ispFingerprint = fp,
                localPrivateKeyBase64 = cachedWarp?.privateKeyBase64
            ).collect { ev ->
                when (ev) {
                    is ScanEvent.Progress -> _scanProgress.value = ev.progress
                    is ScanEvent.EndpointTested -> {
                        val preserved = ev.endpoint.copy(isFavorite = favoritesMap.containsKey(ev.endpoint.id))
                        batch += preserved
                        if (batch.size >= 8) {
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

    // ------------------------------------------------------------------ Profiles (Aether / sing-box / WG)

    fun importProfile(name: String, rawConfig: String) {
        viewModelScope.launch {
            when (val parsed = ProxyUriParser.parseProfile(rawConfig, fallbackName = name)) {
                is ConfigParseResult.Error -> _profileFeedback.value = parsed.message
                is ConfigParseResult.Ok -> {
                    c.database.proxyProfileDao().upsert(parsed.value.toEntity())
                    _profileFeedback.value = "Saved profile: ${parsed.value.name} (${parsed.value.protocol.name})"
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

    fun deleteProfile(id: String) {
        viewModelScope.launch { c.database.proxyProfileDao().deleteById(id) }
    }

    fun testProfileLatency(profile: ProxyProfile) {
        viewModelScope.launch {
            val ms = withContext(Dispatchers.IO) {
                val start = System.nanoTime()
                runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(profile.host, profile.port), 4_000)
                    }
                    ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
                }.getOrNull()
            }
            c.database.proxyProfileDao().updateLatency(profile.id, ms)
            _profileFeedback.value = if (ms != null) {
                "${profile.name}: TCP reachable in ${ms}ms"
            } else {
                "${profile.name}: TCP connection to ${profile.host}:${profile.port} timed out"
            }
        }
    }

    // ------------------------------------------------------------------ Tor Proxy-Only Mode & Controls

    fun startTorProxyOnly() {
        torProxyJob?.cancel()
        torProxyJob = viewModelScope.launch {
            val res = c.torRunner.start(vpnMode = false) { line ->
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

    // ------------------------------------------------------------------ Cloudflare Worker Manager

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
        _cloudflareState.value = CloudflareUiState(statusMessage = "Cloudflare token removed from encrypted vault.")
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

    fun deployCloudflareWorker(scriptName: String, template: WorkerTemplateKind) {
        val token = c.vault.getSecret(KeystoreSecureVault.KEY_CLOUDFLARE_API_TOKEN) ?: return
        val acct = _cloudflareState.value.account ?: return
        viewModelScope.launch {
            _cloudflareState.value = _cloudflareState.value.copy(isLoading = true, errorMessage = null, statusMessage = null)
            when (val res = c.cloudflareApi.deployWorker(token, acct.accountId, scriptName, template, acct.workersSubdomain)) {
                is CloudflareApiResult.Failure -> _cloudflareState.value = _cloudflareState.value.copy(isLoading = false, errorMessage = res.message)
                is CloudflareApiResult.Success -> {
                    _cloudflareState.value = _cloudflareState.value.copy(
                        isLoading = false,
                        statusMessage = "Deployed '${res.data.name}' successfully."
                    )
                    refreshCloudflareWorkers()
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
                        statusMessage = if (ok) "${worker.name} /health OK (${latency}ms)" else null
                    )
                }
            }
        }
    }

    fun analyzeCloudflareErrorCode(code: String) {
        val report = CloudflareErrorDiagnostics.diagnose(code)
        _cloudflareState.value = _cloudflareState.value.copy(analyzedDiagnostic = report)
    }

    // ------------------------------------------------------------------ AI Connectivity Diagnostics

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

    // ------------------------------------------------------------------ Settings & Preferences

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            c.preferences.setLanguage(language)
            AppLocaleManager.applyAppLanguage(language)
        }
    }

    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch { c.preferences.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { c.preferences.setDynamicColor(enabled) }
    fun setAutoReconnect(enabled: Boolean) = viewModelScope.launch { c.preferences.setAutoReconnect(enabled) }
    fun setEnableIpv6(enabled: Boolean) = viewModelScope.launch { c.preferences.setEnableIpv6(enabled) }
    fun setDnsPreset(preset: DnsPreset) = viewModelScope.launch { c.preferences.setDnsPreset(preset) }
    fun setCustomDns(p: String, s: String) = viewModelScope.launch { c.preferences.setCustomDns(p, s) }
    fun setSplitTunnelMode(mode: SplitTunnelMode) = viewModelScope.launch {
        c.preferences.setSplitTunnel(mode, preferences.value.splitTunnelPackages)
    }
    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch { c.preferences.setNotificationsEnabled(enabled) }
    fun setPrivacyMinimalLogs(enabled: Boolean) = viewModelScope.launch { c.preferences.setPrivacyMinimalLogs(enabled) }
    fun dismissOnboarding() = viewModelScope.launch { c.preferences.setOnboardingDismissed(true) }
    fun setSelectedEngine(engine: VpnEngineType) = viewModelScope.launch { c.preferences.setSelectedEngine(engine) }
    fun setSelectedAetherMode(mode: AetherProtocolMode) = viewModelScope.launch { c.preferences.setSelectedAetherMode(mode) }
    fun setTorVpnMode(vpnMode: Boolean) = viewModelScope.launch { c.preferences.setTorVpnMode(vpnMode) }
    fun setTorAutoRetry(enabled: Boolean) = viewModelScope.launch { c.preferences.setTorAutoRetry(enabled) }

    fun clearEncryptedVault() {
        c.vault.clearAll()
        _cloudflareState.value = CloudflareUiState()
        _adminState.value = AdminUiState()
    }
}
