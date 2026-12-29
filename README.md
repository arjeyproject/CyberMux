# MuxVpn — Professional Multi-Protocol Android VPN Platform

**Make Internet Access Simple for Everyone.**

> **Brand Update (`v2.5.0`):** User-facing application branding is **MuxVpn** (formerly CyberMux).  
> **Upgrade Continuity:** Package IDs (`com.cybermux.vpn` for Google Play, `com.cybermux.vpn.direct` for Direct APK), production signing identity, Room database, DataStore preferences, and Android Keystore vault are preserved seamlessly.

- Official YouTube: [youtube.com/@CyberMux](https://youtube.com/@CyberMux) (`@CyberMux`)
- Official Telegram: [t.me/Cyber_Mux](https://t.me/Cyber_Mux) (`@Cyber_Mux`)
- Privacy Policy: [docs/PRIVACY_POLICY.md](docs/PRIVACY_POLICY.md)
- Persian User Manual: [راهنمای کامل فارسی (docs/USER_GUIDE_FA.md)](docs/USER_GUIDE_FA.md)
- Google Play Readiness Kit: [docs/play-store/PLAY_READINESS_AUDIT.md](docs/play-store/PLAY_READINESS_AUDIT.md)

**MuxVpn v2.5.0** is a native Kotlin + Jetpack Compose (Material Design 3) Android VPN and proxy application built for clean, honest, one-tap connectivity. It features a redesigned single-row navigation Home screen, independent dual-stack IPv4/IPv6 public IP display, native `sing-box v1.14.11` WireGuard + **WARP Pro (AmneziaWG)** + IPv6 WARP scanning, reimplemented **Psiphon Tunnel Core `v2.0.44`** (CDN fronting + `psiphon_config.json`), repaired **Tor `0.4.9.5`** (upstream proxy + verified exit IP/country), clean-room BPB-inspired **Personal Cloudflare Workers** (VLESS/Trojan-WS + 24h quota), and a rebuilt 4-protocol **Telegram Proxy Center** — all in **English (LTR)** and **Persian / فارسی (RTL)** with **Black + Cyber Orange** (Dark) and **White + Bubblegum Green** (Light) themes.

---

## معرفی کوتاه و شروع سریع (فارسی)

**MuxVpn (نسخه ۲.۵.۰ — نام قبلی: CyberMux)** یک اپلیکیشن سبک، پایدار، متن‌باز و چندپروتکلی VPN برای اندروید ۱۰ به بالا است که بدون تغییر در شناسه بسته و بدون نیاز به حذف نسخه قبلی روی گوشی شما ارتقا می‌یابد.

### شروع سریع در ۴ گام:
1. فایل APK متناسب با پردازنده گوشی خود (پیشنهادی: `MuxVpn-2.5.0-direct-arm64-v8a-release.apk`) را از بخش [Releases](https://github.com/arjeyproject/CyberMux/releases/latest) دانلود و نصب کنید.
2. در صفحه **خانه**، بین **حالت VPN** (مسیریابی کل دستگاه) یا **حالت فقط پراکسی (Proxy-only)** انتخاب کنید و روی دکمه بزرگ **اتصال** بزنید.
3. بلافاصله زیر دکمه اتصال، آی‌پی واقعی **IPv4 و IPv6**، پرچم کشور و تغییر آی‌پی به‌صورت خودکار به‌روزرسانی می‌شوند.
4. از نوار تک‌ردیفه بالا می‌توانید با یک لمس به **پروفایل‌ها** (لینک اشتراک، چندلینکی، `.ovpn`، `.conf`، QR)، **آی‌پی تمیز (IPv4/IPv6)**، **ورکر کلادفلر** و **مرکز پراکسی تلگرام** دسترسی داشته باشید.

📖 راهنمای کامل فارسی: **[docs/USER_GUIDE_FA.md](docs/USER_GUIDE_FA.md)**

---

## Verified Connection Engines (`v2.5.0`)

| Engine | Upstream & Version | License | Verified Capabilities (`v2.5.0`) |
| :--- | :--- | :--- | :--- |
| **Smart Auto (`AUTO_BEST`)** | MuxVpn Discovery & Memory Orchestrator | GNU AGPLv3 | Network-aware Room memory per Wi-Fi/Cellular + ISP; warm-connects directly, auto-rediscovers on failure with stability-first ranking |
| **Cloudflare WARP & WireGuard** | Native `sing-box v1.14.11` WG + Pure-Kotlin `DirectWarpDataPlane` | GPLv3 / MIT | Repaired `warp_enabled: true` enrollment, 16-byte WireGuard padding, primary native sing-box WG (works in **both VPN & Proxy-only modes**), **WARP Pro AmneziaWG** (`Jc`/`Jmin`/`Jmax`), IPv4/IPv6 failover, custom `.conf` import & WARP `.conf` export |
| **Aether Core** | `CluvexStudio/Aether` `v2.5.0` (`libaether.so`, SHA-256 verified) | GNU AGPLv3 | MASQUE HTTP/3, MASQUE HTTP/2 + TLS ClientHello `--fragment`, WARP WG, Gool NAT64, MiM H3/H2, `--opener` (`auto`/`stun`/`quic-v2`/`off`) |
| **sing-box** | `SagerNet/sing-box` `v1.14.11` (`libsingbox.so`, SHA-256 verified) | GPLv3 | VLESS (Reality/Vision/WS/gRPC/HTTPUpgrade), VMess, Trojan, Shadowsocks, Hysteria2, TUIC v5, SOCKS5, HTTP/HTTPS, WireGuard `.conf`, inline OpenVPN `.ovpn`, HTTPS subscription URLs, multi-link/Base64 batch import, Auto Fastest probe |
| **Psiphon Tunnel Core** | `ca.psiphon:psiphontunnel:2.0.44` (SHA-256 verified AAR) | GPL-3.0 | Native embedded runner with `PropagationChannelId` + `SponsorId`, `bindToDevice(fd)`, `LimitTunnelProtocols` (Auto / Direct OSSH / CDN Fronting Meek / Unfronted Meek / TapDance-Conjure), optional upstream proxy, `psiphon_config.json` import (never fabricates Sponsor ID) |
| **Tor Network** | `info.guardianproject:tor-android:0.4.9.5` + pinned GeoIP | BSD-3-Clause | Full-device VPN (`mapdns` zero-leak DNS + `AutomapHostsOnResolve 1`) or local SOCKS5, optional upstream `Socks5Proxy`/`HTTPSProxy` with automatic direct fallback, clear **Requested vs. Verified Actual Exit** country & IP |
| **Personal Cloudflare Worker** | MuxVpn Clean-Room ES Module + `sing-box v1.14.11` | GNU AGPLv3 | Scoped API token only (Keystore-encrypted), BPB-inspired VLESS-WS + Trojan-WS + DoH template, 24h Cloudflare usage quota, Custom Domain SNI, Clean Edge IP binding, URI copy & non-secret JSON export (honest TCP+DoH scope, no raw UDP) |
| **TUN-to-SOCKS5 Bridge** | `heiher/hev-socks5-tunnel` `v2.21.0` (`hev-socks5-tunnel.aar`) | MIT | Bridges Android `VpnService` TUN fd to loopback SOCKS5 engines with MapDNS and live throughput stats |

---

## Dual Distribution Channels

| Channel | Package ID | Artifact | Update Mechanism |
| :--- | :--- | :--- | :--- |
| **Google Play Edition** | `com.cybermux.vpn` | Signed Play AAB (`-PcybermuxChannel=play`) | Google Play Core In-App Updates only (zero GitHub updater code compiled) |
| **Direct APK Edition** | `com.cybermux.vpn.direct` | Signed ABI-split APKs (`-PcybermuxChannel=direct`) | Verified official GitHub Releases (SHA-256 + pinned cert check; no `REQUEST_INSTALL_PACKAGES`) |

---

## Building Locally

```bash
# 1. Fetch & SHA-256 verify all pinned native VPN engines
./scripts/fetch-native-engines.sh

# 2. Run unit tests & lint across both channels
./gradlew test testDebugUnitTest lintDebug -PcybermuxChannel=play
./gradlew :app:testDebugUnitTest -PcybermuxChannel=direct

# 3. Build Google Play AAB or Direct APKs
./gradlew bundleRelease -PcybermuxChannel=play
./gradlew assembleRelease -PcybermuxChannel=direct
```

---

## Documentation
- [Changelog](CHANGELOG.md)
- [Release Notes v2.5.0](docs/RELEASE_NOTES_v2.5.0.md)
- [Privacy Policy](docs/PRIVACY_POLICY.md)
- [Google Play Readiness & Store Listing](docs/play-store/PLAY_READINESS_AUDIT.md)
- [Dual Distribution & Signing Architecture](docs/DUAL_DISTRIBUTION_AND_SIGNING.md)
- [Worker Licensing & Compliance](docs/WORKER_LICENSE_COMPLIANCE.md)
- [Psiphon Integration Details](docs/PSIPHON_INTEGRATION.md)
- [Persian User Guide / راهنمای فارسی کاربران](docs/USER_GUIDE_FA.md)
- [Third-Party Open-Source Notices](THIRD_PARTY_NOTICES.md)

## License
Distributed under the **GNU Affero General Public License v3.0 (AGPL-3.0)**. See [LICENSE](LICENSE).
