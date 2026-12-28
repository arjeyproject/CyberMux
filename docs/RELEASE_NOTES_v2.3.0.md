# CyberMux v2.3.0 — یادداشت انتشار

> Download guide in English at the bottom — راهنمای دانلود فارسی در ادامه

> **ارتقا:** نسخهٔ `v2.3.0` با `versionCode 20300–20303` ارتقای مستقیم و بدون حذف از `v2.2.0` (20200–20203) و `v2.1.0` (20100–20103) را پشتیبانی می‌کند. اگر بستهٔ موقت `2.4.0` (versionCode 20400) نصب کرده‌اید، ابتدا آن را حذف کنید.

---

## دانلود بر اساس معماری گوشی شما

> **پیشنهاد:** تقریباً همه گوشی‌های اندروید مدرن از **arm64-v8a** پشتیبانی می‌کنند؛ همین فایل را نصب کنید. اگر مطمئن نیستید، فایل **universal** روی هر گوشی‌ای کار می‌کند.

| فایل APK | معماری CPU | مناسب برای |
|---|---|---|
| `CyberMux-2.3.0-arm64-v8a-release.apk` | ARM ۶۴ بیتی | **همه گوشی‌های مدرن اندروید (انتخاب پیش‌فرض)** |
| `CyberMux-2.3.0-armeabi-v7a-release.apk` | ARM ۳۲ بیتی | گوشی‌های قدیمی‌تر با CPU ۳۲ بیتی |
| `CyberMux-2.3.0-x86_64-release.apk` | Intel / AMD ۶۴ بیتی | شبیه‌سازها (Emulator) و تبلت‌های x86 |
| `CyberMux-2.3.0-universal-release.apk` | همه معماری‌ها | وقتی از معماری گوشی خود مطمئن نیستید |

**امنیت و صحت فایل‌ها**

- هر ۴ فایل با مخزن امضای انتشار پروژه امضا شده‌اند و در پایپ‌لاین CI به‌صورت خودکار با `apksigner` (امضای V1/V2/V3) و `zipalign` راستی‌آزمایی می‌شوند؛ هیچ APK امضانشده‌ای منتشر نمی‌شود.
- جمع‌های SHA-256 هر فایل در `SHA256SUMS.txt` کنار فایل‌های همین ریلیز قرار دارد؛ پیش از نصب می‌توانید صحت فایل دانلودی را بررسی کنید.

**versionCode هر بسته** (ارتقای بدون حذف نسخه قبلی از v2.2.0 و v2.1.0 تضمین‌شده است):

| بسته | versionCode |
|---|---|
| universal | 20300 |
| armeabi-v7a | 20301 |
| arm64-v8a | 20302 |
| x86_64 | 20303 |

---

## تازه‌های نسخه ۲.۳.۰

### خلاصه فارسی

