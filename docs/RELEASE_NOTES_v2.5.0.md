# MuxVpn v2.5.0 — Official Release Notes (Direct APK Edition)

> **Important Brand Update:** Starting with `v2.5.0`, the user-facing application name is **MuxVpn** (formerly CyberMux).  
> **Seamless Upgrade Preserved:** Existing Direct APK users (`com.cybermux.vpn.direct`) upgrade **in-place with zero data loss** — package ID, production signing certificate, Room database (`cybermux_local.db`), DataStore preferences, and Android Keystore vault remain 100% intact.

---

## Highlights (English)

### 1. Redesigned, Ultra-Simple Home Screen & Global `MuxVpn` Branding
- **Single-Row Top Navigation:** Compact horizontal scrollable bar (`Home`, `Profiles`, `Clean IP`, `Worker`, `Telegram`, `Settings`, `About`) — zero multi-row clutter or duplicate bottom bar on Home.
- **Large Circular Connect Button:** Smooth animations across `Disconnected`, `Connecting`, `Connected`, and `Disconnecting` states, visually distinguishing **VPN Mode** from **Proxy-only Mode** and debouncing accidental double-taps.
- **Real Dual-Stack Public IP Display:** Directly beneath the Connect button, automatically refreshes both **IPv4** and **IPv6** egress addresses, verified country flag/name, ISP/ASN, and `Prev → New` indicator whenever the tunnel connects, disconnects, or rotates exit IP.
- **Unified 4-Metric Stats Card:** Real download speed, upload speed, tappable real latency test, and live connection duration (distinguishing unavailable metrics from zero).
- **VPN Mode vs. Proxy-only Mode Selector:** Includes an expandable beginner-friendly explanation clarifying that Proxy-only Mode does **not** route all device traffic.
- **Clean Active Engine List & Collapsed Live Execution Logs:** Only genuinely integrated engines are shown with direct `Configure` buttons; timestamped, secret-redacted execution logs start collapsed with `Copy` and `Clear` controls.

### 2. Core VPN Engine Repairs & Upgrades
- **WireGuard & Cloudflare WARP Repaired + IPv6 Endpoint Scanning:**
  - Fixed official WARP account enrollment (`warp_enabled: true` + `PATCH /reg/{id}`) and RFC 16-byte WireGuard transport payload padding.
  - Primary **Native WireGuard via `sing-box v1.14.11`** now works in **both VPN Mode and Proxy-only Mode** with automatic multi-candidate IPv4/IPv6 failover.
  - Added **WARP Pro (AmneziaWG)** transport mode with configurable junk-packet parameters (`Jc`/`Jmin`/`Jmax`), **Export WARP `.conf`**, independent **WARP IPv6** scanning (gated by a real `[2606:4700:4700::1111]:443` reachability probe), and clear UI separation between Cloudflare WARP and Custom WireGuard `.conf` profiles.
- **Psiphon Tunnel Core (`v2.0.44`) Reimplementation:**
  - Fixed root-cause upstream `config.go:1760` startup failure by supplying required `PropagationChannelId` alongside user-configured `SponsorId`, passing clean `embeddedServerEntries`, wiring `bindToDevice(fd)` against Android VPN routing loops, and awaiting **both** SOCKS5 listener readiness and `onConnected()`.
  - Added collapsible **Advanced Settings** with official `LimitTunnelProtocols` strategies (**Auto**, **Direct OSSH/QUIC**, **CDN Domain Fronting Meek**, **Unfronted Meek**, **TapDance/Conjure**), optional `UpstreamProxyURL`, and one-tap **`psiphon_config.json`** import. Never fabricates Sponsor IDs.
- **Tor (`0.4.9.5`) Repair & Upstream Proxy Support:**
  - Hardened DNS leak protection (`AutomapHostsOnResolve 1` + `DNSPort`), clearly separated **Requested Exit Country** vs. **Verified Actual Exit Country & IP**, and added optional **Upstream Proxy** (`socks5://` / `http://`) with live reachability testing and automatic fallback to direct Tor if the upstream proxy fails.
- **sing-box (`v1.14.11`) & Profile Importer Upgrade:**
  - Added **HTTPS Subscription URL** fetcher (SSRF-safe, 512 KB cap), **Multi-Link & Base64 Batch Import**, inline **OpenVPN (`.ovpn`)** parsing (rejecting unsafe `script-security`/`up`/`down` directives), **AmneziaWG** parameters, and **Auto Fastest** concurrent TCP profile selection.

### 3. Personal Cloudflare Worker & Rebuilt Telegram Proxy Center
- **Cloudflare Worker Manager (Clean-Room BPB-Inspired):** Added **24-hour Cloudflare Usage Quota** (`workersInvocationsAdaptive` GraphQL), **Trojan-WS** client toggle, **Custom Domain SNI**, shareable VLESS/Trojan URI copy, non-secret JSON export, and fixed deployment options visibility for the `PERSONAL_BPB_FULL` template. Honest TCP+DoH disclosure (no raw UDP).
- **Telegram Proxy Center (4-Protocol Rebuild):** Cleanly separated **MTProto** (standard / `dd` / `ee` Fake-TLS SNI + Base64url + `host:port:secret`), **SOCKS5**, **HTTP/HTTPS**, and **Telegram Web** with protocol-matched real probes, **Auto Scan** from documented public HTTPS feeds, direct `tg://proxy` / `tg://socks` handoff (with `https://t.me/` fallback), and an honest Cloudflare Clean IP distinction notice.

