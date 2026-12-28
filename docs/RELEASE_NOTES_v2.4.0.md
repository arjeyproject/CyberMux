# CyberMux v2.4.0 — یادداشت انتشار

> Download guide in English at the bottom — راهنمای دانلود فارسی در ادامه

> **ارتقا:** نسخهٔ `v2.4.0` با `versionCode 20400–20403` ارتقای مستقیم و بدون حذف از `v2.3.0` (20300–20303)، `v2.2.0` (20200–20203) و `v2.1.0` (20100–20103) را پشتیبانی می‌کند. اگر بستهٔ موقت و نادرست `2.4.0` منتشرشدهٔ ۲۰۲۶-۱۲-۲۷ (versionCode 20400 با کدِ نسخهٔ قدیمی) را نصب کرده‌اید، برای اطمینان ابتدا آن را حذف و این نسخهٔ رسمی را نصب کنید.

---

## دانلود بر اساس معماری گوشی شما

> **پیشنهاد:** تقریباً همه گوشی‌های اندروید مدرن از **arm64-v8a** پشتیبانی می‌کنند؛ همین فایل را نصب کنید. اگر مطمئن نیستید، فایل **universal** روی هر گوشی‌ای کار می‌کند.

| فایل APK | معماری CPU | مناسب برای |
|---|---|---|
| `CyberMux-2.4.0-direct-arm64-v8a-release.apk` | ARM ۶۴ بیتی | **همه گوشی‌های مدرن اندروید (انتخاب پیش‌فرض)** |
| `CyberMux-2.4.0-direct-armeabi-v7a-release.apk` | ARM ۳۲ بیتی | گوشی‌های قدیمی‌تر با CPU ۳۲ بیتی |
| `CyberMux-2.4.0-direct-x86_64-release.apk` | Intel / AMD ۶۴ بیتی | شبیه‌سازها (Emulator) و تبلت‌های x86 |
| `CyberMux-2.4.0-direct-universal-release.apk` | همه معماری‌ها | وقتی از معماری گوشی خود مطمئن نیستید |

**امنیت و صحت فایل‌ها**

- هر ۴ فایل با مخزن امضای انتشار پروژه امضا شده‌اند و در پایپ‌لاین CI به‌صورت خودکار با `apksigner` (امضای V1/V2/V3) و `zipalign` راستی‌آزمایی می‌شوند؛ هیچ APK امضانشده‌ای منتشر نمی‌شود.
- جمع‌های SHA-256 هر فایل در `SHA256SUMS.txt` کنار فایل‌های همین ریلیز قرار دارد؛ پیش از نصب می‌توانید صحت فایل دانلودی را بررسی کنید.
- نصب به **اندروید ۱۰ (API 29) یا بالاتر** نیاز دارد.
- کانال Direct (`com.cybermux.vpn.direct`) مستقل از نسخهٔ Google Play (`com.cybermux.vpn`) است؛ داده‌ها بین دو کانال منتقل نمی‌شوند — پیش از جابه‌جایی کانال از پروفایل‌ها پشتیبان بگیرید.

**versionCode هر بسته** (ارتقای بدون حذف نسخهٔ قبلی از v2.3.0، v2.2.0 و v2.1.0 تضمین‌شده است):

| بسته | versionCode |
|---|---|
| universal | 20400 |
| armeabi-v7a | 20401 |
| arm64-v8a | 20402 |
| x86_64 | 20403 |

---

## تازه‌های نسخه ۲.۴.۰

### خلاصه فارسی

