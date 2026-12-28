# Psiphon Integration — Research Findings & Implementation Plan (v2.2.0)

**Status: IMPLEMENTED in v2.3.0.** The pinned official `psiphontunnel.aar` v2.0.44
(SHA-256-verified by `scripts/fetch-native-engines.sh`) ships as the `PSIPHON` engine:
`PsiphonEngineRunner` (local SOCKS5 → hev-socks5-tunnel → TUN), `PsiphonConfigBuilder`
(JVM-tested), a dedicated screen with a soft egress-region selector, and an honest
disabled-with-reason state until the user configures a Sponsor ID — no fake sponsor
identity is bundled. The research notes below are preserved verbatim for traceability.

---

## 1. Research conclusions (verified 2026-12-27)

| Question | Finding |
| --- | --- |
| Is Psiphon embeddable? | **Yes.** Official prebuilt Android library: `ca.psiphon:psiphontunnel` AAR distributed via the Maven-layout repository [Psiphon-Labs/psiphon-tunnel-core-Android-library](https://github.com/Psiphon-Labs/psiphon-tunnel-core-Android-library) — latest release **v2.0.44 (2026-12-03)**, 44,959,457 bytes, SHA-256 `aad970e07edde422d1fd0f1ecfc2922438270941145ad0c7d8ccd9c493471e93` (downloaded and hashed during this research). |
| License | **GPL-3.0** ([Psiphon-Labs/psiphon-tunnel-core](https://github.com/psiphon-labs/psiphon-tunnel-core)). CyberMux is AGPL-3.0 — GPL-3.0 → AGPL-3.0 is the permitted compatibility direction (same analysis as `docs/WORKER_LICENSE_COMPLIANCE.md`). |
| Core API | `PsiphonTunnel.newPsiphonTunnel(HostService)`, `startTunneling(embeddedServerEntries)`, `stop()`, `setVpnMode(boolean)`. A minimal `HostService` implementation only overrides `getContext()`, `getPsiphonConfig()` and `onListeningSocksProxyPort()` / `onConnected()` — every other callback has a safe default (verified against `MobileLibrary/Android/PsiphonTunnel/PsiphonTunnel.java` @ master). |
| Operational requirement | The Psiphon **config JSON** needs a `SponsorId`; third-party embedders obtain their sponsor identity from Psiphon per their client terms. Without an approved sponsor the engine must be presented as **disabled-with-reason**, never as a fake "available" engine. |
| Build considerations | Community reports note psiphon-tunnel-core is sensitive to Go toolchain versions; irrelevant for CyberMux because we would consume the **prebuilt pinned AAR** (same pattern as `hev-socks5-tunnel.aar`, `libaether.so`, `libsingbox.so`). |

## 2. Planned integration architecture (fits CyberMux exactly)

Psiphon runs as a **local SOCKS5 proxy** (`onListeningSocksProxyPort`) — the identical
shape CyberMux already uses for Tor. No new tunnel plumbing is required:

```
PsiphonTunnel (SOCKS 127.0.0.1:<port>)  →  hev-socks5-tunnel (existing)  →  Android TUN
```

1. `scripts/fetch-native-engines.sh`: fetch the pinned AAR
   (`ca/psiphon/psiphontunnel/2.0.44/psiphontunnel-2.0.44.aar`, SHA-256 above) into
   `vpn/engines/libs/psiphontunnel.aar`, exactly like `hev-socks5-tunnel.aar`.
2. `vpn/engines/build.gradle.kts`: `implementation(files("libs/psiphontunnel.aar"))`.
3. New `PsiphonEngineRunner` (vpn/engines): a small Android `Service` implementing
   `PsiphonTunnel.HostService`; `getPsiphonConfig()` builds the JSON
   (`SponsorId`, `EgressRegion` from user preference, `EmitBytesTransferred = true`,
   `DataStoreDirectory` under `noBackupFilesDir`); forwards
   `onListeningSocksProxyPort` / `onConnected` / `onDiagnosticMessage` (redacted) into
   the existing `VpnStateMachine`; exposes `socksPort` for `hev-socks5-tunnel` routing.
4. `CyberMuxVpnService.startPsiphon()`: mirror of `startTorProxyOnly()` flow —
   start runner → await SOCKS port → establish TUN → `hevBridge.start(socksPort)` →
   verify via `TunnelQualityVerifier` → `markConnected`.
5. Registry: add `VpnEngineType.PSIPHON` (kotlinx serialization is tolerant of added
   enum values), engine pill + Settings entry + EN/FA strings, Smart Connect candidate
   (SOCKS-transport candidate row).
6. Tests: pure-JVM config-builder test (JSON keys, region filtering, honest disabled
   state when no sponsor ID is configured).

## 3. Why not shipped in v2.2.0

- The engine runner is Android-only code that cannot be compile-verified in this
  environment before CI (the same class of issue as the `WgInteropVectorsTest`
  compile failures fixed earlier today); shipping an unverifiable engine violates
  the project's no-placeholder/no-fake-engine rule.
- Sponsor-ID semantics deserve a deliberate UX decision (disabled-until-configured
  vs. demo sponsor), which should not be rushed.
- Everything above is pinned down so the next cycle is a mechanical implementation.
