package com.cybermux.vpn.engines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PsiphonConfigBuilderTest {

    @Test
    fun `builds config with sponsor id datastore and emission flags`() {
        val json = PsiphonConfigBuilder.build(
            sponsorId = "my-sponsor",
            egressRegion = "",
            dataStoreDirPath = "/data/psiphon_data"
        )
        assertTrue(json.contains("\"SponsorId\":\"my-sponsor\""))
        assertTrue(json.contains("\"DataStoreDirectory\":\"/data/psiphon_data\""))
        assertTrue(json.contains("\"EmitBytesTransferred\":true"))
        assertTrue(json.contains("\"EmitDiagnosticNotices\":true"))
        assertFalse(json.contains("EgressRegion"))
    }

    @Test
    fun `includes a normalized two letter egress region when provided`() {
        val json = PsiphonConfigBuilder.build(
            sponsorId = "s",
            egressRegion = "us",
            dataStoreDirPath = "/d"
        )
        assertTrue(json.contains("\"EgressRegion\":\"US\""))
    }

    @Test
    fun `omits egress region for auto blank or invalid values`() {
        for (region in listOf("AUTO", "", "USA", "u5")) {
            val json = PsiphonConfigBuilder.build(
                sponsorId = "s",
                egressRegion = region,
                dataStoreDirPath = "/d"
            )
            assertFalse("Region '$region' must be omitted", json.contains("EgressRegion"))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `blank sponsor id is rejected explicitly`() {
        PsiphonConfigBuilder.build(
            sponsorId = "   ",
            egressRegion = "",
            dataStoreDirPath = "/d"
        )
    }

    @Test
    fun `sponsor id is trimmed`() {
        val json = PsiphonConfigBuilder.build(
            sponsorId = "  sponsor-42  ",
            egressRegion = "",
            dataStoreDirPath = "/d"
        )
        assertTrue(json.contains("\"SponsorId\":\"sponsor-42\""))
    }
}