---

## خلاصه فارسی (نسخه ۲.۵.۰ — MuxVpn)

از نسخه **۲.۵.۰** نام نمایشی برنامه به **MuxVpn** تغییر کرده است؛ در عین حال شناسه بسته (`com.cybermux.vpn.direct`)، کلید امضای انتشار و تمام پروفایل‌ها و تنظیمات قبلی شما **بدون نیاز به حذف برنامه** به‌صورت کامل حفظ می‌شوند:
- **بازطراحی کامل صفحه خانه:** نوار ناوبری تک‌ردیفه در بالا، دکمه بزرگ اتصال مرکزی، نمایش زنده و جداگانه آی‌پی **IPv4 و IPv6** همراه با پرچم کشور و نمایش تغییر آی‌پی، کارت آمار ۴تایی (دانلود، آپلود، پینگ لمسی، مدت اتصال)، انتخابگر حالت **VPN / فقط پراکسی** همراه با راهنمای ساده، لیست شفاف موتورهای واقعی و پنل گزارش زنده (جمع‌شده به‌صورت پیش‌فرض).
- **تعمیر ریشه‌ای WARP و WireGuard + اسکنر IPv6:** فعال‌سازی رسمی حساب WARP، اجرای بومی روی sing-box در هر دو حالت VPN و Proxy-only، پشتیبانی از **WARP Pro (AmneziaWG)**، خروجی `.conf` وارپ و اسکن مستقل آی‌پی تمیز **IPv6** (تنها در صورت تأیید واقعی مسیر IPv6).
- **بازنویسی موتور Psiphon (`v2.0.44`):** رفع خطای `PropagationChannelId`، افزودن تنظیمات پیشرفته شامل **CDN Domain Fronting (Meek)**، انتخاب پروتکل، پروکسی بالادستی و وارد کردن فایل `psiphon_config.json` (بدون جعل Sponsor ID).
- **تعمیر موتور Tor (`0.4.9.5`):** جداسازی شفاف «کشور درخواستی» از «کشور و آی‌پی واقعی خروجی»، محافظت در برابر نشت DNS و پشتیبانی از پروکسی بالادستی (SOCKS5/HTTP) با بازگشت خودکار به اتصال مستقیم.
- **ارتقای sing-box، ورکر کلادفلر و مرکز پراکسی تلگرام:** وارد کردن لینک اشتراک HTTPS، وارد کردن دسته‌ای چندلینکی/Base64، پشتیبانی از `.ovpn`، انتخاب خودکار سریع‌ترین پروفایل، نمایش سهمیه ۲۴ ساعته کلادفلر + Trojan-WS + دامنه اختصاصی، و مرکز پراکسی تلگرام در ۴ دسته مجزا (**MTProto / SOCKS5 / HTTP / Web**) با اسکن خودکار و تست واقعی هر پروتکل.

---

## Installation & Upgrade Instructions (Direct APK)

| APK File | Target Devices | Package ID | Version Code |
| :--- | :--- | :--- | :---: |
| **`MuxVpn-2.5.0-direct-arm64-v8a-release.apk`** *(Recommended)* | Modern 64-bit Android phones (Android 10+ / API 29+) | `com.cybermux.vpn.direct` | `20502` |
| `MuxVpn-2.5.0-direct-armeabi-v7a-release.apk` | Older 32-bit ARM devices | `com.cybermux.vpn.direct` | `20501` |
| `MuxVpn-2.5.0-direct-x86_64-release.apk` | 64-bit x86 tablets & Android emulators | `com.cybermux.vpn.direct` | `20503` |
| `MuxVpn-2.5.0-direct-universal-release.apk` | Universal multi-ABI fallback (largest file) | `com.cybermux.vpn.direct` | `20500` |

1. Verify the downloaded APK checksum against **`SHA256SUMS.txt`**.
2. Install directly over any previous CyberMux Direct (`v2.4.0` or earlier `com.cybermux.vpn.direct`) build — no uninstall required.
3. **Channel Isolation Note:** The Google Play edition (`com.cybermux.vpn`) and Direct APK edition (`com.cybermux.vpn.direct`) are intentionally separate apps with independent update channels. Export your profiles before switching between Play and Direct editions.

---

## Known Limitations & Honest Verification Disclosure
- **No Physical Android Device Attached in CI/VM:** All JVM unit tests, Node.js Worker tests, Android Lint, R8 release compilation, `aapt2` badging, `zipalign`, and `apksigner` V1/V2/V3 verification passed. Real-device TUN packet forwarding, Android 14/15 system VPN consent prompts, and carrier-specific DPI traversal require testing on a physical Android handset.
- **Psiphon Sponsor ID:** Upstream `psiphon-tunnel-core` requires an authorized Sponsor ID. MuxVpn never bundles or fabricates Sponsor IDs; users import their authorized `psiphon_config.json` or enter their Sponsor ID in **Psiphon → Advanced Settings**.
- **Cloudflare Workers Platform Limits:** Standard Cloudflare Workers tunnel TCP via `cloudflare:sockets` and port-53 DNS via DoH (subject to Cloudflare's Free tier daily 100,000 request quota); arbitrary raw UDP datagrams are unsupported by the Cloudflare Workers platform.
