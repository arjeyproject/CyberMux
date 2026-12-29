package com.cybermux.vpn.engines

import com.cybermux.core.model.ChainCompatibility
import com.cybermux.core.model.EngineChainSpec
import com.cybermux.core.model.VpnEngineType

/**
 * Protocol-audited compatibility matrix for multi-hop engine chaining in MuxVpn.
 *
 * Every entry reflects verified upstream transport capabilities:
 * - Psiphon `goptlib` local SOCKS5 supports TCP CONNECT only (NO SOCKS5 UDP ASSOCIATE).
 * - `PsiphonTunnel.INSTANCE` is a process-global singleton in Go MobileLibrary.
 * - WireGuard / WARP require UDP datagrams and cannot traverse a TCP-only SOCKS5 proxy.
 * - Tor ORPort is pure TCP and accepts `Socks5Proxy` / `HTTPSProxy` upstreams cleanly.
 * - sing-box supports outbound `"detour"` through any local SOCKS5 listener for TCP protocols.
 */
object EngineChainCompatibilityMatrix {

    val allCombinations: List<EngineChainSpec> = listOf(
        // --- SUPPORTED CHAINS ---
        EngineChainSpec(
            id = "warp_to_psiphon",
            hop1 = VpnEngineType.WARP_WIREGUARD,
            hop2 = VpnEngineType.PSIPHON,
            displayName = "WARP / WireGuard → Psiphon",
            mechanism = "sing-box native WG/WARP SOCKS5 (127.0.0.1:P1) → Psiphon UpstreamProxyURL → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG,
            reason = "WARP/WireGuard encapsulates UDP to Cloudflare/peer and exposes local SOCKS5; Psiphon dials through it via UpstreamProxyURL (TCP).",
            requiresMapDns = true,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "warp_to_tor",
            hop1 = VpnEngineType.WARP_WIREGUARD,
            hop2 = VpnEngineType.TOR,
            displayName = "WARP / WireGuard → Tor",
            mechanism = "sing-box native WG/WARP SOCKS5 (127.0.0.1:P1) → Tor Socks5Proxy → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED,
            reason = "Hides Tor guard connections behind Cloudflare WARP or a custom WireGuard server; Tor exits over 3-hop onion circuits.",
            requiresMapDns = true,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "warp_to_worker",
            hop1 = VpnEngineType.WARP_WIREGUARD,
            hop2 = VpnEngineType.PERSONAL_WORKER,
            displayName = "WARP / WireGuard → My Worker",
            mechanism = "sing-box native WG/WARP SOCKS5 (127.0.0.1:P1) → Personal Worker VLESS/Trojan-WS detour → TUN",
            compatibility = ChainCompatibility.SUPPORTED,
            reason = "Routes Personal Cloudflare Worker WebSocket TLS through WARP/WireGuard first hop.",
            requiresMapDns = false,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "warp_to_singbox",
            hop1 = VpnEngineType.WARP_WIREGUARD,
            hop2 = VpnEngineType.SING_BOX,
            displayName = "WARP / WireGuard → sing-box Profile",
            mechanism = "sing-box native WG/WARP SOCKS5 (127.0.0.1:P1) → sing-box outbound detour → TUN",
            compatibility = ChainCompatibility.SUPPORTED,
            reason = "Chains a WARP/WireGuard entry hop into any TCP-compatible sing-box VLESS/Trojan/VMess/SS profile.",
            requiresMapDns = false,
            supportsUdpExit = true
        ),
        EngineChainSpec(
            id = "aether_to_tor",
            hop1 = VpnEngineType.AETHER_MASQUE,
            hop2 = VpnEngineType.TOR,
            displayName = "Aether MASQUE → Tor",
            mechanism = "Aether MASQUE SOCKS5 (127.0.0.1:P1) → Tor Socks5Proxy → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED,
            reason = "Uses Aether MASQUE HTTP/3 or fragmented HTTP/2 to bypass Tor guard blocking, then builds Tor circuits.",
            requiresMapDns = true,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "aether_to_psiphon",
            hop1 = VpnEngineType.AETHER_MASQUE,
            hop2 = VpnEngineType.PSIPHON,
            displayName = "Aether MASQUE → Psiphon",
            mechanism = "Aether MASQUE SOCKS5 (127.0.0.1:P1) → Psiphon UpstreamProxyURL → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG,
            reason = "Aether MASQUE provides resilient Cloudflare entry transport for Psiphon.",
            requiresMapDns = true,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "aether_to_worker",
            hop1 = VpnEngineType.AETHER_MASQUE,
            hop2 = VpnEngineType.PERSONAL_WORKER,
            displayName = "Aether MASQUE → My Worker",
            mechanism = "Aether MASQUE SOCKS5 (127.0.0.1:P1) → Personal Worker detour → TUN",
            compatibility = ChainCompatibility.SUPPORTED,
            reason = "Routes Personal Worker WebSocket traffic through Aether MASQUE.",
            requiresMapDns = false,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "aether_to_singbox",
            hop1 = VpnEngineType.AETHER_MASQUE,
            hop2 = VpnEngineType.SING_BOX,
            displayName = "Aether MASQUE → sing-box Profile",
            mechanism = "Aether MASQUE SOCKS5 (127.0.0.1:P1) → sing-box outbound detour → TUN",
            compatibility = ChainCompatibility.SUPPORTED,
            reason = "Routes TCP-based sing-box profiles through Aether MASQUE first hop.",
            requiresMapDns = false,
            supportsUdpExit = true
        ),
        EngineChainSpec(
            id = "psiphon_to_tor",
            hop1 = VpnEngineType.PSIPHON,
            hop2 = VpnEngineType.TOR,
            displayName = "Psiphon → Tor",
            mechanism = "Psiphon SOCKS5 (127.0.0.1:P1) → Tor Socks5Proxy → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG,
            reason = "Psiphon bypasses censorship to reach Tor guards (TCP); Tor provides 3-hop onion exit anonymity.",
            requiresMapDns = true,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "psiphon_to_singbox",
            hop1 = VpnEngineType.PSIPHON,
            hop2 = VpnEngineType.SING_BOX,
            displayName = "Psiphon → sing-box (TCP Profiles)",
            mechanism = "Psiphon SOCKS5 (127.0.0.1:P1) → sing-box TCP outbound detour → TUN",
            compatibility = ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG,
            reason = "Chains Psiphon TCP SOCKS5 into VLESS/Trojan/VMess/Shadowsocks/SOCKS/HTTP profiles (rejects UDP-only Hysteria2/TUIC/WG).",
            requiresMapDns = false,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "psiphon_to_worker",
            hop1 = VpnEngineType.PSIPHON,
            hop2 = VpnEngineType.PERSONAL_WORKER,
            displayName = "Psiphon → My Worker",
            mechanism = "Psiphon SOCKS5 (127.0.0.1:P1) → Personal Worker VLESS/Trojan-WS detour → TUN",
            compatibility = ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG,
            reason = "Chains Psiphon TCP SOCKS5 into user-owned Cloudflare Worker WebSocket TLS tunnel.",
            requiresMapDns = false,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "singbox_to_tor",
            hop1 = VpnEngineType.SING_BOX,
            hop2 = VpnEngineType.TOR,
            displayName = "sing-box Profile → Tor",
            mechanism = "sing-box SOCKS5 (127.0.0.1:P1) → Tor Socks5Proxy → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED,
            reason = "Routes Tor guard traffic through any imported sing-box profile (VLESS, Trojan, VMess, WireGuard, Shadowsocks, etc.).",
            requiresMapDns = true,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "singbox_to_psiphon",
            hop1 = VpnEngineType.SING_BOX,
            hop2 = VpnEngineType.PSIPHON,
            displayName = "sing-box Profile → Psiphon",
            mechanism = "sing-box SOCKS5 (127.0.0.1:P1) → Psiphon UpstreamProxyURL → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG,
            reason = "Routes Psiphon outbound connections through any imported sing-box profile (including custom WireGuard .conf).",
            requiresMapDns = true,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "worker_to_tor",
            hop1 = VpnEngineType.PERSONAL_WORKER,
            hop2 = VpnEngineType.TOR,
            displayName = "My Worker → Tor",
            mechanism = "Personal Worker SOCKS5 (127.0.0.1:P1) → Tor Socks5Proxy → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED,
            reason = "Uses user-owned Cloudflare Worker (TCP:443 WebSocket) to reach Tor guards when direct Tor is blocked.",
            requiresMapDns = true,
            supportsUdpExit = false
        ),
        EngineChainSpec(
            id = "worker_to_psiphon",
            hop1 = VpnEngineType.PERSONAL_WORKER,
            hop2 = VpnEngineType.PSIPHON,
            displayName = "My Worker → Psiphon",
            mechanism = "Personal Worker SOCKS5 (127.0.0.1:P1) → Psiphon UpstreamProxyURL → MapDNS TUN",
            compatibility = ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG,
            reason = "Routes Psiphon through user-owned Cloudflare Worker TCP tunnel.",
            requiresMapDns = true,
            supportsUdpExit = false
        ),

        // --- EXPLICITLY NOT TECHNICALLY SUPPORTED (Honest Protocol Constraints) ---
        EngineChainSpec(
            id = "psiphon_to_warp",
            hop1 = VpnEngineType.PSIPHON,
            hop2 = VpnEngineType.WARP_WIREGUARD,
            displayName = "Psiphon → WARP / WireGuard",
            mechanism = "Incompatible (TCP-only SOCKS5 cannot carry UDP WireGuard)",
            compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
            reason = "WireGuard/WARP requires UDP datagrams, but psiphon-tunnel-core's local SOCKS5 (goptlib) supports TCP CONNECT only without SOCKS5 UDP ASSOCIATE. Use WARP → Psiphon or Psiphon → VLESS/Trojan instead."
        ),
        EngineChainSpec(
            id = "psiphon_to_psiphon",
            hop1 = VpnEngineType.PSIPHON,
            hop2 = VpnEngineType.PSIPHON,
            displayName = "Psiphon → Psiphon",
            mechanism = "Incompatible (Go MobileLibrary global singleton)",
            compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
            reason = "ca.psiphon.PsiphonTunnel enforces a single process-global INSTANCE backed by Go Psi state; running two Psiphon tunnels concurrently in one Android process is not supported upstream."
        ),
        EngineChainSpec(
            id = "tor_to_warp",
            hop1 = VpnEngineType.TOR,
            hop2 = VpnEngineType.WARP_WIREGUARD,
            displayName = "Tor → WARP / WireGuard",
            mechanism = "Incompatible (Tor SOCKS5 is TCP-only)",
            compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
            reason = "Tor circuits carry TCP streams only and cannot forward UDP WireGuard/WARP packets. Use WARP → Tor instead."
        ),
        EngineChainSpec(
            id = "tor_to_tor",
            hop1 = VpnEngineType.TOR,
            hop2 = VpnEngineType.TOR,
            displayName = "Tor → Tor",
            mechanism = "Unsupported (Tor-over-Tor degrades security & reliability)",
            compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
            reason = "Nesting Tor inside Tor doubles latency to 6 hops, breaks guard selection assumptions, and is discouraged by the Tor Project."
        ),
        EngineChainSpec(
            id = "worker_to_warp",
            hop1 = VpnEngineType.PERSONAL_WORKER,
            hop2 = VpnEngineType.WARP_WIREGUARD,
            displayName = "My Worker → WARP / WireGuard",
            mechanism = "Incompatible (Cloudflare Workers has no outbound raw UDP)",
            compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
            reason = "Cloudflare Workers cloudflare:sockets supports outbound TCP and port-53 DoH only, not arbitrary UDP WireGuard datagrams. Use WARP → My Worker instead."
        )
    )

