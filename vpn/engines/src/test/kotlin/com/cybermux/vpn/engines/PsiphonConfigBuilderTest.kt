package com.cybermux.vpn.engines

import com.cybermux.core.model.PsiphonConfigSource
import com.cybermux.core.model.PsiphonTransportStrategy
import com.cybermux.core.security.InMemorySecureVault
import com.cybermux.core.security.KeystoreSecureVault
import com.cybermux.core.security.SecretRedactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class PsiphonConfigBuilderTest {

    @Test
    fun `builds config with DataRootDirectory, numeric ClientVersion, SponsorId, and emission flags`() {
        val json = PsiphonConfigBuilder.build(
            sponsorId = "my-sponsor",
            egressRegion = "",
            dataStoreDirPath = "/data/psiphon_data",
            clientVersion = "250"
        )
        assertTrue(json.contains("\"SponsorId\":\"my-sponsor\""))
        assertTrue(json.contains("\"DataRootDirectory\":\"/data/psiphon_data\""))
        assertTrue(json.contains("\"ClientVersion\":\"250\""))
        assertTrue(json.contains("\"EmitBytesTransferred\":true"))
        assertTrue(json.contains("\"EmitDiagnosticNotices\":true"))
        assertFalse(json.contains("EgressRegion"))
    }

    @Test
    fun `normalizes non-numeric ClientVersion to valid integer string for Go strconv Atoi`() {
        val json = PsiphonConfigBuilder.build(
            sponsorId = "s",
            dataStoreDirPath = "/d",
            clientVersion = "2.5.0-beta"
        )
        assertTrue(json.contains("\"ClientVersion\":\"${PsiphonConfigBuilder.DEFAULT_CLIENT_VERSION}\""))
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
            transportStrategy = PsiphonTransportStrategy.CDN_FRONTING,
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
    fun `preserves full official Psiphon partner JSON fields and rejects unsigned remote server list`() {
        val partnerJson = """
            {
              "SponsorId": "ABCD1234",
              "PropagationChannelId": "EFGH5678",
              "ClientVersion": "250",
              "RemoteServerListURLs": [{"URL": "https://example.invalid/server_list"}],
              "RemoteServerListSignaturePublicKey": "PUBKEY_BASE64_SAMPLE",
              "ObfuscatedServerListRootURLs": [{"URL": "https://example.invalid/osl"}],
              "AdditionalParameters": "TACTICS_SIGNED_PAYLOAD",
              "EgressRegion": "nl",
              "UpstreamProxyURL": "http://proxy.example:8080"
            }
        """.trimIndent()

        val ok = PsiphonConfigBuilder.parseOfficialConfigJson(partnerJson)
        assertTrue(ok.isSuccess)
        val parsed = ok.getOrThrow()
        assertEquals("ABCD1234", parsed.sponsorId)
        assertEquals("EFGH5678", parsed.propagationChannelId)
        assertEquals("NL", parsed.egressRegion)
        assertTrue(parsed.hasRemoteServerList)
        assertTrue(parsed.hasObfuscatedServerList)

        val merged = PsiphonConfigBuilder.buildFromPartnerJson(
            partnerConfigJson = partnerJson,
            dataRootDirPath = "/data/psiphon_root",
            clientVersion = "251",
            egressRegion = "SE",
            upstreamProxyUrl = "socks5://127.0.0.1:2180",
            preferredSocksPort = 10810,
            preferredHttpPort = 10811
        )
        assertTrue(merged.contains("\"RemoteServerListURLs\""))
        assertTrue(merged.contains("\"RemoteServerListSignaturePublicKey\":\"PUBKEY_BASE64_SAMPLE\""))
        assertTrue(merged.contains("\"AdditionalParameters\":\"TACTICS_SIGNED_PAYLOAD\""))
        assertTrue(merged.contains("\"DataRootDirectory\":\"/data/psiphon_root\""))
        assertTrue(merged.contains("\"ClientVersion\":\"251\""))
        assertTrue(merged.contains("\"EgressRegion\":\"SE\""))
        assertTrue(merged.contains("\"UpstreamProxyURL\":\"socks5://127.0.0.1:2180\""))
        assertTrue(merged.contains("\"LocalSocksProxyPort\":10810"))
        assertTrue(merged.contains("\"LocalHttpProxyPort\":10811"))

        val unsignedRemoteList = PsiphonConfigBuilder.parseOfficialConfigJson(
            """{"SponsorId":"ABCD1234","PropagationChannelId":"EFGH5678","RemoteServerListURLs":[{"URL":"https://x"}]}"""
        )
        assertTrue(unsignedRemoteList.isFailure)

        val missingProp = PsiphonConfigBuilder.parseOfficialConfigJson("""{"SponsorId":"ABCD1234"}""")
        assertTrue(missingProp.isFailure)
    }

    @Test
    fun `PsiphonPartnerConfigProvider resolves build embedded over vault and returns UNCONFIGURED when absent`() {
        val vault = InMemorySecureVault()
        assertNull(PsiphonPartnerConfigProvider.resolve("", "", vault))
        assertEquals(PsiphonConfigSource.UNCONFIGURED, PsiphonPartnerConfigProvider.currentSource("", "", vault))

        val vaultJson = """{"SponsorId":"VAULT1","PropagationChannelId":"CHAN1"}"""
        vault.putSecret(KeystoreSecureVault.KEY_PSIPHON_AUTHORIZED_CONFIG_JSON, vaultJson)
        val fromVault = PsiphonPartnerConfigProvider.resolve("", "", vault)
        assertNotNull(fromVault)
        assertEquals(PsiphonConfigSource.IMPORTED_PARTNER_JSON, fromVault!!.source)

        val buildJson = """{"SponsorId":"BUILD1","PropagationChannelId":"CHAN2"}"""
        val buildB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(buildJson.toByteArray())
        val serversB64 = Base64.getEncoder().encodeToString("ENTRY_LINE_1".toByteArray())
        val fromBuild = PsiphonPartnerConfigProvider.resolve(buildB64, serversB64, vault)
        assertNotNull(fromBuild)
        assertEquals(PsiphonConfigSource.BUILD_EMBEDDED, fromBuild!!.source)
        assertEquals("ENTRY_LINE_1", fromBuild.embeddedServerEntries)
        // toString must never leak config JSON or SponsorId
        assertFalse(fromBuild.toString().contains("BUILD1"))
    }

    @Test
    fun `SecretRedactor masks Psiphon SponsorId, PropagationChannelId, and proxy credentials`() {
        val raw = """{"SponsorId":"SECRET_SPONSOR_99","PropagationChannelId":"SECRET_PROP_88","UpstreamProxyURL":"socks5://user:pass123@10.0.0.1:1080"}"""
        val redacted = SecretRedactor.redact(raw)
        assertFalse(redacted.contains("SECRET_SPONSOR_99"))
        assertFalse(redacted.contains("SECRET_PROP_88"))
        assertFalse(redacted.contains("pass123"))
    }
}
