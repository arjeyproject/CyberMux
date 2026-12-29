# Changelog

All notable changes to **MuxVpn** (formerly CyberMux) are documented in this file.
MuxVpn follows [Semantic Versioning](https://semver.org/).

---

## [2.6.0] — 2026-12-29

### خلاصه فارسی (نسخه ۲.۶.۰ — MuxVpn)
نسخه **۲.۶.۰ MuxVpn** بازسازی عمیق زیرساخت موتورهای VPN، زنجیره‌سازی چندپرشی، داشبورد کامل ورکر کلادفلر با QR کد محلی و کشف کاملاً خودکار پراکسی تلگرام را ارائه می‌دهد:
- **رجیستری مرکزی موتورها (`EngineRegistry`) و زنجیره‌سازی (`EngineChainManager`):** گزارش ۶ مرحله‌ای واقعی موتورها در لیست بازشونده صفحه خانه و پشتیبانی از زنجیره دو موتور روی یک سرویس VPN (مانند `WARP → Tor`، `Aether → Tor` و `Worker → Tor`).
- **بازسازی Psiphon (`v2.0.44`) و Tor (`0.4.9.5`):** رفع ۶ باگ هسته سایفون، حذف فیلد دستی Sponsor ID (پشتیبانی از پیکربندی سازمانی در زمان ساخت `MUXVPN_PSIPHON_CONFIG_B64`)؛ و در تور افزودن `TorControlClient` واقعی، خاموشی ایمن `SIGNAL SHUTDOWN` و کلیدهای پروکسی بالادستی.
- **اسکنر هوشمند WireGuard (`Noise_IKpsk2`) و جداسازی کامل دسته‌های آی‌پی تمیز:** تست واقعی هندشیک IPv4/IPv6 برای `.conf` واردشده با جایگزینی ایمن فقط برای اندپوینت تأییدشده.
- **داشبورد کامل ورکر کلادفلر + QR کد ZXing و پراکسی تلگرام کاملاً خودکار:** مدیریت متغیرها، Secrets، دامنه اختصاصی، مسیرهای Zone، Tail، تست WebSocket `101`، ساخت محلی QR کد VLESS/Trojan با افزودن تک‌لمسی به sing-box، و حذف کامل ورود دستی پراکسی تلگرام با نمایش فقط پراکسی‌های تأییدشده.

### Added & Repaired
- **Central `EngineRegistry` & `EngineChainManager` (`vpn:engines`, `core:model`):** 6-stage lifecycle reporting (`SOURCE_INCLUDED` → `TRAFFIC_VERIFIED`), protocol-audited multi-hop compatibility matrix, ordered startup, disjoint loopback port checks, partial-failure rollback, and reverse teardown under a single `CyberMuxVpnService` owner.
- **Psiphon `v2.0.44` Root-Cause Fixes & Zero-Manual-Entry UI:** Fixed numeric `ClientVersion`, `DataRootDirectory`, full partner JSON key preservation, `setVpnMode(true)`, TCP-only MapDNS TUN bridging, and `onResume` callbacks; removed all end-user Sponsor ID text inputs in favor of `PsiphonPartnerConfigProvider` (`MUXVPN_PSIPHON_CONFIG_B64` / Keystore advanced fallback).
- **Tor `0.4.9.5` ControlPort Reconstruction:** Retained C Tor over Arti (`docs/TOR_ARCHITECTURE_AND_ARTI_EVALUATION.md`), added `TorControlClient` (`GETINFO network-liveness`, `circuit-status`, `SIGNAL NEWNYM`, `SIGNAL SHUTDOWN`), RFC 1928 SOCKS5 / HTTP `CONNECT` upstream verification, explicit enable/fallback switches, and `TorExitVerificationStatus` badges.
- **WireGuard Smart Endpoint Scanner & Categorized Clean IP Scanner:** Added `WireGuardEndpointScanner` (real IPv4/IPv6 `Noise_IKpsk2` handshake testing + safe verified-only `.conf` endpoint replacement) and separated `ScanResultCategory` & 6-stage `EndpointVerificationStage` across `CleanEndpointScanner` and `CleanIpScreen`.
- **Cloudflare Personal Worker Full Dashboard & ZXing QR Modal:** Added REST dashboard management (plain-text vars, secret names PUT/DELETE, custom domains, zone routes, Workers Tail, `/diagnostics`, TLS WebSocket `101` probe), Basic vs Advanced least-privilege token profile guide, on-device ZXing VLESS/Trojan QR modal, 1-tap sing-box import, credential rotation, and fixed `togglePersonalWorkerTrojan` (`useTrojanClient`).
- **Automatic Telegram Proxy Discovery Only (`Room` `MIGRATION_4_5`):** Removed manual proxy input UI; added SOCKS5 Telegram DC2 (`149.154.167.50:443`) `CONNECT` verification, MTProto secret format validation, `ipwho.is` country lookup, automatic pruning of unverified entries, and third-party privacy warning.
- **Home Screen Expandable Engine List & Security Hardening:** Registry-backed vertical expandable engine list + Multi-Hop Chain Mode on Home; hardened `SecretRedactor` for quoted JSON secret keys (`"SponsorId"`, `"password"`, `"token"`, `"secret"`).
- **Strict Play/Direct Key Separation in Release CI:** Upgraded `.github/workflows/android-release.yml` so Direct APKs use `CYBERMUX_KEYSTORE_*` and Google Play AAB signing requires dedicated `PLAY_UPLOAD_KEYSTORE_*` secrets (never mixing Play and Direct signing keys).

---

## [2.5.0] — 2026-12-29

### خلاصه فارسی (نسخه ۲.۵.۰ — MuxVpn)
نسخه **۲.۵.۰** تغییر نام کاربری به **MuxVpn** (با حفظ کامل شناسه بسته‌های `com.cybermux.vpn` و `com.cybermux.vpn.direct`، کلید امضای انتشار و داده‌های کاربران)، بازطراحی کامل صفحه خانه، تعمیر ریشه‌ای موتورهای WARP/WireGuard، Psiphon، Tor و sing-box، ارتقای ورکر شخصی کلادفلر و بازسازی مرکز پراکسی تلگرام را ارائه می‌دهد:
- **صفحه خانه تک‌ردیفه و شفاف:** نوار ناوبری افقی تک‌ردیفه در بالا (بدون تکرار نوار پایین روی خانه)، دکمه بزرگ دایره‌ای اتصال با تفکیک بصری حالت VPN و Proxy-only، نمایش زنده و جداگانه آی‌پی **IPv4 و IPv6** (با رفرش خودکار و نمایش تغییر آی‌پی)، کارت ۴ شاخص شبکه (دانلود، آپلود، پینگ لمسی، مدت اتصال)، راهنمای قابل‌بازشدن VPN در برابر Proxy-only، لیست تمیز موتورهای فعال و پنل گزارش اجرای زنده (جمع‌شده به‌صورت پیش‌فرض).
- **تعمیر WARP/WireGuard + اسکن IPv6:** فعال‌سازی رسمی `warp_enabled: true`، پدینگ ۱۶ بایتی وایرگارد، مسیر اصلی بومی روی `sing-box v1.14.11` (قابل اجرا در هر دو حالت VPN و Proxy-only)، حالت **WARP Pro (AmneziaWG)**، خروجی `.conf` وارپ و اسکن مستقل آی‌پی تمیز **IPv6** پس از بررسی واقعی مسیریابی IPv6.
- **بازنویسی Psiphon (`v2.0.44`) و تعمیر Tor (`0.4.9.5`):** افزودن `PropagationChannelId` الزامی هسته سایفون، استراتژی‌های `LimitTunnelProtocols` (از جمله CDN Domain Fronting Meek)، وارد کردن `psiphon_config.json`، محافظت حلقه TUN با `bindToDevice(fd)`؛ و در تور افزودن پروکسی بالادستی (SOCKS5/HTTP) با بازگشت خودکار به اتصال مستقیم و تفکیک شفاف «کشور درخواستی» از «کشور و آی‌پی واقعی خروجی».
- **ارتقای sing-box، ورکر کلادفلر و مرکز پراکسی تلگرام:** وارد کردن لینک اشتراک HTTPS، وارد کردن دسته‌ای چندلینکی/Base64، OpenVPN `.ovpn`، انتخاب خودکار سریع‌ترین پروفایل؛ نمایش سهمیه ۲۴ ساعته کلادفلر، کلید Trojan-WS و دامنه اختصاصی؛ و مرکز پراکسی تلگرام در ۴ دسته (**MTProto / SOCKS5 / HTTP / Web**) با اسکن خودکار از فیدهای عمومی HTTPS و پروب واقعی هر پروتکل.

### Added & Repaired
- **Global User-Facing Brand Rename (`CyberMux` → `MuxVpn`):** Updated launcher labels, EN/FA strings, wordmark (`Mux` + accented `Vpn`), notifications, dialogs, Help/About, release assets, and Play Store kit while preserving `com.cybermux.vpn`, `com.cybermux.vpn.direct`, Room DB (`cybermux_local.db`), DataStore (`cybermux_prefs`), Keystore aliases, and production signing key.
- **Redesigned Home Screen (`feature:home`):** Single horizontal scrollable top navigation row (`Home`, `Profiles`, `Clean IP`, `Worker`, `Telegram`, `Settings`, `About`), large circular Connect button visually distinguishing VPN Mode vs Proxy-only Mode, automatic dual-stack IPv4/IPv6 Public IP display with `Prev → New` tracking, single 4-metric stats card (Download, Upload, tappable Ping, Duration), expandable VPN vs Proxy-only beginner explainer, clean Active Engine Selection list with Configure buttons, and collapsed-by-default Live Execution Logs with Copy & Clear.
- **WireGuard & Cloudflare WARP Repair + IPv6 Scanning:** Fixed official WARP registration activation (`warp_enabled: true` + `PATCH /reg/{id}`) and 16-byte WireGuard payload padding; added primary native `sing-box v1.14.11` WireGuard tunnel path (supporting BOTH VPN Mode & Proxy-only Mode) with multi-candidate IPv4/IPv6 failover, **WARP Pro (AmneziaWG)** junk-packet tuning (`Jc`/`Jmin`/`Jmax`), WARP `.conf` export, independent `EndpointScanMode.IPV6_WARP` gated by real `[2606:4700:4700::1111]:443` reachability probe, and clear UI separation of Cloudflare WARP vs Custom WireGuard `.conf`.
- **Psiphon Tunnel Core (`v2.0.44`) Reimplementation:** Fixed upstream `config.go:1760` requirement by sending `PropagationChannelId` + `SponsorId`, clean `embeddedServerEntries`, `bindToDevice(fd)` VPN socket protection, awaiting both SOCKS5 readiness and `onConnected()`, collapsible Advanced Settings with official `LimitTunnelProtocols` (Auto / Direct OSSH / CDN Domain Fronting Meek / Unfronted Meek / TapDance-Conjure), optional `UpstreamProxyURL`, and `psiphon_config.json` import.
- **Tor (`0.4.9.5`) Repair:** Hardened DNS leak protection (`AutomapHostsOnResolve 1`), added optional upstream `Socks5Proxy`/`HTTPSProxy` with reachability probe and automatic direct fallback, and clearly separated Requested Exit Country from Verified Actual Exit Country & IP.
- **sing-box Importer Upgrade:** Added SSRF-safe HTTPS `SubscriptionFetcher` (512 KB cap), multi-link/Base64 batch import, inline OpenVPN (`.ovpn`) parser (rejecting unsafe directives) & `OpenVpnSingBoxBuilder`, AmneziaWG parameter parsing, and concurrent **Auto Fastest** profile selector.
- **Cloudflare Worker Manager & License Audit:** Added 24-hour Cloudflare Usage Quota (`workersInvocationsAdaptive` GraphQL), Trojan-WS toggle, Custom Domain SNI, shareable VLESS/Trojan URI copy, non-secret JSON export, fixed deploy options visibility for `PERSONAL_BPB_FULL`, and documented clean-room license audit (`BPB` GPL-3.0 vs `Z-E-U-S` `NOASSERTION` vs `NovaWorker` GPL-2.0).
- **Telegram Proxy Center Rebuild:** Separated 4 protocol categories (`MTProto` standard/`dd`/`ee` Fake-TLS + Base64url + `host:port:secret`, `SOCKS5`, `HTTP/HTTPS`, `Telegram Web`) with protocol-matched real probes, Auto Scan from public HTTPS feeds, `tg://` handoff with `https://t.me/` fallback, and Cloudflare Clean IP distinction notice.
- **Dual-Channel Release & Google Play Readiness Kit:** Bumped version to `2.5.0` (`versionCode` `20500`–`20503`), added `ENABLE_DIRECT_GITHUB_UPDATER` / `ENABLE_PLAY_IN_APP_UPDATES` BuildConfig flags, updated `android-release.yml` to build & upload signed `MuxVpn-2.5.0-play-release.aab` as a workflow artifact alongside Direct APKs on GitHub Releases, and added `docs/PRIVACY_POLICY.md` + `docs/play-store/` listing, audit, 512×512 icon, and 1024×500 feature graphic.

---

## [2.4.0] — 2026-12-28

### خلاصه فارسی (نسخه ۲.۴.۰)
نسخه **۲.۴.۰ سایبرماکس** بازطراحی کامل صفحه خانه، حالت پراکسی محلی، تشخیص زنده WARP، ارتقای مرکز پراکسی تلگرام و سیستم بررسی خودکار نسخه رسمی گیت‌هاب را ارائه می‌کند:
- **بازطراحی کامل صفحه خانه:** نوار بالا با دکمه کشو، لوگو و دو دکمه دایره‌ای پروفایل و تنظیمات؛ گوی اتصال مرکزی با انیمیشن وضعیت؛ نمایشگر یکپارچه آمار زنده (پینگ، دانلود، آپلود، سرعت لینک واقعی شبکه)؛ ردیف دکمه‌های عملیات سریع (تست، توقف، اسکن جدید)؛ انتخابگر حالت **VPN / فقط پراکسی (Proxy Only)**؛ انتخابگر فشرده موتورها (**Aether | Psiphon | Tor** به همراه Smart Auto، WARP، Worker و sing-box) با کنترل‌های سریع؛ کارت پیکربندی انتخاب‌شده با قفل هنگام اتصال؛ و پنل فشرده گزارش فعالیت زنده با برچسب زمان و سانسور خودکار اسرار.
- **حالت Proxy Only (پراکسی محلی SOCKS5):** اجرای موتورها به‌صورت پراکسی محلی `127.0.0.1` بدون ایجاد رابط TUN سراسری و بدون درخواست مجوز VPN سیستم، همراه با توضیح شفاف محدوده پراکسی.
- **یکپارچه‌سازی عمیق‌تر Psiphon، تشخیص WARP و مرکز پراکسی تلگرام:** نمایش آی‌پی و کشور و اپراتور خروجی تأییدشده Psiphon و مشارکت در Smart Connect هنگام تنظیم Sponsor ID؛ اتصال ابزار تشخیص زنده WARP/WireGuard به صفحه تنظیمات WARP؛ افزودن تب‌های فیلتر MTProto/Web، نشان «بهترین» و زمان آخرین تست به مرکز پراکسی تلگرام؛ و افزودن دسترسی مستقیم Psiphon و مرکز پراکسی تلگرام در تنظیمات.
- **بررسی خودکار به‌روزرسانی رسمی (سازگار با قوانین Google Play):** بررسی آخرین نسخه رسمی گیت‌هاب با مقایسه نسخه‌های معنایی (SemVer)، تطبیق خودکار ABI دستگاه (`arm64-v8a`، `armeabi-v7a`، `x86_64`، `universal`)، نمایش یادداشت انتشار، حجم APK، هش SHA-256 و گواهی نصب‌شده، دکمه «بعداً یادآوری کن» (۲۴ ساعت) و باز کردن مستقیم لینک رسمی گیت‌هاب در مرورگر بدون درخواست مجوز `REQUEST_INSTALL_PACKAGES`.

### Added
- **Redesigned Home Dashboard (`feature:home`):** Clean hierarchy with compact top header (drawer + brand + circular Profiles/Settings buttons), centered `AnimatedConnectOrb`, unified 4-metric Network Statistics card (Ping, Download, Upload, real `NetworkCapabilities` Link Speed with honest `N/A` fallback), 3-button action bar (`Test`, `Stop`, `New Scan`), `VPN` vs `Proxy Only` segmented selector, primary `Aether | Psiphon | Tor` + secondary engine selector with inline quick options, Selected Configuration card with lock indicator while connected, and real-time timestamped & redacted Connection Activity log panel.
- **Proxy Only Mode (`ConnectionMode.PROXY_ONLY`):** Runs local SOCKS5 engines without establishing a device-wide Android TUN interface or triggering `VpnService.prepare()`, while honestly rejecting TUN-only WireGuard mode.
- **WARP & WireGuard Live Diagnostics UI:** Wired `WarpDiagnosticsRunner` directly into `WarpWireGuardScreen` with real Noise handshake, `/cdn-cgi/trace`, and DoH latency checks.
- **Psiphon & Telegram Proxy Center Polish:** Verified Psiphon exit IP/country/ISP resolution and Smart Connect participation (when Sponsor ID is configured); MTProto/Web filter tabs, Best Available badge, last-tested timestamp, and VPN coexistence note in Telegram Proxy Center; Settings entries for Psiphon and Telegram Proxy Center.
- **Play-Compliant Automatic Update Checker (`AppUpdateChecker` + `AppUpdateDialog`):** Checks official GitHub Releases on launch and on demand, compares SemVer, matches device CPU ABI, shows release notes/size/SHA-256/local cert fingerprint, supports 24-hour "Remind Me Later" snooze, and opens the verified HTTPS release URL in the browser without `REQUEST_INSTALL_PACKAGES`.

---

## [2.3.0] — 2026-12-28

### خلاصه فارسی (نسخه ۲.۳.۰)
نسخه **۲.۳.۰ سایبرماکس** دو قابلیتی را که در نسخه قبل با صداقت موکول شده بودند، به‌صورت واقعی و کامل ارائه می‌کند:
- **مرکز کامل پراکسی تلگرام (UI + منطق):** صفحه اختصاصی با وارد کردن چند لینک `tg://proxy` و `https://t.me/proxy?server=…&port=…&secret=…`، پارسر دوزبانه و بی‌خطا با اعتبارسنجی طول استاندارد secret (۱۶/۱۷/۳۲/۳۳ بایت)، ذخیره‌سازی روی دستگاه در جدول `telegram_proxies` (Room v3 که در v2.2.0 ساخته شد)، **پروب واقعی TCP** با اندازه‌گیری تأخیر (پروب WEB با درخواست HTTP HEAD)، نشان علاقه‌مندی، حذف خودکار پراکسی‌های مرده (علاقه‌مندی‌ها همیشه حفظ می‌شوند)، باز کردن مستقیم در تلگرام، کپی و اشتراک لینک کانونی، و هشدار امنیتی صادقانه. صفحه در برابر اسکرین‌شات محافظت می‌شود.
- **ادغام کامل موتور Psiphon (نسخه رسمی v2.0.44):** کتابخانه `psiphontunnel.aar` رسمی و بدون تغییر با **تأیید SHA-256** در `scripts/fetch-native-engines.sh` پین شده است؛ رانر `PsiphonEngineRunner` تونل را به‌صورت SOCKS5 محلی راه می‌اندازد و از طریق همان خط لوله `hev-socks5-tunnel` به TUN متصل می‌شود (همان معماری تور)، موتور `PSIPHON` به رجیستری، کشو ناوبری و صفحه اختصاصی با انتخاب منطقه خروجی نرم اضافه شده است. **سیاست صادقانه Sponsor ID:** بدون شناسه حامیِ تنظیم‌شده توسط کاربر، موتور با دلیل مشخص غیرفعال می‌ماند — هرگز هویت جعلی ارسال نمی‌شود.
- **تست‌های JVM:** پارسر لینک تلگرام (۸ تست)، پروبر TCP/WEB با `ServerSocket` و `MockWebServer` (۸ تست)، سازنده JSON پیکربندی پسیفون (۵ تست).

### Added
- **Telegram Proxy Center (`feature:telegram`):** `TelegramProxyLinkParser` (pure-Kotlin, `tg://proxy` / `t.me/proxy` / WEB URLs, per-line errors, honest `tg://socks` rejection), `TelegramProxyProber` (real TCP connect latency for MTProto; HTTP HEAD ≤499 for Web; loopback/private targets always refused), full Compose screen (`GlassCard` design language, FA/EN strings) wired into the drawer under NETWORK TOOLS with a live count badge, screenshot protection (`FLAG_SECURE`), and the existing `TelegramProxyDao` powering probes, favorites and dead-entry pruning (favorites kept).
- **Psiphon Engine (`VpnEngineType.PSIPHON`, `feature:psiphon`):** SHA-256-pinned official `ca.psiphon:psiphontunnel` v2.0.44 AAR (44,959,457 bytes) fetched like every other native engine; `PsiphonConfigBuilder` (pure JVM, `SponsorId`/`EgressRegion`/`DataStoreDirectory`/`EmitBytesTransferred`), `PsiphonEngineRunner` (`PsiphonTunnel.HostService`, RFC 1928 SOCKS5 greeting verification, deferred port await with bounded timeout), `startPsiphonVpn` in `CyberMuxVpnService` reusing `attachHevTunAndVerify` (real traffic + DNS verification before Connected), Smart-Connect-safe registry addition, dedicated screen with soft egress-region chips and honest disabled-with-reason state, `PSIPHON` added to the drawer engine section and Home engine labels.
- **JVM Tests:** `TelegramProxyLinkParserTest` (8), `TelegramProxyProberTest` (8, incl. `MockWebServer` 200/503 paths), `PsiphonConfigBuilderTest` (5).

### Notes
- Upgrade path: versionCode 20300–20303 (universal/armeabi/arm64/x86_64) — clean direct upgrade from v2.2.0 (20200–20203) and v2.1.0 (20100–20103). No uninstall required.
- Telegram proxy secrets stay in the local Room database only; nothing is uploaded.

---

## [2.2.0] — 2026-12-28

### خلاصه فارسی (نسخه ۲.۲.۰)
نسخه **۲.۲.۰ سایبرماکس** جعبه‌ابزار تشخیص WARP، ورکر شخصی با معماری BPB و لایه ذخیره‌سازی مرکز پراکسی تلگرام را ارائه کرد. (این نسخه در ۲۰۲۶-۱۲-۲۸ پس از کشف انتشار اشتباه قبلی، به‌صورت رسمی و با اندازه‌های تأییدشده دوباره منتشر شد — هنگام ارتقا از بسته‌های قدیمی با برچسب v2.2.0/v2.4.0، نصب مجدد لازم است.)

### Added
- **WARP/WireGuard diagnostics suite:** `WarpDiagnosticsRunner` with real `Noise_IKpsk2` handshake probing, `/cdn-cgi/trace` warp-state + exit IP/colo, DoH health and an honest aggregate verdict (`HEALTHY`/`DEGRADED`/`BLOCKED`/`OFFLINE`).
- **Interop-grade test vectors (`WgInteropVectorsTest`):** RFC 7693 (BLAKE2s), RFC 8439 (ChaCha20-Poly1305), RFC 7748 (X25519) and byte-identical Noise_IKpsk2 initiation against an independent `wireguard-go`-derived reference — 9/9 green.
- **BPB-architecture-inspired Personal Edge Worker (clean-room):** VLESS + Trojan over WebSocket, authenticated `/sub/<uuid>` subscription, multi-proxyIP fallback, optional NAT64 dialing, ad-block routing, `/health` & `/diagnostics` — no BPB source copied (`docs/WORKER_LICENSE_COMPLIANCE.md`); full deploy-flow wiring with Room schema v3.
- **Telegram Proxy Center storage layer:** `telegram_proxies` table + `TelegramProxyDao` + MTProto/Web endpoint models (UI shipped in v2.3.0).
- **Psiphon integration research:** embeddability of `ca.psiphon:psiphontunnel` v2.0.44 verified and architecture documented (`docs/PSIPHON_INTEGRATION.md`) — implementation honestly deferred (shipped in v2.3.0).

---

## [2.1.0] — 2026-12-26

### خلاصه فارسی (نسخه ۲.۱.۰)
نسخه **۲.۱.۰ سایبرماکس** بزرگ‌ترین ارتقای زیرساخت شبکه، هوشمندی اتصال، ورکر شخصی کلادفلر، تور و اسکنر چندعاملی آی‌پی تمیز است:
- **هوشمندی Aether Core v2.5.0 و حافظه اتصال هوشمند (Smart Connect Memory):** رفع ریشه‌ای خطاهای راه‌اندازی اتر در اندروید (مسیرهای پایدار پیکربندی/هویت با `$HOME`/`XDG_*` و `--config`/`--masque-config`/`--wg-config`، اصلاح پرچم‌های `--peer`/`--gool-peer`/`--wiw-outer`، و تأیید واقعی دست‌دهی SOCKS5)، افزودن رجیستری ۹ قابلیت تأییدشده (`MASQUE H3/H2`، `WARP`، `Gool NAT64`، `Gool Classic`، `MiM H3/H2`)، حالت‌های `Opener` (`auto`/`stun`/`quic-v2`/`off`)، موتور کشف و رتبه‌بندی خودکار پروتکل با تست واقعی ترافیک و حافظه هوشمند تفکیک‌شده بر اساس وای‌فای/داده همراه و اپراتور (Room DB v2).
- **ورکر تونل شخصی کلادفلر (VLESS-over-WS + TLS + DoH):** قالب اختصاصی و کاملاً تمیز ES Module با `cloudflare:sockets` برای جریان واقعی TCP و DoH برای DNS پورت ۵۳، اعتبارسنجی خودکار اسکریپت پیش از انتشار، نگهداری امن UUID در Android Keystore، پشتیبانی از چند ورکر شخصی، اتصال مستقیم از طریق موتور `PERSONAL_WORKER` (سینگ‌باکس + تکه‌تکه‌سازی TLS + آی‌پی لبه تمیز) و کارت میان‌بر اختصاصی روی صفحه خانه.
- **ارتقای شبکه تور (`tor-android 0.4.9.5`):** استخراج خودکار فایل‌های داخلی GeoIP برای انتخاب نرم کشور خروجی (`ExitNodes {CC}` با `StrictNodes 0`)، نمایش آی‌پی خروجی واقعی به همراه پرچم/کشور/اپراتور واقعی، نشان آمادگی SOCKS5 و دکمه **«تست سرویس‌های هوش مصنوعی از طریق تور»**.
- **اسکنر چندعاملی آی‌پی تمیز و مدیریت پراکسی‌های عمومی:** اسکنر جدید با سه حالت (`WARP UDP`، `CF Edge TLS` و `ترکیبی`) که علاوه بر هندشیک Noise، اتصال واقعی TCP، هندشیک TLS با SNI، `/cdn-cgi/trace` و سرعت دانلود (KB/s) را می‌سنجد و امکان اتصال مستقیم آی‌پی لبه تمیز به ورکر شخصی را فراهم می‌کند؛ به همراه تب **پراکسی‌های عمومی** با هشدار شفاف امنیتی، تأیید آی‌پی خروجی و دسترس‌پذیری هوش مصنوعی و حذف خودکار پراکسی‌های از کار افتاده.

### Added
- **Aether Core v2.5.0 Capability Registry & Automatic Protocol Discovery:** Source-audited 9-capability registry (`MASQUE H3 Auto/STUN`, `MASQUE H2 Fragment/Plain`, `WireGuard WARP`, `Gool NAT64`, `Gool Classic`, `MiM H2 Fragment`, `MiM H3`), UDP `--opener` selector (`auto`, `stun`, `quic-v2`, `off`), all 5 verified scan modes (`turbo`, `balanced`, `thorough`, `verified`, `ironclad`), and standalone **Discover & Rank Protocols** testing real traffic, DNS/DoH, latency, jitter, and throughput.
- **Network-Aware Smart Connect Memory (`Room` schema v2, `MIGRATION_1_2`):** Persists winning protocols per network environment (`WIFI`/`CELLULAR` + ASN/ISP fingerprint) locally without storing plaintext secrets. Warm connects try the remembered winner first, fall back to full discovery on failure with a 15-minute failure cooldown and 14-day staleness policy, and expose Home-screen **Remembered Winner** + **Rediscover** controls plus Settings toggles.
- **Personal Cloudflare Worker Tunnel System (`VpnEngineType.PERSONAL_WORKER`):**
  - Clean-room ES Module VLESS-over-WebSocket Worker using official `cloudflare:sockets` for real TCP streams and DoH for port-53 DNS (with honest disclosure that raw arbitrary UDP is unsupported by Cloudflare Workers).
  - Pre-deployment `WorkerScriptValidator`, Node.js automated test coverage (`test/personal-worker.test.mjs`), Keystore-encrypted per-worker UUID storage, multi-worker Room persistence (`personal_workers`), configurable WS path / Clean Edge IP / ProxyIP fallback / DoH upstream / TLS ClientHello fragmentation, and direct sing-box v1.14.11 tunnel execution verified with `sing-box check`.
  - Dedicated **Personal Cloudflare Worker** shortcut card and engine pill on the Home screen.
- **Tor `0.4.9.5` GeoIP Exit Preference & AI Diagnostics:** Automatic extraction of bundled `geoip`/`geoip6` resources for soft `ExitNodes {CC}` (`StrictNodes 0`), verified actual exit IP / ISO flag / country / ISP display, SOCKS5 readiness badge + one-tap `socks5h://` copy, explicit non-VPN proxy scope warning, and **Test AI Services via Tor**.
- **Multi-Factor Clean IP Scanner & Public Proxy Manager:**
  - Added `CloudflareEdgeTlsProber` (TCP + strict TLS SNI + `/cdn-cgi/trace` + 64 KB throughput) alongside `RealWarpHandshakeProber` with `WARP UDP`, `CF Edge TLS`, and `Combined` scan modes, quality badges (`Low Latency`, `Fast`, `Stable`, `CF-Edge-TLS`), and one-tap **Use for Worker** binding.
  - Added **Public Proxies** tab in Profiles with explicit untrusted-proxy security warning, bulk import (`socks5://`, `http://`, `host:port`, rejecting loopback), real exit IP + AI reachability verification, dead-proxy pruning, and direct sing-box connection.

### Repaired & Improved
- **Aether Core v2.5.0 Android Root-Cause Fixes:** Fixed missing `$HOME`/`XDG_*` env vars and explicit persistent `--config`/`--masque-config`/`--wg-config`/`--native-lib-dir` flags, corrected `--peer` vs `--gool-peer` vs `--wiw-outer` vs MiM peer semantics against upstream `aether/src/cli.rs`, and upgraded startup readiness from raw TCP port open to genuine SOCKS5 greeting handshake verification.
- **Unified Tunnel Lifecycle & Quality Verification:** Added `TunnelState.Disconnecting` state, unified `TunnelQualityVerifier` (SOCKS5 greeting → HTTPS trace → jitter sample → DoH JSON check → throughput benchmark), `ProtocolQualityScorer` prioritizing verified stability over raw latency, and verified download/upload KB/s display on Home.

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
