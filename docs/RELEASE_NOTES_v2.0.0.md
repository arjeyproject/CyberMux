# CyberMux v2.0.0 — Full VPN Engine Overhaul, Self-Service Cloudflare Worker & Prism-Mux Brand Redesign

> **Recommended Download:** `CyberMux-2.0.0-arm64-v8a-release.apk` (~39.6 MiB — for all modern 64-bit Android 10+ devices).  
> **Seamless Upgrade:** Signed with the official CyberMux release key (`com.cybermux.vpn`, `versionCode 20000–20003`). Existing `v1.1.0` users can install directly over their current app without losing profiles or settings.

---

## خلاصه فارسی (نسخه ۲.۰.۰)

نسخه **۲.۰.۰ سایبرماکس (CyberMux)** بزرگ‌ترین به‌روزرسانی فنی و ظاهری برنامه است که تمامی موتورهای VPN، سیستم شبکه، مدیریت خودکار ورکر کلادفلر و هویت بصری را ارتقا داده است:

- **تعمیر کامل موتورهای VPN و تأیید واقعی ترافیک:**
  - **اتصال هوشمند (Smart Auto):** به‌صورت خودکار مسیرهای `آی‌پی تمیز WARP ← Aether MASQUE HTTP/3 ← Aether MASQUE HTTP/2 + تکه‌تکه‌سازی TLS ← پروفایل sing-box` را بررسی کرده و تنها پس از عبور واقعی ترافیک HTTPS وضعیت «متصل شد» را نمایش می‌دهد.
  - **وارپ و وایرگارد مستقیم:** پیاده‌سازی استاندارد `TAI64N`، پنجره لغزان ۲۰۴۸ بیتی ضدتکرار (RFC 6479)، پشتیبانی کامل از `PresharedKey` و بایت‌های `reserved` کلادفلر، حذف سرویس‌های واسطه کلید و رفع بن‌بست DNS هنگام شروع تونل.
  - **سینگ‌باکس (`v1.14.11`):** رفع نشت DNS با مسیریابی DoH از داخل تونل (`detour: proxy`) و تأیید تمام ۸ پروتکل اصلی با باینری رسمی `sing-box check`.
  - **هسته اتر (`v2.5.0`):** جداسازی پورت `:2408` از MASQUE، پشتیبانی از تکه‌تکه‌سازی `TLS ClientHello (--fragment)` برای عبور از فیلترینگ HTTP/2 و حالت‌های اسکن `Turbo / Balanced / Verified`.
  - **تور (`0.4.9.5`):** فعال‌سازی `MapDNS` روی تونل VPN برای رفع مشکل DNS و تلاش مجدد خودکار هنگام راه‌اندازی.
- **ساخت خودکار ورکر کلادفلر:** دکمه **«دریافت توکن کلادفلر»** با راهنمای ۳ مرحله‌ای و دکمه **«ساخت ورکر من»** برای انتشار و تست سلامت `/health` در یک لمس.
- **لوگو و منوی همبرگری جدید:** لوگوی هندسی اختصاصی **Prism-Mux**، منوی کناری دسته‌بندی‌شده (`اصلی`، `موتورهای VPN`، `ابزارهای شبکه`، `کلادفلر`، `برنامه`)، نوار پایین ۳ بخشی (**خانه، پروفایل‌ها، تنظیمات**)، پشتیبان‌گیری/بازیابی پروفایل‌ها، ابزار عیب‌یابی IPv4/IPv6/DNS/پایداری و راهنمای کامل فارسی درون برنامه.
- **راهنمای نصب:** فایل `CyberMux-2.0.0-arm64-v8a-release.apk` را دانلود و روی اندروید ۱۰ و بالاتر نصب کنید (کاربران نسخه `1.1.0` بدون حذف نسخه قبلی می‌توانند مستقیم ارتقا دهند).

---

## What's New & Repaired in v2.0.0

