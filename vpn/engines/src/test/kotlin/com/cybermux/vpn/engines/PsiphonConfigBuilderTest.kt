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
    fun `sponsor id is trimmed and default propagation channel id is emitted`() {
        val json = PsiphonConfigBuilder.build(
            sponsorId = "  sponsor-42  ",
            egressRegion = "",
            dataStoreDirPath = "/d"
        )
        assertTrue(json.contains("\"SponsorId\":\"sponsor-42\""))
        assertTrue(json.contains("\"PropagationChannelId\":\"0\""))
    }

    @Test
    fun `emits custom propagation channel id, CDN fronting LimitTunnelProtocols, and upstream proxy`() {
        val json = PsiphonConfigBuilder.build(
            sponsorId = "SPONSOR123",
            propagationChannelId = "PROP456",
            egressRegion = "DE",
            dataStoreDirPath = "/d",
            transportStrategy = com.cybermux.core.model.PsiphonTransportStrategy.CDN_FRONTING,
            upstreamProxyUrl = "socks5://10.0.0.2:1080"
        )
        assertTrue(json.contains("\"PropagationChannelId\":\"PROP456\""))
        assertTrue(json.contains("\"LimitTunnelProtocols\""))
        assertTrue(json.contains("FRONTED-MEEK-OSSH"))
        assertTrue(json.contains("\"UpstreamProxyURL\":\"socks5://10.0.0.2:1080\""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects malformed upstream proxy url`() {
        PsiphonConfigBuilder.build(
            sponsorId = "SPONSOR123",
            dataStoreDirPath = "/d",
            upstreamProxyUrl = "ftp://bad-scheme.example:21"
        )
    }

    @Test
    fun `parses official psiphon config json and rejects missing required fields`() {
        val ok = PsiphonConfigBuilder.parseOfficialConfigJson(
            """{"SponsorId":"ABCD1234","PropagationChannelId":"EFGH5678","EgressRegion":"nl","UpstreamProxyURL":"http://proxy.example:8080"}"""
        )
        assertTrue(ok.isSuccess)
        val parsed = ok.getOrThrow()
        assertEquals("ABCD1234", parsed.sponsorId)
        assertEquals("EFGH5678", parsed.propagationChannelId)
        assertEquals("NL", parsed.egressRegion)
        assertEquals("http://proxy.example:8080", parsed.upstreamProxyUrl)

        val missingProp = PsiphonConfigBuilder.parseOfficialConfigJson("""{"SponsorId":"ABCD1234"}""")
        assertTrue(missingProp.isFailure)
    }
}
