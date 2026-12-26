# Changelog

All notable changes to **CyberMux** are documented in this file.
CyberMux follows [Semantic Versioning](https://semver.org/).

---

## [2.0.0] — 2026-12-26

### خلاصه فارسی (نسخه ۲.۰.۰)
نسخه **۲.۰.۰ سایبرماکس** یک بازنگری کامل مهندسی روی موتورهای VPN، امنیت شبکه، مدیریت خودکار ورکر کلادفلر و هویت بصری برنامه است:
- **تعمیر کامل تمام موتورهای VPN:** تصحیح کامل رمزنگاری `Noise_IKpsk2` (پنجره لغزان ۲048 بیتی RFC 6479، زمان‌سنج استاندارد TAI64N، پشتیبانی از `PresharedKey` و بایت‌های `reserved` کلادفلر، حذف وابستگی به آینه‌های شخص ثالث)، رفع نشت DNS در **sing-box v1.14.11** (تأییدشده با باینری رسمی `sing-box check`)، رفع قطعی DNS در **تور** با فعال‌سازی `mapdns`، رفع تداخل پورت `:2408` در **Aether Core v2.5.0** همراه با تکه‌تکه‌سازی TLS (`--fragment`) برای عبور از فیلترینگ HTTP/2، و تأیید واقعی عبور ترافیک HTTPS پیش از نمایش وضعیت «متصل شد».
- **مدیریت خودکار ورکر کلادفلر (Self-Service):** دکمه «دریافت توکن کلادفلر» با راهنمای ۳ مرحله‌ای و دکمه «ساخت ورکر من» برای ساخت، انتشار و تست سلامت `/health` در یک لمس.
- **لوگو و ناوبری جدید:** نشان هندسی کاملاً اختصاصی **Prism-Mux** (بدون سپر یا قفل کلیشه‌ای)، منوی همبرگری دسته‌بندی‌شده (`اصلی`، `موتورهای VPN`، `ابزارهای شبکه`، `کلادفلر`، `برنامه`)، نوار پایین ساده ۳ بخشی (**خانه، پروفایل‌ها، تنظیمات**) و مرکز راهنمای دوزبانه درون‌برنامه‌ای.
- **ابزارهای پیشرفته شبکه و پروفایل‌ها:** تشخیص هم‌زمان IPv4/IPv6، تست نشت DNS/DoH، تست پایداری ۵ مرحله‌ای و جیتر، مدیریت یکپارچه پروفایل‌های `sing-box` و `WireGuard` همراه با پشتیبان‌گیری/بازیابی JSON و تشخیص کانفیگ تکراری.

### Added
- **Original Geometric Brand Identity (`Prism-Mux`):** Brand-new geometric dual-stream multiplexer logo mark, matching wordmark, adaptive Android launcher icon, Android 13+ monochrome themed icon, Android 12+ native splash branding, and aligned monochrome VPN status-bar icon (zero generic shields or padlocks).
- **Categorized Hamburger Navigation Drawer:** Smooth `ModalNavigationDrawer` organized into `MAIN`, `VPN ENGINES`, `NETWORK TOOLS`, `CLOUDFLARE`, and `APP`, with Android Back-button handling, live connection badge, and full Persian RTL support.
- **Self-Service Cloudflare Worker Manager:** Guided `GET CLOUDFLARE TOKEN` flow (`https://dash.cloudflare.com/profile/api-tokens`) with 3-step setup & least-privilege scopes (`Account Settings:Read` + `Workers Scripts:Edit`), one-tap `CREATE MY WORKER` with unique naming + automatic `/health` verification, Connect Existing Worker, Update Worker, Test Worker, Delete with confirmation, and 1101/1102/1027/1016/52x diagnostics.
- **Full Network Diagnostics Suite:** Real IPv4/IPv6 Dual-Stack probe, System DNS + DoH leak diagnostics, 5-sample Connection Stability / Median RTT / Jitter / Packet-Loss grading, and multi-signal Public IP & Reputation intelligence alongside AI/HTTPS reachability probes.
- **Unified Profiles Manager (`Profiles` Bottom Tab):** Manages both `sing-box` (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, SOCKS5, HTTP/HTTPS, raw JSON) and `WireGuard (.conf)` with Clipboard/File/QR/Paste import, duplicate detection, JSON Backup & Restore (SAF), and safe Share/Export.
- **Bilingual In-App Help & User Guide:** Expandable English & Persian troubleshooting, engine selection, profile import, Cloudflare Worker setup, and FAQ hub.

### Repaired & Improved (VPN Infrastructure & Engines)
- **True End-to-End Traffic Verification:** `CyberMuxVpnService` now performs a real HTTPS verification probe through the active tunnel before transitioning to `Connected`, displaying `Traffic Verified` and live `TunnelHealth` (`Excellent` / `Good` / `Degraded`), plus periodic 45-second health checks.
- **Smart Auto Cascade:** `AUTO_BEST` automatically tries verified Clean IP WARP → Aether MASQUE HTTP/3 → Aether MASQUE HTTP/2 + TLS ClientHello Fragmentation → active saved `sing-box` profile, verifying real connectivity at each step.
- **Direct WARP / WireGuard Data Plane (`DirectWarpDataPlane` & `NoiseWireGuard`):**
  - Fixed `tai64n()` to true RFC big-endian monotonic `(0x400000000000000A + sec) || nsec`.
  - Implemented RFC 6479 2048-bit sliding anti-replay window so out-of-order UDP packets are accepted cleanly while replays are rejected.
  - Added full `PresharedKey` support, 3-byte WARP `client_id` reserved header framing, IPv4/IPv6 16-byte padding trimming, pre-TUN DNS resolution (eliminating TUN DNS deadlock), and TX-without-RX stall detection with automatic rekey.
  - Removed untrusted third-party WARP key mirrors (`warp-api.cfd`); enrollment uses locally generated Curve25519 keys strictly against official Cloudflare endpoints.
- **sing-box `v1.14.11` Zero-DNS-Leak Routing:** Fixed `dns-remote` DoH to route strictly via `"detour": "proxy"` with `"dns-direct"` bootstrap + `route.default_domain_resolver` + `sniff`/`hijack-dns`, added `xudp`, `alpn`, `insecure`, `utls`, WS early data, gRPC/HTTPUpgrade/H2, Hysteria2 `salamander` obfs, TUIC `udp_relay_mode`, and verified all 8 protocol configs against the real `sing-box v1.14.11 check` binary with zero errors.
- **Aether Core `v2.5.0` Engine Repair:** Prevented WireGuard `:2408` endpoints from leaking into MASQUE H3/H2/MiM, added `--h3`/`--h2`, `--fragment` TLS ClientHello fragmentation, `--scan` (`turbo`/`balanced`/`verified`), `--perf low`, `--startup-secs`, and `--dns`.
- **Tor `0.4.9.5` VPN DNS Repair:** Enabled `hev-socks5-tunnel` `mapdns` (`198.18.0.2` → `100.64.0.0/10`) in Tor VPN mode so DNS resolves cleanly through Tor without leaking, plus automatic retry backoff and stale lock cleanup.
- **Reliable Reconnection & Network Switching:** Fixed broken coroutine-canceled reconnect loops, added real Wi-Fi ↔ Mobile Data handoff detection via `ConnectivityManager.NetworkCallback`, collision-free loopback port allocation, and zero-constructor `@Immutable interface CyberStrings` eliminating JVM/ART parameter limits and synthetic DEX bloat.
- **Stronger Secret Hygiene:** Expanded `SecretRedactor` to scrub proxy URIs (`vless://`, `trojan://`, `vmess://`, `ss://`, `hy2://`, `tuic://`), UUIDs, Reality `pbk`/`sid`, and WireGuard `PresharedKey`; removed personal default admin Worker URL.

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
