package com.cybermux.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationAndBrandingTest {

    @Test
    fun allRequiredNavigationRoutesAreUniqueAndDefined() {
        val routes = listOf(
            CyberRoutes.HOME,
            CyberRoutes.CLEAN_IP,
            CyberRoutes.CLOUDFLARE,
            CyberRoutes.AETHER,
            CyberRoutes.TOR,
            CyberRoutes.SETTINGS,
            CyberRoutes.AI,
            CyberRoutes.ADMIN
        )
        assertEquals(8, routes.toSet().size)
        assertTrue(routes.all { it.isNotBlank() })
    }

    @Test
    fun officialYouTubeUrlsPointToCyberMuxChannel() {
        assertEquals("https://youtube.com/@CyberMux", MainActivity.YOUTUBE_CHANNEL_URL)
        assertTrue(MainActivity.YOUTUBE_SUBSCRIBE_URL.startsWith("https://youtube.com/@CyberMux"))
    }
}
