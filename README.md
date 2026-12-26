# CyberMux — Professional Multi-Protocol Android VPN Platform

**Make Internet Access Simple for Everyone.**

- Official YouTube: [youtube.com/@CyberMux](https://youtube.com/@CyberMux) (`@CyberMux`)
- Official Telegram: [t.me/Cyber_Mux](https://t.me/Cyber_Mux) (`@Cyber_Mux`)
- Persian User Manual: [راهنمای کامل فارسی (docs/USER_GUIDE_FA.md)](docs/USER_GUIDE_FA.md)

CyberMux is a native Kotlin + Jetpack Compose (Material Design 3) Android VPN application built for simple, transparent, one-tap internet access. It features a clean minimalist 3-tab interface (**Home**, **Settings**, **About**), two signature color themes (**Dark: Black + Cyber Orange**, **Light: Crisp White + Soft Bubblegum Green**), full **English (LTR)** and **Persian / فارسی (RTL)** localization, and real verified VPN engines.

---

## معرفی کوتاه و شروع سریع (فارسی)

**سایبرماکس (CyberMux)** یک اپلیکیشن سبک، سریع و شفاف VPN برای اندروید (نسخه ۱۰ و بالاتر) است که با هدف **ساده‌سازی دسترسی به اینترنت آزاد برای همه** ساخته شده است.

### شروع سریع در ۴ گام:
1. فایل APK مناسب پردازنده گوشی خود (معمولاً `arm64-v8a`) را نصب کنید.
2. در اولین اجرا، صفحه خوش‌آمدگویی `@CyberMux` را مشاهده و تأیید کنید.
3. در صفحه **خانه**، موتور دلخواه (پیشنهاد برای شروع: **بهترین خودکار**) را انتخاب و دکمه **اتصال** را لمس کنید.
4. برای پیدا کردن بهترین آی‌پی روی اپراتور خود از **اسکنر آی‌پی تمیز** استفاده کنید و برای کانفیگ‌های شخصی (`VLESS`، `VMess`، `Trojan`، `Hysteria2`، `TUIC`، `JSON`) به **تنظیمات ← موتورهای VPN ← کانفیگ‌های sing-box** بروید.

📖 برای راهنمای کامل ۱۷ بخشی (نصب، اسکنر آی‌پی تمیز، وارد کردن کانفیگ sing-box، تور، عیب‌یابی و امنیت) مطالعه کنید: **[docs/USER_GUIDE_FA.md](docs/USER_GUIDE_FA.md)**

---

## Verified Connection Engines

| Engine | Upstream & Version | License | Capabilities |
| :--- | :--- | :--- | :--- |
| **WARP / WireGuard Direct** | Pure-Kotlin Noise IKpsk2 data plane (`DirectWarpDataPlane`) | MIT | Direct Cloudflare WARP enrollment & WireGuard `.conf` tunneling over protected UDP sockets with automatic rekeying, keepalive, and configurable MTU |
| **Aether Core** | `CluvexStudio/Aether` `v2.5.0` (`libaether.so`, SHA-256 verified) | GNU AGPLv3 | MASQUE over HTTP/3 (QUIC) & HTTP/2 (TCP), WireGuard WARP, Gool (WARP-in-MASQUE + NAT64 region exit), MiM (MASQUE-in-MASQUE) |
| **sing-box** | `SagerNet/sing-box` `v1.14.11` (`libsingbox.so`, SHA-256 verified) | GPLv3 | VLESS (Reality/WS/gRPC/HTTPUpgrade), VMess, Trojan, Shadowsocks, Hysteria2, TUIC, SOCKS5, and validated raw JSON profiles |
| **Tor Network** | `info.guardianproject:tor-android:0.4.9.5` (`libtor.so`) | BSD-3-Clause | Full-device VPN mode (TCP + Tor DNS) or local SOCKS5 proxy (`127.0.0.1:9050`), live bootstrap progress, circuit inspection, `NEWNYM`, exit IP verification |
| **TUN-to-SOCKS5 Bridge** | `heiher/hev-socks5-tunnel` `v2.21.0` (`hev-socks5-tunnel.aar`) | MIT | Bridges Android `VpnService` TUN fd to loopback SOCKS5 engines with live upload/download telemetry |

---

## Key Features

- **Two Signature Themes:** Deep Black + Cyber Orange (Dark Mode) and Crisp White + Soft Bubblegum Green (Light Mode), plus System Default and persisted theme selection.
- **Streamlined Navigation & Dashboard:** 3-tab bottom navigation (**Home**, **Settings**, **About**) with adaptive rail on large screens, compact engine selector cards, verified IP & country flag display, real one-tap **TEST PING**, and a compact scanned endpoint strip.
- **ISP-Aware Clean IP Scanner:** Two-stage WireGuard Noise_IKpsk2 handshake probing across full `/24` Cloudflare WARP ranges and ports (never ping-only). Separates Wi-Fi and Mobile Data cleanly using real ASN/ISP detection, supports configurable timeout & concurrency, and preserves partial results on stop.
- **Professional sing-box Importer:** Import via Clipboard, JSON/TXT File, Gallery QR Image (zero `CAMERA` permission via ZXing Core), or pasted URIs/JSON with strict sing-box v1.14.11 validation, deprecated-option warnings, secret-free preview, active profile tracking, ping test, edit/rename, and delete.
- **Organized Settings & Tools:** Grouped under **General**, **VPN Engines** (sing-box, Aether Core, WARP & WireGuard, Tor), **Advanced Network** (DNS, Scanner prefs, Connection & AI Diagnostics, Cloudflare Workers), and **Application** (Clear Cache, Reset Preferences, Check for Updates).
- **Owner Admin Console:** Hidden 7-tap access in **About**, authenticated strictly server-side via Cloudflare Worker (`backend/cloudflare-workers/`) with zero hardcoded secrets in the APK.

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
