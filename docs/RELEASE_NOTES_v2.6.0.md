# MuxVpn v2.6.0 — Official Release Notes (Direct APK Edition)

> **Seamless In-Place Upgrade:** Existing Direct APK users (`com.cybermux.vpn.direct` `v2.5.0` or earlier) upgrade **in-place with zero data loss** — package ID, production Direct signing certificate, Room database (non-destructive `MIGRATION_4_5`), DataStore preferences, and Android Keystore vault are 100% preserved.

---

## Highlights (English)

### 1. Centralized `EngineRegistry` & Verified Multi-Hop Engine Chaining
- **Truthful 6-Stage Engine Registry (`EngineRegistry`):** Every engine card now reports real native-library presence and lifecycle stage (`SOURCE_INCLUDED` → `NATIVE_LIB_LOADED` → `ENGINE_INITIALIZED` → `CONFIG_VALID` → `TUNNEL_CONNECTED` → `TRAFFIC_VERIFIED`) rather than guessing readiness.
- **Multi-Hop Engine Chaining (`EngineChainManager`):** Supports verified two-hop chains under **one** coordinated Android `VpnService` owner (`WARP → Tor`, `Aether → Tor`, `Personal Worker → Tor`, `WARP → Worker`, `WARP → sing-box`, `Aether → Worker/sing-box`, `sing-box → Tor`, plus Psiphon chains when partner-provisioned), enforcing disjoint loopback ports, ordered startup, partial-failure rollback, and reverse teardown (`Hop 2 → Hop 1`). Protocol-incompatible combinations (`Psiphon → WARP`, `Psiphon → Psiphon`, `Tor → WARP`, `Tor → Tor`, `Worker → WARP`, `* → Aether`) are explicitly blocked.
- **Redesigned Home Expandable Engine List:** Clean vertical engine list powered by `EngineRegistry` with inline Expand/Collapse per-engine settings and Multi-Hop Chain Mode directly on Home.

### 2. Psiphon (`v2.0.44`) & Tor (`0.4.9.5`) Native Rebuilds
- **Psiphon Root-Cause Repairs & Zero-Manual-Entry Architecture:**
  - Fixed 6 upstream `psiphon-tunnel-core` bugs (`ClientVersion` integer format, `DataRootDirectory`, full partner JSON preservation including `RemoteServerListURLs` and signature keys, `setVpnMode(true)`, TCP-only `hev-socks5-tunnel` MapDNS, and full HostService + `onResume` callbacks).
  - Removed all manual Sponsor ID / PropagationChannelId text inputs from the end-user UI (`PsiphonScreen`). Supports build-time partner bundles (`MUXVPN_PSIPHON_CONFIG_B64`) and Keystore-encrypted advanced JSON import; honestly reports `BLOCKED BY PROVIDER` until official Psiphon Forge partner provisioning is added.
- **Tor `0.4.9.5` ControlPort Reconstruction:**
  - Retained **C Tor `0.4.9.5`** over Arti after auditing Arti's unstable Android Rust JNI API (`docs/TOR_ARCHITECTURE_AND_ARTI_EVALUATION.md`).
  - Added real **`TorControlClient`** (`AUTHENTICATE`, `GETINFO network-liveness`, `GETINFO circuit-status`, `SIGNAL NEWNYM`, graceful `SIGNAL SHUTDOWN`), protocol-level RFC 1928 SOCKS5 / HTTP `CONNECT` upstream proxy testing, explicit Enable Upstream & Fallback to Direct switches, and `TorExitVerificationStatus` badges (`VERIFIED_MATCH`, `VERIFIED_DIFFERENT`, `VERIFIED_ANY`, `FAILED`).