- **بازطراحی کامل صفحه خانه:** نوار بالا با دکمه کشو، لوگو و دو دکمه دایره‌ای پروفایل و تنظیمات؛ گوی اتصال مرکزی با انیمیشن وضعیت؛ نمایشگر یکپارچه آمار زنده (پینگ، دانلود، آپلود، سرعت لینک واقعی شبکه)؛ ردیف دکمه‌های عملیات سریع (تست، توقف، اسکن جدید)؛ انتخابگر حالت **VPN / فقط پراکسی (Proxy Only)**؛ انتخابگر فشرده موتورها (**Aether | Psiphon | Tor** به همراه Smart Auto، WARP، Worker و sing-box) با کنترل‌های سریع؛ کارت پیکربندی انتخاب‌شده با قفل هنگام اتصال؛ و پنل فشرده گزارش فعالیت زنده با برچسب زمان و سانسور خودکار اسرار.
- **حالت Proxy Only (پراکسی محلی SOCKS5):** اجرای موتورها به‌صورت پراکسی محلی `127.0.0.1` بدون ایجاد رابط TUN سراسری و بدون درخواست مجوز VPN سیستم، همراه با توضیح شفاف محدوده پراکسی.
- **یکپارچه‌سازی عمیق‌تر Psiphon، تشخیص WARP و مرکز پراکسی تلگرام:** نمایش آی‌پی و کشور و اپراتور خروجی تأییدشده Psiphon و مشارکت در Smart Connect هنگام تنظیم Sponsor ID؛ اتصال ابزار تشخیص زنده WARP/WireGuard به صفحه تنظیمات WARP؛ افزودن تب‌های فیلتر MTProto/Web، نشان «بهترین» و زمان آخرین تست به مرکز پراکسی تلگرام؛ و افزودن دسترسی مستقیم Psiphon و مرکز پراکسی تلگرام در تنظیمات.
- **بررسی خودکار به‌روزرسانی رسمی (سازگار با قوانین Google Play):** بررسی آخرین نسخه رسمی گیت‌هاب با مقایسه نسخه‌های معنایی (SemVer)، تطبیق خودکار ABI دستگاه (`arm64-v8a`، `armeabi-v7a`، `x86_64`، `universal`)، نمایش یادداشت انتشار، حجم APK، هش SHA-256 و گواهی نصب‌شده، دکمه «بعداً یادآوری کن» (۲۴ ساعت) و باز کردن مستقیم لینک رسمی گیت‌هاب در مرورگر بدون درخواست مجوز `REQUEST_INSTALL_PACKAGES`.

### English Summary

- **Redesigned Home Dashboard (`feature:home`):** Clean hierarchy with compact top header (drawer + brand + circular Profiles/Settings buttons), centered `AnimatedConnectOrb`, unified 4-metric Network Statistics card (Ping, Download, Upload, real `NetworkCapabilities` Link Speed with honest `N/A` fallback), 3-button action bar (`Test`, `Stop`, `New Scan`), `VPN` vs `Proxy Only` segmented selector, primary `Aether | Psiphon | Tor` + secondary engine selector with inline quick options, Selected Configuration card with lock indicator while connected, and real-time timestamped & redacted Connection Activity log panel.
- **Proxy Only Mode (`ConnectionMode.PROXY_ONLY`):** Runs local SOCKS5 engines without establishing a device-wide Android TUN interface or triggering `VpnService.prepare()`, while honestly rejecting TUN-only WireGuard mode.
- **WARP & WireGuard Live Diagnostics UI:** Wired `WarpDiagnosticsRunner` directly into `WarpWireGuardScreen` with real Noise handshake, `/cdn-cgi/trace`, and DoH latency checks.
- **Psiphon & Telegram Proxy Center Polish:** Verified Psiphon exit IP/country/ISP resolution and Smart Connect participation (when Sponsor ID is configured); MTProto/Web filter tabs, Best Available badge, last-tested timestamp, and VPN coexistence note in Telegram Proxy Center; Settings entries for Psiphon and Telegram Proxy Center.
- **Play-Compliant Automatic Update Checker (`AppUpdateChecker` + `AppUpdateDialog`):** Checks official GitHub Releases on launch and on demand, compares SemVer, matches device CPU ABI, shows release notes/size/SHA-256/local cert fingerprint, supports 24-hour "Remind Me Later" snooze, and opens the verified HTTPS release URL in the browser without `REQUEST_INSTALL_PACKAGES`.

---

## Useful Links / لینک‌های مفید

- تاریخچه تغییرات کامل / Full changelog: `CHANGELOG.md`
- مستندات توزیع دوگانه و امضا / Dual distribution & signing: `docs/DUAL_DISTRIBUTION_AND_SIGNING.md`
- راهنمای کاربر فارسی: `docs/USER_GUIDE_FA.md`