### 1. VPN Engine & Networking Infrastructure Overhaul
- **True End-to-End Traffic Verification:** `CyberMuxVpnService` verifies live HTTPS connectivity through the active tunnel before transitioning to `Connected` and displays `Traffic Verified` + live `TunnelHealth` (`Excellent` / `Good` / `Degraded`) with periodic 45-second health checks.
- **Smart Auto Cascade (`AUTO_BEST`):** Automatically evaluates Clean IP WARP → Aether MASQUE HTTP/3 → Aether MASQUE HTTP/2 + TLS ClientHello Fragmentation → active saved `sing-box` profile.
- **Direct WARP / WireGuard (`DirectWarpDataPlane` & `NoiseWireGuard`):**
  - Fixed RFC big-endian monotonic `tai64n()` initiation timestamps.
  - Implemented RFC 6479 2048-bit sliding anti-replay window (accepts out-of-order UDP delivery cleanly while rejecting replays).
  - Added `PresharedKey` support, 3-byte WARP `client_id` reserved header framing, IPv4/IPv6 padding trimming, pre-TUN DNS endpoint resolution, and TX-without-RX stall detection with automatic rekeying.
  - Removed untrusted third-party WARP enrollment mirrors; all keys are generated locally on-device and enrolled strictly against official Cloudflare endpoints.
- **sing-box `v1.14.11` Zero-DNS-Leak Routing:** Routed `dns-remote` DoH strictly through `"detour": "proxy"` with `"dns-direct"` bootstrap + `route.default_domain_resolver` + `sniff`/`hijack-dns`, added `xudp`, `alpn`, `insecure`, `utls`, WS early data, gRPC/HTTPUpgrade/H2, Hysteria2 `salamander` obfs, TUIC `udp_relay_mode`, and HTTP/HTTPS proxy URIs. Verified 8/8 protocol configs against the real `sing-box v1.14.11 check` binary with zero errors.
- **Aether Core `v2.5.0` Repair:** Prevented WireGuard `:2408` endpoints from leaking into MASQUE H3/H2/MiM, added `--fragment` TLS ClientHello DPI bypass for HTTP/2, selectable Edge Scan Mode (`turbo` / `balanced` / `verified`), `--perf low`, and `--dns`.
- **Tor `0.4.9.5` VPN DNS Repair:** Enabled `hev-socks5-tunnel` `mapdns` (`198.18.0.2` → `100.64.0.0/10`) in Tor VPN mode so DNS resolves cleanly through Tor, plus automatic retry backoff and stale lock cleanup.
- **Reliable Reconnection & Wi-Fi ↔ Cellular Switching:** Fixed coroutine-canceled reconnect loops, added real network handoff detection via `ConnectivityManager.NetworkCallback`, and collision-free loopback port allocation.

### 2. Self-Service Cloudflare Worker Manager
- Prominent **GET CLOUDFLARE TOKEN** button opening `https://dash.cloudflare.com/profile/api-tokens` with a beginner-friendly 3-step setup guide and minimum required scopes (`Account Settings:Read` + `Workers Scripts:Edit` — Global API Keys are blocked).
- One-tap **CREATE MY WORKER** flow that generates a unique Worker name, uploads a hardened ES Module Worker via Cloudflare's official API, resolves `workers.dev`, runs an automatic `/health` verification, and saves the active endpoint securely.
- Supports **Connect Existing Worker**, **Update Worker**, **Test Worker**, **Refresh Status**, **Delete with typed confirmation**, **Disconnect Account**, and interactive diagnostics for Cloudflare errors `1101`, `1102`, `1027`, `1016`, and `52x`.
- Transparent technical disclosure distinguishing Cloudflare Workers (HTTP/HTTPS/WebSocket) from full UDP/IP VPN tunnels.

### 3. New Prism-Mux Brand Identity, Hamburger Drawer & Simplified UI
- **Original Geometric Brand Identity:** Brand-new **Prism-Mux** dual-stream vector logo mark, matching wordmark, adaptive Android launcher icon, Android 13+ monochrome themed icon, Android 12+ native splash branding, and aligned status-bar notification icon (zero generic shields or padlocks).
- **Categorized Hamburger Navigation Drawer:** Organized into `MAIN`, `VPN ENGINES`, `NETWORK TOOLS`, `CLOUDFLARE`, and `APP`, with Android Back-button handling and full Persian RTL support.
- **Streamlined 3-Tab Bottom Navigation:** **Home**, **Profiles**, and **Settings** (with adaptive `NavigationRail` on tablets/foldables).
- **Unified Connection Profiles (`Profiles` Tab):** Manage both `sing-box` and `WireGuard (.conf)` profiles with Clipboard/File/QR/Paste import, duplicate detection, JSON Backup & Restore (SAF), Share/Export, and TCP latency testing.
- **Full Network Diagnostics & Bilingual Help Center:** IPv4/IPv6 Dual-Stack test, System DNS + DoH leak diagnostics, 5-sample Stability/Jitter grading, IP & Reputation intelligence, AI/HTTPS reachability suite, and an in-app English/Persian Help Guide.

