# CyberMux — Professional Multi-Protocol Android VPN Platform

**Make Internet Access Simple for Everyone.**

- Official YouTube: [youtube.com/@CyberMux](https://youtube.com/@CyberMux) (`@CyberMux`)
- Official Telegram: [t.me/Cyber_Mux](https://t.me/Cyber_Mux) (`@Cyber_Mux`)
- Persian User Manual: [راهنمای کامل فارسی (docs/USER_GUIDE_FA.md)](docs/USER_GUIDE_FA.md)

CyberMux is a native Kotlin + Jetpack Compose (Material Design 3) Android VPN application engineered for simple, reliable, transparent one-tap internet access. Version `2.0.0` introduces the geometric **Prism-Mux** brand identity, a categorized **Hamburger Navigation Drawer**, streamlined 3-tab bottom navigation (**Home**, **Profiles**, **Settings**), two signature color themes (**Dark: Deep Black + Cyber Orange**, **Light: Crisp White + Soft Bubblegum Green**), full **English (LTR)** and **Persian / فارسی (RTL)** localization, fully repaired multi-protocol VPN engines with end-to-end traffic verification, a self-service **Cloudflare Worker Manager**, and a complete **Network Diagnostics** suite.

---

## معرفی کوتاه و شروع سریع (فارسی)

**سایبرماکس (CyberMux v2.0.0)** یک اپلیکیشن سبک، پایدار، شفاف و چندپروتکلی VPN برای اندروید (نسخه ۱۰ و بالاتر) است که با هدف **ساده‌سازی دسترسی به اینترنت آزاد برای همه** ساخته شده است.

### شروع سریع در ۴ گام:
1. فایل APK مناسب پردازنده گوشی خود (معمولاً `arm64-v8a`) را از بخش [Releases](https://github.com/arjeyproject/CyberMux/releases/latest) نصب کنید.
2. در اولین اجرا، صفحه خوش‌آمدگویی `@CyberMux` را مشاهده و تأیید کنید.
3. در صفحه **خانه**، حالت **اتصال هوشمند (Smart Auto)** را انتخاب و دکمه بزرگ **اتصال** را لمس کنید؛ سایبرماکس پیش از نمایش وضعیت «متصل شد»، عبور واقعی ترافیک را بررسی و تأیید می‌کند.
4. برای وارد کردن یا پشتیبان‌گیری کانفیگ‌های شخصی (`VLESS`، `VMess`، `Trojan`، `Hysteria2`، `TUIC`، `JSON` و `WireGuard`) به تب **پروفایل‌ها (Profiles)** بروید و برای ساخت خودکار ورکر کلادفلر، اسکنر آی‌پی تمیز یا ابزارهای شبکه، **منوی همبرگری** گوشه بالای صفحه را باز کنید.

📖 برای راهنمای کامل فارسی (نصب، منوی جدید، اسکنر آی‌پی تمیز، وارد کردن و پشتیبان‌گیری پروفایل، ساخت ورکر کلادفلر، تور، عیب‌یابی و امنیت) مطالعه کنید: **[docs/USER_GUIDE_FA.md](docs/USER_GUIDE_FA.md)**

---

## Verified Connection Engines

| Engine | Upstream & Version | License | Repaired Capabilities (v2.0.0) |
| :--- | :--- | :--- | :--- |
| **Smart Auto (`AUTO_BEST`)** | CyberMux Orchestrator | GNU AGPLv3 | Cascades Clean IP WARP → Aether MASQUE HTTP/3 → MASQUE HTTP/2 + TLS Fragmentation → Saved `sing-box` profile with genuine HTTPS traffic verification |
| **WARP / WireGuard Direct** | Pure-Kotlin Noise `IKpsk2` (`DirectWarpDataPlane`) | MIT | Official Cloudflare WARP enrollment (local Curve25519 keys, zero third-party mirrors), RFC TAI64N, 2048-bit RFC 6479 sliding replay window, `PresharedKey`, WARP `reserved` framing, pre-TUN DNS resolution, stall-detect rekey |
| **Aether Core** | `CluvexStudio/Aether` `v2.5.0` (`libaether.so`, SHA-256 verified) | GNU AGPLv3 | MASQUE over HTTP/3 (QUIC) & HTTP/2 (TCP/443 + `--fragment` TLS ClientHello DPI bypass), WireGuard WARP, Gool NAT64, MiM, selectable Edge Scan Mode (`turbo` / `balanced` / `verified`) |
| **sing-box** | `SagerNet/sing-box` `v1.14.11` (`libsingbox.so`, SHA-256 verified) | GPLv3 | VLESS (Reality/Vision/WS/gRPC/HTTPUpgrade), VMess, Trojan, Shadowsocks, Hysteria2 (`salamander`), TUIC v5, SOCKS5, HTTP/HTTPS, raw JSON; zero-DNS-leak DoH (`detour: "proxy"`) verified with real `sing-box v1.14.11 check` |
| **Tor Network** | `info.guardianproject:tor-android:0.4.9.5` (`libtor.so`) | BSD-3-Clause | Full-device VPN mode with `hev-socks5-tunnel` `mapdns` zero-leak DNS routing, or local SOCKS5 proxy, auto-retry backoff, live bootstrap & circuits, `NEWNYM`, exit IP verification |
| **TUN-to-SOCKS5 Bridge** | `heiher/hev-socks5-tunnel` `v2.21.0` (`hev-socks5-tunnel.aar`) | MIT | Bridges Android `VpnService` TUN fd to loopback SOCKS5 engines with MapDNS and live throughput metrics |

---

## Key Features

- **Original Brand Identity & Navigation:** Custom geometric **Prism-Mux** vector mark, adaptive & monochrome icons, Android 12+ splash branding, categorized **Hamburger Navigation Drawer** (`MAIN`, `VPN ENGINES`, `NETWORK TOOLS`, `CLOUDFLARE`, `APP`), and 3-tab bottom navigation (**Home**, **Profiles**, **Settings**) with wide-screen `NavigationRail`.
- **Two Signature Color Themes:** Deep Black + Cyber Orange (Dark Mode) and Crisp White + Soft Bubblegum Green (Light Mode), plus System Default.
- **Self-Service Cloudflare Worker Manager:** One-tap `GET CLOUDFLARE TOKEN` guide (`https://dash.cloudflare.com/profile/api-tokens`), least-privilege Scoped API Token stored in Android Keystore (Global API Keys blocked), one-tap `CREATE MY WORKER` with automatic `/health` verification, Connect Existing Worker, Update/Delete Worker, and `1101`/`1102`/`1027`/`1016`/`52x` diagnostics.
- **Unified Connection Profiles:** Import `sing-box` URIs/JSON and `WireGuard .conf` from Clipboard, File, QR Image (no `CAMERA` permission), or Paste Text with schema validation, secret-free preview, duplicate detection, JSON Backup & Restore, Share/Export, and TCP latency testing.
- **ISP-Aware Clean IP Scanner:** WireGuard `Noise_IKpsk2` handshake probing across full `/24` WARP subnets, separate Wi-Fi vs Mobile Data ASN/ISP fingerprinting, and honest separation between handshake reachability and IP reputation.
- **Full Network Tools & Diagnostics:** Public IP & multi-signal reputation, IPv4/IPv6 Dual-Stack test, System DNS + DoH leak diagnostic, 5-sample Connection Stability & Jitter test, and AI/HTTPS service reachability (`Gemini`, `ChatGPT`, `Claude`, `Perplexity`, `GitHub`).
- **In-App Help Center & Owner Admin Console:** Bilingual English/Persian Help Guide and server-side authenticated hidden Owner Admin Console (7 taps on version in About; zero hardcoded secrets in APK).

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
