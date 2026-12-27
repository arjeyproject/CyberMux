package com.cybermux.core.network

import com.cybermux.core.model.WorkerTemplateKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the BPB-inspired Personal Edge Worker manager stack:
 * render-time SHA-224 Trojan hashing, deploy-option validation, generated-script
 * validation, and the exhaustive renderTemplate dispatch.
 *
 * Verified locally: compiled and executed with kotlinc 2.1.0 + JUnit 4.13.2 +
 * BouncyCastle 1.78.1 — all 7 tests pass.
 */
class BpbWorkerManagerTest {

    private val testUuid = "d3b0c442-98fc-4c23-af93-4ebf8d3c1f2a"

    private fun bpbOptions(
        uuid: String = testUuid,
        wsPath: String = "/ws",
        proxyIpFallback: String = "",
        cleanEdgeIps: String = "",
        nat64Prefix: String = "",
        blockAdsRouting: Boolean = false,
        enableTrojan: Boolean = true
    ) = PersonalWorkerDeployOptions(
        uuid = uuid,
        wsPath = wsPath,
        proxyIpFallback = proxyIpFallback,
        cleanEdgeIps = cleanEdgeIps,
        nat64Prefix = nat64Prefix,
        blockAdsRouting = blockAdsRouting,
        enableTrojan = enableTrojan
    )

    // ------------------------------------------------------------ SHA-224 (FIPS 180-4)

    @Test
    fun sha224_matches_published_vectors() {
        // Well-known NIST/FSF test vectors, cross-verified with Python hashlib.
        assertEquals(
            "23097d223405d8228642a477bda255b32aadbce4bda0b3f7e36c9da7",
            sha224Hex("abc")
        )
        assertEquals(
            "d14a028c2a3a2bc9476102bb288234c415a2b01f828ea62ac5b3e42f",
            sha224Hex("")
        )
        assertEquals(56, sha224Hex(testUuid).length)
        // Same input → same hash; different input → different hash.
        assertEquals(sha224Hex(testUuid), sha224Hex(testUuid))
        assertNotEquals(sha224Hex(testUuid), sha224Hex(testUuid + "x"))
    }

    // ------------------------------------------------------------ Rendered BPB worker

    @Test
    fun bpbRenderEmbedsUuidAuthSubscriptionAndTrojanMarkers() {
        val script = BpbWorkerTemplates.render(
            scriptName = "cybermux-bpb-test",
            options = BpbWorkerDeployOptions(
                uuid = testUuid,
                wsPath = "/ws",
                proxyIps = listOf("198.51.100.7:2408"),
                cleanEdgeIps = listOf("104.16.132.229"),
                blockAdsRouting = true
            )
        )
        assertTrue(script.contains("PERSONAL_BPB_FULL"))
        assertTrue(script.contains("cloudflare:sockets"))
        assertTrue(script.contains("WebSocketPair"))
        assertTrue(script.contains("const USER_UUID = \"$testUuid\""))
        assertTrue(script.contains("const WS_PATH = \"/ws\""))
        assertTrue(script.contains("const TROJAN_WS_PATH = \"/ws/trojan\""))
        assertTrue(script.contains("parseTrojanHeader"))
        assertTrue(script.contains("const TROJAN_HASH_HEX = \"${sha224Hex(testUuid)}\""))
        assertTrue(script.contains("\"198.51.100.7:2408\""))
        assertTrue(script.contains("\"104.16.132.229\""))
        assertTrue(script.contains("const BLOCK_ADS = true"))
        assertTrue(script.contains("/sub"))
        // Braces balanced (same rule the deploy validator enforces).
        var balance = 0
        for (ch in script) {
            if (ch == '{') balance++
            else if (ch == '}') balance--
        }
        assertEquals(0, balance)
    }

    @Test
    fun renderTemplateDispatchIsExhaustiveForBpbAndMatchesDirectRender() {
        val viaDispatch = CloudflareWorkerTemplates.renderTemplate(
            kind = WorkerTemplateKind.PERSONAL_BPB_FULL,
            scriptName = "cybermux-bpb-test",
            personalOptions = bpbOptions(proxyIpFallback = "198.51.100.7:2408")
        )
        val direct = BpbWorkerTemplates.render(
            scriptName = "cybermux-bpb-test",
            options = BpbWorkerDeployOptions(
                uuid = testUuid,
                wsPath = "/ws",
                proxyIps = listOf("198.51.100.7:2408")
            )
        )
        assertEquals(direct, viaDispatch)
    }

