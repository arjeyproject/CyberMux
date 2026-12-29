# MuxVpn v2.6.0 — Google Play Readiness & Compliance Audit

**Target Package ID (Preserved):** `com.cybermux.vpn`  
**Target Version:** `2.6.0` (`versionCode = 20600`)  
**Target SDK / Min SDK:** `targetSdk = 35` (Android 15), `compileSdk = 36`, `minSdk = 29` (Android 10)  
**Artifact Format:** Signed Android App Bundle (`MuxVpn-2.6.0-play-release.aab`) built via `./gradlew bundleRelease -PcybermuxChannel=play` with the dedicated **Google Play Upload Key** (`PLAY_UPLOAD_KEYSTORE_*`, strictly separate from the Direct release key `CYBERMUX_KEYSTORE_*`).

---

## 1. Google Play Policy & Technical Compliance Checklist

| Requirement | Status | Verification Evidence |
| :--- | :---: | :--- |
| **Package ID Preserved** | PASS | `com.cybermux.vpn` (Play) strictly separated from `com.cybermux.vpn.direct` (GitHub Direct) in `app/build.gradle.kts` |
| **Brand Label Updated** | PASS | `application-label:'MuxVpn'` in `values/strings.xml` and `values-fa/strings.xml` |
| **No Self-Updating / No `REQUEST_INSTALL_PACKAGES`** | PASS | `AndroidManifest.xml` never declares `REQUEST_INSTALL_PACKAGES`; Play build sets `ENABLE_DIRECT_GITHUB_UPDATER=false`, `ENABLE_PLAY_IN_APP_UPDATES=true`, and compiles only `app/src/play/kotlin` (`PlayStoreUpdateController` using Google Play Core In-App Updates) |
| **`VpnService` Policy Compliance** | PASS | Declares `android.permission.BIND_VPN_SERVICE`, `VpnService.prepare()` system consent required for VPN Mode, persistent foreground notification, encrypted tunneling only, zero ad fraud or traffic monetization |
| **Android 14/15 Foreground Service (`specialUse`) Declaration** | PASS | `CyberMuxVpnService` declares `android:foregroundServiceType="specialUse"` with `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="vpn_tunnel" />` |
| **Target API Level (`>= 35`)** | PASS | `targetSdk = 35`, `compileSdk = 36` |
| **64-bit Native Libraries (`arm64-v8a` + `x86_64`)** | PASS | All bundled native engines (`libaether.so`, `libsingbox.so`, `libhev-socks5-tunnel.so`, `libtor.so`, `libgojni.so` from `psiphontunnel.aar`) ship verified 64-bit `arm64-v8a` and `x86_64` ABIs; 32-bit `x86` explicitly excluded |
| **R8 Optimization & Resource Shrinking** | PASS | `isMinifyEnabled = true`, `isShrinkResources = true`, `localeFilters += listOf("en", "fa")` |
| **Privacy Policy Included** | PASS | [`docs/PRIVACY_POLICY.md`](../PRIVACY_POLICY.md) |
| **Store Listing (EN + FA) & Assets Ready** | PASS | `PLAY_LISTING_EN.md`, `PLAY_LISTING_FA.md`, `assets/app-icon-512x512.png` (512×512), `assets/feature-graphic-1024x500.png` (1024×500) |
| **Zero Tracking / Zero Ads / Minimal Permissions** | PASS | Only `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, optional `POST_NOTIFICATIONS` |
| **Live Play Console Upload** | BLOCKED | Requires human-owned Google Play Console Developer Account, Play App Signing enrollment, and Console form submission (cannot be automated from this VM without Play Console API credentials) |

---

## 2. Google Play Console Declarations (Copy-Paste Ready)

### A. VpnService Declaration
- **Does your app use `VpnService`?** Yes.
- **Core functionality justification:** MuxVpn is a user-initiated, multi-protocol encrypted VPN client. When the user taps Connect in VPN Mode and grants Android's `VpnService` permission, `CyberMuxVpnService` creates a device-level TUN interface to route user traffic through their chosen encrypted tunnel (Cloudflare WARP/WireGuard, Aether MASQUE, sing-box, Tor, Psiphon, or a user-owned Cloudflare Worker). All data is encrypted from the device to the tunnel endpoint; no ads are manipulated, no traffic is monetized, and zero telemetry is collected.

### B. Foreground Service (`specialUse` — `vpn_tunnel`) Declaration
- **Foreground service type:** `specialUse` (`vpn_tunnel`).
- **Why no other FGS type applies:** Android does not provide a dedicated `vpn` foreground service type; Android 14+ documentation specifies `specialUse` for user-initiated persistent `VpnService` tunnels.
- **User impact & visibility:** Started exclusively upon user tap (Connect) and displays a persistent status notification with active engine and Disconnect control; immediately stopped upon user Disconnect or OS revocation.

### C. Data Safety Form Summary
- **Does your app collect or share any of the required user data types?** **No** (MuxVpn collects zero analytics, crash reports, advertising IDs, personal info, or browsing history).
- **Is all user data encrypted in transit?** Yes (all network lookups and API calls use HTTPS/TLS; all VPN tunnels encrypt device traffic).
- **Local-only data note:** Imported profiles, preferences, and optional user-supplied Cloudflare API tokens remain strictly on-device (sensitive credentials encrypted in Android Keystore) and can be wiped inside **Settings → Clear Encrypted Vault / Reset Preferences**.

---

## 3. Remaining Human Steps to Publish on Google Play

1. Sign in to **Google Play Console** (`https://play.google.com/console`) with your Developer Account.
2. Create or open app **`MuxVpn`** with package ID **`com.cybermux.vpn`** and enroll in **Google Play App Signing** with a dedicated **Google Play Upload Key** (kept strictly separate from the Direct APK signing key).
3. Configure GitHub Actions secrets `PLAY_UPLOAD_KEYSTORE_BASE64`, `PLAY_UPLOAD_KEYSTORE_PASSWORD`, `PLAY_UPLOAD_KEY_ALIAS`, and `PLAY_UPLOAD_KEY_PASSWORD` (or sign locally with your existing Play Upload Key) to produce signed **`MuxVpn-2.6.0-play-release.aab`**, and upload it to Google Play Console.
4. Paste the English and Persian store listings from [`PLAY_LISTING_EN.md`](PLAY_LISTING_EN.md) and [`PLAY_LISTING_FA.md`](PLAY_LISTING_FA.md), and upload [`app-icon-512x512.png`](assets/app-icon-512x512.png), [`feature-graphic-1024x500.png`](assets/feature-graphic-1024x500.png), and phone/tablet screenshots captured on a physical Android device or emulator.
5. Complete the **App Content** forms (Privacy Policy URL, Data Safety, `VpnService` declaration, and `specialUse` Foreground Service `vpn_tunnel` video/justification) and submit to Internal Testing → Closed Testing → Production.
