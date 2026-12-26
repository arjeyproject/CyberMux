---
name: android-security-audit
description: Comprehensive Android application security auditing covering Manifest permissions, Intent hygiene, WebView/deep-link hardening, native binary integrity, and privacy-safe logging for CyberMux.
---
# Android Security Audit (CyberMux)

## Purpose
Continuously audit CyberMux against OWASP MASVS / Android Security Best Practices before every release so no permission abuse, secret leak, injection vulnerability, or deceptive state reaches users.

## Relevant Documentation
- OWASP MASVS: https://mas.owasp.org/MASVS/
- Android App Security Best Practices: https://developer.android.com/privacy-and-security/security-best-practices

## Engineering Rules
1. **Least-privilege permissions**: Declare ONLY permissions strictly required (`INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED` optional). Never request location, contacts, storage, SMS, or camera permissions.
2. **Component export hygiene**: Every `Activity`, `Service`, `BroadcastReceiver`, and `ContentProvider` must explicitly declare `android:exported="false"` unless intentionally public (launcher `MainActivity` and `BIND_VPN_SERVICE`-protected `CyberMuxVpnService`).
3. **Config import hardening**: Sanitize all imported `wg-quick`, `vless://`, `vmess://`, `trojan://`, `ss://`, `hy2://`, and JSON profiles: cap file/input size (`<= 256 KB`), reject shell metacharacters, path traversal (`..`), and control characters before passing arguments to native binaries.
4. **No command injection**: Always invoke native binaries via `ProcessBuilder(List<String>)` with explicit argument arrays—never `Runtime.exec(String)` or `/system/bin/sh -c`.
5. **Privacy-first logging**: Never log user public IPs paired with browsing URLs, WireGuard private keys, Cloudflare API tokens, or Admin session tokens.

## Implementation Procedures
1. Inspect `AndroidManifest.xml` merged output (`app/build/intermediates/merged_manifest/`) for unintended exported components or transitive library permissions.
2. Verify `network_security_config.xml` forbids cleartext traffic globally except `127.0.0.1` loopback.
3. Verify SHA-256 checksums of all bundled native engines (`libaether.so`, `libsingbox.so`, `hev-socks5-tunnel.aar`).
4. Run `./gradlew lintDebug`, secret regex scans, and security unit tests on every PR via `security-audit.yml`.

## Testing Requirements
- Negative security unit tests for malformed/oversized configs, command injection payloads in profile names/hosts, unauthorized Admin API access (`401`/`403`/`429`), and Global API Key rejection.

## Common Errors & Troubleshooting
- **Transitive library injects unwanted permission**: Add `<uses-permission android:name="..." tools:node="remove"/>` in `app/src/main/AndroidManifest.xml` after verifying the library does not require it.

## Security Considerations
- Treat every imported subscription link, QR code, and Cloudflare API response as untrusted input.
- Ensure `android:debuggable` is never hardcoded to `true` in `AndroidManifest.xml`.