- **مرکز کامل پراکسی تلگرام (رابط کاربری + منطق):** در نسخه قبل فقط لایه ذخیره‌سازی آمده بود و با صداقت گفته شد UI در نسخه بعدی می‌آید — اکنون کامل شده است. چند لینک `tg://proxy` یا `https://t.me/proxy?server=…&port=…&secret=…` را بچسبانید تا با اعتبارسنجی کامل (فرمت، پورت و طول استاندارد secret با فرم‌های ۱۶/۱۷/۳۲/۳۳ بایتی شامل `dd`/`ee`) ذخیره شوند؛ هر خط نامعتبر با پیام مشخص رد می‌شود و هیچ چیز بی‌سروصدا دور ریخته نمی‌شود.
- **پروب واقعی دسترس‌پذیری (هرگز جعلی نیست):** برای MTProto یک اتصال TCP واقعی با اندازه‌گیری تأخیر انجام می‌شود؛ برای پراکسی‌های وب یک درخواست HTTP HEAD واقعی (وضعیت کمتر از ۵۰۰ = در دسترس). آدرس‌های loopback/شبکه خصوصی همیشه رد می‌شوند تا نشان «تأییدشده» گمراه‌کننده نباشد.
- **مدیریت کامل:** نشان علاقه‌مندی (با ستاره)، حذف خودکار پراکسی‌های مرده (علاقه‌مندی‌ها همیشه حفظ می‌شوند)، باز کردن مستقیم لینک در تلگرام، کپی لینک کانونی، و اشتراک‌گذاری. رازهای پراکسی فقط در دیتابیس محلی Room ذخیره می‌شوند و صفحه در برابر اسکرین‌شات محافظت می‌شود.
- **موتور واقعی Psiphon (psiphon-tunnel-core v2.0.44 رسمی):** کتابخانه رسمی Psiphon-Labs بدون تغییر و با تأیید SHA-256 جاسازی شده (همان مدل اعتماد بقیه موتورهای بومی). موتور `PSIPHON` به‌صورت SOCKS5 محلی راه‌اندازی می‌شود و از همان خط لوله `hev-socks5-tunnel` به تونل دستگاه وصل می‌شود؛ پیش از اعلام «متصل شد»، ترافیک واقعی و DNS از داخل تونل راستی‌آزمایی می‌شود.
- **سیاست صادقانه Sponsor ID:** کتابخانه پسیفون برای شروع به یک «شناسه حامی» نیاز دارد. سایبرماکس هیچ هویت جعلی‌ای ارسال نمی‌کند؛ تا وقتی شناسه خودتان را در صفحه پسیفون تنظیم نکنید، موتور با دلیل واضح غیرفعال نشان داده می‌شود («نیازمند Sponsor ID»).
- **انتخاب نرم منطقه خروجی:** Auto، US، NL، DE، GB، SG، CA، JP، TR و FR — اولویت نرم است و منطقه خروجی واقعی هرگز جعلی گزارش نمی‌شود.
- **۲۱ تست JVM جدید:** پارسر لینک تلگرام (۸)، پروبر TCP/WEB با `ServerSocket` و `MockWebServer` (۸) و سازنده پیکربندی پسیفون (۵) — همه بدون شبکه واقعی و قطعی.
- **شفافیت مجوزها:** کتابخانه پسیفون GPL-3.0 است (سازگار با AGPL-3.0 سایبرماکس) و در `THIRD_PARTY_NOTICES.md` ثبت شده است؛ سایبرماکس وابسته به Psiphon Inc. نیست.

### English Summary

- **Telegram Proxy Center — full UI + logic (promised in v2.2.0, delivered here):** paste one or more `tg://proxy` / `https://t.me/proxy?…` links; each line is validated (format, port, standard 16/17/32/33-byte secret forms incl. `dd`/`ee`) and invalid lines are rejected with explicit per-line reasons — nothing silently dropped. Entries live only in the on-device Room table.
- **Real reachability probes — never fabricated:** MTProto entries get a genuine TCP connect with measured latency; Web entries get a real HTTP HEAD request (any status below 500 = reachable). Loopback/private targets are always refused so the "Verified" badge cannot mislead.
- **Full management UX:** favorites pinning, dead-proxy pruning (favorites always kept), one-tap "Open in Telegram", canonical link copy & share, honest security warnings, and screenshot protection on the secrets screen.
- **Real Psiphon engine (official psiphon-tunnel-core v2.0.44):** the official Psiphon-Labs AAR is bundled unmodified and SHA-256-verified (same trust model as every other native engine). The `PSIPHON` engine starts as a local SOCKS5 proxy and rides the existing `hev-socks5-tunnel` pipeline; real traffic + DNS are verified through the tunnel before reporting Connected.
- **Honest Sponsor-ID policy:** tunnel-core requires a Sponsor ID. CyberMux never ships a fake sponsor identity — until you configure yours on the Psiphon screen, the engine is shown disabled-with-reason.
- **Soft egress region selector:** Auto, US, NL, DE, GB, SG, CA, JP, TR, FR — a soft preference; the actual region is never faked.
- **21 new deterministic JVM tests:** Telegram link parser (8), TCP/Web prober via `ServerSocket`/`MockWebServer` (8), Psiphon config builder (5).
- **License transparency:** the Psiphon library is GPL-3.0 (compatible with CyberMux's AGPL-3.0) and is recorded in `THIRD_PARTY_NOTICES.md`; CyberMux is not affiliated with Psiphon Inc.

---

## Useful Links / لینک‌های مفید

- راهنمای کامل فارسی: `docs/USER_GUIDE_FA.md`
- تاریخچه تغییرات کامل: `CHANGELOG.md`
- معماری ادغام Psiphon: `docs/PSIPHON_INTEGRATION.md`
- گزارش شفافیت: تحلیل انطباق مجوزها در `THIRD_PARTY_NOTICES.md` و `docs/WORKER_LICENSE_COMPLIANCE.md`
