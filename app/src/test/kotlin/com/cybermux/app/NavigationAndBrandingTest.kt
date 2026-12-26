package com.cybermux.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationAndBrandingTest {

    @Test
    fun allRequiredNavigationRoutesAreUniqueAndDefined() {
        val routes = listOf(
            CyberRoutes.HOME,
            CyberRoutes.PROFILES,
            CyberRoutes.SETTINGS,
            CyberRoutes.CLEAN_IP,
            CyberRoutes.SINGBOX,
            CyberRoutes.AETHER,
            CyberRoutes.WARP_WG,
            CyberRoutes.TOR,
            CyberRoutes.CLOUDFLARE,
            CyberRoutes.AI,
            CyberRoutes.HELP,
            CyberRoutes.ABOUT,
            CyberRoutes.ADMIN
        )
        assertEquals(13, routes.toSet().size)
        assertTrue(routes.all { it.isNotBlank() })
    }

    @Test
    fun officialSocialAndCloudflareUrlsAreAccurate() {
        assertEquals("https://youtube.com/@CyberMux", MainActivity.YOUTUBE_CHANNEL_URL)
        assertTrue(MainActivity.YOUTUBE_SUBSCRIBE_URL.startsWith("https://youtube.com/@CyberMux"))
        assertEquals("https://t.me/Cyber_Mux", MainActivity.TELEGRAM_CHANNEL_URL)
        assertEquals(
            "https://dash.cloudflare.com/profile/api-tokens",
            com.cybermux.core.network.CloudflareApiClient.CLOUDFLARE_API_TOKENS_URL
        )
    }
}