### 4. Security, Performance & Stability
- Expanded `SecretRedactor` to scrub proxy URIs, UUIDs, Reality `pbk`/`sid`, and WireGuard `PresharedKey` from logs; zero hardcoded secrets or personal admin URLs in the APK.
- Refactored `CyberStrings` to a zero-constructor `@Immutable interface`, eliminating JVM/ART parameter limits and synthetic DEX overhead while keeping the R8-optimized `arm64-v8a` APK at ~39.6 MiB (+0.37% over `v1.1.0` despite all new subsystems).

---

## Which APK Should I Download?

| File | Architecture | Version Code | Approx. Size | Target Devices |
| :--- | :--- | :---: | :---: | :--- |
| **`CyberMux-2.0.0-arm64-v8a-release.apk`** | 64-bit ARM (`arm64-v8a`) | `20002` | ~39.6 MiB | **Recommended** — all modern Android 10+ phones & tablets |
| `CyberMux-2.0.0-armeabi-v7a-release.apk` | 32-bit ARM (`armeabi-v7a`) | `20001` | ~38.6 MiB | Older 32-bit Android 10+ devices |
| `CyberMux-2.0.0-x86_64-release.apk` | 64-bit x86 (`x86_64`) | `20003` | ~41.7 MiB | Android emulators & x86_64 tablets/Chromebooks |
| `CyberMux-2.0.0-universal-release.apk` | All 3 ABIs combined | `20000` | ~111.7 MiB | Universal offline installer if unsure of CPU |
| `SHA256SUMS.txt` | Checksums | — | <1 KiB | Verify integrity of every APK before installing |

---

## Installation & Upgrade Instructions

1. Download **`CyberMux-2.0.0-arm64-v8a-release.apk`** (and optionally `SHA256SUMS.txt` to verify the SHA-256 hash).
2. Tap the APK on your Android 10+ (API 29+) device and allow installation from your browser/file manager if prompted.
3. **Upgrading from `v1.1.0`:** Install directly over your existing CyberMux installation — no uninstall needed; your profiles, favorites, and preferences are preserved.
4. **Upgrading from a `debug` build:** Uninstall the separate `com.cybermux.vpn.debug` build before installing the official signed release (`com.cybermux.vpn`).

---

## Known Limitations & Honest Disclosures

- **Minimum Android Version:** Requires Android 10 (`minSdk 29`) or newer; Android 9 and below are not supported.
- **Physical Device Verification:** All builds, unit tests (31 JVM/Android + 3 Cloudflare Worker), Android Lint, `sing-box v1.14.11 check` across 8 protocols, R8 minification, `zipalign`, and V1/V2/V3 `apksigner` checks passed in CI/sandbox; live on-device cellular/Wi-Fi tunnel field testing across regional ISPs requires a physical Android handset.
- **Cloudflare Workers Scope:** Standard Cloudflare Workers run HTTP/HTTPS/WebSocket handlers only and are not raw UDP/IP VPN tunnels.
- **Tor Performance & Exits:** Tor routes TCP + MapDNS through 3 encrypted relays (slower than WARP/Aether, rotating exit IPs, no raw UDP, and some services/AI platforms may challenge Tor exit nodes).
- **Official Channels:** YouTube [`@CyberMux`](https://youtube.com/@CyberMux) • Telegram [`@Cyber_Mux`](https://t.me/Cyber_Mux) • Full Persian Manual: [`docs/USER_GUIDE_FA.md`](https://github.com/arjeyproject/CyberMux/blob/v2.0.0/docs/USER_GUIDE_FA.md)
