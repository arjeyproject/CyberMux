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
import com.cybermux.core.model.SplitTunnelMode
import com.cybermux.core.model.TunnelHealth
import com.cybermux.core.model.TunnelMetrics
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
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
    val aetherMode: AetherProtocolMode = AetherProtocolMode.MASQUE_H3,
    val aetherScanMode: AetherScanMode = AetherScanMode.TURBO,
    val aetherOpener: AetherOpenerMode = AetherOpenerMode.AUTO,
    val aetherFragmentH2: Boolean = true,
    val nat64Country: String = "auto",
    val exitLocationFilter: String = "",
    val profileJson: String = "",
    val personalWorkerId: String = "",
    val torExitCountryCode: String = "",
    val psiphonSponsorId: String = "",
    val psiphonEgressRegion: String = "",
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
 * Shared singleton runtime coordinator linking CyberMuxVpnService, TorEngineRunner, PsiphonEngineRunner, and UI ViewModels.
 */
object CyberMuxVpnRuntime {
    val stateMachine = VpnStateMachine()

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
 * Production Android VpnService unifying all verified CyberMux engines with strict mutual exclusion:
 * - AUTO_BEST: Persistent Network-Aware Smart Connect (warm-path winner reuse -> automatic discovery & fallback)
 * - WARP_WIREGUARD: Pure-Kotlin Noise_IKpsk2 DirectWarpDataPlane (pre-TUN DNS, RFC 6479 replay window, PSK & client_id)
 * - AETHER_MASQUE: Official CluvexStudio/Aether v2.5.0 (persistent identity + RFC 1928 SOCKS5 + hev-socks5-tunnel)
 * - PERSONAL_WORKER: User-owned Cloudflare Worker VLESS-over-WS (TCP + DoH) via sing-box v1.14.11 + hev-socks5-tunnel
 * - SING_BOX: Official SagerNet/sing-box v1.14.11 with zero-DNS-leak DoH bridged via hev-socks5-tunnel
 * - TOR: Official Guardian Project tor-android 0.4.9.18.1 with GeoIP ExitNodes + hev-socks5-tunnel MapDNS
 * - PSIPHON: Official Psiphon-Labs psiphon-tunnel-core v2.0.44 (pinned AAR) local SOCKS5 engine + hev-socks5-tunnel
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
        singBoxRunner = SingBoxEngineRunner(this)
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
                startForegroundCompat("Connecting ${req.engine.name}…")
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
            sm.beginConnecting(request.engine, ConnectionStage.PREPARING, "Checking active network…")
            logSafe("Engine initialized (${request.engine.name} • $modeTag)", always = true)

