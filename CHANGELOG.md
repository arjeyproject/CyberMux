# Changelog

All notable changes to **CyberMux** are documented in this file.
CyberMux follows [Semantic Versioning](https://semver.org/).

---

## [1.1.0] — 2026-12-26

### خلاصه فارسی (نسخه ۱.۱.۰)
نسخه **۱.۱.۰ سایبرماکس** با بازطراحی کامل رابط کاربری، دو پوسته اختصاصی (**تیره: مشکی + نارنجی** و **روشن: سفید + سبز پاستلی**)، صفحه خوش‌آمدگویی یوتیوب `@CyberMux`، ناوبری ساده ۳ بخشی (**خانه، تنظیمات، درباره**)، تست پینگ واقعی، اسکنر هوشمند آی‌پی تمیز (تفکیک وای‌فای و داده همراه)، ایمپورتر کامل **sing-box v1.14.11** (کلیپ‌بورد، فایل JSON، تصویر QR و متن)، راهنمای کامل فارسی (`docs/USER_GUIDE_FA.md`) و کاهش چشمگیر حجم APK منتشر شد.

### Added
- **First-Launch YouTube Welcome Screen (`@CyberMux`):** Full-screen dark welcome experience with `SUBSCRIBE TO UNLOCK`, honest voluntary confirmation after returning from YouTube (no fake API claims), and persistent onboarding state.
- **Two Signature Color Themes:** Dark Mode (**Black + Cyber Orange**) and Light Mode (**Crisp White + Soft Bubblegum Green**), plus System Default and synchronized status/navigation bar contrast.
- **Professional sing-box Configuration Importer (`v1.14.11`):** Import via Clipboard, JSON/TXT File (SAF), Gallery QR Code Image (ZXing Core, zero `CAMERA` permission), or Paste Text with strict JSON & schema validation, deprecated `geoip`/`geosite` warnings, secret-free preview, verbatim JSON storage, active-profile badge, rename/edit/delete, and TCP latency test.
- **Dedicated About Page:** Brand identity, version info, working official links to **YouTube (`@CyberMux`)** and **Telegram (`@Cyber_Mux`)**, developer & privacy disclosures, and open-source licenses.
- **Compact Real Ping Tester:** One-tap `TEST PING` on the Home dashboard measuring genuine WireGuard Noise_IKpsk2, TCP, or HTTPS latency in milliseconds.
- **Dedicated Engine Subpages:** Organized under `Settings → VPN Engines` for `sing-box`, `Aether Core`, `WARP & WireGuard`, and `Tor`.
- **Complete Persian User Manual:** 17-section beginner-friendly Persian guide in `docs/USER_GUIDE_FA.md` plus Persian quick-start in `README.md`.

### Changed & Improved
- **Simplified 3-Tab Bottom Navigation:** Reduced top-level navigation to **Home**, **Settings**, and **About** (with adaptive rail on wide screens) and moved technical controls into categorized Settings (`General`, `VPN Engines`, `Advanced Network`, `Application`).
- **Redesigned Home Dashboard:** Minimalist Connect Orb, 2-column engine selector cards, compact Connection Info card with verified ISO-3166 country flags (never guessed), Wi-Fi/Mobile Data transport badge, and compact Clean Endpoint strip.
- **Upgraded Clean IP Scanner:** Expanded WARP candidate sampling across full `/24` subnets (`1..254`) with ISP-preferred prefix seeding, two-stage fast-fail Noise_IKpsk2 probing, multi-provider HTTPS IP/ISP/country fallbacks (`ipwho.is` → `ipinfo.io` → `ipapi.co` → `ip.sb` → Cloudflare trace), separate Wi-Fi vs Mobile Data fingerprinting, configurable timeout & concurrency, and safe batch flush on `STOP SCAN`.
- **APK Size & Performance Optimization:** Replaced `material-icons-extended` with lightweight custom vector `CyberIcons` (`-32 to -41 MiB` on debug builds), removed unused `wireguard-tunnel` binaries (`-1.4 MB/ABI`), tightened R8 rules for BouncyCastle (`-1.22 MB` DEX + `-1.23 MB` PQC tables), and restricted `localeFilters` to `en`/`fa` (`-60%` `resources.arsc`).

### Fixed
- **APK Packaging & Installation Errors:**
  - Excluded leaked `x86` native directory from universal APKs where Aether/sing-box have no `x86` binary.
  - Removed duplicate competing `GoBackend$VpnService` and unexported `org.torproject.jni.TorService` entries from the merged manifest.
  - Assigned distinct deterministic per-ABI `versionCode` offsets (`10100` universal, `10101` `armeabi-v7a`, `10102` `arm64-v8a`, `10103` `x86_64`) for clean upgrades over `v1.0.0`.
  - Enforced mandatory V1/V2/V3 signing verification (`zipalign` + `apksigner verify`) in the release pipeline so unsigned APKs can never be published.
- **sing-box Raw JSON Preservation:** Preserved user-defined `dns`, `route`, and `experimental` blocks at runtime instead of discarding them.

---

## [1.0.0] — 2026-12-26
- Initial 17-module Android VPN platform release with pure-Kotlin WARP/WireGuard Noise_IKpsk2, CluvexStudio Aether Core v2.5.0, SagerNet sing-box v1.14.11, Guardian Project tor-android 0.4.9.5, MIT hev-socks5-tunnel v2.21.0, Clean IP Scanner, Personal Cloudflare Worker Manager, AI Connectivity Diagnostics, and Owner Admin Console.
