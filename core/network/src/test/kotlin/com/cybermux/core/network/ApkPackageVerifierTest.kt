package com.cybermux.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ApkPackageVerifierTest {

    private val validShaA = "a".repeat(64)
    private val validShaB = "b".repeat(64)

    @Test
    fun `verifySha256 accepts matching digest and rejects tampered or missing digest`() {
        assertNull(ApkPackageVerifier.verifySha256(validShaA, "sha256:${validShaA.uppercase()}"))

        val mismatch = ApkPackageVerifier.verifySha256(validShaA, validShaB)
        assertTrue(mismatch is ApkPackageVerifier.VerificationResult.Rejected)
        assertEquals(
            ApkPackageVerifier.RejectionReason.SHA256_MISMATCH,
            (mismatch as ApkPackageVerifier.VerificationResult.Rejected).reason
        )

        val missing = ApkPackageVerifier.verifySha256(validShaA, "")
        assertTrue(missing is ApkPackageVerifier.VerificationResult.Rejected)
        assertEquals(
            ApkPackageVerifier.RejectionReason.SHA256_MISSING,
            (missing as ApkPackageVerifier.VerificationResult.Rejected).reason
        )
    }

    @Test
    fun `verifySigningCertificate accepts pinned match and rejects mismatch or missing trust anchor`() {
        val colonFormatted = validShaA.chunked(2).joinToString(":").uppercase()
        assertNull(ApkPackageVerifier.verifySigningCertificate(listOf(validShaA), colonFormatted))

        val mismatch = ApkPackageVerifier.verifySigningCertificate(listOf(validShaB), validShaA)
        assertEquals(
            ApkPackageVerifier.RejectionReason.SIGNING_CERT_MISMATCH,
            (mismatch as ApkPackageVerifier.VerificationResult.Rejected).reason
        )

        val unconfigured = ApkPackageVerifier.verifySigningCertificate(listOf(validShaA), "")
        assertEquals(
            ApkPackageVerifier.RejectionReason.TRUST_ANCHOR_UNCONFIGURED,
            (unconfigured as ApkPackageVerifier.VerificationResult.Rejected).reason
        )

        val noSigners = ApkPackageVerifier.verifySigningCertificate(emptyList(), validShaA)
        assertEquals(
            ApkPackageVerifier.RejectionReason.SIGNING_CERT_MISSING,
            (noSigners as ApkPackageVerifier.VerificationResult.Rejected).reason
        )
    }

    @Test
    fun `verifyPackageUpgrade enforces package ID, anti-downgrade, and ABI compatibility`() {
        // Valid upgrade
        assertNull(
            ApkPackageVerifier.verifyPackageUpgrade(
                expectedPackageId = "com.cybermux.vpn.direct",
                installedVersionCode = 20400L,
                archivePackageId = "com.cybermux.vpn.direct",
                archiveVersionCode = 20500L,
                archiveNativeAbis = setOf("arm64-v8a"),
                deviceSupportedAbis = listOf("arm64-v8a", "armeabi-v7a")
            )
        )

        // Cross-channel overwrite rejected (Play package ID on Direct channel)
        val crossChannel = ApkPackageVerifier.verifyPackageUpgrade(
            expectedPackageId = "com.cybermux.vpn.direct",
            installedVersionCode = 20400L,
            archivePackageId = "com.cybermux.vpn",
            archiveVersionCode = 20500L,
            archiveNativeAbis = setOf("arm64-v8a"),
            deviceSupportedAbis = listOf("arm64-v8a")
        ) as ApkPackageVerifier.VerificationResult.Rejected
        assertEquals(ApkPackageVerifier.RejectionReason.PACKAGE_ID_MISMATCH, crossChannel.reason)

        // Downgrade / same version rejected
        val downgrade = ApkPackageVerifier.verifyPackageUpgrade(
            expectedPackageId = "com.cybermux.vpn.direct",
            installedVersionCode = 20400L,
            archivePackageId = "com.cybermux.vpn.direct",
            archiveVersionCode = 20400L,
            archiveNativeAbis = setOf("arm64-v8a"),
            deviceSupportedAbis = listOf("arm64-v8a")
        ) as ApkPackageVerifier.VerificationResult.Rejected
        assertEquals(ApkPackageVerifier.RejectionReason.DOWNGRADE_BLOCKED, downgrade.reason)

        // Incompatible ABI rejected
        val badAbi = ApkPackageVerifier.verifyPackageUpgrade(
            expectedPackageId = "com.cybermux.vpn.direct",
            installedVersionCode = 20400L,
            archivePackageId = "com.cybermux.vpn.direct",
            archiveVersionCode = 20500L,
            archiveNativeAbis = setOf("x86_64"),
            deviceSupportedAbis = listOf("arm64-v8a", "armeabi-v7a")
        ) as ApkPackageVerifier.VerificationResult.Rejected
        assertEquals(ApkPackageVerifier.RejectionReason.ABI_INCOMPATIBLE, badAbi.reason)
    }

    @Test
    fun `computeFileSha256 computes exact SHA-256 hex`() {
        val tmp = File.createTempFile("cybermux-sha-test", ".bin")
        try {
            tmp.writeBytes("cybermux-verified".toByteArray(Charsets.UTF_8))
            val actual = ApkPackageVerifier.computeFileSha256(tmp)
            assertEquals(64, actual.length)
            assertTrue(ApkPackageVerifier.isValidSha256Hex(actual))
        } finally {
            tmp.delete()
        }
    }
}
