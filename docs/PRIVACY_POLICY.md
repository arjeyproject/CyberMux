# MuxVpn — Privacy Policy

**Effective Date:** December 29, 2026  
**Application Name:** MuxVpn  
**Google Play Package ID:** `com.cybermux.vpn`  
**Direct APK Package ID:** `com.cybermux.vpn.direct`  
**Publisher / Maintainer:** arjeyproject (`https://github.com/arjeyproject/CyberMux`)  
**Official Community:** YouTube `@CyberMux` (`https://youtube.com/@CyberMux`) · Telegram `@Cyber_Mux` (`https://t.me/Cyber_Mux`)

---

## 1. Core Privacy Commitment

**MuxVpn is engineered with zero user telemetry, zero analytics SDKs, zero advertising SDKs, and zero remote logging of your browsing activity.**

MuxVpn is a local, open-source multi-protocol Android VPN and proxy client (GNU AGPLv3). All routing decisions, configuration storage, endpoint scanning, and cryptographic keys remain on your device.

---

## 2. Android `VpnService` Usage Disclosure

MuxVpn uses Android's official `android.net.VpnService` API solely to create an encrypted device-level network tunnel when you explicitly choose **VPN Mode** and grant Android's system VPN consent prompt:

- **Purpose:** Route eligible device network traffic through the user-selected encrypted tunnel engine (Cloudflare WARP / WireGuard, Aether Core MASQUE, sing-box, Psiphon Tunnel Core, Tor, or the user's own Cloudflare Worker).
- **Foreground Service Transparency:** Whenever a tunnel is active, MuxVpn runs a visible Android foreground service (`specialUse` / `vpn_tunnel`) with a persistent status notification displaying the active engine and disconnect controls.
- **Proxy-only Mode:** When you select **Proxy-only Mode**, MuxVpn does **not** invoke `VpnService` and only exposes a local loopback (`127.0.0.1`) SOCKS5 proxy for apps you explicitly configure.
- **No Ad Fraud / No Traffic Manipulation:** MuxVpn never redirects, injects ads into, monetizes, or manipulates user network traffic.

---

## 3. Data Stored Locally on Your Device

All data stored by MuxVpn stays strictly inside your device's private application sandbox:

| Data Category | Storage Mechanism | Purpose | Leaves Device? |
| :--- | :--- | :--- | :--- |
| App preferences (theme, language, DNS preset, engine choice) | AndroidX DataStore (`cybermux_prefs`) | Persist your settings | **Never** |
| Imported proxy/VPN profiles, clean IP scan results, Smart Connect memory, Telegram proxy list | Local Room SQLite (`cybermux_local.db`) | Fast reconnection & offline profile management | **Never** |
| Cloudflare scoped API tokens, Personal Worker UUIDs, WARP private keys, optional Owner Admin session token | Android Keystore-backed encrypted vault (`KeystoreSecureVault`) | Cryptographic credential protection | **Never** (sent only to official APIs you explicitly invoke, e.g., `api.cloudflare.com`) |
| Live execution logs | In-memory ring buffer (user-clearable) | On-device connection troubleshooting (automatically strips tokens, UUIDs, passwords, and private keys via `SecretRedactor`) | **Never** |

You can wipe cached endpoints, Smart Connect memory, preferences, or the entire Android Keystore encrypted vault at any time from **Settings → Application & Security**.

---

## 4. Network Requests Made by MuxVpn

MuxVpn makes outbound network connections **only** when required to perform user-visible functionality:

1. **Selected VPN/Proxy Tunnel Traffic:** Connects directly to the endpoint or protocol you selected (e.g., Cloudflare WARP edge, Aether Core, your imported sing-box/WireGuard/OpenVPN server, Tor relays, Psiphon network when you provide an authorized Sponsor ID, or your own Cloudflare Worker).
2. **Public IP & Geolocation Lookup:** To display your real current IPv4/IPv6 address, ISP/ASN, and country flag on the Home screen, MuxVpn queries public HTTPS trace/lookup services (`cloudflare.com/cdn-cgi/trace`, `1.1.1.1/cdn-cgi/trace`, `api4.ipify.org`, `api6.ipify.org`, and fallback metadata lookups `ipwho.is` / `ipinfo.io` / `ipapi.co` / `api.ip.sb`). These services observe your egress IP as required by HTTP/TCP networking.
3. **Optional Personal Cloudflare Worker Management:** If you choose to connect your own Cloudflare account with a scoped API token, MuxVpn communicates directly with Cloudflare's official REST & GraphQL APIs (`https://api.cloudflare.com/client/v4`). MuxVpn never requests or accepts a Global API Key and never sends your token to any third-party server.
4. **Optional Subscription / Public Telegram Proxy Feeds:** Only when you explicitly paste a subscription URL or tap **Auto Scan** in Telegram Proxy Center, MuxVpn fetches HTTPS proxy lists and performs direct reachability probes.
5. **Channel-Specific App Updates:**
   - **Google Play Edition (`com.cybermux.vpn`):** Uses exclusively Google Play Core In-App Updates. It **never** queries GitHub Releases or downloads APKs.
   - **Direct APK Edition (`com.cybermux.vpn.direct`):** Queries the official GitHub Releases API (`https://api.github.com/repos/arjeyproject/CyberMux/releases/latest`) to check for signed updates.

---

## 5. Permissions Explanation

- `INTERNET` / `ACCESS_NETWORK_STATE`: Establish network connections and detect Wi-Fi vs. Cellular switches.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`: Maintain the user-initiated VPN tunnel foreground service with persistent notification.
- `POST_NOTIFICATIONS` (Android 13+, optional): Show live tunnel connection status notifications.
- **No Camera Permission:** QR code import reads gallery images via Android's system document/photo picker (`ACTION_OPEN_DOCUMENT`) without requesting camera access.
- **No Location, Contacts, SMS, Call Log, or Storage Permissions:** Never requested.
- **No `REQUEST_INSTALL_PACKAGES`:** Neither the Google Play build nor the Direct APK build declares `REQUEST_INSTALL_PACKAGES`.

---

## 6. Third-Party Services & Open-Source Components

When you connect through third-party networks (Cloudflare WARP, Tor relays, Psiphon servers, or custom servers you import), those network operators handle your routed traffic according to their own privacy policies. MuxVpn has no control over third-party servers you configure.

Full source code and third-party notices are publicly auditable at:  
`https://github.com/arjeyproject/CyberMux`

---

## 7. Contact

For privacy questions, security disclosures, or data-safety inquiries, open an issue at:  
`https://github.com/arjeyproject/CyberMux/issues`
