# CyberMux v2.1.0 — Aether Protocol Discovery, Smart Connect Memory, Personal Cloudflare Worker Tunnel & Multi-Factor Scanner

> **Recommended Download:** `CyberMux-2.1.0-arm64-v8a-release.apk` (~42.3 MiB — for all modern 64-bit Android 10+ devices).  
> **Seamless Upgrade:** Signed with the official CyberMux release key (`com.cybermux.vpn`, `versionCode 20100–20103`). Existing `v2.0.0` / `v1.1.0` users can install directly over their current app without losing profiles, favorites, or preferences (Room DB migrates cleanly from schema v1 → v2 via `MIGRATION_1_2`).

---

## خلاصه فارسی (نسخه ۲.۱.۰)

نسخه **۲.۱.۰ سایبرماکس (CyberMux)** یک ارتقای بزرگ مهندسی بر روی پایداری **هسته اتر (Aether Core)**، هوشمندی اتصال خودکار، **ورکر تونل شخصی کلادفلر**، **تور با GeoIP** و **اسکنر چندعاملی آی‌پی تمیز** است:

- **هوشمندی Aether Core v2.5.0 و حافظه اتصال هوشمند (Smart Connect Memory):**
  - رفع ریشه‌ای خطاهای راه‌اندازی Aether روی اندروید (تنظیم `$HOME`/`XDG_*` و مسیرهای پایدار `--config`/`--masque-config`/`--wg-config`/`--native-lib-dir`، اصلاح پرچم‌های `--peer`/`--gool-peer`/`--wiw-outer` و تأیید واقعی دست‌دهی SOCKS5 پیش از برقراری تونل).
  - رجیستری ۹ قابلیت تأییدشده (`MASQUE H3/H2`، `WARP WG`، `Gool NAT64`، `Gool Classic`، `MiM H3/H2`)، انتخابگر `UDP Opener` (`auto`/`stun`/`quic-v2`/`off`) و ۵ حالت اسکن لبه (`Turbo` تا `Ironclad`).
  - **حافظه هوشمند شبکه (Smart Connect Memory):** بهترین پروتکل تأییدشده را برای هر شبکه (وای‌فای / داده همراه + اپراتور) به خاطر می‌سپارد، در اتصال بعدی مستقیماً همان برنده را اجرا می‌کند و در صورت اختلال به‌صورت خودکار کشف مجدد انجام می‌دهد.
- **ورکر تونل شخصی کلادفلر (`VLESS-over-WS + TLS + DoH`):**
  - قالب اختصاصی ES Module با `cloudflare:sockets` برای جریان واقعی TCP و DoH برای DNS پورت ۵۳، با اعتبارسنجی اسکریپت پیش از انتشار و ذخیره رمزنگاری‌شده UUID در `Android Keystore`.
  - پس از ساخت، ورکر شخصی به فهرست موتورها (**ورکر من**) و کارت میان‌بر صفحه خانه اضافه می‌شود و با یک لمس از طریق موتور `sing-box` (همراه با تکه‌تکه‌سازی TLS و آی‌پی لبه تمیز) متصل می‌شود.
- **ارتقای تور (`tor-android 0.4.9.5` + GeoIP):**
  - پشتیبانی از انتخاب نرم کشور خروجی (`ExitNodes {CC}` با `StrictNodes 0`) از طریق دیتابیس داخلی GeoIP، نمایش آی‌پی، پرچم، کشور و اپراتور خروجی **واقعی**، نشان آمادگی SOCKS5 و دکمه **«تست سرویس‌های هوش مصنوعی از طریق تور»**.
- **اسکنر چندعاملی آی‌پی تمیز و تب پراکسی‌های عمومی:**
  - سه حالت اسکن (**WARP UDP**، **CF Edge TLS** و **ترکیبی**) همراه با سنجش TCP/TLS/HTTPS و سرعت دانلود واقعی (`KB/s`) و دکمه **«استفاده برای ورکر»**؛ به‌علاوه تب **پراکسی‌های عمومی** در بخش پروفایل‌ها با هشدار امنیتی، تأیید آی‌پی خروجی و حذف خودکار پراکسی‌های از کار افتاده.
- **راهنمای نصب:** فایل `CyberMux-2.1.0-arm64-v8a-release.apk` را دانلود و روی اندروید ۱۰ و بالاتر نصب کنید (کاربران نسخه `2.0.0` بدون حذف نسخه قبلی می‌توانند مستقیم ارتقا دهند).

---

## What's New & Repaired in v2.1.0

