# CyberMux Security Model & Audit

## Security Guarantees

1. **Zero Hardcoded Secrets:** No admin passwords, bootstrap codes, signing keystores, API tokens, or private keys exist anywhere in source code, resources, or CI definitions.
2. **Hardware-Backed On-Device Vault (`KeystoreSecureVault`):** Cloudflare Scoped API Tokens, WARP private keys, and short-lived Admin session tokens are encrypted with a non-exportable 256-bit `AES/GCM/NoPadding` key stored in `AndroidKeyStore`. Cloud backup and device transfer explicitly exclude `cybermux_secure_vault.xml`.
3. **Cloudflare Least Privilege:** `CloudflareTokenValidator` rejects Cloudflare Global API Keys (37-char lowercase hex) and email credentials. User Cloudflare tokens never leave the device except directly over HTTPS to `https://api.cloudflare.com/client/v4/`.
4. **Server-Side Admin Authorization:** Admin authentication is verified strictly by `backend/cloudflare-workers/src/index.js` using Cloudflare Worker Secrets (`ADMIN_BOOTSTRAP_HASH`, `ADMIN_BOOTSTRAP_SALT`, `ADMIN_JWT_SECRET`), constant-time hash comparison, sliding-window IP rate limiting (max 5 failed attempts / 15 min -> HTTP 429), 30-minute HMAC-SHA256 expiring sessions, and KV audit logs.
5. **Android Surface Hardening:**
   - Minimal manifest permissions (`INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`).
   - `android:allowBackup="false"`, `android:usesCleartextTraffic="false"` (cleartext restricted exclusively to `127.0.0.1` in `network_security_config.xml`).
   - `FLAG_SECURE` enabled automatically on Admin Console and Cloudflare Token screens.
   - All native engines (`libaether.so`, `libsingbox.so`, `libtor.so`) are invoked via `ProcessBuilder(List<String>)` with validated argument arrays (zero shell execution) and verified against pinned SHA-256 checksums in `scripts/fetch-native-engines.sh`.
   - `SecretRedactor` scrubs bearer tokens, auth headers, and base64 keys from engine diagnostic logs.