    fun evaluate(hop1: VpnEngineType, hop2: VpnEngineType): EngineChainSpec {
        allCombinations.firstOrNull { it.hop1 == hop1 && it.hop2 == hop2 }?.let { return it }
        if (hop1 == VpnEngineType.AUTO_BEST || hop2 == VpnEngineType.AUTO_BEST) {
            return EngineChainSpec(
                id = "${hop1.name.lowercase()}_to_${hop2.name.lowercase()}",
                hop1 = hop1,
                hop2 = hop2,
                displayName = "${hop1.name} → ${hop2.name}",
                mechanism = "Unsupported (Smart Connect is a meta-selector)",
                compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
                reason = "Choose two concrete VPN engines for multi-hop chaining instead of Smart Connect."
            )
        }
        if (hop1 == hop2) {
            return EngineChainSpec(
                id = "${hop1.name.lowercase()}_to_${hop2.name.lowercase()}",
                hop1 = hop1,
                hop2 = hop2,
                displayName = "${hop1.name} → ${hop2.name}",
                mechanism = "Unsupported same-engine loop",
                compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
                reason = "Select two distinct compatible engines to form a verified multi-hop chain."
            )
        }
        if (hop2 == VpnEngineType.AETHER_MASQUE) {
            return EngineChainSpec(
                id = "${hop1.name.lowercase()}_to_aether",
                hop1 = hop1,
                hop2 = hop2,
                displayName = "${hop1.name} → Aether MASQUE",
                mechanism = "Unsupported (Aether v2.5.0 does not accept an upstream SOCKS5 proxy)",
                compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
                reason = "CluvexStudio Aether v2.5.0 CLI exposes local SOCKS5/HTTP listeners as Hop 1 but has no upstream proxy flag. Place Aether as Hop 1 instead."
            )
        }
        return EngineChainSpec(
            id = "${hop1.name.lowercase()}_to_${hop2.name.lowercase()}",
            hop1 = hop1,
            hop2 = hop2,
            displayName = "${hop1.name} → ${hop2.name}",
            mechanism = "Unverified combination",
            compatibility = ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
            reason = "This engine pairing is not verified as loop-free and protocol-compatible."
        )
    }

