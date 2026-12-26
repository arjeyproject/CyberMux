# CyberMux Architecture

## Module Graph

```text
:app (MainActivity, CyberMuxViewModel, CyberMuxApplication, Manifest)
 ├── :feature:home       (Hero Connect Orb, Live Telemetry, IP/ISP, Quick Engines, YouTube Card)
 ├── :feature:cleanip    (7-Section ISP-Aware Clean IP & Endpoint Scanner UI)
 ├── :feature:cloudflare (Scoped API Token Worker CRUD, Health Tests, Error Diagnostics)
 ├── :feature:aether     (Aether Core v2.5.0 Transports + sing-box/WG Profile Manager)
 ├── :feature:tor        (Tor Bootstrap, Circuits, NEWNYM, VPN vs Local SOCKS5 Mode)
 ├── :feature:ai         (DNS/TLS/HTTPS Reachability Suite for Gemini & AI Services)
 ├── :feature:admin      (Server-Authenticated Owner Console)
 ├── :feature:settings   (EN/FA RTL, Themes, DNS, Split Tunnel, Kill Switch, Licenses)
 ├── :vpn:engines        (CyberMuxVpnService, DirectWarpDataPlane, Aether/sing-box/Tor/hev-tunnel)
 ├── :vpn:scanner        (BLAKE2s, X25519/ChaCha20Poly1305, NoiseWireGuard, RealWarpHandshakeProber)
 ├── :vpn:config         (Sanitized WireGuard & URI Parsers, SingBox/Hev/Aether Config Generators)
 ├── :core:network       (PublicIpDetector, IpReputationAnalyzer, AiTester, CloudflareApi, AdminApi)
 ├── :core:database      (Room DB: Endpoints, ScanSessions, ProxyProfiles + DataStore Preferences)
 ├── :core:designsystem  (CyberMux Theme, Vector Logo, GlassCard, AnimatedConnectOrb, WaterDropNav)
 ├── :core:localization  (English LTR + Persian RTL String Registry & BiDi Isolator)
 ├── :core:security      (AndroidKeyStore AES-256-GCM SecureVault, TokenValidator, SecretRedactor)
 └── :core:model         (Pure Kotlin/JVM Immutable Domain Models)

backend/cloudflare-workers/ (Free-Tier Admin Auth, Remote Config, KV Audit Log & Diagnostics Worker)
```

## Truthful Tunnel Lifecycle

1. **Public Endpoint Discovery** (`:vpn:scanner`) — Probes Cloudflare WARP UDP endpoints using genuine 148-byte WireGuard Noise IKpsk2 Handshake Initiation packets and validates 92-byte cryptographic Handshake Responses / 64-byte Cookie Replies.
2. **WARP Account Enrollment** (`WarpEnrollmentClient`) — Enrolls real Curve25519 credentials against Cloudflare's WARP API (with fallback registration mirrors) and encrypts credentials in `KeystoreSecureVault`.
3. **Configuration Synthesis** (`:vpn:config`) — Sanitizes imported configs (<=256 KB, no shell metacharacters, no `file://` paths) and runs `sing-box check` before launching.
4. **Tunnel Data Plane** (`CyberMuxVpnService`) — Establishes `VpnService` TUN with loop prevention (`addDisallowedApplication(packageName)` for subprocess SOCKS5 engines; `protect(socket)` for direct UDP WireGuard), emits `TunnelState.Connected` strictly after engine readiness/handshake confirmation, and polls real traffic counters at 1 Hz.

## Infrastructure Transparency

- **Free Tier Architecture:** CyberMux runs without a dedicated VPS for WARP, Aether MASQUE, Tor, and personal Cloudflare diagnostic Workers.
- **Known Platform Boundaries:**
  - Cloudflare Workers execute HTTP/HTTPS/WebSocket workloads within Free plan limits (10ms CPU/request, 100k requests/day); they are not raw UDP VPN servers.
  - Custom `sing-box` profiles (`vless://`, `vmess://`, `trojan://`, `ss://`, `hysteria2://`, `tuic://`) require the user's own proxy server.
  - Tor exit IPs rotate dynamically, carry TCP + Tor DNS only, have higher latency, and may be challenged by some AI services.
