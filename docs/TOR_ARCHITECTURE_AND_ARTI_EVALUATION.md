# Tor Architecture & Arti vs. C Tor Engineering Evaluation

**Decision:** Retain **C Tor 0.4.9.5 (`info.guardianproject:tor-android:0.4.9.5`)** with the pinned 8.8 MB Tor GeoIP database (`tor/geoip`), hardened with a real **`TorControlClient`**, **`hev-socks5-tunnel` MapDNS**, protocol-level upstream proxy verification, and explicit `TorExitVerificationStatus`.

---

## 1. Objective Comparison: Arti vs. C Tor on Android

Before reconstructing MuxVpn's Tor engine, we evaluated the official Tor Project documentation for both **Arti** (`https://arti.torproject.org/integrating-arti/custom-wrappers/android/`, `https://github.com/torproject/arti`) and **C Tor / Guardian Project `tor-android`** (`https://www.torproject.org/`):

| Criterion | Arti (Rust) on Android | C Tor 0.4.9.5 (`tor-android`) | Engineering Impact for MuxVpn |
| :--- | :--- | :--- | :--- |
| **Official Android Integration** | Requires writing and maintaining custom Rust JNI wrappers (`cargo-ndk`, cross-compiled `.so` per ABI, custom lifecycle bridge). | Prebuilt official Guardian Project AAR (`info.guardianproject:tor-android:0.4.9.5`) with verified Android ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`). | C Tor eliminates custom Rust JNI crash surfaces and CI NDK breakage. |
| **API Stability** | Official Arti documentation explicitly warns that **Arti's Rust embedding API is not yet stable** and subject to breaking changes; Tor VPN Beta warns against high-risk use. | Mature, battle-tested `torrc` + ControlPort v1 protocol (`AUTHENTICATE`, `GETINFO`, `SIGNAL NEWNYM`, `SIGNAL SHUTDOWN`). | C Tor is production-ready today without unstable FFI churn. |
| **Exit Country Selection (`ExitNodes {CC}`)** | Limited/evolving API support; requires custom GeoIP plumbing and lacks parity with C Tor's `ExitNodes`/`StrictNodes` + bundled `geoip` DB. | Native `GeoIPFile`, `ExitNodes {CC}`, and soft `StrictNodes 0` support backed by the pinned Tor 0.4.9.5 IPFire GeoIP database. | Essential for MuxVpn's honest requested-vs-actual exit verification. |
| **Upstream Proxy Support (`Socks5Proxy` / `HTTPSProxy`)** | Partial / evolving in Arti client config. | Native `Socks5Proxy`, `Socks5ProxyUsername`/`Password`, `HTTPSProxy`, `HTTPSProxyAuthenticator` in `torrc`. | Required for Tor upstream proxy support and multi-hop chaining (`WARP → Tor`, `Psiphon → Tor`, `Aether → Tor`, `Worker → Tor`). |
| **Control Interface & Circuit Health** | No standard ControlPort v1; requires custom RPC/FFI hooks. | Full `ControlPort` + `CookieAuthentication 1` providing real `GETINFO network-liveness`, `GETINFO circuit-status`, `SIGNAL NEWNYM`, and graceful `SIGNAL SHUTDOWN`. | Enables genuine liveness/circuit telemetry and safe identity renewal. |
| **Bridges & Pluggable Transports** | `obfs4`/`snowflake` integration still maturing in Arti mobile builds. | Mature `UseBridges` / `ClientTransportPlugin` architecture when bridges are added in future releases. | Safer long-term migration path. |
| **License** | MIT OR Apache-2.0 | 3-Clause BSD (Tor, libevent, zlib, zstd) + Apache-2.0 (OpenSSL 3.5) + CC BY-SA 4.0 (GeoIP). | Fully compatible with MuxVpn's GNU AGPL-3.0 license. |

**Conclusion:** Switching to Arti prematurely would trade a verified, stable, ControlPort-capable Android Tor binary for unstable custom Rust JNI bindings with incomplete `ExitNodes`/upstream-proxy parity. Re-evaluate Arti once Tor Project declares the Arti mobile/FFI embedding API stable (`1.x` embedding stability guarantee).

---

## 2. MuxVpn Hardened Tor Architecture

### A. Process Lifecycle & ControlPort (`TorControlClient`)
- **Executable:** Official `libtor.so` from `info.guardianproject:tor-android:0.4.9.5` executed with an isolated app-private `DataDirectory`, `ControlPort 127.0.0.1:<ephemeral>`, `CookieAuthentication 1`, `SocksPort 127.0.0.1:<ephemeral> IsolateDestAddr`, and `DNSPort 127.0.0.1:<ephemeral>`.
- **Real ControlPort Integration (`TorControlClient`):**
  - Authenticates via the hex-encoded 32-byte cookie file (`control_auth_cookie`).
  - Queries `GETINFO network-liveness` (`up` / `down`) and `GETINFO circuit-status` (counts real `BUILT` circuits) during startup, health checks, and diagnostics.
  - Sends `SIGNAL NEWNYM` for genuine circuit/identity renewal without restarting the Tor daemon.
  - Sends `SIGNAL SHUTDOWN` before process termination to flush state cleanly and avoid stale locks/circuits.
- **No Fake "Connected" State:** Tor is never marked `Connected` merely because `libtor.so` spawned. MuxVpn requires:
  1. Bootstrap reaches `100%` (`Bootstrapped 100%`).
  2. Local SOCKS5 listener passes an actual RFC 1928 handshake check.
  3. In VPN mode, Android `VpnService` TUN + `hev-socks5-tunnel` bridge starts cleanly.
  4. Real traffic verification through the Tor SOCKS5 proxy succeeds and observes the actual public exit IP.

### B. DNS Leak Prevention & Android VpnService Routing
- **TCP-Only Tor Exit + MapDNS:** Because Tor only transports TCP streams (not arbitrary UDP), MuxVpn configures `hev-socks5-tunnel` with **`useMapDns = true` and `udpOverUdp = false`**.
- All device DNS queries routed into the TUN interface are intercepted by `hev-socks5-tunnel`'s synthetic MapDNS mapper (`198.18.0.2/16`) and resolved over Tor's SOCKS5 `ATYP=DOMAIN` (remote hostname resolution inside the Tor circuit), preventing cleartext UDP DNS leaks outside the tunnel.
- **Proxy-Only Mode Disclosure:** When `torVpnMode` is disabled (or when the user selects **Proxy-only Mode**), MuxVpn runs Tor strictly as a local loopback SOCKS5 proxy (`127.0.0.1:<port>`) without creating an Android TUN interface, and clearly warns the user that other apps are **not** routed through Tor unless explicitly configured to use that proxy.

### C. Upstream Proxy & Multi-Hop Chaining
- Supports validated `socks5://` and `http://`/`https://` (`HTTP CONNECT`) upstream proxies (including authenticated URLs — credentials are stored encrypted and redacted from logs).
- **Protocol-Level Pre-Flight Verification:** Before applying or saving an upstream proxy, `TelegramProxyProber` / `TorEngineRunner` executes a real SOCKS5 RFC 1928 handshake or HTTP `CONNECT` probe rather than a bare TCP ping.
- **Explicit Controls:** Users control `torUpstreamProxyEnabled` and `torUpstreamFallbackToDirect`. If the upstream proxy fails and fallback is enabled, MuxVpn transparently falls back to direct Tor and logs the reason.
- **Honest Country Attribution:** An upstream proxy only carries Tor's entry-guard leg; it **never** determines the Tor exit country. MuxVpn clearly distinguishes upstream proxy location from verified Tor exit country.
- **Multi-Hop Support:** `EngineChainManager` chains `WARP → Tor`, `Aether → Tor`, `Psiphon → Tor`, and `Personal Worker → Tor` under **one** single `CyberMuxVpnService` owner by pointing Tor's `Socks5Proxy` at Hop 1's verified loopback SOCKS5 listener.

### D. Honest Exit Country & AI Service Diagnostics
- `ExitNodes {CC}` is applied with `StrictNodes 0` (soft preference) backed by the bundled `tor/geoip` database so connections still succeed when a requested country has no eligible exit relay.
- Every exit verification computes an explicit **`TorExitVerificationStatus`**:
  - `VERIFIED_ANY`: Automatic exit mode (`""`), exit IP & country confirmed via live lookup through Tor.
  - `VERIFIED_MATCH`: Requested country matches the actually observed exit country.
  - `VERIFIED_DIFFERENT`: Requested country was requested, but Tor selected a different exit country (displayed honestly — never disguised as the requested country).
  - `UNVERIFIED` / `FAILED`: Live exit lookup failed or has not yet completed.
- **AI Service Compatibility Diagnostics:** Real HTTPS/TLS/DNS checks through Tor against supported AI endpoints (`Gemini`, `ChatGPT`, `Claude`, etc.) honestly report blocks, Cloudflare/bot challenges, or geographic restrictions without claiming that a US exit guarantees access.
- **Privacy Guarantee:** MuxVpn never operates a Tor relay/exit, never logs user browsing destinations, and only starts Tor when explicitly selected by the user.
