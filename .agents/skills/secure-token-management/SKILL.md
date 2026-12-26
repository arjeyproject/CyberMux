---
name: secure-token-management
description: Android Keystore encryption, EncryptedSharedPreferences/Tink secret storage, Cloudflare scoped API token handling, and server-side Admin bootstrap authentication for CyberMux.
---
# Secure Token Management (CyberMux)

## Purpose
Protect all sensitive secrets in CyberMux—Cloudflare scoped API tokens, WireGuard/WARP private keys, imported proxy credentials, and Admin session JWTs—with hardware-backed Android Keystore cryptography and zero hardcoded secrets.

## Relevant Documentation
- Android Keystore System: https://developer.android.com/privacy-and-security/keystore
- Tink Cryptographic Library for Android: https://developers.google.com/tink

## Engineering Rules
1. **Zero hardcoded secrets**: Never embed admin passwords, bootstrap codes, Cloudflare API tokens, private keys, or signing passwords in Kotlin source, XML resources, Gradle scripts, or `BuildConfig`.
2. **Hardware-backed encryption**: Encrypt all local tokens and keys via Android Keystore (`AES256_GCM` MasterKey / Tink `AndroidKeysetManager`), falling back cleanly only on Robolectric/JVM unit tests via an injected `SecureStorage` interface.
3. **Cloudflare least privilege**: Accept only scoped Cloudflare API tokens (`Bearer <token>`); explicitly reject Global API Key flows and never transmit user Cloudflare tokens to CyberMux's backend.
4. **Admin authentication**:
   - Perform all authorization server-side in the CyberMux Cloudflare Worker.
   - Support one-time secure Owner Bootstrap: owner configures `ADMIN_BOOTSTRAP_HASH` (PBKDF2/SHA-256 salted digest) and `ADMIN_JWT_SECRET` as Cloudflare Worker Secrets (`wrangler secret put`); app exchanges owner code over HTTPS TLS 1.3 for a short-lived signed session token (`exp <= 30 min`) with rate limiting (`<= 5 attempts / 15 min / IP`) and audit logging.
   - Never rely on an obscured gesture/route alone for admin security.

## Implementation Procedures
1. Define `SecureVault` interface in `:core:security` with `putSecret(key, value)`, `getSecret(key)`, `removeSecret(key)`, `clearAll()`.
2. Implement `KeystoreSecureVault` backed by `AES-256-GCM` key in `AndroidKeyStore` (no deprecated unmaintained wrappers; direct `KeyGenerator` + `Cipher` + Base64-encoded IV+ciphertext stored in DataStore/SharedPreferences, resilient to keystore corruption with safe reset).
3. Enforce automatic admin session expiry check on every Admin screen resume and clear memory tokens on sign-out.

## Testing Requirements
- Unit-test secret redaction utility (`SecretRedactor`), token format validator, admin session expiry validation, and `FakeSecureVault` round-trips.
- Run automated repo-wide secret scan (`security-audit.yml`) to verify zero leaked credentials.

## Common Errors & Troubleshooting
- **`AEADBadTagException` after app restore on a new device**: Disable cloud backup for vault preferences (`backup_rules.xml`, `data_extraction_rules.xml`) and catch `GeneralSecurityException` to prompt clean re-authentication rather than crashing.

## Security Considerations
- Apply `FLAG_SECURE` on token entry and Admin screens.
- Strip `Authorization`, `Cookie`, and `X-Admin-Bootstrap` headers from all diagnostic exports and logs.
