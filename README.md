# CyberMux — Professional Multi-Protocol Android VPN Platform

**Make Internet Access Simple for Everyone.**

Official YouTube Channel: [youtube.com/@CyberMux](https://youtube.com/@CyberMux)

CyberMux is a native Kotlin + Jetpack Compose (Material Design 3) Android VPN application engineered for truthful, transparent, one-tap internet access across restrictive networks. It supports **English (default, LTR)** and **Persian / فارسی (RTL)**, Dark/Light/System/Material You themes, and adaptive navigation (floating water-drop bar on phones, navigation rail on tablets/foldables).

---

## Verified Connection Engines

| Engine | Upstream & Version | License | Capabilities |
| :--- | :--- | :--- | :--- |
| **WARP / WireGuard Direct** | Pure-Kotlin Noise IKpsk2 data plane + `com.wireguard.android:tunnel:1.0.20260102` | MIT / Apache-2.0 | Direct Cloudflare WARP enrollment & WireGuard `.conf` tunneling over protected UDP sockets with automatic 120s rekeying and keepalive |
| **Aether Core** | `CluvexStudio/Aether` `v2.5.0` (`libaether.so`, SHA-256 verified) | GNU AGPLv3 | MASQUE over HTTP/3 (QUIC) & HTTP/2 (TCP), WireGuard WARP, Gool (WARP-in-MASQUE + NAT64 region exit), MiM (MASQUE-in-MASQUE) |
| **sing-box** | `SagerNet/sing-box` `v1.14.11` (`libsingbox.so`, SHA-256 verified) | GPLv3 | VLESS (Reality/WS/gRPC/HTTPUpgrade), VMess, Trojan, Shadowsocks, Hysteria2, TUIC, SOCKS5, and raw validated JSON profiles |
| **Tor Network** | `info.guardianproject:tor-android:0.4.9.5` (`libtor.so`) | BSD-3-Clause | Full-device VPN mode (TCP + Tor DNS) or local SOCKS5 proxy (`127.0.0.1:9050`), live bootstrap progress, circuit inspection, `NEWNYM`, exit IP verification |
| **TUN-to-SOCKS5 Bridge** | `heiher/hev-socks5-tunnel` `v2.21.0` (`hev-socks5-tunnel.aar`) | MIT | Bridges Android `VpnService` TUN fd to loopback SOCKS5 engines with live upload/download telemetry |

---

## Key Features

- **ISP-Aware Clean IP & Endpoint Scanner:** Real cryptographic WireGuard Noise IKpsk2 handshake probing across stratified Cloudflare WARP subnets and ports (never ping-only). Measures latency, jitter, packet loss, distinguishes ICMP closed ports from timeouts, scores endpoints per detected ISP/ASN fingerprint, and persists Favorites, Recent Results, and Scan History in Room.
- **Personal Cloudflare Worker Manager:** Connects strictly via least-privilege **Scoped API Tokens** (Global API Keys are rejected). Verifies token scopes, deploys/updates/deletes hardened ES Module Worker templates, tests `/health`, and provides built-in diagnostics for Cloudflare errors `1101`, `1102`, `1027`, `1016`, and `520–526`.
- **AI Service Connectivity Suite:** Real DNS resolution, TLS handshake, and HTTPS reachability probes for Google Gemini, Gemini API, ChatGPT, OpenAI API, Claude, Perplexity, and GitHub without transmitting prompts or API keys.
- **Owner Admin Console:** Zero hardcoded passwords in the APK. Secured server-side via the CyberMux Cloudflare Worker (`backend/cloudflare-workers/`) using salted SHA-256 secret verification, per-IP rate limiting, expiring HMAC-SHA256 sessions, and KV-persisted security audit logs.

---

## Building Locally

### Prerequisites
- JDK 21 (bytecode target JDK 17)
- Android SDK (`compileSdk = 36`, `targetSdk = 35`, `minSdk = 29`)
- `curl`, `tar`, `sha256sum`

### Fetch SHA-256-Verified Native Engines & Build
```bash
./scripts/fetch-native-engines.sh
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug assembleRelease
```

---

## Documentation
- [Architecture Overview](docs/ARCHITECTURE.md)
- [Security Architecture & Audit](docs/SECURITY.md)
- [Owner Admin Bootstrap & Cloudflare Setup](docs/ADMIN_BOOTSTRAP.md)
- [Third-Party Open-Source Notices](THIRD_PARTY_NOTICES.md)

## License
Distributed under the **GNU Affero General Public License v3.0 (AGPL-3.0)**. See [LICENSE](LICENSE).
