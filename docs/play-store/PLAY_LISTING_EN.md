# Google Play Store Listing — MuxVpn (English)

**Package ID (Preserved):** `com.cybermux.vpn`  
**Display Name (30-char max):** `MuxVpn`  
**Category:** Tools  
**Content Rating:** Everyone / PEGI 3  
**Pricing:** Free (No ads, no in-app purchases)  
**Privacy Policy URL:** `https://github.com/arjeyproject/CyberMux/blob/main/docs/PRIVACY_POLICY.md`  
**Website / Source Code:** `https://github.com/arjeyproject/CyberMux`

---

## Short Description (80-char limit — 78 chars)

`Simple, open-source multi-protocol Android VPN: WARP, MASQUE, sing-box & Tor.`

---

## Full Description (4000-char limit)

**MuxVpn — Simple, Transparent, Multi-Protocol Android VPN**

MuxVpn makes private, reliable internet access simple for everyone. Built natively in Kotlin with Jetpack Compose and Material Design 3, MuxVpn brings together verified, open-source tunnel engines behind a clean one-tap dashboard—with zero ads, zero tracking SDKs, and full English (LTR) and Persian (RTL) localization.

### Clean One-Tap Home Dashboard
• **Large Circular Connect Control:** Clearly shows Disconnected, Connecting, Connected, and Disconnecting states with real end-to-end traffic verification—never a fake "Connected" indicator.
• **Live Dual-Stack Public IP Display:** Automatically checks and refreshes your real IPv4 and IPv6 egress addresses, country flag, ISP/ASN, and IP changes whenever a tunnel connects or disconnects.
• **Compact 4-Metric Network Stats:** Live download speed, upload speed, tappable real latency probe, and active connection duration.
• **VPN Mode vs. Proxy-only Mode:** Choose full-device routing via Android VpnService or a local SOCKS5 proxy for explicitly configured apps, with built-in beginner explanations.
• **Collapsed Live Execution Logs:** Timestamped, secret-redacted engine diagnostics when you need them, hidden when you don't.

### Verified Multi-Protocol Engines
• **Smart Auto (`AUTO_BEST`):** Learns which engine and protocol perform best on your Wi-Fi and Mobile Data networks and reconnects directly without repeating unnecessary scans.
• **Cloudflare WARP & WireGuard:** Native WireGuard via sing-box (works in both VPN and Proxy-only modes), optional WARP Pro AmneziaWG junk-packet obfuscation, custom `.conf` import, and automatic IPv4/IPv6 endpoint failover.
• **Aether Core (MASQUE):** Tunnels Cloudflare WARP over MASQUE HTTP/3 (QUIC), HTTP/2 (TCP/443 with TLS ClientHello fragmentation), Gool NAT64, and MiM.
• **sing-box Universal Proxy Engine:** Supports VLESS (Reality/Vision/WS/gRPC), VMess, Trojan, Shadowsocks, Hysteria2, TUIC, SOCKS5, HTTP/HTTPS, WireGuard `.conf`, inline OpenVPN `.ovpn`, HTTPS subscription URLs, batch multi-link import, and gallery QR code scanning (no camera permission required).
• **Tor Network:** Official Guardian Project Tor integration with DNS leak protection, optional upstream proxy (with automatic direct fallback), exit country preference, and verified actual exit IP/country display.
• **Psiphon Tunnel Core:** Embedded official Psiphon engine with country selection, transport/fronting strategy controls, and official `psiphon_config.json` import (requires your authorized Sponsor ID).
• **Personal Cloudflare Worker Manager:** Deploy and manage your own Cloudflare Worker using a least-privilege scoped API token (stored encrypted in Android Keystore), with VLESS/Trojan over WebSocket, private DoH DNS, Clean Edge IP binding, and 24-hour quota visibility.

### Intelligent Clean IP Scanner & Network Tools
• ISP-aware endpoint discovery for WARP UDP (IPv4 & IPv6) and Cloudflare Edge TLS using real cryptographic Noise handshakes and TLS SNI checks—never ping alone.
• Telegram Proxy Center separating MTProto (including Fake-TLS), SOCKS5, HTTP/HTTPS, and Telegram Web with protocol-matched probes.
• Full Dual-Stack, DNS/DoH, Stability, and AI service reachability diagnostics.

### Privacy & Security First
• 100% open source (GNU AGPLv3) with SHA-256-verified native binaries.
• Zero telemetry, zero analytics, zero ads.
• API tokens, Worker UUIDs, and WARP private keys are encrypted locally via Android Keystore and automatically redacted from logs.

---

## Visual Assets Included in Repository

- **App Icon (512×512 PNG, 32-bit):** [`docs/play-store/assets/app-icon-512x512.png`](assets/app-icon-512x512.png)
- **Feature Graphic (1024×500 PNG):** [`docs/play-store/assets/feature-graphic-1024x500.png`](assets/feature-graphic-1024x500.png)

---

## What's New in v2.5.0 (500-char limit — 471 chars)

• Global user-facing brand update to MuxVpn (seamless upgrade from CyberMux — package ID and saved profiles preserved).
• Redesigned Home screen with single-row top navigation, dual-stack IPv4/IPv6 display, 4-metric stats card, VPN vs. Proxy-only explainer, and expandable live logs.
• Native sing-box WireGuard + WARP Pro AmneziaWG + IPv6 endpoint scanning.
• Upgraded Psiphon (CDN fronting + JSON import), Tor (upstream proxy + verified exit), subscriptions, and Telegram Proxy Center.
