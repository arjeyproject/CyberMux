package com.cybermux.app

import com.cybermux.core.model.ChannelUpdatePolicy
import com.cybermux.core.model.DistributionChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies strict compile-time isolation between Google Play and Direct APK builds.
 * Runs under both `-PcybermuxChannel=play` and `-PcybermuxChannel=direct`.
 */
class DistributionChannelIsolationTest {

    @Test
    fun `compiled build config channel matches applicationId and isolates updater implementation`() {
        val channel = DistributionChannel.fromBuildConfig(BuildConfig.DISTRIBUTION_CHANNEL)
        val expectedPkg = ChannelUpdatePolicy.expectedPackageId(channel, BuildConfig.DEBUG)
        assertEquals(expectedPkg, BuildConfig.APPLICATION_ID)

        val playClassPresent = isClassPresent("com.cybermux.app.update.PlayStoreUpdateController")
        val directClassPresent = isClassPresent("com.cybermux.app.update.DirectGithubUpdateController")

        if (channel == DistributionChannel.PLAY) {
            assertTrue("Play build must include PlayStoreUpdateController", playClassPresent)
            assertFalse("Play build must NEVER compile DirectGithubUpdateController", directClassPresent)
            assertTrue(BuildConfig.ENABLE_PLAY_IN_APP_UPDATES)
            assertFalse(BuildConfig.ENABLE_DIRECT_GITHUB_UPDATER)
            assertTrue(BuildConfig.PLAY_STORE_URL.startsWith("https://play.google.com/store/apps/details?id=com.cybermux.vpn"))
        } else {
            assertTrue("Direct build must include DirectGithubUpdateController", directClassPresent)
            assertFalse("Direct build must NEVER compile PlayStoreUpdateController", playClassPresent)
            assertTrue(BuildConfig.ENABLE_DIRECT_GITHUB_UPDATER)
            assertFalse(BuildConfig.ENABLE_PLAY_IN_APP_UPDATES)
        }
    }

    private fun isClassPresent(name: String): Boolean =
        runCatching { Class.forName(name, false, javaClass.classLoader) }.isSuccess
}