### 3. Smart WireGuard Endpoint Scanner, Clean IP Categories & Automatic Telegram Proxy Discovery
- **Smart WireGuard Endpoint Scanner (`WireGuardEndpointScanner`):** Tests imported WireGuard `.conf` endpoints (including IPv4/IPv6 DNS A/AAAA records and optional user-authorized alternates) via genuine cryptographic **`Noise_IKpsk2`** handshakes (preserving private keys, PSK, and reserved bytes) and refuses to substitute unverified endpoints.
- **Separated Clean IP Scanner Categories & 6-Stage Verification:** Strictly separates `Clean IP Candidates`, `WARP-Compatible Endpoints`, `WireGuard Server Endpoints`, `Proxy Endpoints`, and `Telegram Proxy Servers` with explicit verification stages (`DISCOVERED` → `AUTHENTICATED` → `TRAFFIC_VERIFIED`).
- **Automatic Telegram Proxy Discovery Only:** Removed all manual proxy host/port/secret entry forms from the normal UI. Minimal one-tap workflow (`START SCAN → AUTOMATIC DISCOVERY → LIVE VERIFICATION [including SOCKS5 Telegram DC2 CONNECT] → VERIFIED LIST ONLY → CONNECT TO TELEGRAM`) with latency, verified country lookup, automatic pruning of dead/untested proxies, and a clear third-party privacy warning.

### 4. Personal Cloudflare Worker Full Dashboard & Local ZXing QR Generator
- **Full Worker REST Dashboard:** View/manage plain-text environment variables, encrypted secret names (PUT/DELETE — values never exposed), attached custom domains, zone routes, Workers Tail sessions, `/diagnostics`, and live TLS + WebSocket `101 Switching Protocols` probes.
- **On-Device ZXing VLESS/Trojan QR Code Modal & 1-Tap sing-box Import:** Generate scannable QR codes locally on-device (credentials never leave the phone), copy URIs, rotate keys & redeploy, and import directly into sing-box in one tap. Fixed Trojan-WS client switching (`useTrojanClient`).
- **Hardened Secret Redaction:** Fixed `SecretRedactor` to mask quoted JSON secret keys (`"SponsorId"`, `"PropagationChannelId"`, `"password"`, `"token"`, `"secret"`).

---

## خلاصه فارسی (نسخه ۲.۶.۰ — MuxVpn)

نسخه **۲.۶.۰ MuxVpn** به‌صورت مستقیم و بدون حذف داده‌ها روی نسخه ۲.۵.۰ (`com.cybermux.vpn.direct`) ارتقا می‌یابد و ارتقاهای زیرساختی عمده زیر را ارائه می‌دهد:
- **رجیستری مرکزی موتورها (`EngineRegistry`) و زنجیره‌سازی چندپرشی (`EngineChainManager`):** نمایش واقعی وضعیت ۶ مرحله‌ای موتورها در لیست تمیز و بازشونده صفحه خانه، همراه با پشتیبانی واقعی از زنجیره‌سازی ایمن دو موتور روی یک سرویس VPN (مانند `WARP → Tor`، `Aether → Tor` و `Worker → Tor`) و جلوگیری خودکار از ترکیب‌های ناسازگار.
- **بازسازی ریشه‌ای Psiphon (`v2.0.44`) و Tor (`0.4.9.5`):** رفع ۶ باگ هسته سایفون (از جمله `ClientVersion`، `DataRootDirectory`، MapDNS و `setVpnMode`) و حذف کامل فیلدهای دستی Sponsor ID برای کاربران عادی؛ و در تور افزودن `TorControlClient` واقعی (`network-liveness`، وضعیت مدارها، `NEWNYM` و خاموشی ایمن `SHUTDOWN`)، کلیدهای فعال‌سازی/بازگشت پروکسی بالادستی و برچسب دقیق تطابق کشور خروجی.
- **اسکنر هوشمند WireGuard و دسته‌بندی شفاف آی‌پی تمیز:** تست واقعی هندشیک رمزنگاری‌شده `Noise_IKpsk2` (IPv4 و IPv6) برای کانفیگ‌های واردشده WireGuard همراه با جایگزینی امن فقط برای اندپوینت‌های تأییدشده، و جداسازی کامل دسته‌های Clean IP، WARP، WireGuard و پروکسی‌ها.
- **داشبورد کامل ورکر شخصی کلادفلر + ساخت QR کد آفلاین:** مدیریت متغیرها، نام کلیدهای محرمانه (Secrets)، دامنه‌های اختصاصی، مسیرهای Zone، نشست Tail، تست WebSocket `101`، تولید محلی QR کد VLESS/Trojan با ZXing و افزودن تک‌لمسی به sing-box.
- **پراکسی تلگرام کاملاً خودکار (بدون ورود دستی):** حذف فرم‌های پیچیده ورود دستی و نمایش **فقط پراکسی‌های زنده و تأییدشده** (MTProto + تست اتصال SOCKS5 به دیتاسنتر تلگرام) همراه با پینگ، کشور واقعی و اتصال مستقیم به تلگرام.

