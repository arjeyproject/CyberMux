# CyberMux v2.2.0 — یادداشت انتشار

> Download guide in English at the bottom — راهنمای دانلود فارسی در ادامه

> **⚠️ توجه مهم دربارهٔ دانلود:**
> بسته‌هایی که پیش‌تر با برچسب `v2.2.0` یا `v2.4.0` روی همین صفحه منتشر شده بودند، به‌دلیل خطای زمان‌بندی در فرایند انتشار، یا از کد نسخهٔ قبلی ساخته شده بودند یا برچسب اشتباه داشتند و با این انتشار رسمی جایگزین می‌شوند. **لطفاً فایل‌ها را مجدداً دانلود کنید** و صحت آن‌ها را با `SHA256SUMS.txt` بررسی کنید.
> اگر بسته‌ای با برچسب `CyberMux-2.4.0-*` نصب کرده‌اید، ابتدا آن را حذف و سپس این نسخه را نصب کنید؛ بستهٔ موقت `2.4.0` با `versionCode 20400` منتشر شده بود و باقی‌ماندن آن مانع ارتقای خودکار به نسخه‌های بعدی (مثل `2.3.0`) می‌شود.
> نسخهٔ رسمی `v2.2.0` با `versionCode 20200–20203` منتشر می‌شود و ارتقای مستقیم از `v2.1.0` بدون حذف نسخهٔ قبلی پشتیبانی می‌شود.

---

## دانلود بر اساس معماری گوشی شما

> **پیشنهاد:** تقریباً همه گوشی‌های اندروید مدرن (از حدود سال ۲۰۱۶ به بعد) از **arm64-v8a** پشتیبانی می‌کنند؛ همین فایل را نصب کنید. اگر مطمئن نیستید، فایل **universal** روی هر گوشی‌ای کار می‌کند (فقط کمی بزرگ‌تر است).

| فایل APK | معماری CPU | مناسب برای |
|---|---|---|
| `CyberMux-2.2.0-arm64-v8a-release.apk` | ARM ۶۴ بیتی | **همه گوشی‌های مدرن اندروید (انتخاب پیش‌فرض)** |
| `CyberMux-2.2.0-armeabi-v7a-release.apk` | ARM ۳۲ بیتی | گوشی‌های قدیمی‌تر با CPU ۳۲ بیتی |
| `CyberMux-2.2.0-x86_64-release.apk` | Intel / AMD ۶۴ بیتی | شبیه‌سازها (Emulator) و تبلت‌های x86 |
| `CyberMux-2.2.0-universal-release.apk` | همه معماری‌ها | وقتی از معماری گوشی خود مطمئن نیستید |

**چطور معماری گوشی‌ام را بفهمم؟**

- ساده‌ترین راه: فایل **universal** را نصب کنید — روی همه دستگاه‌ها اجرا می‌شود.
- یا با اپلیکیشنی مثل CPU-Z یا AIDA64 بخش **ABI** را ببینید: `arm64-v8a` یا `armeabi-v7a`.
- حداقل نسخه پشتیبانی‌شده: **اندروید ۱۰ (API 29)** و بالاتر.

**امنیت و صحت فایل‌ها**

- هر ۴ فایل با مخزن امضای انتشار پروژه امضا شده‌اند و در پایپ‌لاین CI به‌صورت خودکار با `apksigner` (امضای V1/V2/V3) و `zipalign` راستی‌آزمایی می‌شوند؛ هیچ APK امضانشده‌ای منتشر نمی‌شود.
- جمع‌های SHA-256 هر فایل در `SHA256SUMS.txt` کنار فایل‌های همین ریلیز قرار دارد؛ پیش از نصب می‌توانید صحت فایل دانلودی را بررسی کنید.

**versionCode هر بسته** (ارتقای بدون حذف نسخه قبلی از v2.1.0 تضمین‌شده است):

| بسته | versionCode |
|---|---|
| universal | 20200 |
| armeabi-v7a | 20201 |
| arm64-v8a | 20202 |
| x86_64 | 20203 |

---

## تازه‌های نسخه ۲.۲.۰

### خلاصه فارسی

