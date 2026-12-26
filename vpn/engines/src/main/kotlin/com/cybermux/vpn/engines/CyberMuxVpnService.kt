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
import com.cybermux.core.model.AetherScanMode
import com.cybermux.core.model.ConnectionStage
import com.cybermux.core.model.ProxyProfile
import com.cybermux.core.model.SplitTunnelMode
import com.cybermux.core.model.TunnelHealth
import com.cybermux.core.model.TunnelMetrics
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import com.cybermux.core.network.CyberHttpFactory
import com.cybermux.core.network.EndpointPingTester
import com.cybermux.core.network.PublicIpDetector
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.core.security.SecretRedactor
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
    val aetherFragmentH2: Boolean = true,
    val nat64Country: String = "auto",
    val exitLocationFilter: String = "",
    val profileJson: String = "",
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
    val privacyMinimalLogs: Boolean = true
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
 * Production Android VpnService supporting all verified CyberMux engines:
 * - AUTO_BEST: Smart Connection with real tunnel verification & safe fallback chain
 *   (WARP Clean IP -> Aether MASQUE H3 -> Aether MASQUE H2 + TLS Fragmentation -> Saved sing-box profile)
 * - WARP_WIREGUARD: Pure-Kotlin Noise_IKpsk2 DirectWarpDataPlane (with pre-TUN DNS resolution,
 *   RFC 6479 replay window, PSK & WARP client_id support, and stall recovery)
 * - AETHER_MASQUE: Official CluvexStudio/Aether v2.5.0 bridged via hev-socks5-tunnel
 * - SING_BOX: Official SagerNet/sing-box v1.14.11 with zero-DNS-leak DoH bridged via hev-socks5-tunnel
 * - TOR: Official Guardian Project tor-android 0.4.9.5 bridged via hev-socks5-tunnel + mapdns (zero DNS leak)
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
    private lateinit var ipDetector: PublicIpDetector
    private lateinit var pingTester: EndpointPingTester
    private lateinit var warpEnrollment: WarpEnrollmentClient

    @Volatile
    private var activeUnderlyingEngine: VpnEngineType? = null

    @Volatile
    private var lastRequest: VpnStartRequest? = null

    @Volatile
    private var lastPhysicalNetworkHandle: Long? = null

    private val reconnectAttempts = AtomicInteger(0)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        hevBridge = HevTunBridge(this)
        aetherRunner = AetherEngineRunner(this)
        singBoxRunner = SingBoxEngineRunner(this)
        torRunner = CyberMuxVpnRuntime.ensureTorRunner(this)
        val http = CyberHttpFactory.createBaseClient()
        ipDetector = PublicIpDetector(http)
        pingTester = EndpointPingTester(http)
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
            sm.beginConnecting(request.engine, ConnectionStage.PREPARING, "Checking active network…")
            logSafe("[VPN] Starting engine=${request.engine.name}", always = true)

            if (!hasPhysicalInternet()) {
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
                    VpnEngineType.SING_BOX -> startSingBox(request, failToStateMachine = true)
                    VpnEngineType.TOR -> startTorVpn(request)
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
                            remediation = "Run Clean IP Scan, try Aether MASQUE (HTTP/2), or check your profile."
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
                    remediation = "Run Clean IP Scan or switch to Aether MASQUE (HTTP/2)."
                )
                teardownEnginesOnly()
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        }
    }

    /**
     * Smart Connection: checks available engines and verified paths in safe priority order,
     * cleans up between attempts, and only marks Connected after real tunnel traffic is verified.
     */
    private suspend fun startAutoBest(request: VpnStartRequest): Boolean {
        val sm = CyberMuxVpnRuntime.stateMachine

        // 1. Try direct WARP WireGuard when a Clean IP endpoint was scanned/selected
        if (request.endpointAddress.isNotBlank()) {
            logSafe("[SmartConnect] Trying verified WARP endpoint ${request.endpointAddress}", always = true)
            sm.updateStage(VpnEngineType.AUTO_BEST, ConnectionStage.PROBING, 22, "Testing WARP on ${request.endpointAddress}…")
            val wgOk = runCatching { startWarpWireGuard(request, failToStateMachine = false) }.getOrDefault(false)
            if (wgOk) return true
            teardownEnginesOnly()
        }

        // 2. Try Aether MASQUE HTTP/3 (QUIC) with auto edge scan (never passing WireGuard :2408 port!)
        logSafe("[SmartConnect] Trying Aether MASQUE (HTTP/3 QUIC)…", always = true)
        sm.updateStage(VpnEngineType.AUTO_BEST, ConnectionStage.HANDSHAKING, 42, "Connecting Aether MASQUE (HTTP/3)…")
        val h3Ok = runCatching {
            startAether(
                request.copy(aetherMode = AetherProtocolMode.MASQUE_H3, endpointAddress = ""),
                failToStateMachine = false
            )
        }.getOrDefault(false)
        if (h3Ok) return true
        teardownEnginesOnly()

        // 3. Fallback to Aether MASQUE HTTP/2 (TCP/443 + TLS ClientHello fragmentation for filtered networks)
        logSafe("[SmartConnect] Falling back to Aether MASQUE (HTTP/2 TCP + Fragment)…", always = true)
        sm.updateStage(VpnEngineType.AUTO_BEST, ConnectionStage.HANDSHAKING, 65, "Trying Aether MASQUE (HTTP/2 TCP)…")
        val h2Ok = runCatching {
            startAether(
                request.copy(aetherMode = AetherProtocolMode.MASQUE_H2, endpointAddress = "", aetherFragmentH2 = true),
                failToStateMachine = request.profileJson.isBlank()
            )
        }.getOrDefault(false)
        if (h2Ok) return true
        teardownEnginesOnly()

        // 4. Optional fallback: if user saved a sing-box profile, try it as final verified engine
        val savedSingBox = request.profileJson.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { CyberHttpFactory.json.decodeFromString(ProxyProfile.serializer(), raw) }
                .getOrNull()?.takeIf { it.engineType == VpnEngineType.SING_BOX }
        }
        if (savedSingBox != null) {
            logSafe("[SmartConnect] Falling back to saved sing-box profile '${savedSingBox.name}'…", always = true)
            sm.updateStage(VpnEngineType.AUTO_BEST, ConnectionStage.HANDSHAKING, 80, "Trying saved profile (${savedSingBox.name})…")
            return startSingBox(request, failToStateMachine = true)
        }

        return false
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

        // CRITICAL FIX: Resolve endpoint hostname BEFORE establishing TUN so DNS never deadlocks inside TUN!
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
            disallowSelf = false, // Direct socket is protected via protect(udpSocket); app HTTP probes verify the live TUN!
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

        // CRITICAL FIX: Verify real IP traffic passes through the WireGuard TUN before marking Connected!
        sm.updateStage(request.engine, ConnectionStage.VERIFYING, 90, "Verifying live traffic through WireGuard tunnel…")
        delay(300L)
        val probe = pingTester.measureHttpsRtt(
            url = "https://1.1.1.1/cdn-cgi/trace",
            fallbackUrl = "https://www.gstatic.com/generate_204",
            localSocksPort = null,
            targetLabel = "$host:$port"
        )
        if (probe.status != com.cybermux.core.model.PingTestStatus.SUCCESS) {
            logSafe("[WARP] Handshake succeeded (${handshakeLatency}ms) but end-to-end tunnel probe failed: ${probe.errorMessage}", always = true)
            teardownEnginesOnly()
            if (failToStateMachine) {
                sm.markError(
                    engine = request.engine,
                    code = "TUNNEL_NO_TRAFFIC",
                    title = "Tunnel Did Not Carry Traffic",
                    message = "WireGuard handshake succeeded, but HTTPS connectivity check through the tunnel failed (${probe.errorMessage ?: "timeout"}).",
                    remediation = "Your ISP may drop WireGuard data packets after handshake. Try Aether MASQUE (HTTP/2)."
                )
            }
            return false
        }

        val protocolLabel = if (importedWg != null) "WireGuard (${importedProfile?.name ?: "Custom"})" else "WARP WireGuard"
        val verifiedLatency = probe.latencyMs ?: handshakeLatency
        sm.markConnected(
            engine = VpnEngineType.WARP_WIREGUARD,
            endpointLabel = "$host:$port",
            protocolLabel = protocolLabel,
            latencyMs = verifiedLatency,
            activeProfileName = importedProfile?.name,
            verifiedTraffic = true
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
                    remediation = "Try MASQUE (HTTP/2 TCP) with TLS Fragmentation if QUIC/UDP is filtered."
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
        sm.updateStage(request.engine, ConnectionStage.BOOTSTRAPPING_TOR, 15, "Bootstrapping Tor network (0%)…")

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
            onLog = { logSafe(it) }
        ).getOrElse { err ->
            monitorJob.cancel()
            sm.markError(
                engine = VpnEngineType.TOR,
                code = "TOR_BOOTSTRAP_FAILED",
                title = "Tor Bootstrap Failed",
                message = err.message ?: "Tor could not complete circuit bootstrap.",
                remediation = "Your ISP may block public Tor directory authorities. Try Aether MASQUE (HTTP/2)."
            )
            return false
        }
        monitorJob.cancel()

        activeUnderlyingEngine = VpnEngineType.TOR
        // CRITICAL FIX: Tor VPN uses hev-socks5-tunnel `mapdns` so DNS resolves remotely through Tor's SOCKS5!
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

        serviceScope.launch {
            val (exitIp, isTor) = ipDetector.verifyTorExit(socksPort)
            torRunner.updateExitIp(exitIp, isTor)
            if (!exitIp.isNullOrBlank()) {
                val cur = sm.state.value as? TunnelState.Connected
                if (cur != null) sm.updateMetrics(cur.metrics, exitIp = exitIp)
            }
        }
        return true
    }

    /**
     * Verifies real traffic flows through 127.0.0.1:[socksPort] BEFORE opening Android TUN and
     * reporting TunnelState.Connected — prevents false-positive "Connected" indicators when upstream is dead!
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

        // 1. Verify genuine end-to-end HTTPS traffic through local SOCKS5 BEFORE claiming Connected!
        sm.updateStage(request.engine, ConnectionStage.VERIFYING, 82, "Verifying real internet traffic through $protocolLabel…")
        val verifyUrl = if (actualEngine == VpnEngineType.TOR) {
            "https://check.torproject.org/api/ip"
        } else {
            "https://www.gstatic.com/generate_204"
        }
        val probe = pingTester.measureHttpsRtt(
            url = verifyUrl,
            fallbackUrl = "https://1.1.1.1/cdn-cgi/trace",
            localSocksPort = socksPort,
            targetLabel = endpointLabel
        )
        if (probe.status != com.cybermux.core.model.PingTestStatus.SUCCESS) {
            logSafe("[VPN] Traffic verification failed on $protocolLabel: ${probe.errorMessage}", always = true)
            teardownEnginesOnly()
            if (failToStateMachine) {
                sm.markError(
                    engine = actualEngine,
                    code = "TRAFFIC_VERIFY_FAILED",
                    title = "No Internet Through Tunnel",
                    message = "$protocolLabel started locally, but live connectivity check failed (${probe.errorMessage ?: "timeout"}).",
                    remediation = "Upstream server or transport is blocked/unreachable. Try Smart Auto or another profile."
                )
            }
            return false
        }

        // 2. Establish Android TUN interface and attach hev-socks5-tunnel bridge
        sm.updateStage(request.engine, ConnectionStage.ESTABLISHING_TUN, 92, "Routing device traffic via TUN…")
        val effectiveDnsPrimary = if (useMapDns) HevTunnelConfigGenerator.TOR_MAPDNS_ADDRESS else request.dnsPrimary
        val effectiveDnsSecondary = if (useMapDns) "" else request.dnsSecondary

        val tun = establishTunInterface(
            ipv4 = "172.19.0.1",
            ipv6 = if (request.enableIpv6 && !useMapDns) "fd00:0:0:1::1" else "",
            dnsPrimary = effectiveDnsPrimary,
            dnsSecondary = effectiveDnsSecondary,
            mtu = request.mtu,
            disallowSelf = true, // Prevents child processes (Aether/sing-box/Tor) from looping into TUN
            splitMode = request.splitTunnelMode,
            splitPackages = request.splitTunnelPackages
        ) ?: run {
            teardownEnginesOnly()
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
            if (failToStateMachine) {
                sm.markError(actualEngine, "TUN_BRIDGE_FAILED", "TUN Bridge Failed", "hev-socks5-tunnel failed to attach to TUN fd.")
            }
            return false
        }

        val verifiedLatency = probe.latencyMs
        sm.markConnected(
            engine = actualEngine,
            endpointLabel = endpointLabel,
            protocolLabel = protocolLabel,
            latencyMs = verifiedLatency,
            localSocksPort = socksPort,
            activeProfileName = activeProfileName,
            verifiedTraffic = true
        )
        updateNotification("Connected • $protocolLabel${verifiedLatency?.let { " (${it}ms)" }.orEmpty()}")
        startHevMetricsLoop(request = request, underlyingEngine = actualEngine, socksPort = socksPort)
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
                val allowed = splitPackages.filter { it.isNotBlank() && it != packageName }
                if (allowed.isNotEmpty()) {
                    allowed.forEach { pkg -> runCatching { builder.addAllowedApplication(pkg) } }
                } else if (disallowSelf) {
                    // Guard: never allow empty ONLY_SELECTED list to loop subprocess proxies into TUN!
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
                    VpnEngineType.SING_BOX -> singBoxRunner.isAlive()
                    VpnEngineType.TOR -> torRunner.isAlive()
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

                // Periodic tunnel health check every 45s (lightweight 204 probe)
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
                CyberMuxVpnRuntime.stateMachine.updateMetrics(
                    TunnelMetrics(
                        uploadBytesPerSec = upRate,
                        downloadBytesPerSec = downRate,
                        totalUploadBytes = up,
                        totalDownloadBytes = down,
                        latencyMs = initialLatencyMs,
                        handshakeAgeSec = ageSec,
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

    /**
     * Fixed stateful auto-reconnect with bounded exponential backoff (max 3 attempts).
     * Never cancels its own coroutine and cleanly tears down stale tunnels between attempts.
     */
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

    /**
     * Monitors underlying physical network switches (Wi-Fi <-> Cellular).
     * Automatically triggers clean tunnel re-establishment on network handoff when Auto-Reconnect is enabled.
     */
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
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun stopActiveTunnel() {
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