### 1. Aether Core v2.5.0 Repair, Capability Registry & Automatic Protocol Discovery
- **Android Runtime Root-Cause Fixes:**
  - Exported explicit `HOME` and `XDG_*` directories pointing into `noBackupFilesDir/aether` and passed `--config`, `--masque-config`, `--wg-config`, `--native-lib-dir`, and `--validate-secs` so Aether persists identities cleanly on Android.
  - Corrected CLI peer semantics against upstream `CluvexStudio/Aether` `v2.5.0` (`aether/src/cli.rs`): MASQUE ports use `--peer`, Gool inner WireGuard ports use `--gool-peer`, `GOOL_CLASSIC` uses `--wiw-outer`, and MiM omits conflicting peer flags.
  - Upgraded engine startup verification from TCP-port-open checks to real RFC 1928 **SOCKS5 greeting handshake** readiness checks.
- **Audited 9-Capability Registry & Controls:** Exposes `MASQUE H3 (Auto / STUN)`, `MASQUE H2 (TLS Fragment / Plain)`, `WireGuard WARP`, `Gool NAT64`, `Gool Classic`, `MiM H2 (Fragment)`, and `MiM H3`, plus UDP `--opener` modes (`auto`, `stun`, `quic-v2`, `off`) and all 5 scan modes (`turbo`, `balanced`, `thorough`, `verified`, `ironclad`).
- **Interactive Discover & Rank Engine:** Runs isolated local SOCKS5 probes with real HTTPS reachability, jitter sampling, DoH DNS verification, and 64 KB download / 16 KB upload throughput measurement, ranking candidates with `ProtocolQualityScorer` (prioritizing verified stability over raw latency).

### 2. Network-Aware Smart Connect Memory (`Room` Schema v2)
- Added Room schema v2 (`MIGRATION_1_2`) storing privacy-safe `connection_memory` winners keyed by active transport (`WIFI` / `CELLULAR`) and ASN/ISP fingerprint — **zero plaintext keys, UUIDs, or tokens stored**.
- **Warm-Connect First:** Subsequent taps on **Smart Auto** reuse the remembered winner directly, skip redundant discovery, and fall back to fresh discovery automatically on failure (with 15-minute failure cooldown and 14-day staleness limits).
- Added Home-screen **Remembered Winner** indicator + **Rediscover** action and Settings controls (**Remember Smart Connect Winners** toggle + **Clear Connection Intelligence**).

### 3. Personal Cloudflare Worker Tunnel System (`VpnEngineType.PERSONAL_WORKER`)
- **Clean-Room VLESS-over-WS ES Module Worker:** Uses Cloudflare's official `cloudflare:sockets` (`connect()`) for real TCP streaming and DoH for port-53 DNS over WebSocket TLS. Validated before upload via `WorkerScriptValidator` and verified by automated Node.js unit tests (`backend/cloudflare-workers/test/personal-worker.test.mjs`).
- **One-Tap Personal Worker Deployment & Integration:** Generates a per-worker UUID stored strictly in **Android Keystore**, deploys via Scoped API Token (`Account Settings:Read` + `Workers Scripts:Edit`; Global API Keys blocked), probes `/health` (reporting latency & edge colo), persists multi-worker configs in Room (`personal_workers`), and exposes a dedicated **Personal Cloudflare Worker** Home shortcut card + **My Worker** engine pill.
- **Direct Client Tunnel Path:** `PersonalWorkerSingBoxBuilder` builds strict-TLS (`insecure: false`), uTLS-chrome, optional TLS ClientHello fragmentation, and optional Clean Edge IP override configs executed via `sing-box v1.14.11` + `hev-socks5-tunnel` (verified against the official `sing-box v1.14.11 check` binary).
- **Honest Scope Disclosure:** Clearly documents that Cloudflare Workers support TCP + DoH over WebSocket TLS (not raw arbitrary UDP datagrams).

### 4. Tor (`tor-android 0.4.9.5`) GeoIP Exit Preferences & AI Diagnostics
- Bundled Tor `0.4.9.5`'s pinned SHA-256-verified IPv4 GeoIP database (`assets/tor/geoip`, IPFire Location CC BY-SA 4.0, ~2.45 MiB compressed in APK) extracted on demand to enable soft `ExitNodes {CC}` (`StrictNodes 0`) across `Auto`, `US`, `DE`, `NL`, `CH`, `SE`, `GB`, `FR`, `CA`, `SG`, and `JP`.
- Displays verified **actual exit IP**, verified ISO country flag & name, ISP, **SOCKS5 Ready** badge, one-tap `socks5h://127.0.0.1:<port>` copy, explicit proxy-only scope warning, and **Test AI Services via Tor**.

