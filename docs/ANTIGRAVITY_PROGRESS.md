# MuxVpn — Antigravity Autonomous Engineering Progress Report & Checkpoint

**Last Updated:** 2026-12-29  
**Repository:** `https://github.com/arjeyproject/CyberMux` (`main`, committed locally above `v2.5.0` / `9d59ef3`)  
**Application Identity:** **MuxVpn** (`com.cybermux.vpn` Google Play · `com.cybermux.vpn.direct` Direct APK — signing identities untouched, no release tag published)  
**License:** GNU AGPL-3.0 (all upstream notices & compliance preserved in `THIRD_PARTY_NOTICES.md` and `docs/WORKER_LICENSE_COMPLIANCE.md`)

---

## 1. Mission Completion Summary

| # | Engineering Subsystem | Verification Status |
| :--- | :--- | :--- |
| 1 | **Centralized `EngineRegistry` (6-stage lifecycle)** | `IMPLEMENTED AND VERIFIED` (JVM unit tests) |
| 2 | **`EngineChainManager` & Protocol Compatibility Matrix** | `IMPLEMENTED AND VERIFIED` (JVM orchestration/rollback tests); `IMPLEMENTED BUT NOT PHYSICALLY VERIFIED` (Android device TUN) |
| 3 | **Psiphon Native Integration (`psiphon-tunnel-core` v2.0.44)** | `IMPLEMENTED AND VERIFIED` (config/partner/redaction JVM tests); `BLOCKED BY PROVIDER` (awaiting Psiphon Forge partner `MUXVPN_PSIPHON_CONFIG_B64` provisioning) |
| 4 | **Tor Professional Reconstruction (C Tor 0.4.9.5 + ControlPort)** | `IMPLEMENTED AND VERIFIED` (real loopback ControlPort + SOCKS5/HTTP upstream probe tests); `IMPLEMENTED BUT NOT PHYSICALLY VERIFIED` (Android device TUN) |
| 5 | **WireGuard Smart Endpoint Scanner (Noise_IKpsk2 IPv4/IPv6)** | `IMPLEMENTED AND VERIFIED` (real cryptographic UDP Noise_IKpsk2 loopback responder + safe verified-only `.conf` substitution) |
| 6 | **Cloudflare WARP & Centralized Clean IP Scanner (Separated Categories & 6-Stage Verification)** | `IMPLEMENTED AND VERIFIED` (JVM crypto/scanner/scoring tests); `IMPLEMENTED BUT NOT PHYSICALLY VERIFIED` (live mobile ISP radio switching) |
| 7 | **Cloudflare Personal Worker Platform + Full Dashboard + ZXing VLESS/Trojan QR Generator** | `IMPLEMENTED AND VERIFIED` (`16/16` Node.js Worker tests + `CloudflareDashboardApiTest` MockWebServer + static security audit) |
| 8 | **Telegram Proxy — Automatic Discovery Only (Zero Manual Entry)** | `IMPLEMENTED AND VERIFIED` (real loopback SOCKS5 Telegram DC2 CONNECT + MTProto secret validator + automatic dead-proxy pruning) |
| 9 | **Clean Home Dashboard (Expandable Registry Engine List + Multi-Hop Chain Mode)** | `IMPLEMENTED AND VERIFIED` (Debug/Release Play + Direct compilation + Android Lint); `IMPLEMENTED BUT NOT PHYSICALLY VERIFIED` (on physical handset) |
| 10 | **Room Database Non-Destructive Upgrade (`v4 → v5`)** | `IMPLEMENTED AND VERIFIED` (`MIGRATION_4_5` adds `verifiedCountryCode`, `verifiedCountryName` to `telegram_proxies` preserving existing user data) |

---

## 2. Root-Cause Bugs Discovered & Fixed