---

## Installation & Upgrade Instructions (Direct APK)

| APK File | Target Devices | Package ID | Version Code |
| :--- | :--- | :--- | :---: |
| **`MuxVpn-2.6.0-direct-arm64-v8a-release.apk`** *(Recommended)* | Modern 64-bit Android phones (Android 10+ / API 29+) | `com.cybermux.vpn.direct` | `20602` |
| `MuxVpn-2.6.0-direct-armeabi-v7a-release.apk` | Older 32-bit ARM devices | `com.cybermux.vpn.direct` | `20601` |
| `MuxVpn-2.6.0-direct-x86_64-release.apk` | 64-bit x86 tablets & Android emulators | `com.cybermux.vpn.direct` | `20603` |
| `MuxVpn-2.6.0-direct-universal-release.apk` | Universal multi-ABI fallback (largest file) | `com.cybermux.vpn.direct` | `20600` |

1. Verify the downloaded APK SHA-256 digest against **`SHA256SUMS.txt`**.
2. Install directly over any previous MuxVpn / CyberMux Direct (`v2.5.0` or earlier `com.cybermux.vpn.direct`) build — no uninstall required (`MIGRATION_4_5` upgrades Room cleanly).
3. **Channel Separation Note:** Google Play (`com.cybermux.vpn`) and Direct APK (`com.cybermux.vpn.direct`) use separate package IDs and separate signing identities. Back up profiles before switching channels.

---

## Honest Verification & Known Limitations
- **Automated Verification Passed:** `120 / 120` JVM/Android JUnit tests (including real cryptographic `Noise_IKpsk2` loopback WireGuard responder, loopback Tor ControlPort & SOCKS5/HTTP upstream tests, MockWebServer Cloudflare dashboard tests, and loopback SOCKS5 Telegram DC2 tests) + `16 / 16` Node.js Cloudflare Worker tests (`136 / 136` total), Android Lint across all 14 modules, static security/manifest/SHA-256 audit, `aapt2` badging, `zipalign`, and `apksigner` V1/V2/V3 verification.
- **Physical Device Testing:** Real-handset Android `VpnService` TUN routing, carrier-specific DPI behavior, and mobile Wi-Fi ↔ cellular handoffs should be validated on a physical Android 10–15 device.
- **Psiphon Partner Provisioning (`BLOCKED BY PROVIDER`):** One-tap Psiphon activation for ordinary users requires official Psiphon Forge partner credentials (`https://forge.psiphon.ca/en/contact`) injected at build time via `MUXVPN_PSIPHON_CONFIG_B64`; MuxVpn never fabricates Sponsor IDs.
- **Cloudflare Workers Platform Limits:** Standard Cloudflare Workers tunnel TCP via `cloudflare:sockets` and port-53 DNS via DoH (subject to Cloudflare's Free tier daily 100,000 request quota); raw arbitrary UDP datagrams remain unsupported by the Cloudflare Workers platform.
