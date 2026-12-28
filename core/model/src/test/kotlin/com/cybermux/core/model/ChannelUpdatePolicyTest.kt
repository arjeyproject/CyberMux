package com.cybermux.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelUpdatePolicyTest {

    @Test
    fun `channel resolution strictly parses build config values`() {
        assertEquals(DistributionChannel.PLAY, DistributionChannel.fromBuildConfig("PLAY"))
        assertEquals(DistributionChannel.PLAY, DistributionChannel.fromBuildConfig("play"))
        assertEquals(DistributionChannel.DIRECT, DistributionChannel.fromBuildConfig("DIRECT"))
        assertEquals(DistributionChannel.DIRECT, DistributionChannel.fromBuildConfig("direct"))
        assertEquals(DistributionChannel.PLAY, DistributionChannel.fromBuildConfig("unknown"))
        assertEquals(DistributionChannel.PLAY, DistributionChannel.fromBuildConfig(null))
    }

    @Test
    fun `channel isolation prevents cross-channel update sources`() {
        assertTrue(ChannelUpdatePolicy.isUpdateSourceAllowed(DistributionChannel.PLAY, DistributionChannel.PLAY))
        assertTrue(ChannelUpdatePolicy.isUpdateSourceAllowed(DistributionChannel.DIRECT, DistributionChannel.DIRECT))
        assertFalse(ChannelUpdatePolicy.isUpdateSourceAllowed(DistributionChannel.PLAY, DistributionChannel.DIRECT))
        assertFalse(ChannelUpdatePolicy.isUpdateSourceAllowed(DistributionChannel.DIRECT, DistributionChannel.PLAY))
    }

    @Test
    fun `package identity check blocks direct APK over Play install and vice versa`() {
        assertTrue(ChannelUpdatePolicy.isPackageIdentityCompatible(DistributionChannel.PLAY, "com.cybermux.vpn", false))
        assertFalse(ChannelUpdatePolicy.isPackageIdentityCompatible(DistributionChannel.PLAY, "com.cybermux.vpn.direct", false))

        assertTrue(ChannelUpdatePolicy.isPackageIdentityCompatible(DistributionChannel.DIRECT, "com.cybermux.vpn.direct", false))
        assertFalse(ChannelUpdatePolicy.isPackageIdentityCompatible(DistributionChannel.DIRECT, "com.cybermux.vpn", false))

        assertTrue(ChannelUpdatePolicy.isPackageIdentityCompatible(DistributionChannel.DIRECT, "com.cybermux.vpn.direct.debug", true))
        assertFalse(ChannelUpdatePolicy.isPackageIdentityCompatible(DistributionChannel.DIRECT, "com.cybermux.vpn.debug", true))
    }

    @Test
    fun `Play update flow chooses Flexible for standard updates and Immediate for critical or stale`() {
        assertEquals(
            UpdateFlowKind.PLAY_FLEXIBLE,
            ChannelUpdatePolicy.selectPlayUpdateFlow(
                updatePriority = 2,
                clientVersionStalenessDays = 2,
                immediateAllowed = true,
                flexibleAllowed = true
            )
        )
        assertEquals(
            UpdateFlowKind.PLAY_IMMEDIATE,
            ChannelUpdatePolicy.selectPlayUpdateFlow(
                updatePriority = 4,
                clientVersionStalenessDays = 1,
                immediateAllowed = true,
                flexibleAllowed = true
            )
        )
        assertEquals(
            UpdateFlowKind.PLAY_IMMEDIATE,
            ChannelUpdatePolicy.selectPlayUpdateFlow(
                updatePriority = 1,
                clientVersionStalenessDays = 10,
                immediateAllowed = true,
                flexibleAllowed = true
            )
        )
        assertEquals(
            UpdateFlowKind.PLAY_FLEXIBLE,
            ChannelUpdatePolicy.selectPlayUpdateFlow(
                updatePriority = 5,
                clientVersionStalenessDays = 30,
                immediateAllowed = false,
                flexibleAllowed = true
            )
        )
        assertEquals(
            UpdateFlowKind.NONE,
            ChannelUpdatePolicy.selectPlayUpdateFlow(
                updatePriority = 5,
                clientVersionStalenessDays = 30,
                immediateAllowed = false,
                flexibleAllowed = false
            )
        )
    }
}
