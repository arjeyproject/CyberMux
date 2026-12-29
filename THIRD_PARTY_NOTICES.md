# Third-Party Open-Source Notices

**MuxVpn** (formerly CyberMux, repository `arjeyproject/CyberMux`) is distributed under the GNU Affero General Public License v3.0 (see `LICENSE`)
and incorporates or bundles the following open-source projects. MuxVpn is an independent
project and is not affiliated with Cloudflare, WireGuard, The Tor Project, SagerNet,
Guardian Project, CluvexStudio, Psiphon Inc., or BPB-Worker-Panel.

---

## 1. WarpScout (Internal Endpoint Scanning & Pure-Kotlin WireGuard/AmneziaWG Core)
- **Source:** https://github.com/arjeyproject/warp-scout-src (fork of https://github.com/kos19191/warp-scout-src)
- **License:** MIT License
- **Copyright:** Copyright (c) 2026 WarpScout contributors
- **Usage:** Pure-Kotlin BLAKE2s, X25519/ChaCha20-Poly1305 Noise IKpsk2 WireGuard/AmneziaWG packet implementation, stratified WARP endpoint pool, and real cryptographic handshake probing logic used internally by CyberMux's Clean IP Scanner and direct WARP data plane.

## 2. Aether Core
- **Source:** https://github.com/CluvexStudio/Aether (v2.5.0)
- **License:** GNU Affero General Public License v3.0 (AGPL-3.0)
- **Usage:** Official unmodified upstream Android binaries (`libaether.so`) verified via SHA-256 checksums for MASQUE (HTTP/3 & HTTP/2), WireGuard WARP, Gool, and MiM tunneling. Built on Cloudflare's `quiche` (BSD-2-Clause).

## 3. sing-box
- **Source:** https://github.com/SagerNet/sing-box (v1.14.11)
- **License:** GNU General Public License v3.0 or later (GPL-3.0-or-later) with non-endorsement notice
- **Copyright:** Copyright (C) 2022 by nekohasekai
- **Usage:** Official unmodified Android binaries (`libsingbox.so`) for standards-compliant proxy protocols (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard, Reality, WS/gRPC/HTTPUpgrade). CyberMux does not imply any association with or endorsement by SagerNet.

## 4. hev-socks5-tunnel
- **Source:** https://github.com/heiher/hev-socks5-tunnel (v2.21.0)
- **License:** MIT License
- **Copyright:** Copyright (c) 2022 hev
- **Usage:** Native Android TUN-to-SOCKS5 bridge (`hev-socks5-tunnel.aar`) used to route Android `VpnService` TUN traffic through local SOCKS5 engines (Aether Core, sing-box, Tor).

## 5. Tor Android (`info.guardianproject:tor-android`) & Tor GeoIP Database
- **Source:** https://github.com/guardianproject/tor-android & https://gitlab.torproject.org/tpo/core/tor (tag `tor-0.4.9.5`)
- **License:** 3-Clause BSD License (Tor, libevent, zlib, zstd), Apache License 2.0 (OpenSSL 3.5), and Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0) for the IPFire Location Database (`geoip`, https://location.ipfire.org/) converted by Tor's `geoip-db-tool`.
- **Usage:** Official Guardian Project `tor-android` 0.4.9.5 library (`libtor.so`) and pinned Tor 0.4.9.5 IPv4 GeoIP database powering CyberMux's Tor module and soft `ExitNodes {CC}` country preference.

## 6. ZXing Core (`com.google.zxing:core`)
- **Source:** https://github.com/zxing/zxing
- **License:** Apache License 2.0
- **Usage:** On-device QR code image decoding (importing sing-box configurations from gallery screenshots without camera permission) and on-device QR code bitmap generation for sharing Personal Cloudflare Worker VLESS/Trojan client profiles.

## 7. BouncyCastle Crypto APIs (`org.bouncycastle:bcprov-jdk18on`)
- **Source:** https://www.bouncycastle.org/
- **License:** MIT-style BouncyCastle License
- **Usage:** X25519 Diffie-Hellman key agreement, ChaCha20-Poly1305 AEAD cryptographic primitives, and SHA-224 (FIPS 180-4) used at render time for the Trojan password hash of the BPB-inspired Personal Edge Worker template.

## 8. OkHttp (`com.squareup.okhttp3:okhttp`)
- **Source:** https://square.github.io/okhttp/
- **License:** Apache License 2.0

## 9. AndroidX, Jetpack Compose, Room, DataStore, Kotlin & Kotlinx Libraries
- **Source:** https://developer.android.com/jetpack & https://kotlinlang.org/
- **License:** Apache License 2.0

## 10. BPB-Worker-Panel (Architecture Study Reference — Clean-Room)
- **Source:** https://github.com/bia-pain-bache/BPB-Worker-Panel
- **License:** GNU General Public License v3.0 (GPL-3.0)
- **Relationship:** **Architecture study reference only — no source code copied.** The
  `PERSONAL_BPB_FULL` Personal Edge Worker template was implemented clean-room for
  MuxVpn after studying BPB's publicly documented feature set (VLESS + Trojan over
  WebSocket, multi proxyIP fallback, NAT64 prefix dialing, authenticated subscription
  endpoint, health/diagnostics endpoints, ad-block routing). The VLESS and Trojan wire
  formats implemented are open protocols independently specified and implemented by
  XTLS/Xray-core, trojan-gfw/trojan-go, and SagerNet/sing-box. MuxVpn is licensed under
  AGPL-3.0, which satisfies GPL-3.0 copyleft (GPL-3.0 → AGPL-3.0 is the permitted
  compatibility direction). Full analysis: `docs/WORKER_LICENSE_COMPLIANCE.md`.

## 11. Psiphon tunnel-core (Android Library)
- **Source:** https://github.com/Psiphon-Labs/psiphon-tunnel-core-Android-library (v2.0.44)
  and https://github.com/Psiphon-Labs/psiphon-tunnel-core
- **License:** GNU General Public License v3.0 (GPL-3.0)
- **Usage:** Official pinned prebuilt Android library (`psiphontunnel.aar`, 44,959,457 bytes,
  SHA-256 `aad970e0…471e93`, fetched unmodified by `scripts/fetch-native-engines.sh`) providing
  the local Psiphon SOCKS5 engine behind the `PSIPHON` VPN engine. MuxVpn is licensed under
  AGPL-3.0, which satisfies GPL-3.0 copyleft. MuxVpn is an independent project and is not
  affiliated with or endorsed by Psiphon Inc.; Psiphon Forge partner provisioning terms apply
  to embedded client credentials, which are never fabricated or committed to source control.
