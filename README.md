# MuxVpn — Professional Multi-Protocol Android VPN Platform

**Make Internet Access Simple for Everyone.**

> **Brand Update (`v2.5.0`):** User-facing application branding is **MuxVpn** (formerly CyberMux).  
> **Upgrade Continuity:** Package IDs (`com.cybermux.vpn` for Google Play, `com.cybermux.vpn.direct` for Direct APK), production signing identity, Room database, DataStore preferences, and Android Keystore vault are preserved seamlessly.

- Official YouTube: [youtube.com/@CyberMux](https://youtube.com/@CyberMux) (`@CyberMux`)
- Official Telegram: [t.me/Cyber_Mux](https://t.me/Cyber_Mux) (`@Cyber_Mux`)
- Privacy Policy: [docs/PRIVACY_POLICY.md](docs/PRIVACY_POLICY.md)
- Persian User Manual: [راهنمای کامل فارسی (docs/USER_GUIDE_FA.md)](docs/USER_GUIDE_FA.md)
- Google Play Readiness Kit: [docs/play-store/PLAY_READINESS_AUDIT.md](docs/play-store/PLAY_READINESS_AUDIT.md)

**MuxVpn v2.6.0** is a native Kotlin + Jetpack Compose (Material Design 3) Android VPN and proxy application built for clean, honest, one-tap connectivity. It features an expandable registry-backed Home screen with **Multi-Hop Engine Chaining (`EngineChainManager`)**, independent dual-stack IPv4/IPv6 public IP display, native `sing-box v1.14.11` WireGuard + **WARP Pro (AmneziaWG)** + **Smart WireGuard `Noise_IKpsk2` Endpoint Scanner** + categorized IPv4/IPv6 Clean IP scanning, hardened **Psiphon Tunnel Core `v2.0.44`** (zero manual Sponsor ID entry, build-time partner bundle support), ControlPort-rebuilt **Tor `0.4.9.5`**, full REST dashboard **Personal Cloudflare Workers** (VLESS/Trojan-WS + ZXing QR modal + vars/secrets/domains/routes/tail), and an **Automatic-Discovery-Only Telegram Proxy Center** — all in **English (LTR)** and **Persian / فارسی (RTL)** with **Black + Cyber Orange** (Dark) and **White + Bubblegum Green** (Light) themes.

---

## معرفی کوتاه و شروع سریع (فارسی)

**MuxVpn (نسخه ۲.۶.۰ — نام قبلی: CyberMux)** یک اپلیکیشن سبک، پایدار، متن‌باز و چندپروتکلی VPN برای اندروید ۱۰ به بالا است که بدون تغییر در شناسه بسته و بدون نیاز به حذف نسخه قبلی روی گوشی شما ارتقا می‌یابد.

### شروع سریع در ۴ گام:
1. فایل APK متناسب با پردازنده گوشی خود (پیشنهادی: `MuxVpn-2.6.0-direct-arm64-v8a-release.apk`) را از بخش [Releases](https://github.com/arjeyproject/CyberMux/releases/latest) دانلود و نصب کنید.
2. در صفحه **خانه**، بین **حالت VPN** (مسیریابی کل دستگاه) یا **حالت فقط پراکسی (Proxy-only)** انتخاب کنید و روی دکمه بزرگ **اتصال** بزنید.
3. بلافاصله زیر دکمه اتصال، آی‌پی واقعی **IPv4 و IPv6**، پرچم کشور و تغییر آی‌پی به‌صورت خودکار به‌روزرسانی می‌شوند.
4. از نوار تک‌ردیفه بالا می‌توانید با یک لمس به **پروفایل‌ها** (لینک اشتراک، چندلینکی، `.ovpn`، `.conf`، QR)، **آی‌پی تمیز (IPv4/IPv6)**، **ورکر کلادفلر** و **اسکن خودکار پراکسی تلگرام** دسترسی داشته باشید.

📖 راهنمای کامل فارسی: **[docs/USER_GUIDE_FA.md](docs/USER_GUIDE_FA.md)**

---

## Verified Connection Engines (`v2.6.0`)

| Engine | Upstream & Version | License | Verified Capabilities (`v2.6.0`) |
| :--- | :--- | :--- | :--- |
| **Smart Auto (`AUTO_BEST`)** | MuxVpn Discovery & Memory Orchestrator | GNU AGPLv3 | Network-aware Room memory per Wi-Fi/Cellular + ISP; warm-connects directly, auto-rediscovers on failure with stability-first ranking |
| **Multi-Hop Engine Chaining** | `EngineChainManager` (Single `VpnService`) | GNU AGPLv3 | Verified two-hop chains (`WARP → Tor`, `Aether → Tor`, `Worker → Tor`, `WARP → Worker/sing-box`, `sing-box → Tor`, plus Psiphon chains when provisioned) with disjoint loopback ports, rollback, and reverse teardown |
| **Cloudflare WARP & WireGuard** | Native `sing-box v1.14.11` WG + Pure-Kotlin `DirectWarpDataPlane` | GPLv3 / MIT | Official WARP enrollment, primary native sing-box WG (both VPN & Proxy-only modes), **WARP Pro AmneziaWG** (`Jc`/`Jmin`/`Jmax`), **Smart WireGuard `Noise_IKpsk2` Endpoint Scanner** (IPv4/IPv6 verified-only endpoint substitution), custom `.conf` import & WARP `.conf` export |
| **Aether Core** | `CluvexStudio/Aether` `v2.5.0` (`libaether.so`, SHA-256 verified) | GNU AGPLv3 | MASQUE HTTP/3, MASQUE HTTP/2 + TLS ClientHello `--fragment`, WARP WG, Gool NAT64, MiM H3/H2, `--opener` (`auto`/`stun`/`quic-v2`/`off`) |
| **sing-box** | `SagerNet/sing-box` `v1.14.11` (`libsingbox.so`, SHA-256 verified) | GPLv3 | VLESS (Reality/Vision/WS/gRPC/HTTPUpgrade), VMess, Trojan, Shadowsocks, Hysteria2, TUIC v5, SOCKS5, HTTP/HTTPS, WireGuard `.conf`, inline OpenVPN `.ovpn`, HTTPS subscription URLs, multi-link/Base64 batch import, Auto Fastest probe |
| **Psiphon Tunnel Core** | `ca.psiphon:psiphontunnel:2.0.44` (SHA-256 verified AAR) | GPL-3.0 | Native embedded runner with `ClientVersion`, `DataRootDirectory`, `setVpnMode(true)`, MapDNS TUN, `bindToDevice(fd)`, full partner JSON preservation, zero end-user Sponsor ID text inputs (`MUXVPN_PSIPHON_CONFIG_B64` build-time injection; honestly `BLOCKED BY PROVIDER` until Psiphon Forge provisioning) |
| **Tor Network** | `info.guardianproject:tor-android:0.4.9.5` + pinned GeoIP | BSD-3-Clause | C Tor retained over Arti (`docs/TOR_ARCHITECTURE_AND_ARTI_EVALUATION.md`), `TorControlClient` (`network-liveness`, `circuit-status`, `NEWNYM`, graceful `SHUTDOWN`), MapDNS zero-leak TUN, protocol-verified upstream `Socks5Proxy`/`HTTPSProxy` with explicit enable/fallback toggles, `TorExitVerificationStatus` |
| **Personal Cloudflare Worker** | MuxVpn Clean-Room ES Module + `sing-box v1.14.11` | GNU AGPLv3 | Scoped API token only (Basic & Advanced least-privilege profiles, Keystore-encrypted), BPB-inspired VLESS-WS + Trojan-WS + DoH template, full Worker REST dashboard (vars, secret names, custom domains, zone routes, Tail, `/diagnostics`, WS `101` probe), on-device ZXing QR modal, 1-tap sing-box import (honest TCP+DoH scope, no raw UDP) |
| **TUN-to-SOCKS5 Bridge** | `heiher/hev-socks5-tunnel` `v2.21.0` (`hev-socks5-tunnel.aar`) | MIT | Bridges Android `VpnService` TUN fd to loopback SOCKS5 engines with MapDNS and live throughput stats |

---

## Dual Distribution Channels

| Channel | Package ID | Artifact | Update Mechanism |
| :--- | :--- | :--- | :--- |
| **Google Play Edition** | `com.cybermux.vpn` | Signed Play AAB (`-PcybermuxChannel=play`, dedicated Play Upload Key) | Google Play Core In-App Updates only (zero GitHub updater code compiled) |
| **Direct APK Edition** | `com.cybermux.vpn.direct` | Signed ABI-split APKs (`-PcybermuxChannel=direct`, Direct Release Key) | Verified official GitHub Releases (SHA-256 + pinned cert check; no `REQUEST_INSTALL_PACKAGES`) |

---

## Building Locally

```bash
# 1. Fetch & SHA-256 verify all pinned native VPN engines
./scripts/fetch-native-engines.sh

# 2. Run unit tests & lint across both channels
./gradlew test testDebugUnitTest lintDebug -PcybermuxChannel=play
./gradlew :app:testDebugUnitTest -PcybermuxChannel=direct
npm --prefix backend/cloudflare-workers test

# 3. Build Google Play AAB or Direct APKs
./gradlew bundleRelease -PcybermuxChannel=play
./gradlew assembleRelease -PcybermuxChannel=direct
```

---

## Documentation
- [Changelog](CHANGELOG.md)
- [Release Notes v2.6.0](docs/RELEASE_NOTES_v2.6.0.md)
- [Engineering Progress Report](docs/ANTIGRAVITY_PROGRESS.md)
- [Tor Architecture & Arti Evaluation](docs/TOR_ARCHITECTURE_AND_ARTI_EVALUATION.md)
- [Psiphon Integration Details](docs/PSIPHON_INTEGRATION.md)
- [Privacy Policy](docs/PRIVACY_POLICY.md)
- [Google Play Readiness & Store Listing](docs/play-store/PLAY_READINESS_AUDIT.md)
- [Dual Distribution & Signing Architecture](docs/DUAL_DISTRIBUTION_AND_SIGNING.md)
- [Worker Licensing & Compliance](docs/WORKER_LICENSE_COMPLIANCE.md)
- [Persian User Guide / راهنمای فارسی کاربران](docs/USER_GUIDE_FA.md)
- [Third-Party Open-Source Notices](THIRD_PARTY_NOTICES.md)

## License
Distributed under the **GNU Affero General Public License v3.0 (AGPL-3.0)**. See [LICENSE](LICENSE).
