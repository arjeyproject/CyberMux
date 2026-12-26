# CyberMux — Professional Multi-Protocol Android VPN Platform

**Make Internet Access Simple for Everyone.**

- Official YouTube: [youtube.com/@CyberMux](https://youtube.com/@CyberMux) (`@CyberMux`)
- Official Telegram: [t.me/Cyber_Mux](https://t.me/Cyber_Mux) (`@Cyber_Mux`)
- Persian User Manual: [راهنمای کامل فارسی (docs/USER_GUIDE_FA.md)](docs/USER_GUIDE_FA.md)

CyberMux is a native Kotlin + Jetpack Compose (Material Design 3) Android VPN application engineered for simple, reliable, transparent one-tap internet access. Version `2.1.0` delivers **Aether Core v2.5.0 Automatic Protocol Discovery & Network-Aware Smart Connect Memory**, a complete **Personal Cloudflare Worker VLESS-over-WS Tunnel** engine (`cloudflare:sockets` TCP + DoH), upgraded **Tor `0.4.9.5`** with bundled GeoIP soft exit selection and AI reachability checks, a **Multi-Factor Clean IP Scanner** (`WARP UDP` + `CF Edge TLS` + throughput), and a **Public Proxy Manager** — all inside the **Prism-Mux** UI with **English (LTR)** and **Persian / فارسی (RTL)** support.

---

## معرفی کوتاه و شروع سریع (فارسی)

**سایبرماکس (CyberMux v2.1.0)** یک اپلیکیشن سبک، پایدار، شفاف و چندپروتکلی VPN برای اندروید (نسخه ۱۰ و بالاتر) است که با هدف **ساده‌سازی دسترسی به اینترنت آزاد برای همه** ساخته شده است.

### شروع سریع در ۴ گام:
1. فایل APK مناسب پردازنده گوشی خود (معمولاً `arm64-v8a`) را از بخش [Releases](https://github.com/arjeyproject/CyberMux/releases/latest) نصب کنید.
2. در اولین اجرا، صفحه خوش‌آمدگویی `@CyberMux` را مشاهده و تأیید کنید.
3. در صفحه **خانه**، حالت **اتصال هوشمند (Smart Auto)** را انتخاب و دکمه بزرگ **اتصال** را لمس کنید؛ سایبرماکس بهترین موتور کارآمد روی شبکه فعلی شما را کشف، ترافیک واقعی آن را تأیید و برای اتصال‌های بعدی به خاطر می‌سپارد.
4. برای ساخت و اتصال یک‌لمسی به **ورکر تونل شخصی کلادفلر (VLESS-WS)** از کارت میان‌بر صفحه خانه استفاده کنید، و برای وارد کردن کانفیگ‌ها (`sing-box` / `WireGuard` / پراکسی عمومی) به تب **پروفایل‌ها** و برای اسکن چندعاملی آی‌پی تمیز به **منوی همبرگری** بروید.

📖 برای راهنمای کامل فارسی (نصب، اتصال هوشمند و حافظه شبکه، اسکنر چندعاملی آی‌پی تمیز، ورکر تونل شخصی کلادفلر، تور با GeoIP، پروفایل‌ها، عیب‌یابی و امنیت) مطالعه کنید: **[docs/USER_GUIDE_FA.md](docs/USER_GUIDE_FA.md)**

---

## Verified Connection Engines

| Engine | Upstream & Version | License | Verified Capabilities (v2.1.0) |
| :--- | :--- | :--- | :--- |
| **Smart Auto (`AUTO_BEST`)** | CyberMux Discovery & Memory Orchestrator | GNU AGPLv3 | Network-aware Room memory remembers the best verified engine/protocol per Wi-Fi/Cellular + ISP; warm-connects directly, auto-rediscovers on failure with cooldown & stability-first ranking |
| **WARP / WireGuard Direct** | Pure-Kotlin Noise `IKpsk2` (`DirectWarpDataPlane`) | MIT | Official Cloudflare WARP enrollment (local Curve25519 keys, zero third-party mirrors), RFC TAI64N, 2048-bit RFC 6479 sliding replay window, `PresharedKey`, WARP `reserved` framing, pre-TUN DNS resolution |
| **Aether Core** | `CluvexStudio/Aether` `v2.5.0` (`libaether.so`, SHA-256 verified) | GNU AGPLv3 | 9-capability registry (MASQUE H3/H2 + `--fragment`, WARP WG, Gool NAT64, Gool Classic, MiM H3/H2), UDP `--opener` (`auto`/`stun`/`quic-v2`/`off`), 5 scan modes, persistent `--config` identity paths, real SOCKS5 readiness verification |
| **Personal Cloudflare Worker** | CyberMux Clean-Room ES Module + `sing-box v1.14.11` | GNU AGPLv3 | One-tap scoped-token Worker generator (`cloudflare:sockets` TCP + DoH DNS over VLESS-WS TLS, optional Clean Edge IP & TLS ClientHello fragmentation, Keystore UUID storage, honest TCP+DoH scope disclosure) |
| **sing-box** | `SagerNet/sing-box` `v1.14.11` (`libsingbox.so`, SHA-256 verified) | GPLv3 | VLESS (Reality/Vision/WS/gRPC/HTTPUpgrade), VMess, Trojan, Shadowsocks, Hysteria2 (`salamander`), TUIC v5, SOCKS5, HTTP/HTTPS, raw JSON; zero-DNS-leak DoH (`detour: "proxy"`) verified with real `sing-box v1.14.11 check` |
| **Tor Network** | `info.guardianproject:tor-android:0.4.9.5` (`libtor.so`) | BSD-3-Clause | Full-device VPN (`mapdns` zero-leak DNS) or local SOCKS5 proxy, bundled GeoIP soft `ExitNodes {CC}` (`StrictNodes 0`), verified real exit IP/country/ISP, `NEWNYM`, and AI service reachability diagnostics |
| **TUN-to-SOCKS5 Bridge** | `heiher/hev-socks5-tunnel` `v2.21.0` (`hev-socks5-tunnel.aar`) | MIT | Bridges Android `VpnService` TUN fd to loopback SOCKS5 engines with MapDNS and live throughput metrics |

---

## Key Features

- **Aether Protocol Discovery & Smart Connect Memory:** Standalone **Discover & Rank Protocols** plus automatic warm-connect memory per network/ISP, stability-first scoring, failure cooldowns, and one-tap **Rediscover**.
- **Personal Cloudflare Worker Tunnel System:** Guided `GET CLOUDFLARE TOKEN` (`https://dash.cloudflare.com/profile/api-tokens`, Global API Keys blocked), one-tap `CREATE MY WORKER` with pre-deploy script validation and `/health` verification, multi-worker management, Home shortcut card, Clean Edge IP binding, and `1101`/`1102`/`1027`/`1016`/`52x` diagnostics.
- **Multi-Factor Clean IP Scanner:** Tests `WARP UDP` (Noise_IKpsk2), `CF Edge TLS` (TCP + strict TLS SNI + `/cdn-cgi/trace` + 64 KB throughput), or `Combined`, with ISP-aware ranking, quality badges, and one-tap **Use for Worker**.
- **Unified Profiles & Public Proxy Manager:** Import `sing-box` URIs/JSON and `WireGuard .conf` (Clipboard, File, Gallery QR, Paste) with Backup/Restore, plus a dedicated **Public Proxies** tab with explicit security warnings, real exit-IP + AI verification, and dead-proxy pruning.
- **Tor with GeoIP & AI Diagnostics:** Soft exit-country preference backed by bundled GeoIP, verified exit IP/flag/ISP display, SOCKS5 reachability badge, and direct **Test AI Services via Tor**.
- **Original Brand Identity, Dual Themes & Bilingual UX:** Geometric **Prism-Mux** logo, Deep Black + Cyber Orange (Dark) and Crisp White + Bubblegum Green (Light), categorized Hamburger Drawer, 3-tab bottom bar, English (LTR) + Persian (RTL), and hidden server-authenticated Owner Admin Console.

---

## Building Locally

### Prerequisites
- JDK 21 (bytecode target JDK 17)
- Android SDK (`compileSdk = 36`, `targetSdk = 35`, `minSdk = 29` — Android 10+)
- `curl`, `tar`, `sha256sum`

### Fetch SHA-256-Verified Native Engines & Build
```bash
./scripts/fetch-native-engines.sh
./gradlew test testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug assembleRelease
```

---

## Documentation
- [Changelog](CHANGELOG.md)
- [Persian User Guide / راهنمای فارسی کاربران](docs/USER_GUIDE_FA.md)
- [Architecture Overview](docs/ARCHITECTURE.md)
- [Security Architecture & Audit](docs/SECURITY.md)
- [Owner Admin Bootstrap & Cloudflare Setup](docs/ADMIN_BOOTSTRAP.md)
- [Third-Party Open-Source Notices](THIRD_PARTY_NOTICES.md)

## License
Distributed under the **GNU Affero General Public License v3.0 (AGPL-3.0)**. See [LICENSE](LICENSE).
