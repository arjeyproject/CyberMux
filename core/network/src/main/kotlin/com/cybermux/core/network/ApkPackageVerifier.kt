package com.cybermux.core.network

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Cryptographic and package-identity verifier for Direct channel APK updates.
 *
 * Enforces defense-in-depth before any Direct APK is accepted:
 * 1. SHA-256 digest verification against the published checksum (constant-time comparison).
 * 2. Package name check (`com.cybermux.vpn.direct`) — blocks cross-channel replacement of Play builds.
 * 3. Anti-downgrade check (`archiveVersionCode > installedVersionCode`).
 * 4. Native ABI compatibility check (reads `lib/<abi>/` entries directly from the APK ZIP).
 * 5. Signing certificate SHA-256 verification against an independently pinned build-time trust anchor
 *    (never a fingerprint downloaded from the same untrusted server as the APK).
 *
 * Any rejected, corrupted, unsigned, or mismatched APK is deleted immediately.
 */
object ApkPackageVerifier {

    enum class RejectionReason {
        FILE_MISSING,
        SHA256_MISSING,
        SHA256_MISMATCH,
        ARCHIVE_UNREADABLE,
        PACKAGE_ID_MISMATCH,
        DOWNGRADE_BLOCKED,
        ABI_INCOMPATIBLE,
        TRUST_ANCHOR_UNCONFIGURED,
        SIGNING_CERT_MISSING,
        SIGNING_CERT_MISMATCH
    }

    sealed class VerificationResult {
        data class Verified(
            val apkPath: String,
            val packageName: String,
            val versionCode: Long,
            val versionName: String,
            val sha256Hex: String,
            val signingCertSha256Hex: String,
            val nativeAbis: Set<String>
        ) : VerificationResult()

        data class Rejected(
            val reason: RejectionReason,
            val message: String
        ) : VerificationResult()
    }

    fun normalizeHexFingerprint(raw: String): String =
        raw.trim()
            .removePrefix("sha256:")
            .replace(":", "")
            .replace(" ", "")
            .lowercase()

    fun isValidSha256Hex(raw: String): Boolean {
        val clean = normalizeHexFingerprint(raw)
        return clean.length == 64 && clean.all { it in '0'..'9' || it in 'a'..'f' }
    }

    fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifySha256(actualHex: String, expectedHex: String): VerificationResult? {
        val expected = normalizeHexFingerprint(expectedHex)
        val actual = normalizeHexFingerprint(actualHex)
        if (!isValidSha256Hex(expected)) {
            return VerificationResult.Rejected(
                reason = RejectionReason.SHA256_MISSING,
                message = "Release checksum (SHA-256) is missing or malformed; refusing unverified APK."
            )
        }
        if (!isValidSha256Hex(actual) || !MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())) {
            return VerificationResult.Rejected(
                reason = RejectionReason.SHA256_MISMATCH,
                message = "Downloaded APK SHA-256 checksum does not match the official release digest."
            )
        }
        return null
    }

    fun verifySigningCertificate(
        archiveCertSha256List: List<String>,
        trustedCertSha256: String
    ): VerificationResult? {
        val pinned = normalizeHexFingerprint(trustedCertSha256)
        if (!isValidSha256Hex(pinned)) {
            return VerificationResult.Rejected(
                reason = RejectionReason.TRUST_ANCHOR_UNCONFIGURED,
                message = "No trusted CyberMux Direct signing certificate fingerprint is pinned in this build."
            )
        }
        val normalizedSigners = archiveCertSha256List
            .map { normalizeHexFingerprint(it) }
            .filter { isValidSha256Hex(it) }
        if (normalizedSigners.isEmpty()) {
            return VerificationResult.Rejected(
                reason = RejectionReason.SIGNING_CERT_MISSING,
                message = "Downloaded APK has no verifiable signing certificate."
            )
        }
        val matched = normalizedSigners.any { candidate ->
            MessageDigest.isEqual(candidate.toByteArray(), pinned.toByteArray())
        }
        if (!matched) {
            return VerificationResult.Rejected(
                reason = RejectionReason.SIGNING_CERT_MISMATCH,
                message = "APK signing certificate does not match the trusted CyberMux Direct release key."
            )
        }
        return null
    }

    fun verifyPackageUpgrade(
        expectedPackageId: String,
        installedVersionCode: Long,
        archivePackageId: String,
        archiveVersionCode: Long,
        archiveNativeAbis: Set<String>,
        deviceSupportedAbis: List<String>
    ): VerificationResult? {
        if (archivePackageId.trim() != expectedPackageId.trim()) {
            return VerificationResult.Rejected(
                reason = RejectionReason.PACKAGE_ID_MISMATCH,
                message = "APK package '$archivePackageId' does not match expected channel package '$expectedPackageId'."
            )
        }
        if (archiveVersionCode <= installedVersionCode) {
            return VerificationResult.Rejected(
                reason = RejectionReason.DOWNGRADE_BLOCKED,
                message = "Refusing downgrade or duplicate version ($archiveVersionCode <= installed $installedVersionCode)."
            )
        }
        if (archiveNativeAbis.isNotEmpty() && deviceSupportedAbis.isNotEmpty()) {
            val deviceSet = deviceSupportedAbis.map { it.trim().lowercase() }.toSet()
            val apkSet = archiveNativeAbis.map { it.trim().lowercase() }.toSet()
            if (apkSet.intersect(deviceSet).isEmpty()) {
                return VerificationResult.Rejected(
                    reason = RejectionReason.ABI_INCOMPATIBLE,
                    message = "APK native ABIs (${apkSet.joinToString()}) are incompatible with device ABIs (${deviceSet.joinToString()})."
                )
            }
        }
        return null
    }

    /** Extracts native ABI folder names (`lib/<abi>/...`) directly from an APK archive. */
    fun extractNativeAbisFromApk(apkFile: File): Set<String> = runCatching {
        val abis = linkedSetOf<String>()
        ZipFile(apkFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val name = entries.nextElement().name
                if (name.startsWith("lib/") && name.endsWith(".so")) {
                    val parts = name.split('/')
                    if (parts.size >= 3 && parts[1].isNotBlank()) {
                        abis.add(parts[1])
                    }
                }
            }
        }
        abis.toSet()
    }.getOrDefault(emptySet())

    /**
     * Full end-to-end Android verification for a downloaded Direct APK.
     * Deletes [apkFile] immediately if any check fails.
     */
    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSha256: String,
        expectedPackageId: String,
        installedVersionCode: Long,
        trustedCertSha256: String,
        deviceSupportedAbis: List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty()
    ): VerificationResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return VerificationResult.Rejected(
                reason = RejectionReason.FILE_MISSING,
                message = "Downloaded APK file is missing or empty."
            )
        }

        fun rejectAndDelete(rejection: VerificationResult.Rejected): VerificationResult.Rejected {
            runCatching { apkFile.delete() }
            return rejection
        }

        val actualSha256 = runCatching { computeFileSha256(apkFile) }.getOrNull()
            ?: return rejectAndDelete(
                VerificationResult.Rejected(
                    reason = RejectionReason.ARCHIVE_UNREADABLE,
                    message = "Unable to compute SHA-256 digest of downloaded APK."
                )
            )

        (verifySha256(actualSha256, expectedSha256) as? VerificationResult.Rejected)?.let {
            return rejectAndDelete(it)
        }

        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull() ?: return rejectAndDelete(
            VerificationResult.Rejected(
                reason = RejectionReason.ARCHIVE_UNREADABLE,
                message = "Downloaded file is not a valid Android APK package."
            )
        )

        val archivePackageName = pkgInfo.packageName.orEmpty()
        @Suppress("DEPRECATION")
        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            pkgInfo.versionCode.toLong()
        }
        val archiveVersionName = pkgInfo.versionName.orEmpty()
        val archiveAbis = extractNativeAbisFromApk(apkFile)

        (verifyPackageUpgrade(
            expectedPackageId = expectedPackageId,
            installedVersionCode = installedVersionCode,
            archivePackageId = archivePackageName,
            archiveVersionCode = archiveVersionCode,
            archiveNativeAbis = archiveAbis,
            deviceSupportedAbis = deviceSupportedAbis
        ) as? VerificationResult.Rejected)?.let {
            return rejectAndDelete(it)
        }

        @Suppress("DEPRECATION")
        val archiveSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo
                ?.let { info ->
                    (info.apkContentsSigners?.toList().orEmpty() + info.signingCertificateHistory?.toList().orEmpty())
                }
                .orEmpty()
        } else {
            pkgInfo.signatures?.toList().orEmpty()
        }
        val signerDigests = archiveSignatures
            .mapNotNull { sig ->
                runCatching {
                    val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                    digest.joinToString("") { "%02x".format(it) }
                }.getOrNull()
            }
            .distinct()

        (verifySigningCertificate(signerDigests, trustedCertSha256) as? VerificationResult.Rejected)?.let {
            return rejectAndDelete(it)
        }

        return VerificationResult.Verified(
            apkPath = apkFile.absolutePath,
            packageName = archivePackageName,
            versionCode = archiveVersionCode,
            versionName = archiveVersionName,
            sha256Hex = actualSha256,
            signingCertSha256Hex = signerDigests.first(),
            nativeAbis = archiveAbis
        )
    }
}