    fun selectableChains(psiphonConfigured: Boolean): List<EngineChainSpec> =
        allCombinations.filter { spec ->
            spec.compatibility == ChainCompatibility.SUPPORTED ||
                (spec.compatibility == ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG && psiphonConfigured)
        }

    fun allSupportedOrProviderGated(): List<EngineChainSpec> =
        allCombinations.filter { it.compatibility != ChainCompatibility.NOT_TECHNICALLY_SUPPORTED }

    fun unsupportedSpecs(): List<EngineChainSpec> =
        allCombinations.filter { it.compatibility == ChainCompatibility.NOT_TECHNICALLY_SUPPORTED }
}

/**
 * Result of starting a verified two-hop engine chain inside the single [CyberMuxVpnService].
 */
data class ActiveChainSession(
    val spec: EngineChainSpec,
    val hop1SocksPort: Int,
    val exitSocksPort: Int,
    val endpointLabel: String,
    val protocolLabel: String
)

/**
 * Centralized multi-hop orchestrator that coordinates startup order (`Hop 1 -> Verify Listener ->
 * Hop 2 with Hop 1 upstream -> Verify Exit Listener`), guarantees disjoint loopback ports, and
 * tears down hops in strict reverse order (`Hop 2 -> Hop 1`) on failure or disconnect.
 *
 * Uses ONE single Android VpnService owner ([CyberMuxVpnService]) so competing VPN services
 * can never be started and traffic cannot escape the chain.
 */