            if (!hasPhysicalInternet()) {
                logSafe("Connection failed: Device offline", always = true)
                sm.markError(
                    engine = request.engine,
                    code = "NETWORK_OFFLINE",
                    title = "No Internet Connection",
                    message = "Your device appears to be offline (no Wi-Fi or mobile data detected).",
                    remediation = "Enable Wi-Fi or Mobile Data and tap Connect again."
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                return@launch
            }

            try {
                val ok = when (request.engine) {
                    VpnEngineType.AUTO_BEST -> startAutoBest(request)
                    VpnEngineType.WARP_WIREGUARD -> startWarpWireGuard(request, failToStateMachine = true)
                    VpnEngineType.AETHER_MASQUE -> startAether(request, failToStateMachine = true)
                    VpnEngineType.PERSONAL_WORKER -> startPersonalWorker(request, failToStateMachine = true)
                    VpnEngineType.SING_BOX -> startSingBox(request, failToStateMachine = true)
                    VpnEngineType.TOR -> startTorVpn(request)
                    VpnEngineType.PSIPHON -> startPsiphonVpn(request, failToStateMachine = true)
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

        // 1. Clean WARP WireGuard when a Clean IP endpoint was scanned/selected (VPN mode only)
        if (!request.proxyOnly && request.endpointAddress.isNotBlank()) {
            candidates += DiscoveryCandidate(
                id = "warp_clean_ip",
                engine = VpnEngineType.WARP_WIREGUARD,
                label = "WARP WireGuard (${request.endpointAddress})",
                transport = "UDP / Noise_IKpsk2",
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

        // 5. Psiphon tunnel-core (only when the user has configured a real Sponsor ID)
        if (request.psiphonSponsorId.isNotBlank()) {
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
            VpnEngineType.WARP_WIREGUARD -> if (request.proxyOnly) {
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
            VpnEngineType.PSIPHON -> if (request.psiphonSponsorId.isNotBlank()) {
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
        val dialTarget = effectiveWorker.cleanEdgeIp.ifBlank { effectiveWorker.workerHost }
        val ok = attachHevTunAndVerify(
            request = request,
            actualEngine = VpnEngineType.PERSONAL_WORKER,
            socksPort = socksPort,
            endpointLabel = "$dialTarget:443",
            protocolLabel = "Personal Worker • VLESS-WS (TCP+DoH)",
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
        if (request.proxyOnly) {
            if (failToStateMachine) {
                logSafe("Connection failed: WireGuard/WARP requires VPN mode (TUN interface).", always = true)
                sm.markError(
                    engine = VpnEngineType.WARP_WIREGUARD,
                    code = "PROXY_ONLY_UNSUPPORTED",
                    title = "VPN Mode Required",
                    message = "WireGuard / Cloudflare WARP is a Layer-3 TUN tunnel and does not expose a local SOCKS5 proxy.",
                    remediation = "Switch Connection Mode to VPN, or use Aether, Psiphon, Tor, or Personal Worker for Proxy Only mode."
                )
            }
            return false
        }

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
        val keepaliveSec: Int
        val effectiveMtu: Int
        val ipv4Addr: String
        val ipv6Addr: String
        val host: String
        val port: Int

        if (importedWg != null) {
            privKey = importedWg.privateKey
            peerPub = importedWg.peerPublicKey
            psk = importedWg.presharedKey
            reserved = null
            keepaliveSec = importedWg.persistentKeepalive.takeIf { it > 0 } ?: 25
            effectiveMtu = importedWg.mtu
            ipv4Addr = importedWg.addresses.firstOrNull { !it.contains(':') }?.substringBefore('/') ?: "172.16.0.2"
            ipv6Addr = importedWg.addresses.firstOrNull { it.contains(':') }?.substringBefore('/') ?: ""
            host = importedWg.endpointHost
            port = importedWg.endpointPort
        } else {
            sm.updateStage(request.engine, ConnectionStage.ENROLLING, 22, "Enrolling Cloudflare WARP identity…")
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
            keepaliveSec = 25
            effectiveMtu = request.mtu
            ipv4Addr = creds.clientIpv4
            ipv6Addr = creds.clientIpv6

            val overridePair = WireGuardConfigParser.splitHostPort(request.endpointAddress)
            if (overridePair != null) {
                host = overridePair.first
                port = overridePair.second
            } else {
                sm.updateStage(request.engine, ConnectionStage.PROBING, 38, "Probing reachable WARP endpoint…")
                val scanner = CleanEndpointScanner(concurrency = 16)
                val quickPool = WarpEndpointPool.generateStratified(count = 24)
                val completed = scanner.scan(
                    candidates = quickPool,
                    ispFingerprint = "auto",
                    localPrivateKeyBase64 = privKey,
                    peerPublicKeyBase64 = peerPub
                ).filterIsInstance<com.cybermux.vpn.scanner.ScanEvent.Completed>().firstOrNull()
                val best = completed?.results?.firstOrNull { it.qualityScore > 0.0 }
                host = best?.ip ?: "162.159.192.1"
                port = best?.port ?: 2408
            }
        }

        val resolvedAddr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: run {
            if (failToStateMachine) {
                sm.markError(
                    engine = request.engine,
                    code = "ENDPOINT_DNS_FAILED",
                    title = "Endpoint Unresolvable",
                    message = "Could not resolve WireGuard endpoint host '$host'.",
                    remediation = "Check your DNS or use an IP address endpoint."
                )
            }
            return false
        }

        sm.updateStage(request.engine, ConnectionStage.ESTABLISHING_TUN, 64, "Opening Android TUN interface…")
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

        sm.updateStage(request.engine, ConnectionStage.HANDSHAKING, 76, "Noise_IKpsk2 handshake with $host:$port…")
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

        val handshakeLatency = dp.startAndAwaitHandshake()
        if (handshakeLatency < 0) {
            val reason = dp.lastFailureReason ?: "Endpoint $host:$port did not complete WireGuard handshake."
            teardownEnginesOnly()
            if (failToStateMachine) {
                sm.markError(
                    engine = request.engine,
                    code = "HANDSHAKE_FAILED",
                    title = "WireGuard Handshake Failed",
                    message = reason,
                    remediation = "Run Clean IP Scan or switch to Aether MASQUE (HTTP/2) if your ISP drops UDP."
                )
            }
            return false
        }

        sm.updateStage(request.engine, ConnectionStage.VERIFYING, 90, "Verifying live traffic & DNS through WireGuard…")
        delay(300L)
        val verify = qualityVerifier.verifyTunnel(
            localSocksPort = null,
            connectTimeMs = handshakeLatency,
            measureThroughput = true,
            isTor = false
        )
        lastVerification = verify
        if (!verify.ok) {
            logSafe("[WARP] Handshake succeeded (${handshakeLatency}ms) but end-to-end tunnel probe failed: ${verify.error}", always = true)
            teardownEnginesOnly()
            if (failToStateMachine) {
                sm.markError(
                    engine = request.engine,
                    code = "TUNNEL_NO_TRAFFIC",
                    title = "Tunnel Did Not Carry Traffic",
                    message = "WireGuard handshake succeeded, but HTTPS connectivity check through the tunnel failed (${verify.error ?: "timeout"}).",
                    remediation = "Your ISP may drop WireGuard data packets after handshake. Try Aether MASQUE (HTTP/2)."
                )
            }
            return false
        }

        val protocolLabel = if (importedWg != null) "WireGuard (${importedProfile?.name ?: "Custom"})" else "WARP WireGuard"
        val verifiedLatency = verify.latencyMs ?: handshakeLatency
        logSafe("VPN interface established ($protocolLabel)", always = true)
        logSafe("Traffic verified (${verifiedLatency}ms)", always = true)
        logSafe("Connected successfully", always = true)
        sm.markConnected(
            engine = VpnEngineType.WARP_WIREGUARD,
            endpointLabel = "$host:$port",
            protocolLabel = protocolLabel,
            latencyMs = verifiedLatency,
            measuredDownloadKbps = verify.downloadKbps,
            measuredUploadKbps = verify.uploadKbps,
            exitIp = verify.exitIp,
            colo = verify.colo,
            activeProfileName = importedProfile?.name,
            verifiedTraffic = true,
            isDeviceWideVpn = true
        )
        updateNotification("Connected • $protocolLabel (${verifiedLatency}ms)")
        startDirectWarpMetricsLoop(request = request, dpRef = { warpDataPlane }, initialLatencyMs = verifiedLatency)
        refreshExitIpAsync(localSocksPort = null)
        return true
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
                    message = "Import or select a VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, or JSON profile first.",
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
            vpnMode = true,
            autoRetry = request.torAutoRetry,
            bootstrapTimeoutSec = request.connectionTimeoutSec.coerceAtLeast(45),
            exitCountryCode = request.torExitCountryCode,
            onLog = { logSafe(it) }
        ).getOrElse { err ->
            monitorJob.cancel()
            sm.markError(
                engine = VpnEngineType.TOR,
                code = "TOR_BOOTSTRAP_FAILED",
                title = "Tor Bootstrap Failed",
                message = err.message ?: "Tor could not complete circuit bootstrap.",
                remediation = "Your ISP may block public Tor directory guards. Try Aether MASQUE (HTTP/2) or your Personal Worker."
            )
            return false
        }
        monitorJob.cancel()

        activeUnderlyingEngine = VpnEngineType.TOR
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
        if (request.psiphonSponsorId.isBlank()) {
            if (failToStateMachine) {
                logSafe("Connection failed: Psiphon Sponsor ID missing", always = true)
                sm.markError(
                    engine = VpnEngineType.PSIPHON,
                    code = "PSIPHON_NO_SPONSOR",
                    title = "Psiphon Not Configured",
                    message = "psiphon-tunnel-core requires a Sponsor ID. CyberMux never ships a fake sponsor identity.",
                    remediation = "Open the Psiphon screen, enter your Sponsor ID, then connect."
                )
            }
            return false
        }

        sm.updateStage(request.engine, ConnectionStage.HANDSHAKING, 35, "Starting psiphon-tunnel-core…")
        val socksPort = psiphonRunner.start(
            sponsorId = request.psiphonSponsorId,
            egressRegion = request.psiphonEgressRegion,
            timeoutSec = request.connectionTimeoutSec.coerceAtLeast(60),
            onLog = { logSafe(it) }
        ).getOrElse { err ->
            if (failToStateMachine) {
                logSafe("Connection failed: ${err.message ?: "Psiphon failed"}", always = true)
                sm.markError(
                    engine = VpnEngineType.PSIPHON,
                    code = "PSIPHON_START_FAILED",
                    title = "Psiphon Start Failed",
                    message = err.message ?: "psiphon-tunnel-core could not start.",
                    remediation = "Check your Sponsor ID and internet connectivity, or try another engine."
                )
            }
            return false
        }

        activeUnderlyingEngine = VpnEngineType.PSIPHON
        val ok = attachHevTunAndVerify(
            request = request,
            actualEngine = VpnEngineType.PSIPHON,
            socksPort = socksPort,
            endpointLabel = "Psiphon Network",
            protocolLabel = "Psiphon (SOCKS5)",
            activeProfileName = "Psiphon",
            udpOverUdp = true,
            useMapDns = false,
            failToStateMachine = failToStateMachine
        )
        if (!ok) return false

        // Resolve genuine Psiphon exit IP and detected country/ISP from actual tunnel traffic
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
                val alive = when (underlyingEngine) {
                    VpnEngineType.AETHER_MASQUE -> aetherRunner.isAlive()
                    VpnEngineType.SING_BOX, VpnEngineType.PERSONAL_WORKER -> singBoxRunner.isAlive()
                    VpnEngineType.TOR -> torRunner.isAlive()
                    VpnEngineType.PSIPHON -> psiphonRunner.isAlive()
                    else -> true
                }
                if (!alive) {
                    logSafe("Engine $underlyingEngine proxy exited unexpectedly.", always = true)
                    if (request.autoReconnect) {
                        scheduleReconnect(request, "$underlyingEngine proxy stopped")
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
            .setSession("CyberMux")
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
                val alive = when (underlyingEngine) {
                    VpnEngineType.AETHER_MASQUE -> aetherRunner.isAlive()
                    VpnEngineType.SING_BOX, VpnEngineType.PERSONAL_WORKER -> singBoxRunner.isAlive()
                    VpnEngineType.TOR -> torRunner.isAlive()
                    VpnEngineType.PSIPHON -> psiphonRunner.isAlive()
                    else -> true
                }
                if (!alive) {
                    logSafe("[VPN] Engine $underlyingEngine exited unexpectedly.", always = true)
                    if (request.autoReconnect) {
                        scheduleReconnect(request, "$underlyingEngine process stopped")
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
        warpDataPlane?.stop()
        warpDataPlane = null
        hevBridge.stop()
        aetherRunner.stop()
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
                "CyberMux VPN Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active CyberMux VPN tunnel status"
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
            .setContentTitle("CyberMux")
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
