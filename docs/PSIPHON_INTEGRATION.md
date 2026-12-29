# Psiphon Integration — Native `psiphon-tunnel-core` v2.0.44 & Zero-Manual-Entry Architecture

**Status:**
- **Native Engine & Android VpnService Plumbing:** `IMPLEMENTED AND VERIFIED` (JVM/loopback tests) / `IMPLEMENTED BUT NOT PHYSICALLY VERIFIED` (on physical Android device TUN).
- **Zero-Manual-Entry Partner Provisioning (`SponsorId` / `PropagationChannelId`):** `BLOCKED BY PROVIDER` until official Psiphon Forge partner credentials are issued for MuxVpn (`arjeyproject/CyberMux`) and injected via CI secrets (`MUXVPN_PSIPHON_CONFIG_B64`).

---

## 1. Upstream Facts & Pinned Native Library

| Item | Verified Detail |
| :--- | :--- |
| **Upstream Library** | Official prebuilt Android AAR: `ca.psiphon:psiphontunnel:2.0.44` from [Psiphon-Labs/psiphon-tunnel-core-Android-library](https://github.com/Psiphon-Labs/psiphon-tunnel-core-Android-library) |
| **Size & Integrity** | `44,959,457` bytes, SHA-256 `aad970e07edde422d1fd0f1ecfc2922438270941145ad0c7d8ccd9c493471e93` (fetched unmodified by `scripts/fetch-native-engines.sh`) |
| **License** | **GPL-3.0** ([Psiphon-Labs/psiphon-tunnel-core](https://github.com/Psiphon-Labs/psiphon-tunnel-core)). Compatible with MuxVpn's **GNU AGPL-3.0** (`GPL-3.0 → AGPL-3.0`). |
| **Supported ABIs** | `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86` (all packaged inside `psiphontunnel.aar`). |

---

## 2. Root-Cause Repairs Implemented Against Upstream `psiphon-tunnel-core`

Auditing the actual upstream Go source (`psiphon/config.go`, `MobileLibrary/Android/PsiphonTunnel/PsiphonTunnel.java`) uncovered six subtle production bugs that are now fixed in `vpn/engines/src/main/kotlin/com/cybermux/vpn/engines/PsiphonEngineRunner.kt` and `CyberMuxVpnService.kt`:

1. **Mandatory Numeric `ClientVersion` (`psiphon/config.go` `strconv.Atoi`):**
   Upstream `LoadConfig` requires `ClientVersion` as an integer string (`"250"` matching `BuildConfig.VERSION_CODE`), failing config validation when omitted or non-numeric (`"2.5.0"`). `PsiphonConfigBuilder` now normalizes and validates a strictly numeric `ClientVersion`.
2. **Modern `DataRootDirectory` vs Legacy `DataStoreDirectory`:**
   Modern `psiphon-tunnel-core` v2.x reads `DataRootDirectory` (falling back to `DataStoreDirectory` only on legacy paths). MuxVpn now sets **`DataRootDirectory`** explicitly to an isolated app-private directory under `noBackupFilesDir`.
3. **Full Partner JSON Preservation:**
   Previous parsing stripped critical Psiphon Forge partner fields (`RemoteServerListURLs`, `RemoteServerListSignaturePublicKey`, `ObfuscatedServerListRootURLs`, `AdditionalParameters`, `TrustedCACertificatesFilename`). `PsiphonConfigBuilder.buildFromPartnerConfig(...)` now **preserves every field** of the official partner JSON and only overlays runtime fields (`DataRootDirectory`, `ClientVersion`, `EgressRegion`, `LimitTunnelProtocols`, `UpstreamProxyURL`, `EmitBytesTransferred`, `EmitDiagnosticNotices`).
4. **VPN Mode & Socket Protection (`setVpnMode(true)` + `bindToDevice(fd)`):**
   `PsiphonEngineRunner` invokes `PsiphonTunnel.setVpnMode(true)` when running under Android `VpnService` and binds `HostService.bindToDevice(fd)` directly to `VpnService.protect(fd)` so Psiphon's own control/tunnel sockets never loop into the TUN interface.
5. **TCP-Only `hev-socks5-tunnel` MapDNS:**
   Psiphon's local SOCKS5 proxy (Go `goptlib`) does **not** support UDP ASSOCIATE. `CyberMuxVpnService.startPsiphon()` therefore configures `hev-socks5-tunnel` with **`useMapDns = true, udpOverUdp = false`** so all device DNS lookups resolve through the Psiphon TCP SOCKS5 tunnel without leaking UDP-53 traffic.
6. **Complete HostService Callbacks & Lifecycle Hooks:**
   Implements `onListeningSocksProxyPort`, `onListeningHttpProxyPort`, `onAvailableEgressRegions` (dynamically populates the UI country picker instead of hardcoding fake countries), `onClientRegion`, `onConnectedServerRegion`, `onConnected`, `onConnecting`, `onExiting`, `onBytesTransferred`, and `notifyAppResumed()` wired from `MainActivity.onResume()`.

---

## 3. Solving the Sponsor ID Problem (Zero Manual Entry for End Users)

### Why `SponsorId` & `PropagationChannelId` Are Mandatory
Upstream `psiphon/config.go` (`LoadConfig`) enforces that both `SponsorId` and `PropagationChannelId` are non-empty, and Psiphon's production broker/server network authorizes clients strictly by partner-issued `SponsorId` + `PropagationChannelId` + signed `RemoteServerListURLs` / `RemoteServerListSignaturePublicKey` + `embedded_server_entries`.

- **No public "free/default" Sponsor ID exists** for arbitrary third-party apps.
- Inventing random IDs or extracting keys from the official Psiphon app violates Psiphon's terms and fails server authentication.

### MuxVpn's Compliant Zero-Manual-Entry Architecture
1. **Zero End-User Credential Inputs:**
   `PsiphonScreen` contains **zero** Sponsor ID, PropagationChannelId, or activation code text fields. Ordinary users only see Automatic Mode, Engine-Confirmed Regions (once provisioned), and collapsed Advanced Diagnostics.
2. **Build-Time Partner Provisioning (`PsiphonPartnerConfigProvider`):**
   `app/build.gradle.kts` reads base64-encoded GitHub Actions / local build secrets at compile time into `BuildConfig` without ever committing them to Git:
   - `MUXVPN_PSIPHON_CONFIG_B64` → Base64-encoded official `psiphon_config.json` from Psiphon Forge.
   - `MUXVPN_PSIPHON_EMBEDDED_SERVERS_B64` → Base64-encoded official `embedded_server_entries` list.
   At runtime, `PsiphonPartnerConfigProvider` resolves credentials in priority order:
   1. `BUILD_EMBEDDED` (from `BuildConfig.PSIPHON_CONFIG_B64`, invisible to users — 1-tap `Psiphon → Connect → Connected`).
   2. `IMPORTED_JSON_VAULT` (encrypted in Android Keystore via `KeystoreSecureVault` for developer/QA testing via collapsed Advanced Diagnostics JSON file import).
   3. `UNCONFIGURED` → `EngineRegistry` honestly reports `EngineAvailabilityStatus.BLOCKED_BY_PROVIDER` and refuses to pretend Psiphon is ready.
3. **Secret Redaction:**
   `SecretRedactor` masks `SponsorId`, `PropagationChannelId`, and `UpstreamProxyURL` credentials from all diagnostic logs.

### Official Activation Checklist (Psiphon Forge)
To activate 1-tap Psiphon for all MuxVpn users:
1. Submit a partner integration request via **Psiphon Forge**: https://forge.psiphon.ca/en/contact
2. Provide project details:
   - **App Name:** MuxVpn (open-source Android app, GNU AGPL-3.0)
   - **Repository:** `https://github.com/arjeyproject/CyberMux`
   - **Android Package IDs:** `com.cybermux.vpn` (Google Play) and `com.cybermux.vpn.direct` (GitHub Direct APK)
   - **Library Version:** `ca.psiphon:psiphontunnel:2.0.44` (GPL-3.0 unmodified official AAR)
3. Once Psiphon issues the official `psiphon_config.json` and `embedded_server_entries` bundle:
   - Base64-encode both files (single line, no line breaks).
   - Store them as encrypted repository secrets `MUXVPN_PSIPHON_CONFIG_B64` and `MUXVPN_PSIPHON_EMBEDDED_SERVERS_B64` in GitHub Actions (never commit to Git!).
   - Rebuild the APK/AAB — `PsiphonPartnerConfigProvider` automatically detects `BUILD_EMBEDDED` and unlocks 1-tap Psiphon connection with zero UI changes needed.

---

## 4. Multi-Hop Chaining Limitations (Verified)
- **`Psiphon → Psiphon` is NOT TECHNICALLY SUPPORTED:** `ca.psiphon.PsiphonTunnel` enforces a strict process-wide Go singleton (`PsiphonTunnel.INSTANCE`), preventing two simultaneous Psiphon instances inside one Android process. `EngineChainManager` explicitly rejects this pair.
- **`Psiphon → WARP` is NOT TECHNICALLY SUPPORTED:** Psiphon's local SOCKS5 proxy does not support UDP ASSOCIATE, so WireGuard UDP datagrams cannot traverse Psiphon directly.
- **Supported Psiphon Chains:** `WARP → Psiphon`, `Aether → Psiphon`, `sing-box → Psiphon`, `Personal Worker → Psiphon` (via `UpstreamProxyURL`), and `Psiphon → Tor` / `Psiphon → sing-box` (using Psiphon's verified loopback SOCKS5 port as Hop 2's upstream).