### 5. Multi-Factor Clean IP Scanner & Public Proxy Manager
- **Multi-Factor Scanner:** Added `CloudflareEdgeTlsProber` (TCP connect + strict TLS SNI + `/cdn-cgi/trace` + 64 KB throughput) alongside `RealWarpHandshakeProber` (`Noise_IKpsk2`) with `WARP UDP`, `CF Edge TLS`, and `Combined` scan modes, quality badges (`Low Latency`, `Fast`, `Stable`, `CF Edge TLS`, `Good Rep`), and one-tap **Use for Worker** binding.
- **Public Proxies Manager (`Profiles → Public Proxies`):** Bulk import (`socks5://`, `http://`, `host:port`, rejecting loopback), explicit untrusted-proxy security warning, real exit-IP + AI reachability verification, automatic dead-proxy pruning, and direct `sing-box` tunneling.

### 6. Unified Connection Lifecycle & Quality Verification
- Added `TunnelState.Disconnecting` state, unified `TunnelQualityVerifier` across engines, and verified download/upload KB/s display on the Home screen.

---

## Which APK Should I Download?

| File | Architecture | Version Code | Approx. Size | Target Devices |
| :--- | :--- | :---: | :---: | :--- |
| **`CyberMux-2.1.0-arm64-v8a-release.apk`** | 64-bit ARM (`arm64-v8a`) | `20102` | ~42.3 MiB | **Recommended** — all modern Android 10+ phones & tablets |
| `CyberMux-2.1.0-armeabi-v7a-release.apk` | 32-bit ARM (`armeabi-v7a`) | `20101` | ~41.3 MiB | Older 32-bit Android 10+ devices |
| `CyberMux-2.1.0-x86_64-release.apk` | 64-bit x86 (`x86_64`) | `20103` | ~44.4 MiB | Android emulators & x86_64 tablets/Chromebooks |
| `CyberMux-2.1.0-universal-release.apk` | All 3 ABIs combined | `20100` | ~114.4 MiB | Universal offline installer if unsure of CPU |
| `SHA256SUMS.txt` | Checksums | — | <1 KiB | Verify integrity of every APK before installing |

---

## Installation & Upgrade Instructions

1. Download **`CyberMux-2.1.0-arm64-v8a-release.apk`** (and optionally `SHA256SUMS.txt` to verify the SHA-256 digest).
2. Tap the APK on your Android 10+ (API 29+) device and allow installation from your browser/file manager if prompted.
3. **Upgrading from `v2.0.0` or `v1.1.0`:** Install directly over your existing CyberMux installation — no uninstall needed; Room automatically migrates your local database (`MIGRATION_1_2`) while preserving profiles, favorites, and preferences.
4. **Upgrading from a `debug` build:** Uninstall `com.cybermux.vpn.debug` before installing the official signed release (`com.cybermux.vpn`).

---

## Known Limitations & Honest Disclosures

- **Minimum Android Version:** Requires Android 10 (`minSdk 29`) or newer; Android 9 and below are not supported.
- **Verification Scope:** All 43 automated tests (**38 JVM/Android JUnit** + **5 Cloudflare Worker Node.js** tests), Android Lint across all 19 modules, live `sing-box v1.14.11 check -c` config validation, R8 minification, `aapt2` badging, `zipalign`, and V1/V2/V3 `apksigner` checks passed in CI/sandbox. Live on-device Android handset testing across regional cellular/Wi-Fi ISPs and live Worker deployment on a user's personal Cloudflare account could not be run in the headless build environment.
- **Cloudflare Personal Worker Scope:** Uses `cloudflare:sockets` for TCP and DoH for port-53 DNS over WebSocket TLS; raw arbitrary UDP datagrams are not supported by Cloudflare Workers (use WARP or Aether MASQUE for UDP tunneling).
- **Tor Speed, Exits & AI Reachability:** Tor routes traffic over 3 encrypted relays (slower than WARP/Aether, rotating exit IPs, no raw UDP); soft `ExitNodes {CC}` (`StrictNodes 0`) falls back automatically if no matching exit is available, and some AI platforms may still challenge or block Tor exit nodes.
- **Public Proxies:** Free community proxies can be unreliable, short-lived, or monitored — never send passwords, API keys, or sensitive data through untrusted proxies.
- **Official Channels:** YouTube [`@CyberMux`](https://youtube.com/@CyberMux) • Telegram [`@Cyber_Mux`](https://t.me/Cyber_Mux) • Full Persian Manual: [`docs/USER_GUIDE_FA.md`](https://github.com/arjeyproject/CyberMux/blob/v2.1.0/docs/USER_GUIDE_FA.md)
