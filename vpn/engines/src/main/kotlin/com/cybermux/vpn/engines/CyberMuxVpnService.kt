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
import com.cybermux.core.model.AetherProtocolMode
import com.cybermux.core.model.ConnectionStage
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.SplitTunnelMode
import com.cybermux.core.model.TunnelMetrics
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.core.network.PublicIpDetector
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.core.security.SecretRedactor
import com.cybermux.vpn.config.ConfigParseResult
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

@Serializable
data class VpnStartRequest(
    val engine: VpnEngineType,
    val endpointAddress: String = "",
    val aetherMode: AetherProtocolMode = AetherProtocolMode.MASQUE_H3,
    val nat64Country: String = "auto",
    val exitLocationFilter: String = "",
    val profileJson: String = "",
    val dnsPrimary: String = "1.1.1.1",
    val dnsSecondary: String = "1.0.0.1",
    val mtu: Int = 1280,
    val enableIpv6: Boolean = false,
    val autoReconnect: Boolean = true,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.ALL_APPS,
    val splitTunnelPackages: List<String> = emptyList(),
    val notificationsEnabled: Boolean = true
)

/**
 * Shared singleton runtime coordinator linking CyberMuxVpnService, TorEngineRunner, and UI ViewModels.
 */
object CyberMuxVpnRuntime {
    val stateMachine = VpnStateMachine()
    @Volatile
    var torRunner: TorEngineRunner? = null

    fun ensureTorRunner(context: Context): TorEngineRunner {
        return torRunner ?: synchronized(this) {
            torRunner ?: TorEngineRunner(context.applicationContext).also { torRunner = it }
        }
    }
}

/**
 * Real Android VpnService supporting all verified CyberMux engines:
 * - AUTO_BEST (picks verified WARP WireGuard Clean IP or falls back to Aether MASQUE H3/H2)
 * - WARP_WIREGUARD (pure-Kotlin Noise_IKpsk2 DirectWarpDataPlane + WARP enrollment or imported .conf)
 * - AETHER_MASQUE (official CluvexStudio/Aether v2.5.0 bridged via hev-socks5-tunnel)
 * - SING_BOX (official SagerNet/sing-box v1.14.11 bridged via hev-socks5-tunnel)
 * - TOR (official Guardian Project tor-android 0.4.9.18 bridged via hev-socks5-tunnel)
 */
class CyberMuxVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var statsJob: Job? = null
    private var tunInterface: ParcelFileDescriptor? = null

    private var warpDataPlane: DirectWarpDataPlane? = null
    private lateinit var hevBridge: HevTunBridge
    private lateinit var aetherRunner: AetherEngineRunner
    private lateinit var singBoxRunner: SingBoxEngineRunner
    private lateinit var torRunner: TorEngineRunner
    private lateinit var ipDetector: PublicIpDetector
    private lateinit var warpEnrollment: WarpEnrollmentClient

    private var lastRequest: VpnStartRequest? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        hevBridge = HevTunBridge(this)
        aetherRunner = AetherEngineRunner(this)
        singBoxRunner = SingBoxEngineRunner(this)
        torRunner = CyberMuxVpnRuntime.ensureTorRunner(this)
        val http = CyberHttpFactory.createBaseClient()
        ipDetector = PublicIpDetector(http)
        warpEnrollment = WarpEnrollmentClient(http, KeystoreSecureVault(this))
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
                lastRequest = req
                startForegroundCompat("Connecting ${req.engine.name}…")
                launchTunnel(req)
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        CyberMuxVpnRuntime.stateMachine.appendLog("[VPN] System revoked VPN permission — tearing down cleanly.")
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

    private fun launchTunnel(request: VpnStartRequest) {
        activeJob?.cancel()
        teardownEnginesOnly()
        registerNetworkMonitorIfNeeded(request)

        activeJob = serviceScope.launch {
            val sm = CyberMuxVpnRuntime.stateMachine
            sm.beginConnecting(request.engine, ConnectionStage.PREPARING, "Preparing ${request.engine.name}…")
            sm.appendLog("[VPN] Starting engine=${request.engine.name}")

            try {
                when (request.engine) {
                    VpnEngineType.AUTO_BEST -> startAutoBest(request)
                    VpnEngineType.WARP_WIREGUARD -> startWarpWireGuard(request)
                    VpnEngineType.AETHER_MASQUE -> startAether(request)
                    VpnEngineType.SING_BOX -> startSingBox(request)
                    VpnEngineType.TOR -> startTorVpn(request)
                }
            } catch (_: CancellationException) {
                sm.markDisconnected()
            } catch (e: Exception) {
                val msg = SecretRedactor.redact(e.message ?: e.javaClass.simpleName)
                sm.appendLog("[VPN][ERROR] $msg")
                sm.markError(
                    engine = request.engine,
                    code = "TUNNEL_ERROR",
                    title = "Connection Failed",
                    message = msg,
                    remediation = "Run Clean IP Scan or switch to Aether MASQUE (HTTP/2)."
                )
                teardownEnginesOnly()
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        }
    }

    private suspend fun startAutoBest(request: VpnStartRequest) {
        val sm = CyberMuxVpnRuntime.stateMachine
        // 1. If a verified endpoint is selected, try direct WARP WireGuard first; otherwise try Aether MASQUE H3
        if (request.endpointAddress.isNotBlank()) {
            sm.appendLog("[AutoBest] Trying direct WARP WireGuard on verified endpoint ${request.endpointAddress}")
            val ok = runCatching { startWarpWireGuard(request, failToStateMachine = false) }.getOrDefault(false)
            if (ok) return
        }
        sm.appendLog("[AutoBest] Falling back to Aether Core MASQUE (HTTP/3 -> HTTP/2)")
        val h3Ok = runCatching {
            startAether(request.copy(aetherMode = AetherProtocolMode.MASQUE_H3), failToStateMachine = false)
        }.getOrDefault(false)
        if (h3Ok) return

        startAether(request.copy(aetherMode = AetherProtocolMode.MASQUE_H2), failToStateMachine = true)
    }

    private suspend fun startWarpWireGuard(
        request: VpnStartRequest,
        failToStateMachine: Boolean = true
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine

        // Check if user imported a custom WireGuard .conf profile
        val importedWg = request.profileJson.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching {
                val p = CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), raw)
                (WireGuardConfigParser.parse(p.rawConfig) as? ConfigParseResult.Ok)?.value
            }.getOrNull()
        }

        val privKey: String
        val peerPub: String
        val ipv4Addr: String
        val ipv6Addr: String
        var host: String
        var port: Int

        if (importedWg != null) {
            privKey = importedWg.privateKey
            peerPub = importedWg.peerPublicKey
            ipv4Addr = importedWg.addresses.firstOrNull { !it.contains(':') }?.substringBefore('/') ?: "172.16.0.2"
            ipv6Addr = importedWg.addresses.firstOrNull { it.contains(':') }?.substringBefore('/') ?: ""
            host = importedWg.endpointHost
            port = importedWg.endpointPort
        } else {
            sm.updateStage(request.engine, ConnectionStage.ENROLLING, 25, "Enrolling WARP WireGuard identity…")
            val creds = warpEnrollment.getOrEnroll().getOrElse { err ->
                if (failToStateMachine) {
                    sm.markError(
                        engine = request.engine,
                        code = "WARP_ENROLL_FAILED",
                        title = "WARP Enrollment Failed",
                        message = err.message ?: "Unable to enroll WARP keys.",
                        remediation = "Try Aether MASQUE (HTTP/2) or import a WireGuard .conf."
                    )
                }
                return false
            }
            privKey = creds.privateKeyBase64
            peerPub = creds.peerPublicKeyBase64
            ipv4Addr = creds.clientIpv4
            ipv6Addr = creds.clientIpv6

            val overridePair = WireGuardConfigParser.splitHostPort(request.endpointAddress)
            if (overridePair != null) {
                host = overridePair.first
                port = overridePair.second
            } else {
                sm.updateStage(request.engine, ConnectionStage.PROBING, 42, "Probing best WARP endpoint…")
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

        sm.updateStage(request.engine, ConnectionStage.ESTABLISHING_TUN, 72, "Opening TUN interface…")
        val tun = establishTunInterface(
            ipv4 = ipv4Addr,
            ipv6 = if (request.enableIpv6) ipv6Addr else "",
            dnsPrimary = request.dnsPrimary,
            dnsSecondary = request.dnsSecondary,
            mtu = request.mtu,
            disallowSelf = false,
            splitMode = request.splitTunnelMode,
            splitPackages = request.splitTunnelPackages
        ) ?: run {
            if (failToStateMachine) {
                sm.markError(request.engine, "TUN_DENIED", "VPN Interface Unavailable", "VpnService.Builder.establish() returned null.")
            }
            return false
        }
        tunInterface = tun

        val udpSocket = DatagramSocket()
        if (!protect(udpSocket)) {
            udpSocket.close()
            if (failToStateMachine) {
                sm.markError(request.engine, "PROTECT_FAILED", "Socket Protection Failed", "Failed to protect UDP tunnel socket.")
            }
            return false
        }

        sm.updateStage(request.engine, ConnectionStage.HANDSHAKING, 85, "Performing Noise_IKpsk2 handshake with $host:$port…")
        val dp = DirectWarpDataPlane(
            socket = udpSocket,
            endpointHost = host,
            endpointPort = port,
            localPrivateKeyBase64 = privKey,
            peerPublicKeyBase64 = peerPub,
            tunInput = FileInputStream(tun.fileDescriptor),
            tunOutput = FileOutputStream(tun.fileDescriptor),
            mtu = request.mtu,
            onHandshakeVerified = { latencyMs ->
                sm.markConnected(
                    engine = request.engine,
                    endpointLabel = "$host:$port",
                    protocolLabel = "WARP WireGuard (Noise IKpsk2)",
                    latencyMs = latencyMs
                )
                updateNotification("Connected • WARP $host:$port (${latencyMs}ms)")
                startDirectWarpMetricsLoop(dpRef = { warpDataPlane }, latencyMs = latencyMs)
                refreshExitIpAsync(localSocksPort = null)
            },
            onLog = { sm.appendLog("[WARP] ${SecretRedactor.redact(it)}") },
            onFatalError = { reason ->
                sm.appendLog("[WARP][FATAL] $reason")
                if (request.autoReconnect) {
                    scheduleReconnect(request, reason)
                } else {
                    sm.markError(request.engine, "WARP_STALL", "Tunnel Interrupted", reason)
                }
            }
        )
        warpDataPlane = dp
        val ok = dp.runBlocking()
        if (!ok && failToStateMachine && sm.state.value !is TunnelState.Disconnected) {
            sm.markError(
                engine = request.engine,
                code = "HANDSHAKE_FAILED",
                title = "WireGuard Handshake Failed",
                message = dp.lastFailureReason ?: "Endpoint $host:$port did not complete WireGuard handshake.",
                remediation = "Run Clean IP Scan or switch to Aether MASQUE (HTTP/2) if your ISP drops UDP."
            )
            teardownEnginesOnly()
        }
        return ok
    }

    private suspend fun startAether(
        request: VpnStartRequest,
        failToStateMachine: Boolean = true
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        sm.updateStage(request.engine, ConnectionStage.HANDSHAKING, 45, "Starting Aether Core (${request.aetherMode.displayName})…")
        val res = aetherRunner.start(
            mode = request.aetherMode,
            endpointOverride = request.endpointAddress,
            nat64Country = request.nat64Country,
            exitLocationFilter = request.exitLocationFilter,
            enableIpv6 = request.enableIpv6,
            onLog = { sm.appendLog(it) }
        )
        val socksPort = res.getOrElse { err ->
            if (failToStateMachine) {
                sm.markError(
                    engine = request.engine,
                    code = "AETHER_START_FAILED",
                    title = "Aether Core Failed",
                    message = err.message ?: "Failed to start Aether Core.",
                    remediation = "Try MASQUE (HTTP/2 TCP) mode if QUIC/UDP is filtered on your ISP."
                )
            }
            return false
        }
        return attachHevTunAndVerify(
            request = request,
            socksPort = socksPort,
            endpointLabel = request.endpointAddress.ifBlank { "Cloudflare WARP Edge" },
            protocolLabel = "Aether • ${request.aetherMode.displayName}",
            udpOverUdp = true
        )
    }

    private suspend fun startSingBox(request: VpnStartRequest) {
        val sm = CyberMuxVpnRuntime.stateMachine
        val profile = runCatching {
            CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), request.profileJson)
        }.getOrNull() ?: run {
            sm.markError(
                engine = request.engine,
                code = "NO_PROFILE",
                title = "No sing-box Profile Selected",
                message = "Import or select a VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, or JSON profile first.",
                remediation = "Open the Aether / Profiles tab to import a profile."
            )
            return
        }

        sm.updateStage(request.engine, ConnectionStage.HANDSHAKING, 50, "Validating & launching sing-box (${profile.protocol.name})…")
        val socksPort = singBoxRunner.start(
            profile = profile,
            dnsPrimary = request.dnsPrimary,
            onLog = { sm.appendLog(it) }
        ).getOrElse { err ->
            sm.markError(
                engine = request.engine,
                code = "SINGBOX_FAILED",
                title = "sing-box Launch Failed",
                message = err.message ?: "Invalid profile or upstream unreachable.",
                remediation = "Verify server address, port, credentials, and TLS/SNI parameters."
            )
            return
        }

        attachHevTunAndVerify(
            request = request,
            socksPort = socksPort,
            endpointLabel = "${profile.host}:${profile.port}",
            protocolLabel = "sing-box • ${profile.protocol.name}",
            udpOverUdp = true
        )
    }

    private suspend fun startTorVpn(request: VpnStartRequest) {
        val sm = CyberMuxVpnRuntime.stateMachine
        sm.updateStage(request.engine, ConnectionStage.BOOTSTRAPPING_TOR, 20, "Bootstrapping Tor network (0%)…")

        // Mirror Tor bootstrap progress live into TunnelState while connecting
        val monitorJob = serviceScope.launch {
            torRunner.status.collect { ts ->
                if (sm.state.value is TunnelState.Connecting) {
                    sm.updateStage(
                        engine = VpnEngineType.TOR,
                        stage = ConnectionStage.BOOTSTRAPPING_TOR,
                        progressPercent = ts.bootstrapPercent,
                        detail = "Tor ${ts.bootstrapPercent}% (${ts.bootstrapTag}): ${ts.bootstrapSummary}"
                    )
                }
            }
        }

        val socksPort = torRunner.start(vpnMode = true, onLog = { sm.appendLog(it) }).getOrElse { err ->
            monitorJob.cancel()
            sm.markError(
                engine = VpnEngineType.TOR,
                code = "TOR_BOOTSTRAP_FAILED",
                title = "Tor Bootstrap Failed",
                message = err.message ?: "Tor could not complete circuit bootstrap.",
                remediation = "Check network access or try Aether MASQUE (HTTP/2)."
            )
            return
        }
        monitorJob.cancel()

        attachHevTunAndVerify(
            request = request,
            socksPort = socksPort,
            endpointLabel = "Tor 3-Hop Circuit",
            protocolLabel = "Tor VPN (TCP + Tor DNS)",
            udpOverUdp = false
        )

        // Verify real Tor exit IP through Tor SOCKS5
        serviceScope.launch {
            val (exitIp, isTor) = ipDetector.verifyTorExit(socksPort)
            torRunner.updateExitIp(exitIp, isTor)
            if (!exitIp.isNullOrBlank()) {
                val cur = sm.state.value as? TunnelState.Connected
                if (cur != null) sm.updateMetrics(cur.metrics, exitIp = exitIp)
            }
        }
    }

    private fun attachHevTunAndVerify(
        request: VpnStartRequest,
        socksPort: Int,
        endpointLabel: String,
        protocolLabel: String,
        udpOverUdp: Boolean
    ): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine
        sm.updateStage(request.engine, ConnectionStage.ESTABLISHING_TUN, 85, "Bridging Android TUN to 127.0.0.1:$socksPort…")

        val tun = establishTunInterface(
            ipv4 = "172.19.0.1",
            ipv6 = if (request.enableIpv6) "fd00:0:0:1::1" else "",
            dnsPrimary = request.dnsPrimary,
            dnsSecondary = request.dnsSecondary,
            mtu = request.mtu,
            disallowSelf = true, // Essential: prevents child processes (Aether/sing-box/Tor) from looping into TUN!
            splitMode = request.splitTunnelMode,
            splitPackages = request.splitTunnelPackages
        ) ?: run {
            sm.markError(request.engine, "TUN_DENIED", "TUN Interface Unavailable", "VpnService consent denied or another Always-On VPN is active.")
            teardownEnginesOnly()
            return false
        }
        tunInterface = tun

        val started = hevBridge.start(
            tunFd = tun.fd,
            socksPort = socksPort,
            mtu = request.mtu,
            enableIpv6 = request.enableIpv6,
            udpOverUdp = udpOverUdp
        )
        if (!started) {
            sm.markError(request.engine, "TUN_BRIDGE_FAILED", "TUN Bridge Failed", "hev-socks5-tunnel failed to start on TUN fd.")
            teardownEnginesOnly()
            return false
        }

        sm.markConnected(
            engine = request.engine,
            endpointLabel = endpointLabel,
            protocolLabel = protocolLabel,
            localSocksPort = socksPort
        )
        updateNotification("Connected • $protocolLabel")
        startHevMetricsLoop(request)
        refreshExitIpAsync(localSocksPort = socksPort)
        return true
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
                splitPackages.filter { it != packageName }.forEach { pkg ->
                    runCatching { builder.addAllowedApplication(pkg) }
                }
            }
            SplitTunnelMode.BYPASS_SELECTED -> {
                if (disallowSelf) runCatching { builder.addDisallowedApplication(packageName) }
                splitPackages.forEach { pkg -> runCatching { builder.addDisallowedApplication(pkg) } }
            }
            SplitTunnelMode.ALL_APPS -> {
                if (disallowSelf) runCatching { builder.addDisallowedApplication(packageName) }
            }
        }

        return runCatching { builder.establish() }.getOrNull()
    }

    private fun startHevMetricsLoop(request: VpnStartRequest) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var prevUp = 0L
            var prevDown = 0L
            while (isActive) {
                delay(1_000L)
                val alive = when (request.engine) {
                    VpnEngineType.AETHER_MASQUE, VpnEngineType.AUTO_BEST -> aetherRunner.isAlive()
                    VpnEngineType.SING_BOX -> singBoxRunner.isAlive()
                    VpnEngineType.TOR -> torRunner.isAlive()
                    else -> true
                }
                if (!alive) {
                    CyberMuxVpnRuntime.stateMachine.appendLog("[VPN] Engine subprocess exited unexpectedly.")
                    if (request.autoReconnect) {
                        scheduleReconnect(request, "Engine process exited")
                    } else {
                        CyberMuxVpnRuntime.stateMachine.markError(
                            request.engine,
                            "PROCESS_EXITED",
                            "Engine Disconnected",
                            "The active tunnel process stopped unexpectedly."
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
                CyberMuxVpnRuntime.stateMachine.updateMetrics(
                    current.metrics.copy(
                        uploadBytesPerSec = upRate,
                        downloadBytesPerSec = downRate,
                        totalUploadBytes = up,
                        totalDownloadBytes = down
                    )
                )
            }
        }
    }

    private fun startDirectWarpMetricsLoop(dpRef: () -> DirectWarpDataPlane?, latencyMs: Int) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var prevUp = 0L
            var prevDown = 0L
            while (isActive) {
                delay(1_000L)
                val dp = dpRef() ?: break
                val up = dp.bytesUp.get()
                val down = dp.bytesDown.get()
                val upRate = (up - prevUp).coerceAtLeast(0L)
                val downRate = (down - prevDown).coerceAtLeast(0L)
                prevUp = up
                prevDown = down
                val ageSec = if (dp.sessionStartedAtMs > 0) (System.currentTimeMillis() - dp.sessionStartedAtMs) / 1000L else 0L
                CyberMuxVpnRuntime.stateMachine.updateMetrics(
                    TunnelMetrics(
                        uploadBytesPerSec = upRate,
                        downloadBytesPerSec = downRate,
                        totalUploadBytes = up,
                        totalDownloadBytes = down,
                        latencyMs = latencyMs,
                        handshakeAgeSec = ageSec
                    )
                )
            }
        }
    }

    private fun refreshExitIpAsync(localSocksPort: Int?) {
        serviceScope.launch {
            delay(1_200L)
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
        activeJob?.cancel()
        teardownEnginesOnly()
        activeJob = serviceScope.launch {
            for (attempt in 1..3) {
                sm.markReconnecting(request.engine, attempt, reason)
                delay(VpnStateMachine.reconnectBackoffMs(attempt))
                sm.appendLog("[VPN] Auto-reconnect attempt $attempt/3…")
                launchTunnel(request)
                return@launch
            }
        }
    }

    private fun registerNetworkMonitorIfNeeded(request: VpnStartRequest) {
        if (!request.autoReconnect || networkCallback != null) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                if (CyberMuxVpnRuntime.stateMachine.state.value is TunnelState.Connected) {
                    CyberMuxVpnRuntime.stateMachine.appendLog("[VPN] Physical network lost — waiting to reconnect…")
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
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private fun teardownEnginesOnly() {
        statsJob?.cancel()
        statsJob = null
        warpDataPlane?.stop()
        warpDataPlane = null
        hevBridge.stop()
        aetherRunner.stop()
        singBoxRunner.stop()
        torRunner.stop()
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun stopActiveTunnel() {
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
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("CyberMux")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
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