class EngineChainManager(
    private val verifySocks5Port: suspend (port: Int, timeoutMs: Long, isAlive: () -> Boolean) -> Boolean = { port, timeout, alive ->
        LoopbackPortAllocator.waitForSocks5Ready(port, timeout, alive)
    }
) {
    @Volatile
    var activeSession: ActiveChainSession? = null
        private set

    private var activeHop1Stopper: (() -> Unit)? = null
    private var activeHop2Stopper: (() -> Unit)? = null
    private var activeHop1AliveCheck: (() -> Boolean)? = null
    private var activeHop2AliveCheck: (() -> Boolean)? = null

    /**
     * Validates compatibility and executes deterministic ordered startup:
     * 1. Validate pair against [EngineChainCompatibilityMatrix].
     * 2. Start Hop 1 and wait for verified RFC 1928 SOCKS5 readiness on `127.0.0.1:hop1Port`.
     * 3. Start Hop 2 configured to route ALL outbound traffic via `socks5://127.0.0.1:hop1Port`
     *    on a guaranteed-distinct loopback port (`exitPort != hop1Port`).
     * 4. Wait for verified RFC 1928 SOCKS5 readiness on `127.0.0.1:exitPort`.
     * On any failure, automatically tears down started hops in reverse order.
     */
    suspend fun startChain(
        hop1: VpnEngineType,
        hop2: VpnEngineType,
        startHop1: suspend () -> Result<Int>,
        isHop1Alive: () -> Boolean,
        stopHop1: () -> Unit,
        startHop2: suspend (upstreamSocksPort: Int) -> Result<Int>,
        isHop2Alive: () -> Boolean,
        stopHop2: () -> Unit,
        onLog: (String) -> Unit = {}
    ): Result<ActiveChainSession> {
        stopChain()

        val spec = EngineChainCompatibilityMatrix.evaluate(hop1, hop2)
        if (spec.compatibility == ChainCompatibility.NOT_TECHNICALLY_SUPPORTED) {
            return Result.failure(IllegalArgumentException("Unsupported chain ${spec.displayName}: ${spec.reason}"))
        }

        onLog("[Chain] Starting Hop 1 (${hop1.name}) for ${spec.displayName}…")
        val hop1Port = startHop1().getOrElse { err ->
            runCatching { stopHop1() }
            return Result.failure(IllegalStateException("Chain Hop 1 (${hop1.name}) failed: ${err.message}", err))
        }
        activeHop1Stopper = stopHop1
        activeHop1AliveCheck = isHop1Alive

        val hop1Ready = verifySocks5Port(hop1Port, 8_000L, isHop1Alive)
        if (!hop1Ready || !isHop1Alive()) {
            stopChain()
            return Result.failure(
                IllegalStateException("Chain Hop 1 (${hop1.name}) bound port $hop1Port but failed SOCKS5 verification.")
            )
        }
        onLog("[Chain] Hop 1 (${hop1.name}) verified on 127.0.0.1:$hop1Port. Launching Hop 2 (${hop2.name})…")

        val exitPort = startHop2(hop1Port).getOrElse { err ->
            runCatching { stopHop2() }
            stopChain()
            return Result.failure(IllegalStateException("Chain Hop 2 (${hop2.name}) failed: ${err.message}", err))
        }
        activeHop2Stopper = stopHop2
        activeHop2AliveCheck = isHop2Alive

        if (exitPort == hop1Port || exitPort !in 1..65535) {
            stopChain()
            return Result.failure(
                IllegalStateException("Chain port conflict detected (Hop 1=$hop1Port, Hop 2=$exitPort). Aborted cleanly.")
            )
        }

        val hop2Ready = verifySocks5Port(exitPort, 10_000L, isHop2Alive)
        if (!hop2Ready || !isHop2Alive()) {
            stopChain()
            return Result.failure(
                IllegalStateException("Chain Hop 2 (${hop2.name}) bound port $exitPort but failed SOCKS5 verification.")
            )
        }

        val session = ActiveChainSession(
            spec = spec,
            hop1SocksPort = hop1Port,
            exitSocksPort = exitPort,
            endpointLabel = "${spec.displayName} (:$hop1Port → :$exitPort)",
            protocolLabel = "Chain • ${spec.displayName}"
        )
        activeSession = session
        onLog("[Chain] Both hops verified (${spec.displayName}: 127.0.0.1:$hop1Port → 127.0.0.1:$exitPort). Verifying end-to-end traffic…")
        return Result.success(session)
    }

    fun isChainHealthy(): Boolean {
        val h1 = activeHop1AliveCheck?.invoke() ?: false
        val h2 = activeHop2AliveCheck?.invoke() ?: false
        return activeSession != null && h1 && h2
    }

    /** Tears down Hop 2 first, then Hop 1, preventing orphan sockets or deadlocks. */
    fun stopChain() {
        val s2 = activeHop2Stopper
        val s1 = activeHop1Stopper
        activeHop2Stopper = null
        activeHop1Stopper = null
        activeHop2AliveCheck = null
        activeHop1AliveCheck = null
        activeSession = null
        if (s2 != null) runCatching { s2() }
        if (s1 != null) runCatching { s1() }
    }
}
