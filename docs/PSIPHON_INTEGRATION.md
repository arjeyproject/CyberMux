# Psiphon Integration — Architecture & v2.5.0 Reimplementation

**Status: REIMPLEMENTED & HARDENED in MuxVpn v2.5.0.** The pinned official `ca.psiphon:psiphontunnel` v2.0.44 AAR (`44,959,457` bytes, SHA-256 `aad970e07edde422d1fd0f1ecfc2922438270941145ad0c7d8ccd9c493471e93`, GPL-3.0) runs natively inside MuxVpn as `VpnEngineType.PSIPHON` in both **VPN Mode** (via `hev-socks5-tunnel` + Android `VpnService`) and **Proxy-only Mode** (local loopback SOCKS5).

### v2.5.0 Root-Cause Repairs (Verified Against Upstream `psiphon/config.go:1760`)
1. **Mandatory `PropagationChannelId` Supplied Alongside `SponsorId`:** Upstream `psiphon/config.go:1760` rejects any config JSON missing `PropagationChannelId`. `PsiphonConfigBuilder` now emits both `PropagationChannelId` (user-supplied or fallback `"0"`) and user-supplied `SponsorId`.
2. **Clean `embeddedServerEntries`:** Passes `""` (or user-imported entries) to `startTunneling(...)` rather than invalid `"[]"`.
3. **Android VPN Loop Prevention (`bindToDevice(fd)`):** Wires `PsiphonTunnel.HostService.bindToDevice(fileDescriptor)` to Android `VpnService.protect(fd)` so Psiphon's own control/tunnel sockets never loop back into the TUN interface.
4. **Genuine Readiness Wait:** Awaits **both** local SOCKS5 listener readiness (`onListeningSocksProxyPort` + RFC 1928 handshake) **and** genuine `onConnected()` tunnel establishment before reporting Connected.
5. **Official Transport & CDN Domain Fronting Strategies (`LimitTunnelProtocols`):** Exposes `Auto`, `Direct OSSH/QUIC`, `CDN Domain Fronting (Meek)`, `Unfronted Meek HTTPS`, and `Decoy / Refraction (TapDance / Conjure)` alongside optional validated `UpstreamProxyURL` and one-tap **`psiphon_config.json`** import (`PsiphonConfigBuilder.parseOfficialConfigJson`).
6. **Honest Sponsor ID Policy:** MuxVpn **never** fabricates, bundles, or leaks an unauthorized Sponsor ID. Without an authorized Sponsor ID configured by the user, the UI clearly explains the requirement and links to official JSON import.

---

## 1. Upstream Research Facts (Verified)

| Question | Finding |
| --- | --- |
| Is Psiphon embeddable? | **Yes.** Official prebuilt Android library: `ca.psiphon:psiphontunnel` AAR distributed via [Psiphon-Labs/psiphon-tunnel-core-Android-library](https://github.com/Psiphon-Labs/psiphon-tunnel-core-Android-library) — **v2.0.44**, 44,959,457 bytes, SHA-256 `aad970e07edde422d1fd0f1ecfc2922438270941145ad0c7d8ccd9c493471e93`. |
| License | **GPL-3.0** ([Psiphon-Labs/psiphon-tunnel-core](https://github.com/Psiphon-Labs/psiphon-tunnel-core)). MuxVpn is **AGPL-3.0** (`GPL-3.0 → AGPL-3.0` is compatible). |
| Core API | `PsiphonTunnel.newPsiphonTunnel(HostService)`, `startTunneling(embeddedServerEntries)`, `stop()`, `bindToDevice(fd)`, `onAvailableEgressRegions`, `onConnectedServerRegion`, `onListeningSocksProxyPort`, `onConnected`, `onBytesTransferred`. |
| Operational requirement | Official `psiphon-tunnel-core` requires an authorized `SponsorId` + `PropagationChannelId`. Never fabricate credentials; present a transparent configuration path (`psiphon_config.json` import or manual entry). |
| CDN Fronting honesty | CDN domain fronting (`FRONTED-MEEK-*`) is exposed strictly via upstream `LimitTunnelProtocols` and is **not** advertised as universally available on every network or server list. |

## 2. Integration Architecture in MuxVpn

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