- **جعبه‌ابزار تشخیص WARP / WireGuard (اولویت ۱):** بررسی وضعیت ثبت‌نام، پروب واقعی هندشیک `Noise_IKpsk2`، بررسی وضعیت `warp=` از `/cdn-cgi/trace` همراه آی‌پی خروجی و کولو، سلامت DoH و نتیجه تجمعی صادقانه (`HEALTHY` / `DEGRADED` / `BLOCKED` / `OFFLINE`). اگر کد سالم باشد ولی هندشیک رد شود، مشکل در محیط شبکه (مسدودسازی UDP) است و اکنون کاربر دقیقاً می‌بیند چه چیزی مسدود شده است.
- **اثبات درون‌پذیری با وکتورهای استاندارد:** تست‌های `WgInteropVectorsTest` شامل وکتورهای رسمی RFC 7693 (BLAKE2s)، RFC 8439 (ChaCha20-Poly1305) و RFC 7748 (X25519) به‌علاوه برابری بایت‌به‌بایت بسته initiation با یک پیاده‌سازی مرجع مستقل که فقط از `wireguard-go` نوشته شده است — ۹/۹ تست سبز.
- **ورکر شخصی با معماری BPB (بازنویسی تمیز):** قالب ES Module شامل VLESS + Trojan روی WebSocket، اشتراک احراز‌هویت‌شده `/sub/<uuid>`، زنجیره fallback چند `proxyIP`، شماره‌گیری اختیاری NAT64، مسدودسازی دامنه تبلیغاتی، و صفحات `/health` و `/diagnostics`. **بدون کپی حتی یک خط از BPB-Worker-Panel** — تحلیل انطباق GPL-3.0 در `docs/WORKER_LICENSE_COMPLIANCE.md` منتشر شده است.
- **سیم‌کشی کامل گزینه‌های BPB در جریان انتشار ورکر:** آی‌پی‌های لبه تمیز (حداکثر ۶)، پیشوند NAT64، مسدودسازی تبلیغات و کلید فعال‌سازی Trojan از رابط کاربری تا قالب اسکریپت و ذخیره‌سازی Room (مهاجرت v3) وصل شده‌اند؛ انتشار مجدد ورکر، تنظیمات کاربر را حفظ می‌کند.
- **لایه ذخیره‌سازی مرکز پراکسی تلگرام:** جدول `telegram_proxies` + DAO و مدل‌های اندپوینت MTProto/Web با ثبت نتیجه پروب، سنجاق علاقه‌مندی و حذف خودکار پراکسی مرده. رابط کاربری کامل این بخش در نسخه بعدی ارائه می‌شود.
- **مستند پژوهش Psiphon (`docs/PSIPHON_INTEGRATION.md`):** امکان جاسازی رسمی `ca.psiphon:psiphontunnel` AAR نسخه 2.0.44 (GPL-3.0) تأیید و معماری ادغام پیشنهادی مستند شد؛ خودِ ادغام با صداقت به نسخه بعد موکول شد — **هیچ کد موتور ساختگی (Placeholder) به برنامه اضافه نشده است**.
- **۷ تست JVM برای مدیر ورکر BPB:** وکتورهای NIST مربوط به SHA-224، اعتبارسنجی گزینه‌های انتشار (UUID، سقف ۸ proxyIP و ۶ clean IP، قالب پیشوند NAT64) و تشخیص دستکاری اسکریپت خروجی.

### English Summary

- **WARP/WireGuard diagnostics suite:** registration status, real `Noise_IKpsk2` handshake probe, `/cdn-cgi/trace` warp-state + exit IP/colo, DoH health, and an honest aggregate verdict (`HEALTHY` / `DEGRADED` / `BLOCKED` / `OFFLINE`) so environmental UDP blocking is now visible instead of silently blamed on the code.
- **Interop-grade test vectors:** RFC 7693 (BLAKE2s), RFC 8439 (ChaCha20-Poly1305), RFC 7748 (X25519), TAI64N structure/monotonicity, and byte-identical Noise_IKpsk2 initiation against an independent reference written strictly from `wireguard-go` — 9/9 green.
- **BPB-architecture-inspired Personal Edge Worker (clean-room):** VLESS + Trojan over WebSocket, authenticated `/sub/<uuid>` subscription, multi-proxyIP fallback chain, optional NAT64 dialing, ad-domain blocklist, `/health` & `/diagnostics` — no BPB source copied; GPL-3.0 compliance analysis in `docs/WORKER_LICENSE_COMPLIANCE.md`.
- **Full BPB deploy-flow wiring:** clean edge IPs, NAT64 prefix, ad-block routing and the Trojan toggle are wired from the UI through template rendering and Room schema v3 persistence; redeploys preserve user configuration.
- **Telegram Proxy Center storage layer:** `telegram_proxies` table + DAO + MTProto/Web endpoint models with probe results, favorites and dead-proxy pruning. Full UI ships in the next release.
- **Psiphon integration research:** official `ca.psiphon:psiphontunnel` AAR v2.0.44 (GPL-3.0) embeddability verified with a concrete integration architecture; integration itself honestly deferred — no placeholder engine code.
- **7 JVM tests for the BPB worker manager:** SHA-224 NIST vectors, deploy-option validation and generated-script tamper detection.

---

## Useful Links / لینک‌های مفید

- راهنمای کامل فارسی: `docs/USER_GUIDE_FA.md`
- تاریخچه تغییرات کامل: `CHANGELOG.md`
- گزارش شفافیت: تحلیل انطباق مجوزها در `docs/WORKER_LICENSE_COMPLIANCE.md` و `THIRD_PARTY_NOTICES.md`
