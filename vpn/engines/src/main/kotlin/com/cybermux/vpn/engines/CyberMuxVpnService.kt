package com.cybermux.vpn.engines

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.cybermux.core.database.CyberMuxDatabase
import com.cybermux.core.database.toDomain
import com.cybermux.core.database.toEntity
import com.cybermux.core.model.AetherOpenerMode
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.ConnectionMemoryRecord
import com.cybermux.core.model.ConnectionStage
import com.cybermux.core.model.DiscoveryCandidateStatus
import com.cybermux.core.model.PersonalWorkerConfig
import com.cybermux.core.model.ProtocolDiscoveryResult
import com.cybermux.core.model.ProtocolDiscoveryState
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.PsiphonTransportStrategy
import com.cybermux.core.model.SplitTunnelMode
import com.cybermux.core.model.TunnelHealth
import com.cybermux.core.model.TunnelMetrics
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.model.WarpTransportMode
import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.core.network.EndpointPingTester
import com.cybermux.core.network.PublicIpDetector
import com.cybermux.core.network.TunnelQualityVerifier
import com.cybermux.core.network.TunnelVerificationResult
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.core.security.SecretRedactor
import com.cybermux.vpn.config.AetherCapabilityRegistry
import com.cybermux.vpn.config.ConfigParseResult
import com.cybermux.vpn.config.HevTunnelConfigGenerator
import com.cybermux.vpn.config.WireGuardConfigParser
import com.cybermux.vpn.scanner.CleanEndpointScanner
import com.cybermux.vpn.scanner.EndpointCandidate
import com.cybermux.vpn.scanner.WarpEndpointPool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

@Serializable
data class VpnStartRequest(
    val engine: VpnEngineType,
    val endpointAddress: String = "",
    val warpTransportMode: WarpTransportMode = WarpTransportMode.NATIVE_SINGBOX,
    val warpAmneziaJc: Int = 4,
    val warpAmneziaJmin: Int = 20,
    val warpAmneziaJmax: Int = 80,
    val aetherMode: AetherProtocolMode = AetherProtocolMode.MASQUE_H3,
    val aetherScanMode: AetherScanMode = AetherScanMode.TURBO,
    val aetherOpener: AetherOpenerMode = AetherOpenerMode.AUTO,
    val aetherFragmentH2: Boolean = true,
    val nat64Country: String = "auto",
    val exitLocationFilter: String = "",
    val profileJson: String = "",
    val personalWorkerId: String = "",
    val torExitCountryCode: String = "",
    val torUpstreamProxy: String = "",
    val torUpstreamProxyEnabled: Boolean = false,
    val torUpstreamFallbackToDirect: Boolean = true,
    val chainEnabled: Boolean = false,
    val chainHop1: VpnEngineType = VpnEngineType.WARP_WIREGUARD,
    val chainHop2: VpnEngineType = VpnEngineType.TOR,
    val psiphonPartnerConfigJson: String = "",
    val psiphonConfigSource: com.cybermux.core.model.PsiphonConfigSource = com.cybermux.core.model.PsiphonConfigSource.UNCONFIGURED,
    val psiphonClientVersion: String = PsiphonConfigBuilder.DEFAULT_CLIENT_VERSION,
    val psiphonSponsorId: String = "",
    val psiphonPropagationChannelId: String = "",
    val psiphonEgressRegion: String = "",
    val psiphonTransportStrategy: PsiphonTransportStrategy = PsiphonTransportStrategy.AUTO,
    val psiphonUpstreamProxy: String = "",
    val psiphonEmbeddedServers: String = "",
    val networkKey: String = "DEFAULT::UNKNOWN",
    val networkTransport: String = "UNKNOWN",
    val ispDisplay: String = "Active Network",
    val rememberWinner: Boolean = true,
    val forceRediscover: Boolean = false,
    val dnsPrimary: String = "1.1.1.1",
    val dnsSecondary: String = "1.0.0.1",
    val mtu: Int = 1280,
    val connectionTimeoutSec: Int = 35,
    val enableIpv6: Boolean = false,
    val autoReconnect: Boolean = true,
    val torAutoRetry: Boolean = true,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.ALL_APPS,
    val splitTunnelPackages: List<String> = emptyList(),
    val notificationsEnabled: Boolean = true,
    val privacyMinimalLogs: Boolean = true,
    val proxyOnly: Boolean = false
)

/**
 * Shared singleton runtime coordinator linking CyberMuxVpnService, TorEngineRunner, PsiphonEngineRunner,
 * EngineChainManager, and UI ViewModels.
 */
object CyberMuxVpnRuntime {
    val stateMachine = VpnStateMachine()
    val chainManager = EngineChainManager()

    @Volatile
    var activeUnderlyingEngine: VpnEngineType? = null

    @Volatile
    var torRunner: TorEngineRunner? = null

    @Volatile
    var psiphonRunner: PsiphonEngineRunner? = null

    fun ensureTorRunner(context: Context): TorEngineRunner {
        return torRunner ?: synchronized(this) {
            torRunner ?: TorEngineRunner(context.applicationContext).also { torRunner = it }
        }
    }

    fun ensurePsiphonRunner(context: Context): PsiphonEngineRunner {
        return psiphonRunner ?: synchronized(this) {
            psiphonRunner ?: PsiphonEngineRunner(context.applicationContext).also { psiphonRunner = it }
        }
    }
}

/**
 * Production Android VpnService unifying all verified MuxVpn engines and multi-hop chains with strict mutual exclusion:
 * - AUTO_BEST: Persistent Network-Aware Smart Connect (warm-path winner reuse -> automatic discovery & fallback)
 * - WARP_WIREGUARD: Native sing-box v1.14.11 WireGuard + Pure-Kotlin Noise_IKpsk2/AmneziaWG DirectWarpDataPlane
 * - AETHER_MASQUE: Official CluvexStudio/Aether v2.5.0 (persistent identity + RFC 1928 SOCKS5 + hev-socks5-tunnel)
 * - PERSONAL_WORKER: User-owned Cloudflare Worker VLESS/Trojan-over-WS (TCP + DoH) via sing-box v1.14.11 + hev-socks5-tunnel
 * - SING_BOX: Official SagerNet/sing-box v1.14.11 with zero-DNS-leak DoH bridged via hev-socks5-tunnel
 * - TOR: Official Guardian Project C Tor 0.4.9.5 with ControlPort CookieAuth + GeoIP ExitNodes + MapDNS
 * - PSIPHON: Official Psiphon-Labs psiphon-tunnel-core v2.0.44 with setVpnMode + MapDNS (TCP-only SOCKS5 safe)
 * - CHAIN MODE: Coordinated two-hop EngineChainManager under ONE Android VpnService owner
 */
class CyberMuxVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var statsJob: Job? = null
    private var reconnectJob: Job? = null
    private var tunInterface: ParcelFileDescriptor? = null

    private var warpDataPlane: DirectWarpDataPlane? = null
    private lateinit var hevBridge: HevTunBridge
    private lateinit var aetherRunner: AetherEngineRunner
    private lateinit var singBoxRunner: SingBoxEngineRunner
    private lateinit var hop2SingBoxRunner: SingBoxEngineRunner
    private lateinit var torRunner: TorEngineRunner
    private lateinit var psiphonRunner: PsiphonEngineRunner
    private lateinit var ipDetector: PublicIpDetector
    private lateinit var pingTester: EndpointPingTester
    private lateinit var qualityVerifier: TunnelQualityVerifier
    private lateinit var vault: KeystoreSecureVault
    private lateinit var db: CyberMuxDatabase
    private lateinit var warpEnrollment: WarpEnrollmentClient

    @Volatile
    private var activeUnderlyingEngine: VpnEngineType? = null

    @Volatile
    private var lastRequest: VpnStartRequest? = null

    @Volatile
    private var lastPhysicalNetworkHandle: Long? = null

    @Volatile
    private var lastVerification: TunnelVerificationResult? = null

    private val reconnectAttempts = AtomicInteger(0)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        hevBridge = HevTunBridge(this)
        aetherRunner = AetherEngineRunner(this)
        singBoxRunner = SingBoxEngineRunner(this, instanceTag = "main")
        hop2SingBoxRunner = SingBoxEngineRunner(this, instanceTag = "hop2")
        torRunner = CyberMuxVpnRuntime.ensureTorRunner(this)
        psiphonRunner = CyberMuxVpnRuntime.ensurePsiphonRunner(this)
        val http = CyberHttpFactory.createBaseClient()
        ipDetector = PublicIpDetector(http)
        pingTester = EndpointPingTester(http)
        qualityVerifier = TunnelQualityVerifier(http)
        vault = KeystoreSecureVault(this)
        db = CyberMuxDatabase.build(this)
        warpEnrollment = WarpEnrollmentClient(http, vault)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopActiveTunnel()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val rawReq = intent.getStringExtra(EXTRA_REQUEST_JSON).orEmpty()
                val req = runCatching {
                    CyberHttpFactory.json.decodeFromString(VpnStartRequest.serializer(), rawReq)
                }.getOrElse {
                    VpnStartRequest(engine = VpnEngineType.AUTO_BEST)
                }
                reconnectAttempts.set(0)
                lastRequest = req
                val title = if (req.chainEnabled) "Connecting ${req.chainHop1.name} → ${req.chainHop2.name}…" else "Connecting ${req.engine.name}…"
                startForegroundCompat(title)
                launchTunnel(req, resetReconnectCounter = true)
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        logSafe("[VPN] System revoked VPN permission — tearing down cleanly.", always = true)
        stopActiveTunnel()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        unregisterNetworkMonitor()
        stopActiveTunnel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun logSafe(message: String, always: Boolean = false) {
        val minimal = lastRequest?.privacyMinimalLogs ?: true
        if (!minimal || always) {
            CyberMuxVpnRuntime.stateMachine.appendLog(SecretRedactor.redact(message))
        }
    }

    private fun hasPhysicalInternet(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return cm.allNetworks.any { net ->
            val caps = cm.getNetworkCapabilities(net) ?: return@any false
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
    }

    private fun launchTunnel(request: VpnStartRequest, resetReconnectCounter: Boolean) {
        reconnectJob?.cancel()
        reconnectJob = null
        activeJob?.cancel()
        teardownEnginesOnly()
        if (resetReconnectCounter) reconnectAttempts.set(0)
        registerNetworkMonitorIfNeeded(request)

        activeJob = serviceScope.launch {
            val sm = CyberMuxVpnRuntime.stateMachine
            val modeTag = if (request.proxyOnly) "Proxy Only" else "VPN"
            val effectiveLabel = if (request.chainEnabled) "${request.chainHop1.name}→${request.chainHop2.name}" else request.engine.name
            sm.beginConnecting(
                if (request.chainEnabled) request.chainHop2 else request.engine,
                ConnectionStage.PREPARING,
                "Checking active network…"
            )
            logSafe("Engine initialized ($effectiveLabel • $modeTag)", always = true)

            if (!hasPhysicalInternet()) {
                logSafe("Connection failed: Device offline", always = true)
                sm.markError(
                    engine = if (request.chainEnabled) request.chainHop2 else request.engine,
                    code = "NETWORK_OFFLINE",
                    title = "No Internet Connection",
                    message = "Your device appears to be offline (no Wi-Fi or mobile data detected).",
                    remediation = "Enable Wi-Fi or Mobile Data and tap Connect again."
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                return@launch
            }

            try {
                val ok = if (request.chainEnabled) {
                    startEngineChain(request)
                } else {
                    when (request.engine) {
                        VpnEngineType.AUTO_BEST -> startAutoBest(request)
                        VpnEngineType.WARP_WIREGUARD -> startWarpWireGuard(request, failToStateMachine = true)
                        VpnEngineType.AETHER_MASQUE -> startAether(request, failToStateMachine = true)
                        VpnEngineType.PERSONAL_WORKER -> startPersonalWorker(request, failToStateMachine = true)
                        VpnEngineType.SING_BOX -> startSingBox(request, failToStateMachine = true)
                        VpnEngineType.TOR -> startTorVpn(request)
                        VpnEngineType.PSIPHON -> startPsiphonVpn(request, failToStateMachine = true)
                    }
                }
                if (ok) {
                    reconnectAttempts.set(0)
                } else {
                    teardownEnginesOnly()
                    if (sm.state.value !is TunnelState.Error && sm.state.value !is TunnelState.Disconnected) {
                        sm.markError(
                            engine = request.engine,
                            code = "CONNECT_FAILED",
                            title = "Connection Failed",
                            message = "Unable to verify live traffic through ${request.engine.name}.",
                            remediation = "Run Aether Discovery, deploy a Personal Worker, or scan Clean IPs."
                        )
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                }
            } catch (_: CancellationException) {
                teardownEnginesOnly()
                sm.markDisconnected()
            } catch (e: Exception) {
                val msg = SecretRedactor.redact(e.message ?: e.javaClass.simpleName)
                logSafe("[VPN][ERROR] $msg", always = true)
                sm.markError(
                    engine = request.engine,
                    code = "TUNNEL_ERROR",
                    title = "Connection Failed",
                    message = msg,
                    remediation = "Run Clean IP Scan, Aether Discovery, or switch to your Personal Cloudflare Worker."
                )
                teardownEnginesOnly()
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        }
    }

    /**
     * Persistent Network-Aware Smart Connect:
     * 1. Warm Path: If a remembered winner exists for [request.networkKey] and is not cooling down,
     *    try it directly without repeating full discovery!
     * 2. On warm-path failure: record consecutive failure (15-min cooldown) and fall back to Discovery.
     * 3. Discovery Path: iterate eligible verified candidates (WARP Clean IP -> Aether Capability Registry
     *    -> Deployed Personal Cloudflare Worker -> Saved sing-box profile), verify real traffic + DNS,
     *    and persist the new winner locally in Room `connection_memory`.
     */
    private suspend fun startAutoBest(request: VpnStartRequest): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        val memoryDao = db.connectionMemoryDao()
        val now = System.currentTimeMillis()
        val existingRecords = memoryDao.getForNetwork(request.networkKey).map { it.toDomain() }
        val recordByProto = existingRecords.associateBy { it.protocolId }

        // --- WARM PATH: Reuse remembered winner for this specific network (Wi-Fi vs Mobile separate) ---
        if (request.rememberWinner && !request.forceRediscover) {
            val winner = memoryDao.getBestWinnerForNetwork(request.networkKey)?.toDomain()
            if (winner != null && SmartConnectMemoryPolicy.isEligibleWarmWinner(winner, now)) {
                logSafe("[SmartConnect] Fast-path: trying remembered winner '${winner.protocolLabel}' for ${request.networkKey}", always = true)
                sm.updateStage(
                    VpnEngineType.AUTO_BEST,
                    ConnectionStage.HANDSHAKING,
                    32,
                    "Connecting remembered winner: ${winner.protocolLabel}…"
                )
                sm.updateDiscoveryState(
                    ProtocolDiscoveryState(
                        isDiscovering = true,
                        networkKey = request.networkKey,
                        phaseLabel = "Using remembered winner",
                        currentCandidateLabel = winner.protocolLabel,
                        usedRememberedWinner = true
                    )
                )

                val connectStart = System.nanoTime()
                val ok = attemptRememberedWinner(request, winner)
                val connectMs = ((System.nanoTime() - connectStart) / 1_000_000L).toInt().coerceAtLeast(1)
                if (ok) {
                    val v = lastVerification
                    memoryDao.upsert(
                        SmartConnectMemoryPolicy.markSuccess(
                            existing = winner,
                            networkKey = request.networkKey,
                            networkTransport = request.networkTransport,
                            ispDisplay = request.ispDisplay,
                            engine = winner.engine,
                            protocolId = winner.protocolId,
                            protocolLabel = winner.protocolLabel,
                            transportLabel = winner.transportLabel,
                            profileId = winner.profileId,
                            endpointAddress = winner.endpointAddress,
                            configParamsJson = winner.configParamsJson,
                            connectTimeMs = connectMs,
                            latencyMs = v?.latencyMs,
                            downloadKbps = v?.downloadKbps,
                            uploadKbps = v?.uploadKbps,
                            stabilityScore = v?.stabilityScore ?: winner.stabilityScore,
                            qualityScore = v?.totalScore ?: winner.qualityScore
                        ).toEntity()
                    )
                    sm.updateDiscoveryState(
                        ProtocolDiscoveryState(
                            isDiscovering = false,
                            networkKey = request.networkKey,
                            phaseLabel = "Connected via remembered winner",
                            usedRememberedWinner = true,
                            winnerId = winner.protocolId,
                            summaryMessage = "Fast-connected via ${winner.protocolLabel} (${v?.latencyMs ?: winner.lastLatencyMs ?: 0}ms)."
                        )
                    )
                    return true
                }

                // Warm winner failed -> mark cooldown and run full automatic rediscovery
                logSafe("[SmartConnect] Remembered winner '${winner.protocolLabel}' failed — starting automatic rediscovery…", always = true)
                teardownEnginesOnly()
                memoryDao.upsert(
                    SmartConnectMemoryPolicy.markFailure(
                        existing = winner,
                        networkKey = request.networkKey,
                        networkTransport = request.networkTransport,
                        ispDisplay = request.ispDisplay,
                        engine = winner.engine,
                        protocolId = winner.protocolId,
                        protocolLabel = winner.protocolLabel,
                        transportLabel = winner.transportLabel
                    ).toEntity()
                )
            }
        }

        // --- DISCOVERY PATH: Build ordered candidate queue across genuinely available engines ---
        data class DiscoveryCandidate(
            val id: String,
            val engine: VpnEngineType,
            val label: String,
            val transport: String,
            val profileId: String = "",
            val endpointAddress: String = "",
            val run: suspend () -> Boolean
        )

        val candidates = mutableListOf<DiscoveryCandidate>()

        // 1. Clean WARP WireGuard when a Clean IP endpoint was scanned/selected (VPN mode or native Proxy-only)
        if ((!request.proxyOnly || singBoxRunner.isAvailable()) && request.endpointAddress.isNotBlank()) {
            candidates += DiscoveryCandidate(
                id = "warp_clean_ip",
                engine = VpnEngineType.WARP_WIREGUARD,
                label = "WARP WireGuard (${request.endpointAddress})",
                transport = if (request.proxyOnly) "SOCKS5 / Native WireGuard" else "UDP / WireGuard",
                endpointAddress = request.endpointAddress,
                run = { startWarpWireGuard(request, failToStateMachine = false) }
            )
        }

        // 2. Source-verified Aether v2.5.0 protocol capabilities (prioritize top resilient modes)
        if (aetherRunner.isAvailable()) {
            val aetherCaps = listOf(
                "aether_masque_h3_auto",
                "aether_masque_h2_frag",
                "aether_masque_h3_stun",
                "aether_wg_warp",
                "aether_mim_h2_frag"
            ).mapNotNull { AetherCapabilityRegistry.byId(it) }

            aetherCaps.forEach { cap ->
                candidates += DiscoveryCandidate(
                    id = cap.id,
                    engine = VpnEngineType.AETHER_MASQUE,
                    label = cap.displayName,
                    transport = cap.carrierTransport,
                    run = {
                        startAether(
                            request.copy(
                                aetherMode = cap.mode,
                                aetherOpener = cap.opener,
                                aetherFragmentH2 = cap.defaultEnableFragment,
                                endpointAddress = ""
                            ),
                            failToStateMachine = false
                        )
                    }
                )
            }
        }

        // 3. Active user-owned Personal Cloudflare Worker (if deployed & tunnel-capable)
        val worker = resolvePersonalWorker(request.personalWorkerId)
        if (worker != null && singBoxRunner.isAvailable()) {
            candidates += DiscoveryCandidate(
                id = "personal_worker_${worker.id}",
                engine = VpnEngineType.PERSONAL_WORKER,
                label = "Personal Worker (${worker.displayName})",
                transport = "TCP:443 / VLESS-over-WS TLS",
                profileId = worker.id,
                endpointAddress = worker.cleanEdgeIp.ifBlank { worker.workerHost },
                run = {
                    startPersonalWorker(
                        request.copy(personalWorkerId = worker.id),
                        failToStateMachine = false
                    )
                }
            )
        }

        // 4. Saved sing-box profile (if present)
        val savedSingBox = request.profileJson.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), raw) }
                .getOrNull()?.takeIf { it.engineType == VpnEngineType.SING_BOX }
        }
        if (savedSingBox != null && singBoxRunner.isAvailable()) {
            candidates += DiscoveryCandidate(
                id = "singbox_${savedSingBox.id}",
                engine = VpnEngineType.SING_BOX,
                label = "sing-box (${savedSingBox.name})",
                transport = savedSingBox.protocol.name,
                profileId = savedSingBox.id,
                endpointAddress = "${savedSingBox.host}:${savedSingBox.port}",
                run = { startSingBox(request, failToStateMachine = false) }
            )
        }

        // 5. Psiphon tunnel-core (only when an authorized partner bundle or Sponsor ID is configured)
        if (request.psiphonPartnerConfigJson.isNotBlank() || request.psiphonSponsorId.isNotBlank()) {
            candidates += DiscoveryCandidate(
                id = "psiphon_core",
                engine = VpnEngineType.PSIPHON,
                label = "Psiphon Network",
                transport = "SOCKS5 / psiphon-tunnel-core",
                run = { startPsiphonVpn(request, failToStateMachine = false) }
            )
        }

        if (candidates.isEmpty()) return false

        // Separate fresh candidates from recently failed (cooled-down) ones so we try non-cooled-down first
        val freshPass = candidates.filter { c ->
            request.forceRediscover || !SmartConnectMemoryPolicy.isCoolingDown(recordByProto[c.id], now)
        }
        val orderedPass = if (freshPass.isNotEmpty()) freshPass else candidates

        val results = orderedPass.map { c ->
            ProtocolDiscoveryResult(
                candidateId = c.id,
                engine = c.engine,
                protocolLabel = c.label,
                transportLabel = c.transport,
                status = DiscoveryCandidateStatus.PENDING
            )
        }.toMutableList()

        for ((idx, cand) in orderedPass.withIndex()) {
            val pct = (18 + ((idx * 70) / orderedPass.size.coerceAtLeast(1))).coerceIn(18, 88)
            results[idx] = results[idx].copy(status = DiscoveryCandidateStatus.TESTING)
            sm.updateStage(
                VpnEngineType.AUTO_BEST,
                ConnectionStage.PROBING,
                pct,
                "Smart Connect (${idx + 1}/${orderedPass.size}): ${cand.label}…"
            )
            sm.updateDiscoveryState(
                ProtocolDiscoveryState(
                    isDiscovering = true,
                    networkKey = request.networkKey,
                    phaseLabel = "Discovering best working protocol (${idx + 1}/${orderedPass.size})",
                    currentCandidateLabel = cand.label,
                    completedCount = idx,
                    totalCount = orderedPass.size,
                    results = results.toList()
                )
            )
            logSafe("[SmartConnect] Testing candidate ${idx + 1}/${orderedPass.size}: ${cand.label}", always = true)

            lastVerification = null
            val t0 = System.nanoTime()
            val ok = runCatching { cand.run() }.getOrDefault(false)
            val connectMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)

            if (ok) {
                val v = lastVerification
                results[idx] = results[idx].copy(
                    status = DiscoveryCandidateStatus.SUCCEEDED,
                    connectTimeMs = connectMs,
                    latencyMs = v?.latencyMs,
                    downloadKbps = v?.downloadKbps,
                    uploadKbps = v?.uploadKbps,
                    dnsVerified = v?.dnsVerified == true,
                    trafficVerified = true,
                    stabilityScore = v?.stabilityScore ?: 80.0,
                    totalScore = v?.totalScore ?: 80.0,
                    exitIp = v?.exitIp,
                    testedAtEpochMs = System.currentTimeMillis()
                )
                if (request.rememberWinner) {
                    memoryDao.upsert(
                        SmartConnectMemoryPolicy.markSuccess(
                            existing = recordByProto[cand.id],
                            networkKey = request.networkKey,
                            networkTransport = request.networkTransport,
                            ispDisplay = request.ispDisplay,
                            engine = cand.engine,
                            protocolId = cand.id,
                            protocolLabel = cand.label,
                            transportLabel = cand.transport,
                            profileId = cand.profileId,
                            endpointAddress = cand.endpointAddress,
                            connectTimeMs = connectMs,
                            latencyMs = v?.latencyMs,
                            downloadKbps = v?.downloadKbps,
                            uploadKbps = v?.uploadKbps,
                            stabilityScore = v?.stabilityScore ?: 80.0,
                            qualityScore = v?.totalScore ?: 80.0
                        ).toEntity()
                    )
                }
                sm.updateDiscoveryState(
                    ProtocolDiscoveryState(
                        isDiscovering = false,
                        networkKey = request.networkKey,
                        phaseLabel = "Winner selected & saved",
                        completedCount = idx + 1,
                        totalCount = orderedPass.size,
                        winnerId = cand.id,
                        results = results.toList(),
                        summaryMessage = "Connected via ${cand.label} (${v?.latencyMs ?: 0}ms) and remembered for ${request.ispDisplay}."
                    )
                )
                return true
            }

            teardownEnginesOnly()
            results[idx] = results[idx].copy(
                status = DiscoveryCandidateStatus.FAILED,
                connectTimeMs = connectMs,
                failureReason = lastVerification?.error ?: "Handshake or traffic verification failed",
                testedAtEpochMs = System.currentTimeMillis()
            )
            memoryDao.upsert(
                SmartConnectMemoryPolicy.markFailure(
                    existing = recordByProto[cand.id],
                    networkKey = request.networkKey,
                    networkTransport = request.networkTransport,
                    ispDisplay = request.ispDisplay,
                    engine = cand.engine,
                    protocolId = cand.id,
                    protocolLabel = cand.label,
                    transportLabel = cand.transport
                ).toEntity()
            )
        }

        sm.updateDiscoveryState(
            ProtocolDiscoveryState(
                isDiscovering = false,
                networkKey = request.networkKey,
                phaseLabel = "All candidates exhausted",
                completedCount = orderedPass.size,
                totalCount = orderedPass.size,
                results = results.toList(),
                summaryMessage = "No automatic candidate passed real verification. Try deploying a Personal Cloudflare Worker or connecting via Tor."
            )
        )
        return false
    }

    private suspend fun attemptRememberedWinner(
        request: VpnStartRequest,
        winner: ConnectionMemoryRecord
    ): Boolean {
        lastVerification = null
        return when (winner.engine) {
            VpnEngineType.WARP_WIREGUARD -> if (request.proxyOnly && !singBoxRunner.isAvailable()) {
                false
            } else {
                startWarpWireGuard(
                    request.copy(endpointAddress = winner.endpointAddress.ifBlank { request.endpointAddress }),
                    failToStateMachine = false
                )
            }
            VpnEngineType.AETHER_MASQUE -> {
                val cap = AetherCapabilityRegistry.byId(winner.protocolId)
                startAether(
                    request.copy(
                        aetherMode = cap?.mode ?: request.aetherMode,
                        aetherOpener = cap?.opener ?: request.aetherOpener,
                        aetherFragmentH2 = cap?.defaultEnableFragment ?: request.aetherFragmentH2,
                        endpointAddress = ""
                    ),
                    failToStateMachine = false
                )
            }
            VpnEngineType.PERSONAL_WORKER -> startPersonalWorker(
                request.copy(personalWorkerId = winner.profileId.ifBlank { request.personalWorkerId }),
                failToStateMachine = false
            )
            VpnEngineType.SING_BOX -> startSingBox(request, failToStateMachine = false)
            VpnEngineType.PSIPHON -> if (request.psiphonPartnerConfigJson.isNotBlank() || request.psiphonSponsorId.isNotBlank()) {
                startPsiphonVpn(request, failToStateMachine = false)
            } else {
                false
            }
            else -> false
        }
    }

    private suspend fun resolvePersonalWorker(preferredId: String): PersonalWorkerConfig? {
        val dao = db.personalWorkerDao()
        val chosen = preferredId.takeIf { it.isNotBlank() }?.let { dao.getById(it)?.toDomain() }
            ?: dao.getAll().map { it.toDomain() }.firstOrNull { it.isTunnelCapable }
        return chosen?.takeIf { it.isTunnelCapable }
    }

    private suspend fun startPersonalWorker(
        request: VpnStartRequest,
        failToStateMachine: Boolean
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        val worker = resolvePersonalWorker(request.personalWorkerId) ?: run {
            if (failToStateMachine) {
                sm.markError(
                    engine = VpnEngineType.PERSONAL_WORKER,
                    code = "NO_PERSONAL_WORKER",
                    title = "No Personal Worker Deployed",
                    message = "Deploy a Personal Cloudflare Worker (VLESS-over-WS template) before connecting.",
                    remediation = "Open My Cloudflare Worker -> paste your Scoped API Token -> tap Create My Worker."
                )
            }
            return false
        }

        val uuid = vault.getSecret(KeystoreSecureVault.workerUuidKey(worker.id)).orEmpty()
        val trojanPassword = vault.getSecret(KeystoreSecureVault.workerTrojanPasswordKey(worker.id))
        if (uuid.isBlank()) {
            if (failToStateMachine) {
                sm.markError(
                    engine = VpnEngineType.PERSONAL_WORKER,
                    code = "WORKER_CREDENTIAL_MISSING",
                    title = "Worker Credential Missing",
                    message = "The encrypted UUID for '${worker.displayName}' was not found in Android Keystore.",
                    remediation = "Open My Cloudflare Worker and tap Update / Redeploy to issue a fresh encrypted UUID."
                )
            }
            return false
        }

        // Synergy: if user hasn't pinned a clean edge IP on this worker, check if Clean IP Scanner verified a fast CF Edge!
        val effectiveCleanIp = worker.cleanEdgeIp.ifBlank {
            db.endpointDao().getBestVerifiedCloudflareEdge()?.ip.orEmpty()
        }
        val effectiveWorker = if (effectiveCleanIp.isNotBlank() && effectiveCleanIp != worker.cleanEdgeIp) {
            worker.copy(cleanEdgeIp = effectiveCleanIp)
        } else {
            worker
        }

        sm.updateStage(
            request.engine,
            ConnectionStage.HANDSHAKING,
            48,
            "Launching Personal Worker (${effectiveWorker.displayName})…"
        )
        val socksPort = singBoxRunner.startPersonalWorker(
            worker = effectiveWorker,
            uuid = uuid,
            dnsPrimary = request.dnsPrimary,
            enableIpv6 = request.enableIpv6,
            startupTimeoutMs = (request.connectionTimeoutSec.coerceIn(10, 45) * 1_000L),
            trojanPassword = trojanPassword,
            onLog = { logSafe(it) }
        ).getOrElse { err ->
            if (failToStateMachine) {
                sm.markError(
                    engine = VpnEngineType.PERSONAL_WORKER,
                    code = "PERSONAL_WORKER_FAILED",
                    title = "Personal Worker Failed",
                    message = err.message ?: "Could not launch Personal Worker tunnel.",
                    remediation = "Test Worker health or select a verified Cloudflare Clean Edge IP."
                )
            }
            return false
        }

        activeUnderlyingEngine = VpnEngineType.PERSONAL_WORKER
        CyberMuxVpnRuntime.activeUnderlyingEngine = VpnEngineType.PERSONAL_WORKER
        val dialTarget = effectiveWorker.cleanEdgeIp.ifBlank { effectiveWorker.effectiveServerName }
        val isTrojan = effectiveWorker.useTrojanClient && effectiveWorker.templateKind == com.cybermux.core.model.WorkerTemplateKind.PERSONAL_BPB_FULL
        val protoLabel = if (isTrojan) "Personal Worker • Trojan-WS (TCP+DoH)" else "Personal Worker • VLESS-WS (TCP+DoH)"
        val ok = attachHevTunAndVerify(
            request = request,
            actualEngine = VpnEngineType.PERSONAL_WORKER,
            socksPort = socksPort,
            endpointLabel = "$dialTarget:443",
            protocolLabel = protoLabel,
            activeProfileName = effectiveWorker.displayName,
            udpOverUdp = true,
            useMapDns = false,
            failToStateMachine = failToStateMachine
        )
        if (ok) {
            db.personalWorkerDao().updateLastConnected(worker.id, System.currentTimeMillis())
        }
        return ok
    }

    private suspend fun startWarpWireGuard(
        request: VpnStartRequest,
        failToStateMachine: Boolean
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        val importedProfile = request.profileJson.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), raw) }.getOrNull()
        }
        val importedWg = importedProfile?.let {
            (WireGuardConfigParser.parse(it.rawConfig) as? ConfigParseResult.Ok)?.value
        }

        val privKey: String
        val peerPub: String
        val psk: String?
        val reserved: ByteArray?
        val reservedList: List<Int>
        val keepaliveSec: Int
        val effectiveMtu: Int
        val ipv4Addr: String
        val ipv6Addr: String
        val allowedIps: List<String>
        val candidateEndpoints = mutableListOf<Pair<String, Int>>()
        var effectiveAmneziaJc = 0
        var effectiveAmneziaJmin = 20
        var effectiveAmneziaJmax = 80

        if (importedWg != null) {
            privKey = importedWg.privateKey
            peerPub = importedWg.peerPublicKey
            psk = importedWg.presharedKey
            reservedList = importedWg.reservedBytes
            reserved = reservedList.takeIf { it.size == 3 }?.let { byteArrayOf(it[0].toByte(), it[1].toByte(), it[2].toByte()) }
            keepaliveSec = importedWg.persistentKeepalive.takeIf { it > 0 } ?: 25
            effectiveMtu = importedWg.mtu
            ipv4Addr = importedWg.addresses.firstOrNull { !it.contains(':') }?.substringBefore('/') ?: "172.16.0.2"
            ipv6Addr = importedWg.addresses.firstOrNull { it.contains(':') }?.substringBefore('/') ?: ""
            allowedIps = importedWg.allowedIps.ifEmpty { listOf("0.0.0.0/0", "::/0") }
            candidateEndpoints += (importedWg.endpointHost to importedWg.endpointPort)
            if (importedWg.hasAmneziaObfuscation) {
                effectiveAmneziaJc = importedWg.amneziaJc.coerceIn(1, 12)
                effectiveAmneziaJmin = importedWg.amneziaJmin.coerceIn(10, 256)
                effectiveAmneziaJmax = importedWg.amneziaJmax.coerceIn(effectiveAmneziaJmin + 4, 512)
            }
        } else {
            sm.updateStage(request.engine, ConnectionStage.ENROLLING, 18, "Enrolling & activating Cloudflare WARP identity…")
            val creds = warpEnrollment.getOrEnroll().getOrElse { err ->
                if (failToStateMachine) {
                    sm.markError(
                        engine = request.engine,
                        code = "WARP_ENROLL_FAILED",
                        title = "WARP Enrollment Failed",
                        message = err.message ?: "Unable to enroll WARP keys.",
                        remediation = "Switch to Smart Auto or Aether MASQUE (HTTP/2), or import a WireGuard .conf."
                    )
                }
                return false
            }
            privKey = creds.privateKeyBase64
            peerPub = creds.peerPublicKeyBase64
            psk = null
            reserved = creds.reservedBytesOrNull()
            reservedList = reserved?.map { it.toInt() and 0xff }.orEmpty()
            keepaliveSec = 25
            effectiveMtu = request.mtu
            ipv4Addr = creds.clientIpv4
            ipv6Addr = creds.clientIpv6
            allowedIps = listOf("0.0.0.0/0", "::/0")
            if (request.warpTransportMode == WarpTransportMode.WARP_PRO_AMNEZIA) {
                effectiveAmneziaJc = request.warpAmneziaJc.coerceIn(1, 10)
                effectiveAmneziaJmin = request.warpAmneziaJmin.coerceIn(10, 256)
                effectiveAmneziaJmax = request.warpAmneziaJmax.coerceIn(effectiveAmneziaJmin + 4, 512)
            }

            // 1. Always try user-selected / remembered endpoint first if provided
            val overridePair = WireGuardConfigParser.splitHostPort(request.endpointAddress)
            if (overridePair != null) {
                candidateEndpoints += overridePair
            }

            // 2. Smart background endpoint discovery (IPv4 + verified IPv6 routing when enabled)
            sm.updateStage(request.engine, ConnectionStage.PROBING, 34, "Scanning reachable WARP endpoints (IPv4/IPv6)…")
            val scanner = CleanEndpointScanner(concurrency = 16)
            val ipv6Routable = request.enableIpv6 && CleanEndpointScanner.probeIpv6RoutingAvailable()
            val quickPool = mutableListOf<EndpointCandidate>().apply {
                addAll(WarpEndpointPool.generateStratified(count = 20))
                if (ipv6Routable) {
                    logSafe("[WARP] Verified IPv6 routing — adding Cloudflare WARP IPv6 endpoints to probe.", always = true)
                    addAll(WarpEndpointPool.generateIpv6WarpCandidates(count = 6))
                }
            }
            val completed = scanner.scan(
                candidates = quickPool,
                ispFingerprint = request.networkKey,
                localPrivateKeyBase64 = privKey,
                peerPublicKeyBase64 = peerPub
            ).filterIsInstance<com.cybermux.vpn.scanner.ScanEvent.Completed>().firstOrNull()

            completed?.results
                ?.filter { it.qualityScore > 0.0 }
                ?.take(3)
                ?.forEach { ep ->
                    val pair = ep.ip to ep.port
                    if (pair !in candidateEndpoints) candidateEndpoints += pair
                }

            // Fallback to official Cloudflare WARP registration endpoint if quick scan yielded zero hits
            val fallbackPair = WireGuardConfigParser.splitHostPort(creds.defaultEndpointV4) ?: ("162.159.192.1" to 2408)
            if (candidateEndpoints.isEmpty()) candidateEndpoints += fallbackPair
        }

        val useDirectDataPlane = !request.proxyOnly && (
            effectiveAmneziaJc > 0 ||
                request.warpTransportMode == WarpTransportMode.WARP_PRO_AMNEZIA ||
                request.warpTransportMode == WarpTransportMode.DIRECT_TUN ||
                !singBoxRunner.isAvailable()
            )

        // Primary Path (v2.5.0): Native sing-box v1.14.11 WireGuard (supports BOTH VPN Mode & Proxy-only Mode!)
        if (!useDirectDataPlane) {
            if (!singBoxRunner.isAvailable()) {
                if (failToStateMachine) {
                    sm.markError(
                        engine = VpnEngineType.WARP_WIREGUARD,
                        code = "WG_NATIVE_MISSING",
                        title = "Native WireGuard Core Missing",
                        message = "sing-box native binary is required for WireGuard Proxy-only / Native mode.",
                        remediation = "Switch WARP Transport Mode to Direct TUN in Settings -> VPN Engines."
                    )
                }
                return false
            }

            var lastErr = "WireGuard native connection failed."
            for ((idx, target) in candidateEndpoints.take(3).withIndex()) {
                val (host, port) = target
                val hostLabel = WarpEndpointPool.formatHostPort(host, port)
                sm.updateStage(
                    request.engine,
                    ConnectionStage.HANDSHAKING,
                    (52 + idx * 10).coerceAtMost(76),
                    "Connecting WireGuard (${idx + 1}/${candidateEndpoints.take(3).size}): $hostLabel…"
                )
                logSafe("[WARP/WG] Trying native WireGuard endpoint $hostLabel…", always = true)

                val socksPort = singBoxRunner.startWireGuard(
                    privateKeyBase64 = privKey,
                    peerPublicKeyBase64 = peerPub,
                    endpointHost = host,
                    endpointPort = port,
                    clientIpv4 = "$ipv4Addr/32",
                    clientIpv6 = ipv6Addr.takeIf { it.isNotBlank() }?.let { "$it/128" }.orEmpty(),
                    presharedKeyBase64 = psk,
                    reservedBytes = reservedList,
                    allowedIps = allowedIps,
                    mtu = effectiveMtu,
                    keepaliveSec = keepaliveSec,
                    dnsPrimary = request.dnsPrimary,
                    enableIpv6 = request.enableIpv6,
                    startupTimeoutMs = (request.connectionTimeoutSec.coerceIn(10, 40) * 1_000L),
                    onLog = { logSafe(it) }
                ).getOrElse { err ->
                    lastErr = err.message ?: "Native WireGuard start failed"
                    logSafe("[WARP/WG] Endpoint $hostLabel failed to launch: $lastErr", always = true)
                    continue
                }

                activeUnderlyingEngine = VpnEngineType.WARP_WIREGUARD
                CyberMuxVpnRuntime.activeUnderlyingEngine = VpnEngineType.WARP_WIREGUARD
                val protoLabel = if (importedWg != null) {
                    "WireGuard (${importedProfile?.name ?: "Custom"})"
                } else {
                    "Cloudflare WARP (Native WG)"
                }
                val verified = attachHevTunAndVerify(
                    request = request,
                    actualEngine = VpnEngineType.WARP_WIREGUARD,
                    socksPort = socksPort,
                    endpointLabel = hostLabel,
                    protocolLabel = protoLabel,
                    activeProfileName = importedProfile?.name ?: "Cloudflare WARP",
                    udpOverUdp = true,
                    useMapDns = false,
                    failToStateMachine = false
                )
                if (verified) return true

                lastErr = lastVerification?.error ?: "Endpoint $hostLabel did not carry verified traffic."
                logSafe("[WARP/WG] Endpoint $hostLabel failed verification ($lastErr) — trying next candidate…", always = true)
                teardownEnginesOnly()
            }

            if (failToStateMachine) {
                sm.markError(
                    engine = VpnEngineType.WARP_WIREGUARD,
                    code = "WARP_ALL_CANDIDATES_FAILED",
                    title = "WARP / WireGuard Failed",
                    message = lastErr,
                    remediation = "Try WARP Pro (AmneziaWG Junk) in WARP Settings, run Clean IP Scan, or switch to Aether MASQUE (HTTP/2)."
                )
            }
            return false
        }

        // Direct Userspace Noise_IKpsk2 + AmneziaWG WARP Pro Data Plane Path (VPN Mode only)
        var lastDirectErr = "WireGuard handshake failed."
        for ((idx, target) in candidateEndpoints.take(3).withIndex()) {
            val (host, port) = target
            val hostLabel = WarpEndpointPool.formatHostPort(host, port)
            val resolvedAddr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: run {
                lastDirectErr = "Could not resolve WireGuard endpoint '$host'."
                continue
            }

            sm.updateStage(request.engine, ConnectionStage.ESTABLISHING_TUN, 58, "Opening Android TUN interface…")
            val tun = establishTunInterface(
                ipv4 = ipv4Addr,
                ipv6 = if (request.enableIpv6) ipv6Addr else "",
                dnsPrimary = request.dnsPrimary,
                dnsSecondary = request.dnsSecondary,
                mtu = effectiveMtu,
                disallowSelf = false,
                splitMode = request.splitTunnelMode,
                splitPackages = request.splitTunnelPackages
            ) ?: run {
                if (failToStateMachine) {
                    sm.markError(
                        request.engine,
                        "TUN_DENIED",
                        "VPN Interface Unavailable",
                        "Android VpnService.Builder.establish() returned null.",
                        "Confirm VPN permission and disable conflicting Always-On VPN profiles."
                    )
                }
                return false
            }
            tunInterface = tun

            val udpSocket = DatagramSocket()
            if (!protect(udpSocket)) {
                udpSocket.close()
                teardownEnginesOnly()
                if (failToStateMachine) {
                    sm.markError(request.engine, "PROTECT_FAILED", "Socket Protection Failed", "Failed to protect UDP tunnel socket.")
                }
                return false
            }

            val awgNote = if (effectiveAmneziaJc > 0) " (AmneziaWG Jc=$effectiveAmneziaJc)" else ""
            sm.updateStage(
                request.engine,
                ConnectionStage.HANDSHAKING,
                (70 + idx * 5).coerceAtMost(84),
                "Noise_IKpsk2 handshake$awgNote with $hostLabel…"
            )
            val dp = DirectWarpDataPlane(
                socket = udpSocket,
                endpointHost = host,
                resolvedEndpoint = resolvedAddr,
                endpointPort = port,
                localPrivateKeyBase64 = privKey,
                peerPublicKeyBase64 = peerPub,
                tunInput = FileInputStream(tun.fileDescriptor),
                tunOutput = FileOutputStream(tun.fileDescriptor),
                mtu = effectiveMtu,
                keepaliveSec = keepaliveSec,
                presharedKeyBase64 = psk,
                reservedBytes = reserved,
                amneziaJc = effectiveAmneziaJc,
                amneziaJmin = effectiveAmneziaJmin,
                amneziaJmax = effectiveAmneziaJmax,
                onLog = { logSafe("[WARP] $it") },
                onFatalError = { reason ->
                    logSafe("[WARP][FATAL] $reason", always = true)
                    if (request.autoReconnect) {
                        scheduleReconnect(request, reason)
                    } else {
                        sm.markError(request.engine, "WARP_STALL", "Tunnel Interrupted", reason)
                        teardownEnginesOnly()
                    }
                }
            )
            warpDataPlane = dp
            activeUnderlyingEngine = VpnEngineType.WARP_WIREGUARD
            CyberMuxVpnRuntime.activeUnderlyingEngine = VpnEngineType.WARP_WIREGUARD

            val handshakeLatency = dp.startAndAwaitHandshake()
            if (handshakeLatency < 0) {
                lastDirectErr = dp.lastFailureReason ?: "Endpoint $hostLabel did not complete WireGuard handshake."
                logSafe("[WARP] Handshake failed on $hostLabel: $lastDirectErr", always = true)
                teardownEnginesOnly()
                continue
            }

            sm.updateStage(request.engine, ConnectionStage.VERIFYING, 90, "Verifying live traffic & DNS through WireGuard…")
            delay(350L)
            val verify = qualityVerifier.verifyTunnel(
                localSocksPort = null,
                connectTimeMs = handshakeLatency,
                measureThroughput = true,
                isTor = false
            )
            lastVerification = verify
            if (!verify.ok) {
                lastDirectErr = "WireGuard handshake succeeded on $hostLabel, but HTTPS connectivity check failed (${verify.error ?: "timeout"})."
                logSafe("[WARP] $lastDirectErr", always = true)
                teardownEnginesOnly()
                continue
            }

            val protocolLabel = when {
                importedWg != null && effectiveAmneziaJc > 0 -> "AmneziaWG (${importedProfile?.name ?: "Custom"})"
                importedWg != null -> "WireGuard (${importedProfile?.name ?: "Custom"})"
                effectiveAmneziaJc > 0 -> "WARP Pro (AmneziaWG)"
                else -> "Cloudflare WARP (Direct TUN)"
            }
            val verifiedLatency = verify.latencyMs ?: handshakeLatency
            logSafe("VPN interface established ($protocolLabel)", always = true)
            logSafe("Traffic verified (${verifiedLatency}ms)", always = true)
            logSafe("Connected successfully", always = true)
            sm.markConnected(
                engine = VpnEngineType.WARP_WIREGUARD,
                endpointLabel = hostLabel,
                protocolLabel = protocolLabel,
                latencyMs = verifiedLatency,
                measuredDownloadKbps = verify.downloadKbps,
                measuredUploadKbps = verify.uploadKbps,
                exitIp = verify.exitIp,
                colo = verify.colo,
                activeProfileName = importedProfile?.name ?: protocolLabel,
                verifiedTraffic = true,
                isDeviceWideVpn = true
            )
            updateNotification("Connected • $protocolLabel (${verifiedLatency}ms)")
            startDirectWarpMetricsLoop(request = request, dpRef = { warpDataPlane }, initialLatencyMs = verifiedLatency)
            refreshExitIpAsync(localSocksPort = null)
            return true
        }

        if (failToStateMachine) {
            sm.markError(
                engine = request.engine,
                code = "HANDSHAKE_FAILED",
                title = "WireGuard / WARP Failed",
                message = lastDirectErr,
                remediation = "Run Clean IP Scan, switch WARP mode to Native WireGuard, or try Aether MASQUE (HTTP/2)."
            )
        }
        return false
    }

    private suspend fun startAether(
        request: VpnStartRequest,
        failToStateMachine: Boolean
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        sm.updateStage(request.engine, ConnectionStage.HANDSHAKING, 45, "Starting Aether Core (${request.aetherMode.displayName})…")
        val res = aetherRunner.start(
            mode = request.aetherMode,
            endpointOverride = request.endpointAddress,
            nat64Country = request.nat64Country,
            exitLocationFilter = request.exitLocationFilter,
            enableIpv6 = request.enableIpv6,
            scanMode = request.aetherScanMode,
            dnsPrimary = request.dnsPrimary,
            dnsSecondary = request.dnsSecondary,
            enableH2Fragment = request.aetherFragmentH2,
            opener = request.aetherOpener,
            startupTimeoutSec = request.connectionTimeoutSec,
            onStageDetail = { hint ->
                if (sm.state.value is TunnelState.Connecting) {
                    sm.updateStage(request.engine, ConnectionStage.HANDSHAKING, 62, hint)
                }
            },
            onLog = { logSafe(it) }
        )
        val socksPort = res.getOrElse { err ->
            if (failToStateMachine) {
                sm.markError(
                    engine = request.engine,
                    code = "AETHER_START_FAILED",
                    title = "Aether Core Failed",
                    message = err.message ?: "Failed to start Aether Core.",
                    remediation = "Try MASQUE (HTTP/2 TCP) with TLS Fragmentation or run Aether Protocol Discovery."
                )
            }
            return false
        }

        activeUnderlyingEngine = VpnEngineType.AETHER_MASQUE
        CyberMuxVpnRuntime.activeUnderlyingEngine = VpnEngineType.AETHER_MASQUE
        return attachHevTunAndVerify(
            request = request,
            actualEngine = VpnEngineType.AETHER_MASQUE,
            socksPort = socksPort,
            endpointLabel = request.endpointAddress.takeIf { it.isNotBlank() && request.aetherMode == AetherProtocolMode.WIREGUARD_WARP }
                ?: "Cloudflare WARP Edge",
            protocolLabel = "Aether • ${request.aetherMode.displayName}",
            activeProfileName = request.aetherMode.displayName,
            udpOverUdp = true,
            useMapDns = false,
            failToStateMachine = failToStateMachine
        )
    }

    private suspend fun startSingBox(
        request: VpnStartRequest,
        failToStateMachine: Boolean
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        val profile = runCatching {
            CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), request.profileJson)
        }.getOrNull() ?: run {
            if (failToStateMachine) {
                sm.markError(
                    engine = request.engine,
                    code = "NO_PROFILE",
                    title = "No sing-box Profile Selected",
                    message = "Import or select a VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, OpenVPN, WireGuard, or JSON profile first.",
                    remediation = "Open Profiles to import a configuration."
                )
            }
            return false
        }

        sm.updateStage(request.engine, ConnectionStage.HANDSHAKING, 50, "Validating & starting sing-box (${profile.name})…")
        val socksPort = singBoxRunner.start(
            profile = profile,
            dnsPrimary = request.dnsPrimary,
            enableIpv6 = request.enableIpv6,
            startupTimeoutMs = (request.connectionTimeoutSec.coerceIn(10, 45) * 1_000L),
            onLog = { logSafe(it) }
        ).getOrElse { err ->
            if (failToStateMachine) {
                sm.markError(
                    engine = request.engine,
                    code = "SINGBOX_FAILED",
                    title = "sing-box Launch Failed",
                    message = err.message ?: "Invalid profile or upstream unreachable.",
                    remediation = "Check server address, port, credentials, and TLS/SNI settings in Profiles."
                )
            }
            return false
        }

        activeUnderlyingEngine = VpnEngineType.SING_BOX
        CyberMuxVpnRuntime.activeUnderlyingEngine = VpnEngineType.SING_BOX
        return attachHevTunAndVerify(
            request = request,
            actualEngine = VpnEngineType.SING_BOX,
            socksPort = socksPort,
            endpointLabel = "${profile.host}:${profile.port}",
            protocolLabel = "sing-box • ${profile.protocol.name}",
            activeProfileName = profile.name,
            udpOverUdp = true,
            useMapDns = false,
            failToStateMachine = failToStateMachine
        )
    }

    private suspend fun startTorVpn(request: VpnStartRequest): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        val countryNote = request.torExitCountryCode.takeIf { it.isNotBlank() }?.let { " (exit pref: $it)" }.orEmpty()
        sm.updateStage(request.engine, ConnectionStage.BOOTSTRAPPING_TOR, 15, "Bootstrapping Tor network$countryNote…")

        val monitorJob = serviceScope.launch {
            torRunner.status.collect { ts ->
                if (sm.state.value is TunnelState.Connecting) {
                    sm.updateStage(
                        engine = VpnEngineType.TOR,
                        stage = ConnectionStage.BOOTSTRAPPING_TOR,
                        progressPercent = (15 + (ts.bootstrapPercent * 0.65f)).toInt().coerceIn(15, 80),
                        detail = "Tor ${ts.bootstrapPercent}% (${ts.bootstrapTag}): ${ts.bootstrapSummary}"
                    )
                }
            }
        }

        val socksPort = torRunner.start(
            vpnMode = !request.proxyOnly,
            autoRetry = request.torAutoRetry,
            bootstrapTimeoutSec = request.connectionTimeoutSec.coerceAtLeast(45),
            exitCountryCode = request.torExitCountryCode,
            upstreamProxyUrl = request.torUpstreamProxy,
            upstreamProxyEnabled = request.torUpstreamProxyEnabled && request.torUpstreamProxy.isNotBlank(),
            fallbackToDirect = request.torUpstreamFallbackToDirect,
            onLog = { logSafe(it) }
        ).getOrElse { err ->
            monitorJob.cancel()
            sm.markError(
                engine = VpnEngineType.TOR,
                code = "TOR_BOOTSTRAP_FAILED",
                title = "Tor Bootstrap Failed",
                message = err.message ?: "Tor could not complete circuit bootstrap.",
                remediation = "Enable an upstream SOCKS5/HTTP proxy in Tor settings or chain WARP → Tor."
            )
            return false
        }
        monitorJob.cancel()

        activeUnderlyingEngine = VpnEngineType.TOR
        CyberMuxVpnRuntime.activeUnderlyingEngine = VpnEngineType.TOR
        val ok = attachHevTunAndVerify(
            request = request,
            actualEngine = VpnEngineType.TOR,
            socksPort = socksPort,
            endpointLabel = "Tor 3-Hop Circuit",
            protocolLabel = "Tor VPN (TCP + MapDNS)",
            activeProfileName = "Tor Onion Network",
            udpOverUdp = false,
            useMapDns = true,
            failToStateMachine = true
        )
        if (!ok) return false

        // Resolve genuine Tor exit IP, verified Tor status, and ACTUAL exit country/ISP (never fake requested country!)
        serviceScope.launch {
            val (exitIp, isTor) = ipDetector.verifyTorExit(socksPort)
            val geo = ipDetector.detectCurrentIp(socksPort)
            val resolvedIp = exitIp?.takeIf { it.isNotBlank() } ?: geo.ip.takeIf { it.isNotBlank() }
            torRunner.updateExitDetails(
                exitIp = resolvedIp,
                countryCode = geo.countryCode,
                countryName = geo.countryName,
                isp = geo.isp,
                confirmedTor = isTor
            )
            torRunner.refreshCircuits()
            if (!resolvedIp.isNullOrBlank()) {
                val cur = sm.state.value as? TunnelState.Connected
                if (cur != null) sm.updateMetrics(cur.metrics, exitIp = resolvedIp)
            }
        }
        return true
    }

    private suspend fun startPsiphonVpn(
        request: VpnStartRequest,
        failToStateMachine: Boolean = true
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        val vaultPartnerJson = vault.getSecret(KeystoreSecureVault.KEY_PSIPHON_AUTHORIZED_CONFIG_JSON).orEmpty()
        val vaultEmbedded = vault.getSecret(KeystoreSecureVault.KEY_PSIPHON_EMBEDDED_SERVERS).orEmpty()
        val effectivePartnerJson = request.psiphonPartnerConfigJson.ifBlank { vaultPartnerJson }
        val effectiveEmbedded = request.psiphonEmbeddedServers.ifBlank { vaultEmbedded }
        val effectiveSource = when {
            request.psiphonPartnerConfigJson.isNotBlank() -> request.psiphonConfigSource
            vaultPartnerJson.isNotBlank() -> com.cybermux.core.model.PsiphonConfigSource.IMPORTED_PARTNER_JSON
            else -> com.cybermux.core.model.PsiphonConfigSource.UNCONFIGURED
        }

        if (effectivePartnerJson.isBlank() && request.psiphonSponsorId.isBlank()) {
            if (failToStateMachine) {
                logSafe("Connection blocked: Psiphon Forge partner credentials not yet provisioned in this build.", always = true)
                sm.markError(
                    engine = VpnEngineType.PSIPHON,
                    code = "PSIPHON_PROVIDER_BLOCKED",
                    title = "Psiphon Partner Authorization Pending",
                    message = "Official Psiphon network access requires Psiphon Forge partner credentials embedded at build time. MuxVpn never fabricates Sponsor IDs.",
                    remediation = "Use Smart Connect, WARP, Aether MASQUE, Tor, or My Worker — or load an authorized partner config under Psiphon → Advanced Diagnostics."
                )
            }
            return false
        }

        psiphonRunner.setSocketProtector { fd -> protect(fd) }
        sm.updateStage(
            request.engine,
            ConnectionStage.HANDSHAKING,
            32,
            "Starting Psiphon (${request.psiphonTransportStrategy.displayName})…"
        )
        val socksPort = psiphonRunner.start(
            partnerConfigJson = effectivePartnerJson,
            configSource = effectiveSource,
            sponsorId = request.psiphonSponsorId,
            propagationChannelId = request.psiphonPropagationChannelId,
            egressRegion = request.psiphonEgressRegion,
            transportStrategy = request.psiphonTransportStrategy,
            upstreamProxyUrl = request.psiphonUpstreamProxy,
            embeddedServerEntries = effectiveEmbedded,
            vpnMode = !request.proxyOnly,
            clientVersion = request.psiphonClientVersion,
            timeoutSec = request.connectionTimeoutSec.coerceAtLeast(60),
            onLog = { logSafe(it) }
        ).getOrElse { err ->
            if (failToStateMachine) {
                logSafe("Connection failed: ${err.message ?: "Psiphon failed"}", always = true)
                sm.markError(
                    engine = VpnEngineType.PSIPHON,
                    code = "PSIPHON_START_FAILED",
                    title = "Psiphon Start Failed",
                    message = err.message ?: "psiphon-tunnel-core could not establish a tunnel.",
                    remediation = "Try Automatic or CDN Domain Fronting transport, or switch engine."
                )
            }
            return false
        }

        activeUnderlyingEngine = VpnEngineType.PSIPHON
        CyberMuxVpnRuntime.activeUnderlyingEngine = VpnEngineType.PSIPHON
        val regionTag = psiphonRunner.status.value.connectedRegion.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        // CRITICAL root-cause fix: Psiphon's goptlib SOCKS5 server is TCP-only (no SOCKS5 UDP ASSOCIATE).
        // Enabling MapDNS (`useMapDns = true, udpOverUdp = false`) routes all TUN DNS cleanly over TCP SOCKS5 without leaks!
        val ok = attachHevTunAndVerify(
            request = request,
            actualEngine = VpnEngineType.PSIPHON,
            socksPort = socksPort,
            endpointLabel = "Psiphon Network$regionTag",
            protocolLabel = "Psiphon • ${request.psiphonTransportStrategy.displayName} (MapDNS)",
            activeProfileName = "Psiphon",
            udpOverUdp = false,
            useMapDns = true,
            failToStateMachine = failToStateMachine
        )
        if (!ok) return false

        serviceScope.launch {
            val geo = ipDetector.detectCurrentIp(socksPort)
            val resolvedIp = geo.ip.takeIf { it.isNotBlank() }
            psiphonRunner.updateExitDetails(
                exitIp = resolvedIp,
                countryCode = geo.countryCode,
                countryName = geo.countryName,
                isp = geo.isp
            )
            if (!resolvedIp.isNullOrBlank()) {
                val cur = sm.state.value as? TunnelState.Connected
                if (cur != null) sm.updateMetrics(cur.metrics, exitIp = resolvedIp, colo = geo.colo.takeIf { it.isNotBlank() })
            }
        }
        return true
    }

    /**
     * Coordinated multi-hop engine chaining via [EngineChainManager] under ONE single Android VpnService owner:
     * Hop 1 starts & exposes verified local SOCKS5 -> Hop 2 dials strictly through Hop 1's loopback SOCKS5
     * -> End-to-end traffic + exit IP verified through Hop 2 -> Single TUN (or Proxy-only) attached.
     */
    private suspend fun startEngineChain(request: VpnStartRequest): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        val hop1 = request.chainHop1
        val hop2 = request.chainHop2
        val spec = EngineChainCompatibilityMatrix.evaluate(hop1, hop2)

        if (spec.compatibility == com.cybermux.core.model.ChainCompatibility.NOT_TECHNICALLY_SUPPORTED) {
            sm.markError(
                engine = hop2,
                code = "CHAIN_UNSUPPORTED",
                title = "Incompatible Engine Chain",
                message = "${spec.displayName}: ${spec.reason}",
                remediation = "Choose a verified compatible chain such as WARP → Tor, WARP → Psiphon, Aether → Tor, or Psiphon → Tor."
            )
            return false
        }

        sm.updateStage(hop2, ConnectionStage.HANDSHAKING, 22, "Starting Chain Hop 1 (${hop1.name})…")

        val hop1SupportsUdp = hop1 in setOf(VpnEngineType.WARP_WIREGUARD, VpnEngineType.AETHER_MASQUE, VpnEngineType.SING_BOX)

        val chainResult = CyberMuxVpnRuntime.chainManager.startChain(
            hop1 = hop1,
            hop2 = hop2,
            startHop1 = { startChainHop1(request, hop1) },
            isHop1Alive = { isSingleRunnerAlive(hop1, isHop2 = false) },
            stopHop1 = { stopSingleRunner(hop1, isHop2 = false) },
            startHop2 = { upstreamPort ->
                sm.updateStage(hop2, ConnectionStage.HANDSHAKING, 55, "Starting Chain Hop 2 (${hop2.name}) via :$upstreamPort…")
                startChainHop2(request, hop2, upstreamPort, hop1SupportsUdp)
            },
            isHop2Alive = { isSingleRunnerAlive(hop2, isHop2 = true) },
            stopHop2 = { stopSingleRunner(hop2, isHop2 = true) },
            onLog = { logSafe(it, always = true) }
        )

        val session = chainResult.getOrElse { err ->
            sm.markError(
                engine = hop2,
                code = "CHAIN_FAILED",
                title = "Engine Chain Failed",
                message = err.message ?: "Could not establish ${spec.displayName}.",
                remediation = "Verify each engine individually or switch to another verified chain."
            )
            return false
        }

        activeUnderlyingEngine = hop2
        CyberMuxVpnRuntime.activeUnderlyingEngine = hop2
        val ok = attachHevTunAndVerify(
            request = request,
            actualEngine = hop2,
            socksPort = session.exitSocksPort,
            endpointLabel = session.endpointLabel,
            protocolLabel = session.protocolLabel,
            activeProfileName = spec.displayName,
            udpOverUdp = spec.supportsUdpExit,
            useMapDns = spec.requiresMapDns,
            failToStateMachine = true
        )
        if (!ok) {
            CyberMuxVpnRuntime.chainManager.stopChain()
            return false
        }

        if (hop2 == VpnEngineType.TOR) {
            serviceScope.launch {
                val (exitIp, isTor) = ipDetector.verifyTorExit(session.exitSocksPort)
                val geo = ipDetector.detectCurrentIp(session.exitSocksPort)
                val resolvedIp = exitIp?.takeIf { it.isNotBlank() } ?: geo.ip.takeIf { it.isNotBlank() }
                torRunner.updateExitDetails(resolvedIp, geo.countryCode, geo.countryName, geo.isp, isTor)
                torRunner.refreshCircuits()
            }
        }
        return true
    }

    private suspend fun startChainHop1(request: VpnStartRequest, hop1: VpnEngineType): Result<Int> {
        return when (hop1) {
            VpnEngineType.WARP_WIREGUARD -> startWarpNativeSocksForChain(request, preferredPort = 2180)
            VpnEngineType.AETHER_MASQUE -> aetherRunner.start(
                mode = request.aetherMode,
                endpointOverride = request.endpointAddress,
                nat64Country = request.nat64Country,
                exitLocationFilter = request.exitLocationFilter,
                enableIpv6 = request.enableIpv6,
                scanMode = request.aetherScanMode,
                dnsPrimary = request.dnsPrimary,
                dnsSecondary = request.dnsSecondary,
                enableH2Fragment = request.aetherFragmentH2,
                opener = request.aetherOpener,
                startupTimeoutSec = request.connectionTimeoutSec,
                preferredSocksPort = 2182,
                onLog = { logSafe(it) }
            )
            VpnEngineType.SING_BOX -> {
                val profile = runCatching {
                    CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), request.profileJson)
                }.getOrNull() ?: return Result.failure(IllegalStateException("Select a sing-box profile for Chain Hop 1."))
                singBoxRunner.start(
                    profile = profile,
                    dnsPrimary = request.dnsPrimary,
                    enableIpv6 = request.enableIpv6,
                    startupTimeoutMs = (request.connectionTimeoutSec.coerceIn(10, 45) * 1_000L),
                    preferredSocksPort = 2184,
                    onLog = { logSafe(it) }
                )
            }
            VpnEngineType.PERSONAL_WORKER -> {
                val worker = resolvePersonalWorker(request.personalWorkerId)
                    ?: return Result.failure(IllegalStateException("Deploy a Personal Cloudflare Worker for Chain Hop 1."))
                val uuid = vault.getSecret(KeystoreSecureVault.workerUuidKey(worker.id)).orEmpty()
                val trojanPw = vault.getSecret(KeystoreSecureVault.workerTrojanPasswordKey(worker.id))
                if (uuid.isBlank()) return Result.failure(IllegalStateException("Personal Worker UUID missing in Keystore."))
                singBoxRunner.startPersonalWorker(
                    worker = worker,
                    uuid = uuid,
                    dnsPrimary = request.dnsPrimary,
                    enableIpv6 = request.enableIpv6,
                    startupTimeoutMs = (request.connectionTimeoutSec.coerceIn(10, 45) * 1_000L),
                    preferredSocksPort = 2186,
                    trojanPassword = trojanPw,
                    onLog = { logSafe(it) }
                )
            }
            VpnEngineType.PSIPHON -> {
                val vaultPartnerJson = vault.getSecret(KeystoreSecureVault.KEY_PSIPHON_AUTHORIZED_CONFIG_JSON).orEmpty()
                val effectiveJson = request.psiphonPartnerConfigJson.ifBlank { vaultPartnerJson }
                val effectiveEmbedded = request.psiphonEmbeddedServers.ifBlank {
                    vault.getSecret(KeystoreSecureVault.KEY_PSIPHON_EMBEDDED_SERVERS).orEmpty()
                }
                psiphonRunner.setSocketProtector { fd -> protect(fd) }
                psiphonRunner.start(
                    partnerConfigJson = effectiveJson,
                    configSource = request.psiphonConfigSource,
                    sponsorId = request.psiphonSponsorId,
                    propagationChannelId = request.psiphonPropagationChannelId,
                    egressRegion = request.psiphonEgressRegion,
                    transportStrategy = request.psiphonTransportStrategy,
                    upstreamProxyUrl = request.psiphonUpstreamProxy,
                    embeddedServerEntries = effectiveEmbedded,
                    vpnMode = !request.proxyOnly,
                    clientVersion = request.psiphonClientVersion,
                    timeoutSec = request.connectionTimeoutSec.coerceAtLeast(60),
                    onLog = { logSafe(it) }
                )
            }
            else -> Result.failure(IllegalArgumentException("Unsupported Chain Hop 1 engine: ${hop1.name}"))
        }
    }

    private suspend fun startChainHop2(
        request: VpnStartRequest,
        hop2: VpnEngineType,
        upstreamSocksPort: Int,
        hop1SupportsUdp: Boolean
    ): Result<Int> {
        return when (hop2) {
            VpnEngineType.TOR -> torRunner.start(
                vpnMode = !request.proxyOnly,
                autoRetry = false,
                bootstrapTimeoutSec = request.connectionTimeoutSec.coerceAtLeast(50),
                exitCountryCode = request.torExitCountryCode,
                upstreamProxyUrl = "socks5://127.0.0.1:$upstreamSocksPort",
                upstreamProxyEnabled = true,
                fallbackToDirect = false, // NEVER silently bypass Hop 1 in Chain Mode!
                excludePorts = setOf(upstreamSocksPort),
                onLog = { logSafe(it) }
            )
            VpnEngineType.PSIPHON -> {
                val vaultPartnerJson = vault.getSecret(KeystoreSecureVault.KEY_PSIPHON_AUTHORIZED_CONFIG_JSON).orEmpty()
                val effectiveJson = request.psiphonPartnerConfigJson.ifBlank { vaultPartnerJson }
                val effectiveEmbedded = request.psiphonEmbeddedServers.ifBlank {
                    vault.getSecret(KeystoreSecureVault.KEY_PSIPHON_EMBEDDED_SERVERS).orEmpty()
                }
                psiphonRunner.setSocketProtector { fd -> protect(fd) }
                psiphonRunner.start(
                    partnerConfigJson = effectiveJson,
                    configSource = request.psiphonConfigSource,
                    sponsorId = request.psiphonSponsorId,
                    propagationChannelId = request.psiphonPropagationChannelId,
                    egressRegion = request.psiphonEgressRegion,
                    transportStrategy = request.psiphonTransportStrategy,
                    upstreamProxyUrl = "socks5://127.0.0.1:$upstreamSocksPort",
                    embeddedServerEntries = effectiveEmbedded,
                    vpnMode = !request.proxyOnly,
                    clientVersion = request.psiphonClientVersion,
                    timeoutSec = request.connectionTimeoutSec.coerceAtLeast(60),
                    onLog = { logSafe(it) }
                )
            }
            VpnEngineType.SING_BOX -> {
                val profile = runCatching {
                    CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), request.profileJson)
                }.getOrNull() ?: return Result.failure(IllegalStateException("Select a sing-box profile for Chain Hop 2."))
                hop2SingBoxRunner.start(
                    profile = profile,
                    dnsPrimary = request.dnsPrimary,
                    enableIpv6 = request.enableIpv6,
                    startupTimeoutMs = (request.connectionTimeoutSec.coerceIn(10, 45) * 1_000L),
                    preferredSocksPort = 2280,
                    excludePorts = setOf(upstreamSocksPort),
                    upstreamSocksPort = upstreamSocksPort,
                    upstreamSupportsUdp = hop1SupportsUdp,
                    onLog = { logSafe(it) }
                )
            }
            VpnEngineType.PERSONAL_WORKER -> {
                val worker = resolvePersonalWorker(request.personalWorkerId)
                    ?: return Result.failure(IllegalStateException("Deploy a Personal Cloudflare Worker for Chain Hop 2."))
                val uuid = vault.getSecret(KeystoreSecureVault.workerUuidKey(worker.id)).orEmpty()
                val trojanPw = vault.getSecret(KeystoreSecureVault.workerTrojanPasswordKey(worker.id))
                if (uuid.isBlank()) return Result.failure(IllegalStateException("Personal Worker UUID missing in Keystore."))
                hop2SingBoxRunner.startPersonalWorker(
                    worker = worker,
                    uuid = uuid,
                    dnsPrimary = request.dnsPrimary,
                    enableIpv6 = request.enableIpv6,
                    startupTimeoutMs = (request.connectionTimeoutSec.coerceIn(10, 45) * 1_000L),
                    preferredSocksPort = 2282,
                    excludePorts = setOf(upstreamSocksPort),
                    upstreamSocksPort = upstreamSocksPort,
                    trojanPassword = trojanPw,
                    onLog = { logSafe(it) }
                )
            }
            else -> Result.failure(IllegalArgumentException("Unsupported Chain Hop 2 engine: ${hop2.name}"))
        }
    }

    private suspend fun startWarpNativeSocksForChain(request: VpnStartRequest, preferredPort: Int): Result<Int> {
        val importedProfile = request.profileJson.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), raw) }.getOrNull()
        }
        val importedWg = importedProfile?.let {
            (WireGuardConfigParser.parse(it.rawConfig) as? ConfigParseResult.Ok)?.value
        }
        return if (importedWg != null) {
            singBoxRunner.startWireGuard(
                privateKeyBase64 = importedWg.privateKey,
                peerPublicKeyBase64 = importedWg.peerPublicKey,
                endpointHost = importedWg.endpointHost,
                endpointPort = importedWg.endpointPort,
                clientIpv4 = importedWg.addresses.firstOrNull { !it.contains(':') } ?: "172.16.0.2/32",
                clientIpv6 = importedWg.addresses.firstOrNull { it.contains(':') }.orEmpty(),
                presharedKeyBase64 = importedWg.presharedKey,
                reservedBytes = importedWg.reservedBytes,
                allowedIps = importedWg.allowedIps.ifEmpty { listOf("0.0.0.0/0", "::/0") },
                mtu = importedWg.mtu,
                keepaliveSec = importedWg.persistentKeepalive.takeIf { it > 0 } ?: 25,
                dnsPrimary = request.dnsPrimary,
                enableIpv6 = request.enableIpv6,
                preferredSocksPort = preferredPort,
                onLog = { logSafe(it) }
            )
        } else {
            val creds = warpEnrollment.getOrEnroll().getOrElse { return Result.failure(it) }
            val ep = WireGuardConfigParser.splitHostPort(request.endpointAddress)
                ?: WireGuardConfigParser.splitHostPort(creds.defaultEndpointV4)
                ?: ("162.159.192.1" to 2408)
            singBoxRunner.startWireGuard(
                privateKeyBase64 = creds.privateKeyBase64,
                peerPublicKeyBase64 = creds.peerPublicKeyBase64,
                endpointHost = ep.first,
                endpointPort = ep.second,
                clientIpv4 = "${creds.clientIpv4}/32",
                clientIpv6 = creds.clientIpv6.takeIf { it.isNotBlank() }?.let { "$it/128" }.orEmpty(),
                reservedBytes = creds.reservedIntList(),
                mtu = request.mtu,
                keepaliveSec = 25,
                dnsPrimary = request.dnsPrimary,
                enableIpv6 = request.enableIpv6,
                preferredSocksPort = preferredPort,
                onLog = { logSafe(it) }
            )
        }
    }

    private fun isSingleRunnerAlive(engine: VpnEngineType, isHop2: Boolean): Boolean = when (engine) {
        VpnEngineType.AETHER_MASQUE -> aetherRunner.isAlive()
        VpnEngineType.SING_BOX, VpnEngineType.PERSONAL_WORKER, VpnEngineType.WARP_WIREGUARD ->
            if (isHop2) hop2SingBoxRunner.isAlive() else singBoxRunner.isAlive()
        VpnEngineType.TOR -> torRunner.isAlive()
        VpnEngineType.PSIPHON -> psiphonRunner.isAlive()
        else -> true
    }

    private fun stopSingleRunner(engine: VpnEngineType, isHop2: Boolean) {
        when (engine) {
            VpnEngineType.AETHER_MASQUE -> aetherRunner.stop()
            VpnEngineType.SING_BOX, VpnEngineType.PERSONAL_WORKER, VpnEngineType.WARP_WIREGUARD ->
                if (isHop2) hop2SingBoxRunner.stop() else singBoxRunner.stop()
            VpnEngineType.TOR -> torRunner.stop()
            VpnEngineType.PSIPHON -> psiphonRunner.stop()
            else -> Unit
        }
    }

    /**
     * Verifies real SOCKS5 + HTTPS + DNS + throughput through 127.0.0.1:[socksPort] BEFORE opening Android TUN
     * (or finalizing Proxy Only mode) and reporting TunnelState.Connected.
     */
    private suspend fun attachHevTunAndVerify(
        request: VpnStartRequest,
        actualEngine: VpnEngineType,
        socksPort: Int,
        endpointLabel: String,
        protocolLabel: String,
        activeProfileName: String?,
        udpOverUdp: Boolean,
        useMapDns: Boolean,
        failToStateMachine: Boolean
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine

        logSafe("Connecting to endpoint $endpointLabel", always = true)
        sm.updateStage(request.engine, ConnectionStage.VERIFYING, 82, "Verifying real internet traffic & DNS through $protocolLabel…")
        val verify = qualityVerifier.verifyTunnel(
            localSocksPort = socksPort,
            measureThroughput = actualEngine != VpnEngineType.TOR,
            isTor = actualEngine == VpnEngineType.TOR
        )
        lastVerification = verify
        if (!verify.ok) {
            logSafe("Connection failed: traffic verification failed (${verify.error ?: "timeout"})", always = true)
            teardownEnginesOnly()
            if (failToStateMachine) {
                sm.markError(
                    engine = actualEngine,
                    code = "TRAFFIC_VERIFY_FAILED",
                    title = "No Internet Through Tunnel",
                    message = "$protocolLabel started locally, but live connectivity check failed (${verify.error ?: "timeout"}).",
                    remediation = "Upstream server or transport is blocked/unreachable. Try Smart Auto or another engine."
                )
            }
            return false
        }

        val verifiedLatency = verify.latencyMs
        logSafe("Traffic verified${verifiedLatency?.let { " (${it}ms)" }.orEmpty()}", always = true)

        // Proxy Only mode: keep verified local SOCKS5 proxy running without opening Android TUN
        if (request.proxyOnly) {
            logSafe("Local SOCKS5 proxy active on 127.0.0.1:$socksPort (Proxy Only)", always = true)
            logSafe("Connected successfully", always = true)
            sm.markConnected(
                engine = actualEngine,
                endpointLabel = endpointLabel,
                protocolLabel = "$protocolLabel • SOCKS5",
                latencyMs = verifiedLatency,
                measuredDownloadKbps = verify.downloadKbps,
                measuredUploadKbps = verify.uploadKbps,
                exitIp = verify.exitIp,
                colo = verify.colo,
                localSocksPort = socksPort,
                activeProfileName = activeProfileName,
                verifiedTraffic = true,
                isDeviceWideVpn = false
            )
            updateNotification("Proxy Only • 127.0.0.1:$socksPort ($protocolLabel)")
            startProxyOnlyMetricsLoop(request = request, underlyingEngine = actualEngine, socksPort = socksPort)
            refreshExitIpAsync(localSocksPort = socksPort)
            return true
        }

        sm.updateStage(request.engine, ConnectionStage.ESTABLISHING_TUN, 92, "Routing device traffic via TUN…")
        val effectiveDnsPrimary = if (useMapDns) HevTunnelConfigGenerator.TOR_MAPDNS_ADDRESS else request.dnsPrimary
        val effectiveDnsSecondary = if (useMapDns) "" else request.dnsSecondary

        val tun = establishTunInterface(
            ipv4 = "172.19.0.1",
            ipv6 = if (request.enableIpv6 && !useMapDns) "fd00:0:0:1::1" else "",
            dnsPrimary = effectiveDnsPrimary,
            dnsSecondary = effectiveDnsSecondary,
            mtu = request.mtu,
            disallowSelf = true,
            splitMode = request.splitTunnelMode,
            splitPackages = request.splitTunnelPackages
        ) ?: run {
            teardownEnginesOnly()
            logSafe("Connection failed: VPN interface unavailable", always = true)
            if (failToStateMachine) {
                sm.markError(
                    actualEngine,
                    "TUN_DENIED",
                    "TUN Interface Unavailable",
                    "VpnService consent denied or another Always-On VPN is active."
                )
            }
            return false
        }
        tunInterface = tun

        val started = hevBridge.start(
            tunFd = tun.fd,
            socksPort = socksPort,
            mtu = request.mtu,
            enableIpv6 = request.enableIpv6 && !useMapDns,
            udpOverUdp = udpOverUdp,
            useMapDns = useMapDns
        )
        if (!started) {
            teardownEnginesOnly()
            logSafe("Connection failed: TUN bridge failed to attach", always = true)
            if (failToStateMachine) {
                sm.markError(actualEngine, "TUN_BRIDGE_FAILED", "TUN Bridge Failed", "hev-socks5-tunnel failed to attach to TUN fd.")
            }
            return false
        }

        logSafe("VPN interface established", always = true)
        logSafe("Connected successfully", always = true)
        sm.markConnected(
            engine = actualEngine,
            endpointLabel = endpointLabel,
            protocolLabel = protocolLabel,
            latencyMs = verifiedLatency,
            measuredDownloadKbps = verify.downloadKbps,
            measuredUploadKbps = verify.uploadKbps,
            exitIp = verify.exitIp,
            colo = verify.colo,
            localSocksPort = socksPort,
            activeProfileName = activeProfileName,
            verifiedTraffic = true,
            isDeviceWideVpn = true
        )
        updateNotification("Connected • $protocolLabel${verifiedLatency?.let { " (${it}ms)" }.orEmpty()}")
        startHevMetricsLoop(request = request, underlyingEngine = actualEngine, socksPort = socksPort)
        refreshExitIpAsync(localSocksPort = socksPort)
        return true
    }

    private fun startProxyOnlyMetricsLoop(
        request: VpnStartRequest,
        underlyingEngine: VpnEngineType,
        socksPort: Int
    ) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var ticks = 0
            while (isActive) {
                delay(1_000L)
                ticks++
                val alive = if (request.chainEnabled) {
                    CyberMuxVpnRuntime.chainManager.isChainHealthy()
                } else {
                    when (underlyingEngine) {
                        VpnEngineType.AETHER_MASQUE -> aetherRunner.isAlive()
                        VpnEngineType.SING_BOX, VpnEngineType.PERSONAL_WORKER, VpnEngineType.WARP_WIREGUARD -> singBoxRunner.isAlive()
                        VpnEngineType.TOR -> torRunner.isAlive()
                        VpnEngineType.PSIPHON -> psiphonRunner.isAlive()
                        else -> true
                    }
                }
                if (!alive) {
                    val label = if (request.chainEnabled) "${request.chainHop1.name}→${request.chainHop2.name}" else underlyingEngine.name
                    logSafe("Engine $label proxy exited unexpectedly.", always = true)
                    if (request.autoReconnect) {
                        scheduleReconnect(request, "$label proxy stopped")
                    } else {
                        CyberMuxVpnRuntime.stateMachine.markError(
                            underlyingEngine,
                            "PROCESS_EXITED",
                            "Proxy Disconnected",
                            "The local SOCKS5 proxy process stopped unexpectedly.",
                            "Tap Connect to restart."
                        )
                        teardownEnginesOnly()
                    }
                    break
                }
                val current = CyberMuxVpnRuntime.stateMachine.state.value as? TunnelState.Connected ?: continue
                if (ticks % 45 == 0) {
                    val check = pingTester.measureHttpsRtt(
                        localSocksPort = socksPort,
                        targetLabel = current.endpointLabel
                    )
                    val updatedLatency = if (check.status == com.cybermux.core.model.PingTestStatus.SUCCESS && check.latencyMs != null) {
                        check.latencyMs
                    } else {
                        current.metrics.latencyMs
                    }
                    val updatedHealth = when {
                        check.status != com.cybermux.core.model.PingTestStatus.SUCCESS -> TunnelHealth.DEGRADED
                        (updatedLatency ?: 0) <= 160 -> TunnelHealth.EXCELLENT
                        (updatedLatency ?: 0) <= 380 -> TunnelHealth.GOOD
                        else -> TunnelHealth.DEGRADED
                    }
                    CyberMuxVpnRuntime.stateMachine.updateMetrics(
                        current.metrics.copy(latencyMs = updatedLatency, health = updatedHealth)
                    )
                }
            }
        }
    }

    private fun establishTunInterface(
        ipv4: String,
        ipv6: String,
        dnsPrimary: String,
        dnsSecondary: String,
        mtu: Int,
        disallowSelf: Boolean,
        splitMode: SplitTunnelMode,
        splitPackages: List<String>
    ): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("MuxVpn")
            .setMtu(mtu.coerceIn(1200, 1480))
            .addAddress(ipv4, 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(dnsPrimary.ifBlank { "1.1.1.1" })

        if (dnsSecondary.isNotBlank() && dnsSecondary != dnsPrimary) {
            runCatching { builder.addDnsServer(dnsSecondary) }
        }
        if (ipv6.isNotBlank()) {
            runCatching {
                builder.addAddress(ipv6, 126)
                builder.addRoute("::", 0)
            }
        }

        when (splitMode) {
            SplitTunnelMode.ONLY_SELECTED -> {
                val allowed = splitPackages.filter { it.isNotBlank() && it != packageName }
                if (allowed.isNotEmpty()) {
                    allowed.forEach { pkg -> runCatching { builder.addAllowedApplication(pkg) } }
                } else if (disallowSelf) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
            }
            SplitTunnelMode.BYPASS_SELECTED -> {
                if (disallowSelf) runCatching { builder.addDisallowedApplication(packageName) }
                splitPackages.filter { it.isNotBlank() }.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            SplitTunnelMode.ALL_APPS -> {
                if (disallowSelf) runCatching { builder.addDisallowedApplication(packageName) }
            }
        }

        return runCatching { builder.establish() }.getOrNull()
    }

    private fun startHevMetricsLoop(
        request: VpnStartRequest,
        underlyingEngine: VpnEngineType,
        socksPort: Int
    ) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var prevUp = 0L
            var prevDown = 0L
            var ticks = 0
            while (isActive) {
                delay(1_000L)
                ticks++
                val alive = if (request.chainEnabled) {
                    CyberMuxVpnRuntime.chainManager.isChainHealthy()
                } else {
                    when (underlyingEngine) {
                        VpnEngineType.AETHER_MASQUE -> aetherRunner.isAlive()
                        VpnEngineType.SING_BOX, VpnEngineType.PERSONAL_WORKER, VpnEngineType.WARP_WIREGUARD -> singBoxRunner.isAlive()
                        VpnEngineType.TOR -> torRunner.isAlive()
                        VpnEngineType.PSIPHON -> psiphonRunner.isAlive()
                        else -> true
                    }
                }
                if (!alive) {
                    val label = if (request.chainEnabled) "${request.chainHop1.name}→${request.chainHop2.name}" else underlyingEngine.name
                    logSafe("[VPN] Engine $label exited unexpectedly.", always = true)
                    if (request.autoReconnect) {
                        scheduleReconnect(request, "$label process stopped")
                    } else {
                        CyberMuxVpnRuntime.stateMachine.markError(
                            underlyingEngine,
                            "PROCESS_EXITED",
                            "Engine Disconnected",
                            "The active tunnel process stopped unexpectedly.",
                            "Tap Connect to restart the tunnel."
                        )
                        teardownEnginesOnly()
                    }
                    break
                }
                val (up, down) = hevBridge.getStats()
                val upRate = (up - prevUp).coerceAtLeast(0L)
                val downRate = (down - prevDown).coerceAtLeast(0L)
                prevUp = up
                prevDown = down

                val current = CyberMuxVpnRuntime.stateMachine.state.value as? TunnelState.Connected ?: continue
                var updatedLatency = current.metrics.latencyMs
                var updatedHealth = current.metrics.health

                if (ticks % 45 == 0) {
                    val check = pingTester.measureHttpsRtt(
                        localSocksPort = socksPort,
                        targetLabel = current.endpointLabel
                    )
                    if (check.status == com.cybermux.core.model.PingTestStatus.SUCCESS && check.latencyMs != null) {
                        updatedLatency = check.latencyMs
                        updatedHealth = when {
                            check.latencyMs!! <= 160 -> TunnelHealth.EXCELLENT
                            check.latencyMs!! <= 380 -> TunnelHealth.GOOD
                            else -> TunnelHealth.DEGRADED
                        }
                    } else {
                        updatedHealth = TunnelHealth.DEGRADED
                    }
                }

                CyberMuxVpnRuntime.stateMachine.updateMetrics(
                    current.metrics.copy(
                        uploadBytesPerSec = upRate,
                        downloadBytesPerSec = downRate,
                        totalUploadBytes = up,
                        totalDownloadBytes = down,
                        latencyMs = updatedLatency,
                        health = updatedHealth
                    )
                )
            }
        }
    }

    private fun startDirectWarpMetricsLoop(
        request: VpnStartRequest,
        dpRef: () -> DirectWarpDataPlane?,
        initialLatencyMs: Int
    ) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var prevUp = 0L
            var prevDown = 0L
            while (isActive) {
                delay(1_000L)
                val dp = dpRef()
                if (dp == null || !dp.isAlive()) {
                    if (CyberMuxVpnRuntime.stateMachine.state.value is TunnelState.Connected) {
                        if (request.autoReconnect) {
                            scheduleReconnect(request, "WireGuard data plane stopped")
                        } else {
                            CyberMuxVpnRuntime.stateMachine.markError(
                                VpnEngineType.WARP_WIREGUARD,
                                "WARP_EXITED",
                                "WireGuard Disconnected",
                                dp?.lastFailureReason ?: "Tunnel stopped unexpectedly."
                            )
                            teardownEnginesOnly()
                        }
                    }
                    break
                }
                val up = dp.bytesUp.get()
                val down = dp.bytesDown.get()
                val upRate = (up - prevUp).coerceAtLeast(0L)
                val downRate = (down - prevDown).coerceAtLeast(0L)
                prevUp = up
                prevDown = down
                val ageSec = if (dp.sessionStartedAtMs > 0) (System.currentTimeMillis() - dp.sessionStartedAtMs) / 1000L else 0L
                val silenceSec = if (dp.lastInboundMs > 0) (System.currentTimeMillis() - dp.lastInboundMs) / 1000L else 0L
                val health = when {
                    silenceSec > 40L && upRate > 0L -> TunnelHealth.DEGRADED
                    initialLatencyMs <= 140 -> TunnelHealth.EXCELLENT
                    initialLatencyMs <= 320 -> TunnelHealth.GOOD
                    else -> TunnelHealth.DEGRADED
                }
                val current = CyberMuxVpnRuntime.stateMachine.state.value as? TunnelState.Connected
                CyberMuxVpnRuntime.stateMachine.updateMetrics(
                    TunnelMetrics(
                        uploadBytesPerSec = upRate,
                        downloadBytesPerSec = downRate,
                        totalUploadBytes = up,
                        totalDownloadBytes = down,
                        latencyMs = initialLatencyMs,
                        handshakeAgeSec = ageSec,
                        measuredDownloadKbps = current?.metrics?.measuredDownloadKbps,
                        measuredUploadKbps = current?.metrics?.measuredUploadKbps,
                        health = health
                    )
                )
            }
        }
    }

    private fun refreshExitIpAsync(localSocksPort: Int?) {
        serviceScope.launch {
            delay(800L)
            val info = ipDetector.detectCurrentIp(localSocksPort = localSocksPort)
            if (info.isAvailable && info.ip.isNotBlank()) {
                val current = CyberMuxVpnRuntime.stateMachine.state.value as? TunnelState.Connected
                if (current != null) {
                    CyberMuxVpnRuntime.stateMachine.updateMetrics(
                        metrics = current.metrics,
                        exitIp = info.ip,
                        colo = info.colo.takeIf { it.isNotBlank() }
                    )
                }
            }
        }
    }

    private fun scheduleReconnect(request: VpnStartRequest, reason: String) {
        val sm = CyberMuxVpnRuntime.stateMachine
        val attempt = reconnectAttempts.incrementAndGet()
        if (attempt > MAX_RECONNECT_ATTEMPTS) {
            reconnectAttempts.set(0)
            teardownEnginesOnly()
            sm.markError(
                engine = request.engine,
                code = "RECONNECT_EXHAUSTED",
                title = "Reconnection Failed",
                message = "Could not restore tunnel after $MAX_RECONNECT_ATTEMPTS attempts ($reason).",
                remediation = "Check your internet connection or switch engine."
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            return
        }

        activeJob?.cancel()
        reconnectJob?.cancel()
        teardownEnginesOnly()
        reconnectJob = serviceScope.launch {
            sm.markReconnecting(request.engine, attempt, reason)
            updateNotification("Reconnecting ($attempt/$MAX_RECONNECT_ATTEMPTS)…")
            logSafe("[VPN] Auto-reconnect attempt $attempt/$MAX_RECONNECT_ATTEMPTS ($reason)…", always = true)
            delay(VpnStateMachine.reconnectBackoffMs(attempt))
            if (!isActive) return@launch
            launchTunnel(request, resetReconnectCounter = false)
        }
    }

    private fun registerNetworkMonitorIfNeeded(request: VpnStartRequest) {
        if (!request.autoReconnect || networkCallback != null) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val handle = network.networkHandle
                val previous = lastPhysicalNetworkHandle
                lastPhysicalNetworkHandle = handle
                val isSwitch = previous != null && previous != handle
                val activeState = CyberMuxVpnRuntime.stateMachine.state.value
                val req = lastRequest ?: return
                if (isSwitch && req.autoReconnect && activeState is TunnelState.Connected) {
                    logSafe("[VPN] Network interface switched (Wi-Fi/Mobile) — rebinding tunnel…", always = true)
                    reconnectAttempts.set(0)
                    scheduleReconnect(req, "Network switched")
                }
            }

            override fun onLost(network: Network) {
                if (CyberMuxVpnRuntime.stateMachine.state.value is TunnelState.Connected) {
                    logSafe("[VPN] Underlying physical network lost — awaiting recovery…", always = true)
                }
            }
        }
        networkCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unregisterNetworkMonitor() {
        val cb = networkCallback ?: return
        networkCallback = null
        lastPhysicalNetworkHandle = null
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private fun teardownEnginesOnly() {
        statsJob?.cancel()
        statsJob = null
        activeUnderlyingEngine = null
        CyberMuxVpnRuntime.activeUnderlyingEngine = null
        CyberMuxVpnRuntime.chainManager.stopChain()
        warpDataPlane?.stop()
        warpDataPlane = null
        hevBridge.stop()
        aetherRunner.stop()
        hop2SingBoxRunner.stop()
        singBoxRunner.stop()
        torRunner.stop()
        psiphonRunner.stop()
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun stopActiveTunnel() {
        CyberMuxVpnRuntime.stateMachine.markDisconnecting()
        reconnectAttempts.set(0)
        reconnectJob?.cancel()
        reconnectJob = null
        activeJob?.cancel()
        activeJob = null
        teardownEnginesOnly()
        CyberMuxVpnRuntime.stateMachine.markDisconnected()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MuxVpn VPN Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active MuxVpn VPN tunnel status"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val stopIntent = Intent(this, CyberMuxVpnService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPending = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                1,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("MuxVpn")
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_vpn_notification)
            .setContentIntent(contentPending)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, "Disconnect", stopPending)
            .build()
    }

    private fun startForegroundCompat(text: String) {
        val notif = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    private fun updateNotification(text: String) {
        if (lastRequest?.notificationsEnabled == false) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    companion object {
        const val ACTION_START = "com.cybermux.vpn.ACTION_START"
        const val ACTION_STOP = "com.cybermux.vpn.ACTION_STOP"
        const val EXTRA_REQUEST_JSON = "extra_vpn_request_json"
        private const val CHANNEL_ID = "cybermux_vpn_status"
        private const val NOTIFICATION_ID = 7001
        private const val MAX_RECONNECT_ATTEMPTS = 3

        fun start(context: Context, request: VpnStartRequest) {
            val intent = Intent(context, CyberMuxVpnService::class.java).apply {
                action = ACTION_START
                putExtra(
                    EXTRA_REQUEST_JSON,
                    CyberHttpFactory.json.encodeToString(VpnStartRequest.serializer(), request)
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, CyberMuxVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