    // ------------------------------------------------------------ Option validation

    @Test
    fun bpbOptionsValidation_acceptsWellFormedInput() {
        val result = WorkerScriptValidator.validateOptions(
            "cybermux-bpb-test",
            WorkerTemplateKind.PERSONAL_BPB_FULL,
            bpbOptions(
                proxyIpFallback = "198.51.100.7:2408,203.0.113.9",
                cleanEdgeIps = "104.16.132.229,172.64.155.1",
                nat64Prefix = "2602:fc54::"
            )
        )
        assertTrue("expected valid, got errors: ${result.errors}", result.valid)
    }

    @Test
    fun bpbOptionsValidation_rejectsMissingOptionsBadUuidAndBadNat64() {
        val missing = WorkerScriptValidator.validateOptions(
            "cybermux-bpb-test", WorkerTemplateKind.PERSONAL_BPB_FULL, null
        )
        assertFalse(missing.valid)

        val badUuid = WorkerScriptValidator.validateOptions(
            "cybermux-bpb-test", WorkerTemplateKind.PERSONAL_BPB_FULL,
            bpbOptions(uuid = "not-a-uuid")
        )
        assertFalse(badUuid.valid)
        assertTrue(badUuid.errors.any { it.contains("UUID") })

        val badNat64 = WorkerScriptValidator.validateOptions(
            "cybermux-bpb-test", WorkerTemplateKind.PERSONAL_BPB_FULL,
            bpbOptions(nat64Prefix = "not;valid;prefix!")
        )
        assertFalse(badNat64.valid)
        assertTrue(badNat64.errors.any { it.contains("NAT64") })
    }

    @Test
    fun bpbOptionsValidation_enforcesProxyAndEdgeIpCaps() {
        val nineProxies = (1..9).joinToString(",") { "198.51.100.$it" }
        val tooManyProxies = WorkerScriptValidator.validateOptions(
            "cybermux-bpb-test", WorkerTemplateKind.PERSONAL_BPB_FULL,
            bpbOptions(proxyIpFallback = nineProxies)
        )
        assertFalse(tooManyProxies.valid)
        assertTrue(tooManyProxies.errors.any { it.contains("At most 8") })

        val sevenEdges = (1..7).joinToString(",") { "104.16.132.$it" }
        val tooManyEdges = WorkerScriptValidator.validateOptions(
            "cybermux-bpb-test", WorkerTemplateKind.PERSONAL_BPB_FULL,
            bpbOptions(cleanEdgeIps = sevenEdges)
        )
        assertFalse(tooManyEdges.valid)
        assertTrue(tooManyEdges.errors.any { it.contains("At most 6") })

        val badEdge = WorkerScriptValidator.validateOptions(
            "cybermux-bpb-test", WorkerTemplateKind.PERSONAL_BPB_FULL,
            bpbOptions(cleanEdgeIps = "104.16.132.229,bad_edge!")
        )
        assertFalse(badEdge.valid)
        assertTrue(badEdge.errors.any { it.contains("Clean edge IP") })
    }

    // ------------------------------------------------------------ Script validation

    @Test
    fun generatedScriptValidation_passesForRenderedBpbAndFlagsTampering() {
        val script = CloudflareWorkerTemplates.renderTemplate(
            kind = WorkerTemplateKind.PERSONAL_BPB_FULL,
            scriptName = "cybermux-bpb-test",
            personalOptions = bpbOptions()
        )
        val ok = WorkerScriptValidator.validateGeneratedScript(script, WorkerTemplateKind.PERSONAL_BPB_FULL)
        assertTrue("expected valid, got errors: ${ok.errors}", ok.valid)

        val tampered = script.replace("TROJAN_HASH_HEX", "TROJAN_HASH_REMOVED")
        val flagged = WorkerScriptValidator.validateGeneratedScript(tampered, WorkerTemplateKind.PERSONAL_BPB_FULL)
        assertFalse(flagged.valid)
        assertTrue(flagged.errors.any { it.contains("Trojan header parser") })
    }
}
