package com.cybermux.vpn.engines

import com.cybermux.core.model.ConnectionStage
import com.cybermux.core.model.TunnelMetrics
import com.cybermux.core.model.TunnelState
import com.cybermux.core.model.VpnEngineType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnStateMachineAndTorTest {

    @Test
    fun vpnStateMachine_tracksTruthfulTransitionsAndRecovery() {
        val sm = VpnStateMachine()
        assertEquals(TunnelState.Disconnected, sm.state.value)

        sm.beginConnecting(VpnEngineType.WARP_WIREGUARD, ConnectionStage.ENROLLING, "Enrolling…")
        val connecting = sm.state.value as TunnelState.Connecting
        assertEquals(ConnectionStage.ENROLLING, connecting.stage)
        assertEquals(25, connecting.progressPercent)

        sm.markConnected(
            engine = VpnEngineType.WARP_WIREGUARD,
            endpointLabel = "162.159.192.1:2408",
            protocolLabel = "WARP WireGuard",
            latencyMs = 42
        )
        val connected = sm.state.value as TunnelState.Connected
        assertEquals(42, connected.metrics.latencyMs)

        sm.updateMetrics(TunnelMetrics(uploadBytesPerSec = 1024, downloadBytesPerSec = 8192), exitIp = "104.28.1.2", colo = "FRA")
        val updated = sm.state.value as TunnelState.Connected
        assertEquals("104.28.1.2", updated.exitIp)
        assertEquals("FRA", updated.colo)

        sm.markReconnecting(VpnEngineType.WARP_WIREGUARD, 1, "Network changed")
        assertTrue(sm.state.value is TunnelState.Reconnecting)
        assertTrue(VpnStateMachine.reconnectBackoffMs(2) > VpnStateMachine.reconnectBackoffMs(1))

        sm.markError(VpnEngineType.WARP_WIREGUARD, "TIMEOUT", "Timeout", "Endpoint silent")
        assertTrue(sm.state.value is TunnelState.Error)

        sm.markDisconnected()
        assertEquals(TunnelState.Disconnected, sm.state.value)
    }

    @Test
    fun torOutputParser_parsesBootstrapNoticesAndCircuits() {
        val ev = TorOutputParser.parseBootstrapLine(
            "Dec 26 08:00:12.000 [notice] Bootstrapped 85% (ap_conn_done): Connected to a relay to build circuits"
        )
        assertNotNull(ev)
        assertEquals(85, ev!!.percent)
        assertEquals("ap_conn_done", ev.tag)

        val circuits = TorOutputParser.parseCircuitStatus(
            listOf(
                "250+circuit-status=",
                "12 BUILT \$AAAA~GuardDE,\$BBBB~MiddleNL,\$CCCC~ExitSE BUILD_FLAGS=NEED_CAPACITY PURPOSE=GENERAL",
                "13 EXTENDED \$DDDD~GuardFR PURPOSE=HS_CLIENT_REND",
                ".",
                "250 OK"
            )
        )
        assertEquals(2, circuits.size)
        assertEquals("12", circuits[0].id)
        assertEquals("BUILT", circuits[0].status)
        assertEquals(listOf("GuardDE", "MiddleNL", "ExitSE"), circuits[0].pathHops)
        assertEquals("GENERAL", circuits[0].purpose)
    }
}
