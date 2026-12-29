package com.cybermux.vpn.engines

import com.cybermux.core.model.ChainCompatibility
import com.cybermux.core.model.EngineAvailabilityStatus
import com.cybermux.core.model.EngineLifecycleStage
import com.cybermux.core.model.PsiphonConfigSource
import com.cybermux.core.model.TunnelMetrics
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class EngineRegistryAndChainTest {

    private fun createMockNativeDir(vararg libNames: String): File {
        val dir = createTempDirectory("muxvpn-native-test-").toFile()
        libNames.forEach { name ->
            File(dir, name).writeBytes(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()))
        }
        return dir
    }

    @Test
    fun `registry honestly reports missing native libraries and blocked Psiphon provider status`() {
        val emptyDir = createMockNativeDir()
        try {
            val descriptors = EngineRegistry.evaluate(
                EngineRegistrySnapshotInput(
                    nativeLibDir = emptyDir,
                    psiphonClassLoaded = false,
                    psiphonConfigSource = PsiphonConfigSource.UNCONFIGURED,
                    hasSingBoxProfile = false,
                    hasPersonalWorker = false,
                    hasTorGeoIp = false,
                    tunnelState = TunnelState.Disconnected
                )
            )
            val byType = descriptors.associateBy { it.engineType }

            assertEquals(EngineAvailabilityStatus.NATIVE_LIB_MISSING, byType[VpnEngineType.AETHER_MASQUE]!!.availability)
            assertEquals(EngineLifecycleStage.SOURCE_INCLUDED, byType[VpnEngineType.AETHER_MASQUE]!!.lifecycleStage)

            assertEquals(EngineAvailabilityStatus.NATIVE_LIB_MISSING, byType[VpnEngineType.PSIPHON]!!.availability)
            assertEquals(EngineAvailabilityStatus.NATIVE_LIB_MISSING, byType[VpnEngineType.TOR]!!.availability)
            assertEquals(EngineAvailabilityStatus.NATIVE_LIB_MISSING, byType[VpnEngineType.SING_BOX]!!.availability)

            // WARP still has pure-Kotlin Direct Noise_IKpsk2 fallback
            assertEquals(EngineAvailabilityStatus.READY, byType[VpnEngineType.WARP_WIREGUARD]!!.availability)
            assertFalse(byType[VpnEngineType.WARP_WIREGUARD]!!.nativeLibraryPresent)
        } finally {
            emptyDir.deleteRecursively()
        }
    }

    @Test
    fun `registry distinguishes BLOCKED_BY_PROVIDER, NEEDS_CONFIGURATION, READY, TUNNEL_CONNECTED, and TRAFFIC_VERIFIED`() {
        val fullDir = createMockNativeDir(
            "libsingbox.so",
            "libaether.so",
            "libtor.so",
            "libhev-socks5-tunnel.so",
            "libgojni.so"
        )
        try {
            // Unconfigured Psiphon, sing-box, Personal Worker
            val base = EngineRegistry.evaluate(
                EngineRegistrySnapshotInput(
                    nativeLibDir = fullDir,
                    psiphonClassLoaded = true,
                    psiphonConfigSource = PsiphonConfigSource.UNCONFIGURED,
                    hasSingBoxProfile = false,
                    hasPersonalWorker = false,
                    hasTorGeoIp = true,
                    tunnelState = TunnelState.Disconnected
                )
            ).associateBy { it.engineType }

            assertEquals(EngineAvailabilityStatus.BLOCKED_BY_PROVIDER, base[VpnEngineType.PSIPHON]!!.availability)
            assertEquals(EngineLifecycleStage.ENGINE_INITIALIZED, base[VpnEngineType.PSIPHON]!!.lifecycleStage)
            assertEquals(EngineAvailabilityStatus.NEEDS_CONFIGURATION, base[VpnEngineType.SING_BOX]!!.availability)
            assertEquals(EngineAvailabilityStatus.NEEDS_CONFIGURATION, base[VpnEngineType.PERSONAL_WORKER]!!.availability)
            assertEquals(EngineAvailabilityStatus.READY, base[VpnEngineType.TOR]!!.availability)
            assertEquals(EngineLifecycleStage.CONFIG_VALID, base[VpnEngineType.TOR]!!.lifecycleStage)

            // Connected without verified traffic -> TUNNEL_CONNECTED
            val tunnelOnly = EngineRegistry.evaluate(
                EngineRegistrySnapshotInput(
                    nativeLibDir = fullDir,
                    psiphonClassLoaded = true,
                    psiphonConfigSource = PsiphonConfigSource.BUILD_EMBEDDED,
                    hasSingBoxProfile = true,
                    hasPersonalWorker = true,
                    hasTorGeoIp = true,
                    tunnelState = TunnelState.Connected(
                        engine = VpnEngineType.AUTO_BEST,
                        endpointLabel = "162.159.192.1:2408",
                        protocolLabel = "WARP",
                        connectedAtEpochMs = 1_000L,
                        metrics = TunnelMetrics(),
                        verifiedTraffic = false
                    ),
                    activeUnderlyingEngine = VpnEngineType.WARP_WIREGUARD
                )
            ).associateBy { it.engineType }

            assertEquals(EngineAvailabilityStatus.READY, tunnelOnly[VpnEngineType.PSIPHON]!!.availability)
            assertEquals(EngineAvailabilityStatus.READY, tunnelOnly[VpnEngineType.SING_BOX]!!.availability)
            assertEquals(EngineAvailabilityStatus.READY, tunnelOnly[VpnEngineType.PERSONAL_WORKER]!!.availability)
            assertEquals(EngineLifecycleStage.TUNNEL_CONNECTED, tunnelOnly[VpnEngineType.WARP_WIREGUARD]!!.lifecycleStage)
            assertTrue(tunnelOnly[VpnEngineType.WARP_WIREGUARD]!!.isConnected)

            // Connected WITH verified traffic -> TRAFFIC_VERIFIED
            val verified = EngineRegistry.evaluate(
                EngineRegistrySnapshotInput(
                    nativeLibDir = fullDir,
                    psiphonClassLoaded = true,
                    psiphonConfigSource = PsiphonConfigSource.BUILD_EMBEDDED,
                    hasSingBoxProfile = true,
                    hasPersonalWorker = true,
                    hasTorGeoIp = true,
                    tunnelState = TunnelState.Connected(
                        engine = VpnEngineType.TOR,
                        endpointLabel = "127.0.0.1:9050",
                        protocolLabel = "Tor",
                        connectedAtEpochMs = 1_000L,
                        metrics = TunnelMetrics(latencyMs = 120),
                        verifiedTraffic = true
                    )
                )
            ).associateBy { it.engineType }
            assertEquals(EngineLifecycleStage.TRAFFIC_VERIFIED, verified[VpnEngineType.TOR]!!.lifecycleStage)
        } finally {
            fullDir.deleteRecursively()
        }
    }

    @Test
    fun `chain compatibility matrix enforces honest protocol boundaries`() {
        // Supported chains
        assertEquals(ChainCompatibility.SUPPORTED, EngineChainCompatibilityMatrix.evaluate(VpnEngineType.WARP_WIREGUARD, VpnEngineType.TOR).compatibility)
        assertEquals(ChainCompatibility.SUPPORTED, EngineChainCompatibilityMatrix.evaluate(VpnEngineType.AETHER_MASQUE, VpnEngineType.TOR).compatibility)
        assertEquals(ChainCompatibility.SUPPORTED, EngineChainCompatibilityMatrix.evaluate(VpnEngineType.PERSONAL_WORKER, VpnEngineType.TOR).compatibility)
        assertEquals(ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG, EngineChainCompatibilityMatrix.evaluate(VpnEngineType.WARP_WIREGUARD, VpnEngineType.PSIPHON).compatibility)
        assertEquals(ChainCompatibility.SUPPORTED_NEEDS_PROVIDER_CONFIG, EngineChainCompatibilityMatrix.evaluate(VpnEngineType.PSIPHON, VpnEngineType.TOR).compatibility)

        // Explicitly rejected protocol incompatibilities
        val rejectedPairs = listOf(
            VpnEngineType.PSIPHON to VpnEngineType.WARP_WIREGUARD,
            VpnEngineType.PSIPHON to VpnEngineType.PSIPHON,
            VpnEngineType.TOR to VpnEngineType.WARP_WIREGUARD,
            VpnEngineType.TOR to VpnEngineType.TOR,
            VpnEngineType.PERSONAL_WORKER to VpnEngineType.WARP_WIREGUARD,
            VpnEngineType.WARP_WIREGUARD to VpnEngineType.AETHER_MASQUE,
            VpnEngineType.AUTO_BEST to VpnEngineType.TOR,
            VpnEngineType.WARP_WIREGUARD to VpnEngineType.WARP_WIREGUARD
        )
        rejectedPairs.forEach { (h1, h2) ->
            val spec = EngineChainCompatibilityMatrix.evaluate(h1, h2)
            assertEquals(
                "Expected $h1 -> $h2 to be NOT_TECHNICALLY_SUPPORTED",
                ChainCompatibility.NOT_TECHNICALLY_SUPPORTED,
                spec.compatibility
            )
        }

        val withoutPsiphon = EngineChainCompatibilityMatrix.selectableChains(psiphonConfigured = false)
        assertTrue(withoutPsiphon.none { it.hop1 == VpnEngineType.PSIPHON || it.hop2 == VpnEngineType.PSIPHON })
        val withPsiphon = EngineChainCompatibilityMatrix.selectableChains(psiphonConfigured = true)
        assertTrue(withPsiphon.size > withoutPsiphon.size)
    }

    @Test
    fun `chain manager starts hops in order, prevents port conflicts, rolls back on failure, and stops in reverse`() = runTest {
        val events = mutableListOf<String>()
        val manager = EngineChainManager(verifySocks5Port = { _, _, alive -> alive() })

        // 1. Incompatible chain rejected before starting anything
        val bad = manager.startChain(
            hop1 = VpnEngineType.PSIPHON,
            hop2 = VpnEngineType.PSIPHON,
            startHop1 = { events += "bad-h1"; Result.success(2100) },
            isHop1Alive = { true },
            stopHop1 = { events += "stop-bad-h1" },
            startHop2 = { events += "bad-h2"; Result.success(2101) },
            isHop2Alive = { true },
            stopHop2 = { events += "stop-bad-h2" }
        )
        assertTrue(bad.isFailure)
        assertTrue(events.isEmpty())

        // 2. Port collision (hop2 returns same port as hop1) must fail and tear down both hops cleanly
        val collide = manager.startChain(
            hop1 = VpnEngineType.WARP_WIREGUARD,
            hop2 = VpnEngineType.TOR,
            startHop1 = { events += "start-h1"; Result.success(2180) },
            isHop1Alive = { true },
            stopHop1 = { events += "stop-h1" },
            startHop2 = { upstream -> events += "start-h2($upstream)"; Result.success(2180) },
            isHop2Alive = { true },
            stopHop2 = { events += "stop-h2" }
        )
        assertTrue(collide.isFailure)
        assertTrue(events.contains("stop-h1"))
        assertTrue(events.contains("stop-h2"))
        assertNull(manager.activeSession)

        // 3. Hop 2 failure must roll back Hop 1
        events.clear()
        val hop2Fail = manager.startChain(
            hop1 = VpnEngineType.WARP_WIREGUARD,
            hop2 = VpnEngineType.TOR,
            startHop1 = { events += "start-h1"; Result.success(2180) },
            isHop1Alive = { true },
            stopHop1 = { events += "stop-h1" },
            startHop2 = { Result.failure(IllegalStateException("Tor guard blocked")) },
            isHop2Alive = { false },
            stopHop2 = { events += "stop-h2" }
        )
        assertTrue(hop2Fail.isFailure)
        assertEquals(listOf("start-h1", "stop-h2", "stop-h1"), events)

        // 4. Successful ordered startup + reverse teardown
        events.clear()
        val ok = manager.startChain(
            hop1 = VpnEngineType.WARP_WIREGUARD,
            hop2 = VpnEngineType.TOR,
            startHop1 = { events += "start-h1"; Result.success(2180) },
            isHop1Alive = { true },
            stopHop1 = { events += "stop-h1" },
            startHop2 = { upstream ->
                assertEquals(2180, upstream)
                events += "start-h2($upstream)"
                Result.success(2280)
            },
            isHop2Alive = { true },
            stopHop2 = { events += "stop-h2" }
        )
        assertTrue(ok.isSuccess)
        val session = ok.getOrThrow()
        assertEquals(2180, session.hop1SocksPort)
        assertEquals(2280, session.exitSocksPort)
        assertNotNull(manager.activeSession)

        manager.stopChain()
        assertNull(manager.activeSession)
        assertEquals(listOf("start-h1", "start-h2(2180)", "stop-h2", "stop-h1"), events)
    }
}