| # | File / Subsystem | Root Cause | Fix Implemented |
| :--- | :--- | :--- | :--- |
| 1 | `vpn/engines/PsiphonEngineRunner.kt` | Omitted mandatory numeric `ClientVersion`, causing `strconv.Atoi("")` failure in upstream `psiphon/config.go:1767`. | Enforced numeric `ClientVersion` (`BuildConfig.VERSION_CODE` / `DEFAULT_CLIENT_VERSION`). |
| 2 | `vpn/engines/PsiphonEngineRunner.kt` | Emitted legacy `DataStoreDirectory` instead of official `DataRootDirectory` (`psiphon/config.go:1756`). | Emits `DataRootDirectory` backed by app-private `noBackupFilesDir`. |
| 3 | `vpn/engines/PsiphonEngineRunner.kt` | `parseOfficialConfigJson()` stripped `RemoteServerListURLs`, `RemoteServerListSignaturePublicKey`, `ObfuscatedServerListRootURLs`, and `AdditionalParameters`. | Added `buildFromPartnerJson()` preserving every official partner JSON field verbatim. |
| 4 | `vpn/engines/PsiphonEngineRunner.kt` | Never invoked `PsiphonTunnel.setVpnMode(true)` before `startTunneling()` and omitted `onListeningHttpProxyPort`/`onClientRegion`/`notifyAppResumed()`. | Wired `setVpnMode`, all HostService callbacks, and `MainActivity.onResume()` notification. |
| 5 | `vpn/engines/CyberMuxVpnService.kt` | Started `hev-socks5-tunnel` with `udpOverUdp = true, useMapDns = false` for Psiphon even though `goptlib` SOCKS5 is TCP-only (dropped TUN UDP DNS queries). | Switched Psiphon TUN bridge to `useMapDns = true, udpOverUdp = false`. |
| 6 | `vpn/engines/NativeSubprocessEngines.kt` | `TorEngineRunner.stop()` terminated `libtor.so` without graceful ControlPort `SIGNAL SHUTDOWN`; upstream proxy validation only checked raw TCP instead of SOCKS5/HTTP protocol. | Added `TorControlClient` (`AUTHENTICATE`, `GETINFO network-liveness`, `GETINFO circuit-status`, `SIGNAL NEWNYM`, `SIGNAL SHUTDOWN`) and RFC 1928 / HTTP `CONNECT` verification. |
| 7 | `vpn/engines/NativeSubprocessEngines.kt` | `SingBoxEngineRunner` hardcoded a single `active-config.json` file, blocking two-hop chains (`sing-box → sing-box` / `WARP → Worker`). | Parameterized `configFileName` and added `upstreamSocksPort` detour chaining (`hop2SingBoxRunner`). |
| 8 | `app/CyberMuxViewModel.kt` | `togglePersonalWorkerTrojan()` mutated `enableTrojan = useTrojan` instead of `useTrojanClient = useTrojan`, breaking VLESS-WS ↔ Trojan-WS client switching on deployed Workers. | Fixed to update `useTrojanClient = useTrojan`. |
| 9 | `core/network/CloudflareApiClient.kt` | `createWorkerTail()` returned `CloudflareWorkerTailInfo` with `available = false` even on HTTP 200 tail creation. | Set `available = tailId.isNotBlank()` and verified via `CloudflareDashboardApiTest`. |
| 10 | `core/security/SecurityGuards.kt` | `SecretRedactor.headerSecretRegex` did not match closing quotes on JSON keys (`"SponsorId":"..."`, `"password":"..."`, `"token":"..."`). | Hardened regex with `\"?\s*[:=]` and added regression tests in `PsiphonConfigBuilderTest`. |
| 11 | `vpn/engines/EngineChainManager.kt` | Partial Hop 2 startup failures did not call `stopHop2()` before rolling back Hop 1. | Added `runCatching { stopHop2() }` before `stopChain()` on Hop 2 failure. |
| 12 | `feature/psiphon/PsiphonScreen.kt` | Exposed manual `SponsorId` and `PropagationChannelId` text inputs to ordinary end users. | Removed all end-user credential inputs; replaced with `PsiphonPartnerConfigProvider` (`MUXVPN_PSIPHON_CONFIG_B64` build-time injection + Keystore advanced JSON fallback). |
| 13 | `feature/telegram/TelegramProxyCenterScreen.kt` | Exposed manual host/port/secret entry forms and mixed unverified proxies into the usable list. | Rebuilt as **Automatic Discovery Only** showing strictly verified working MTProto/SOCKS5 proxies with latency, verified country, Telegram deep-link launch, and third-party privacy warning. |

