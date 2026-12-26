package com.cybermux.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityGuardsTest {

    @Test
    fun cloudflareTokenValidator_rejectsGlobalKeysAndEmails() {
        assertTrue(CloudflareTokenValidator.validate("") is TokenValidationResult.Rejected)
        assertTrue(CloudflareTokenValidator.validate("user@example.com") is TokenValidationResult.Rejected)

        val globalKeyRes = CloudflareTokenValidator.validate("a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f67")
        assertTrue(globalKeyRes is TokenValidationResult.Rejected)
        assertEquals("GLOBAL_API_KEY_FORBIDDEN", (globalKeyRes as TokenValidationResult.Rejected).code)

        assertTrue(CloudflareTokenValidator.validate("cf_scoped_Token_Example_1234567890_ABCDEF") is TokenValidationResult.Valid)
    }

    @Test
    fun secretRedactor_scrubsTokensHeadersPrivateKeysAndProxyUris() {
        val raw = "Authorization: Bearer super_secret_token_99999 PrivateKey=bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo= " +
            "vless://11111111-2222-3333-4444-555555555555@edge.example.com:443?pbk=REALITY_PUBLIC_KEY_SECRET&sid=deadbeef"
        val redacted = SecretRedactor.redact(raw)
        assertFalse(redacted.contains("super_secret_token_99999"))
        assertFalse(redacted.contains("bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo="))
        assertFalse(redacted.contains("11111111-2222-3333-4444-555555555555"))
        assertFalse(redacted.contains("REALITY_PUBLIC_KEY_SECRET"))
        assertTrue(redacted.contains("[REDACTED"))
    }

    @Test
    fun inputSanitizerAndVault_enforceSafetyBoundaries() {
        assertTrue(InputSanitizer.isSafeWorkerScriptName("cybermux-diag-1"))
        assertFalse(InputSanitizer.isSafeWorkerScriptName("Bad_Name!"))
        assertFalse(InputSanitizer.isSafeCliArg("--peer 1.1.1.1; rm -rf /"))
        assertFalse(InputSanitizer.isSafeCliArg("../../etc/passwd"))

        val vault = InMemorySecureVault()
        vault.putSecret("k", "v")
        assertEquals("v", vault.getSecret("k"))
        vault.clearAll()
        assertNull(vault.getSecret("k"))
    }
}
