## CyberMux v1.1.0 — UI/UX Redesign, sing-box Importer & Clean IP Upgrade

### خلاصه فارسی (Persian Summary)
نسخه **۱.۱.۰ سایبرماکس** منتشر شد! مهم‌ترین تغییرات این نسخه:
- **بازطراحی کامل رابط کاربری** با دو پوسته اختصاصی: **حالت تیره (مشکی + نارنجی)** و **حالت روشن (سفید + سبز پاستلی)** و ناوبری ساده ۳ بخشی (**خانه، تنظیمات، درباره**).
- **صفحه خوش‌آمدگویی یوتیوب (`@CyberMux`)** در اجرای اول و صفحه اختصاصی **درباره** شامل لینک‌های رسمی یوتیوب و تلگرام (`@Cyber_Mux`).
- **تست پینگ واقعی (`TEST PING`)** در صفحه خانه و نمایش دقیق آی‌پی، اپراتور و پرچم کشور تأییدشده.
- **بهبود اساسی اسکنر آی‌پی تمیز:** تفکیک دقیق وای‌فای و داده همراه، اسکن کامل رنج `/24` و تست سریع‌تر و دقیق‌تر هندشیک واقعی WARP.
- **ایمپورتر حرفه‌ای کانفیگ sing-box (نسخه 1.14.11):** وارد کردن از **کلیپ‌بورد، فایل JSON، تصویر QR از گالری و متن** با اعتبارسنجی کامل، پیش‌نمایش امن و مدیریت پروفایل فعال.
- **رفع خطاهای نصب APK و کاهش حجم برنامه** (نصب امن با امضای معتبر روی اندروید ۱۰ و بالاتر؛ راهنمای کامل فارسی در `docs/USER_GUIDE_FA.md`).

---

### What's New in v1.1.0

#### New Features
- **First-Launch YouTube Screen (`@CyberMux`):** Full-screen dark welcome screen with `SUBSCRIBE TO UNLOCK` and an honest voluntary confirmation step persisted across launches.
- **Two Signature Color Themes:** **Dark Mode (Black + Cyber Orange)** and **Light Mode (Crisp White + Soft Bubblegum Green)**, plus System Default and theme-synchronized status/navigation bars.
- **Professional sing-box Importer (`v1.14.11`):** Import from Clipboard, JSON/TXT File, Gallery QR Code Image (zero `CAMERA` permission), or Paste Text with strict syntax & schema validation, deprecated-option warnings, secret-free preview, active profile badge, rename/edit/delete, and TCP ping.
- **Compact Real Ping Tester:** One-tap `TEST PING` directly on the Home screen measuring real WireGuard Noise_IKpsk2, TCP, or HTTPS latency.
- **Dedicated About Page:** CyberMux identity, version info, YouTube (`@CyberMux`), Telegram (`@Cyber_Mux`), privacy disclosures, and open-source licenses.
- **Complete Persian User Manual:** 17-section beginner guide in [`docs/USER_GUIDE_FA.md`](https://github.com/arjeyproject/CyberMux/blob/main/docs/USER_GUIDE_FA.md).

#### Improvements
- **Simplified 3-Tab Bottom Navigation:** Streamlined to **Home**, **Settings**, and **About** (with adaptive rail on tablets/foldables). All engine settings (`sing-box`, `Aether Core`, `WARP & WireGuard`, `Tor`) and advanced tools (`Clean IP Scanner`, `DNS`, `Diagnostics`, `Cloudflare Workers`) are organized cleanly under **Settings**.
- **Smarter ISP-Aware Clean IP Scanner:** Full `/24` (`1..254`) WARP range sampling, ISP-preferred prefix seeding, fast-fail two-stage Noise_IKpsk2 probing, multi-provider HTTPS IP/ISP/country fallbacks, Wi-Fi vs Mobile Data separation, configurable timeout/concurrency, and safe partial flush on `STOP SCAN`.
- **Lighter & Faster APK:** Reduced `arm64-v8a` release APK to **39.4 MiB (-8.9%)**, universal release APK by **-12.25 MB (-9.5%)**, `classes.dex` by **-24.6%**, and `resources.arsc` by **-60.6%** while keeping all verified VPN engines intact.

#### Bug Fixes
- Fixed APK installation & package conflicts by removing leaked `x86` native libs from the universal APK, stripping unused duplicate `GoBackend$VpnService` and unexported `TorService` manifest entries, enforcing V1/V2/V3 APK signing verification, and assigning distinct deterministic ABI `versionCode` values (`10100–10103`).
- Fixed `sing-box` raw JSON runtime generation so user-defined `dns`, `route`, and `experimental` blocks are preserved verbatim.
- Fixed Clean IP scan cancellation dropping in-memory batched results.

---

### Supported Verified Engines
- **WARP / WireGuard Direct:** Pure-Kotlin Noise_IKpsk2 (`DirectWarpDataPlane`)
- **Aether Core `v2.5.0`** (`libaether.so`, GNU AGPLv3): MASQUE HTTP/3 & HTTP/2, WireGuard WARP, Gool (NAT64), MiM
- **sing-box `v1.14.11`** (`libsingbox.so`, GPLv3): VLESS (Reality/WS/gRPC/HTTPUpgrade), VMess, Trojan, Shadowsocks, Hysteria2, TUIC, SOCKS5, Raw JSON
- **Tor Network `0.4.9.5`** (`libtor.so`, BSD-3-Clause): Full-Device VPN (TCP + Tor DNS) or local SOCKS5 proxy
- **TUN-to-SOCKS5 Bridge `v2.21.0`** (`hev-socks5-tunnel.aar`, MIT)

---

### Installation & Upgrade Instructions

1. **System Requirement:** Android **10 (API 29)** or newer.
2. **Which APK should I download?**
   - **`CyberMux-1.1.0-arm64-v8a-release.apk`** *(Recommended — 39.4 MiB)*: For almost all modern 64-bit Android phones.
   - **`CyberMux-1.1.0-armeabi-v7a-release.apk`**: For older 32-bit ARM devices.
   - **`CyberMux-1.1.0-x86_64-release.apk`**: For 64-bit x86 emulators / Chromebooks.
   - **`CyberMux-1.1.0-universal-release.apk`**: Works on all supported ABIs if unsure.
3. **Verify Integrity:** Compare your download's SHA-256 hash against `SHA256SUMS.txt`.
4. **Upgrading:**
   - If you previously installed a signed `com.cybermux.vpn` release signed with the same release keystore, install `v1.1.0` directly over it—all profiles and settings are preserved.
   - If you previously tested an **unsigned** or **debug** (`com.cybermux.vpn.debug`) build from `v1.0.0`, uninstall the test build first if you do not want both installed side-by-side.

---

### Known Limitations
- **Android 10+ Required:** `minSdk = 29` is required by `hev-socks5-tunnel v2.21.0` (NDK r27d API 29). Android 8/9 devices are unsupported.
- **Tor Characteristics:** Tor routes over 3 encrypted relays (slower than WARP/Aether), exit IPs rotate dynamically (never fixed), raw UDP is not supported, and some AI services may block or challenge Tor exit nodes.
- **YouTube Onboarding:** YouTube subscriptions can be private; confirmation is voluntary and never claims fake verification.
- **Full Changelog:** See [`CHANGELOG.md`](https://github.com/arjeyproject/CyberMux/blob/main/CHANGELOG.md).