---

## 3. Build, Test, Lint & Security Verification Results

All automated checks passed on **2026-12-29** with zero failures and zero errors:

| Command / Verification Suite | Result | Details |
| :--- | :---: | :--- |
| `./gradlew test testDebugUnitTest lintDebug -PcybermuxChannel=play --no-daemon` | **PASS** | `120 / 120` JUnit tests (`app`: 3, `core:localization`: 3, `core:model`: 4, `core:network`: 55, `core:security`: 3, `vpn:config`: 9, `vpn:engines`: 24, `vpn:scanner`: 19) + Android Lint across all 14 Android modules |
| `./gradlew :app:testDebugUnitTest :app:compileReleaseKotlin -PcybermuxChannel=direct --no-daemon` | **PASS** | Direct APK channel (`com.cybermux.vpn.direct`) unit tests + Release Kotlin compilation |
| `./gradlew :app:compileReleaseKotlin -PcybermuxChannel=play --no-daemon` | **PASS** | Google Play channel (`com.cybermux.vpn`) Release Kotlin compilation |
| `npm --prefix backend/cloudflare-workers test` | **PASS** | `16 / 16` Node.js tests (VLESS v0, Trojan SHA-224, fallback chain, NAT64, ad-block, admin worker auth) |
| Static security, secret, manifest & SHA-256 digest audit (`.github/workflows/security-audit.yml`) | **PASS** | `0` hardcoded secrets/keystores/X-Auth-Key leaks; `allowBackup="false"`, `usesCleartextTraffic="false"`, `BIND_VPN_SERVICE` verified; `9` pinned SHA-256 native digests |

**Total Automated Tests Executed & Passed:** **`136 / 136`** (`120` JVM/Android JUnit + `16` Node.js Worker tests).

---

## 4. Remaining External Dependencies & Physical Device Steps

1. **Psiphon Forge Partner Provisioning (`BLOCKED BY PROVIDER`):**
   - Submit MuxVpn (`arjeyproject/CyberMux`, packages `com.cybermux.vpn` & `com.cybermux.vpn.direct`, `ca.psiphon:psiphontunnel:2.0.44`) at **https://forge.psiphon.ca/en/contact**.
   - Base64-encode the issued `psiphon_config.json` and `embedded_server_entries` and add them to GitHub Actions secrets `MUXVPN_PSIPHON_CONFIG_B64` and `MUXVPN_PSIPHON_EMBEDDED_SERVERS_B64` (never commit to Git). Full checklist in `docs/PSIPHON_INTEGRATION.md`.
2. **Physical Android Device End-to-End TUN Verification (`IMPLEMENTED BUT NOT PHYSICALLY VERIFIED`):**
   - Install a debug build on a physical Android 12–15 handset with real Wi-Fi + cellular SIM to verify:
     - Android `VpnService.prepare()` TUN creation & Wi-Fi ↔ cellular handoff across WARP/WireGuard, Aether MASQUE, Tor (ControlPort + MapDNS), Personal Cloudflare Worker (WS 101 + sing-box), and Multi-Hop Chain Mode (`WARP → Tor`, `Aether → Tor`, `Worker → Tor`).
     - Live Cloudflare Scoped API Token connection (Basic & Advanced profiles), custom domains/routes, Workers Tail, and ZXing QR scanning on a second device.
     - Live Telegram automatic proxy discovery & `tg://proxy` / `tg://socks` deep-link handoff into the Telegram Android client.
3. **Production Release Gating:**
   - No GitHub Release or Git tag was published in this mission per instructions. When ready to release `v2.6.0`, bump `versionCode`/`versionName` in `app/build.gradle.kts`, update `CHANGELOG.md` / release notes, and trigger the signed Play/Direct release workflow only after explicit maintainer approval.
