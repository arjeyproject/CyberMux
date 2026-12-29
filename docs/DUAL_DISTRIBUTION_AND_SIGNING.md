# MuxVpn Dual Distribution, Signing, Migration & Security Audit

This document describes **MuxVpn**'s (formerly CyberMux) production **Dual Distribution and Independent Update Architecture**, covering:
1. **Google Play Edition** (`com.cybermux.vpn`, channel `PLAY`, display label `MuxVpn`)
2. **Direct APK Edition** (`com.cybermux.vpn.direct`, channel `DIRECT`, display label `MuxVpn`)

---

## 1. Channel Architecture & Compile-Time Isolation

MuxVpn enforces strict **compile-time** channel isolation via `-PcybermuxChannel=play|direct` (or environment variable `CYBERMUX_DISTRIBUTION_CHANNEL=play|direct`, defaulting to `play`) in `app/build.gradle.kts`.

> **Build-system design note:** Instead of a Gradle `productFlavors` block (which changes standard APK/AAB output paths and breaks containerized build tooling), MuxVpn uses compile-time build parameterization that achieves identical binary-level isolation while preserving standard Gradle output locations (`app/build/outputs/apk/release/` and `app/build/outputs/bundle/release/`).

| Property | Google Play Edition (`play`) | Direct APK Edition (`direct`) |
| --- | --- | --- |
| `applicationId` (release) | `com.cybermux.vpn` | `com.cybermux.vpn.direct` |
| `applicationId` (debug) | `com.cybermux.vpn.debug` | `com.cybermux.vpn.direct.debug` |
| `namespace` | `com.cybermux.app` | `com.cybermux.app` |
| `BuildConfig.DISTRIBUTION_CHANNEL` | `"PLAY"` | `"DIRECT"` |
| `BuildConfig.ENABLE_PLAY_IN_APP_UPDATES` | `true` | `false` |
| `BuildConfig.ENABLE_DIRECT_GITHUB_UPDATER` | `false` | `true` |
| Compiled updater source set | `app/src/play/kotlin` **only** | `app/src/direct/kotlin` **only** |
| Play Core `app-update` / `app-update-ktx` | Included (`2.1.0`) | **Excluded** |
| GitHub Releases APK downloader/verifier | **Never compiled into app** | Included (`DirectGithubUpdateController`) |
| Update mechanism | Google Play Core In-App Updates (Flexible + Immediate + Play Store fallback) | Official `arjeyproject/CyberMux` GitHub Releases + SHA-256 + pinned signing cert + ABI + anti-downgrade verification |
| Cross-channel updates | **Blocked** (different `applicationId`, isolated UI & controller) | **Blocked** (different `applicationId`, package check rejects `com.cybermux.vpn`) |

`DistributionChannel` is derived exclusively from `BuildConfig.DISTRIBUTION_CHANNEL`. It cannot be changed by remote config, server flags, or user preferences.

---

## 2. Signing Architecture (Upload Key vs Play App Signing vs Direct Key)

### Current Repository Signing Inspection
- No `.jks` or `.keystore` secrets are stored in this repository (verified).
- `app/build.gradle.kts` reads signing credentials strictly from environment variables (`CYBERMUX_KEYSTORE_PATH`, `CYBERMUX_KEYSTORE_PASSWORD`, `CYBERMUX_KEY_ALIAS`, `CYBERMUX_KEY_PASSWORD`).
- Without those environment variables (for example in a local workspace without secrets), `assembleRelease` / `bundleRelease` produces **unsigned** release artifacts. CI refuses to publish unsigned artifacts.

### Three Distinct Keys (Never Mix Them)
1. **Google Play App Signing Key**
   - Generated and managed securely inside Google Play Console.
   - Signs the final APKs delivered to Google Play users (`com.cybermux.vpn`).
   - Developers never export or hold the private key locally.
2. **Google Play Upload Key**
   - Stored securely in your release vault / Play release CI secrets (separate from the Direct keystore).
   - Used **only** to sign the `.aab` uploaded to Google Play Console (`com.cybermux.vpn`).
   - Google Play verifies the Upload Key signature and re-signs the app with the Play App Signing Key.
3. **Direct Release Key**
   - Stored in GitHub Actions Secrets (`CYBERMUX_KEYSTORE_BASE64`, `CYBERMUX_KEYSTORE_PASSWORD`, `CYBERMUX_KEY_ALIAS`, `CYBERMUX_KEY_PASSWORD`).
   - Signs Direct APK releases (`com.cybermux.vpn.direct`) published to `https://github.com/arjeyproject/CyberMux/releases`.
   - At CI build time, `.github/workflows/android-release.yml` extracts the certificate's SHA-256 fingerprint via `keytool` and injects it into `BuildConfig.TRUSTED_DIRECT_CERT_SHA256` (`-PcybermuxDirectCertSha256` / `CYBERMUX_DIRECT_CERT_SHA256`).
   - Because the trust anchor is pinned at compile time (not fetched from the release endpoint), an attacker who compromises a CDN mirror or injects a re-signed APK cannot pass certificate verification.

---

## 3. Build Commands (Separate Play & Direct Commands)

Always run `./scripts/fetch-native-engines.sh` once to populate SHA-256-verified native engine binaries before building.

### A. Google Play Release App Bundle (`.aab`) — for Google Play Console
```bash
export CYBERMUX_DISTRIBUTION_CHANNEL=play
export CYBERMUX_VERSION_NAME=2.5.0
export CYBERMUX_VERSION_CODE=20500
export CYBERMUX_KEYSTORE_PATH=/path/to/play-upload-key.jks
export CYBERMUX_KEYSTORE_PASSWORD='...'
export CYBERMUX_KEY_ALIAS='cybermux-play-upload'
export CYBERMUX_KEY_PASSWORD='...'

./gradlew bundleRelease -PcybermuxChannel=play
# Output: app/build/outputs/bundle/release/app-release.aab
```

### B. Google Play Local Release APK Verification
```bash
./gradlew assembleRelease -PcybermuxChannel=play
```

### C. Direct APK Release Builds — for Official GitHub Releases
```bash
export CYBERMUX_DISTRIBUTION_CHANNEL=direct
export CYBERMUX_VERSION_NAME=2.4.0
export CYBERMUX_VERSION_CODE=20400
export CYBERMUX_KEYSTORE_PATH=/path/to/direct-release-key.jks
export CYBERMUX_KEYSTORE_PASSWORD='...'
export CYBERMUX_KEY_ALIAS='cybermux-direct'
export CYBERMUX_KEY_PASSWORD='...'
export CYBERMUX_DIRECT_CERT_SHA256=$(keytool -list -v \
  -keystore "$CYBERMUX_KEYSTORE_PATH" \
  -storepass "$CYBERMUX_KEYSTORE_PASSWORD" \
  -alias "$CYBERMUX_KEY_ALIAS" \
  | awk '/SHA256:/ {print $2; exit}' | tr -d ':' | tr '[:upper:]' '[:lower:]')

./gradlew assembleRelease -PcybermuxChannel=direct
# Outputs: app/build/outputs/apk/release/app-{arm64-v8a,armeabi-v7a,x86_64,universal}-release.apk
```

---

## 4. Google Play Console Deployment Checklist

1. Confirm `BuildConfig.DISTRIBUTION_CHANNEL == "PLAY"` and `applicationId == "com.cybermux.vpn"`.
2. Build the signed AAB with `-PcybermuxChannel=play` (`bundleRelease`) signed with the **Play Upload Key**.
3. Verify the merged Play manifest contains zero prohibited permissions (no `REQUEST_INSTALL_PACKAGES`, no `QUERY_ALL_PACKAGES`, no storage permissions).
4. Upload `app/build/outputs/bundle/release/app-release.aab` to Internal Testing first, test Flexible and Immediate In-App Update flows on a Play-installed device, then promote to Production.
5. Configure the `updatePriority` (0–5) via Google Play Developer Publishing API if you need a critical release to trigger the Immediate update flow (CyberMux automatically picks Immediate when `updatePriority >= 4` or `clientVersionStalenessDays >= 7`).

---

## 5. Direct APK Release Workflow (GitHub Releases)

`.github/workflows/android-release.yml` automatically:
1. Runs unit tests for **both** `play` and `direct` channels and `lintDebug`.
2. Decodes `CYBERMUX_KEYSTORE_BASE64` into `$RUNNER_TEMP/cybermux-release.jks` (never persisted) and extracts `CYBERMUX_DIRECT_CERT_SHA256`.
3. Builds signed Direct release APKs (`-PcybermuxChannel=direct`).
4. Verifies every APK via `aapt2` (enforcing `package: name='com.cybermux.vpn.direct'`), `zipalign -c 4`, and `apksigner verify --verbose`.
5. Generates `SHA256SUMS.txt` and attaches `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `universal` APKs to the GitHub Release.
6. Cleans up the temporary keystore in an `if: always()` step.

### Direct In-App Verification & Install Behavior
- Downloads the ABI-matched APK over HTTPS from trusted GitHub Release hosts only (`github.com`, `api.github.com`, `*.githubusercontent.com`).
- Verifies SHA-256 checksum (constant-time), package ID (`com.cybermux.vpn.direct`), anti-downgrade `versionCode`, native ABI compatibility, and signing certificate against `BuildConfig.TRUSTED_DIRECT_CERT_SHA256`.
- Immediately deletes any corrupted, downgraded, cross-channel, or untrusted APK.
- **Google Play Creator Program compliance note:** Neither edition declares `REQUEST_INSTALL_PACKAGES` in `AndroidManifest.xml`, and CyberMux never attempts silent installation. After cryptographic verification succeeds, CyberMux guides the user through Android's unknown-app-sources setting if needed and hands off to the verified official release URL for explicit user-confirmed installation.

---

## 6. Switching Between Google Play and Direct APK (Migration Guide)

Because the Google Play edition (`com.cybermux.vpn`) and Direct APK edition (`com.cybermux.vpn.direct`) intentionally use **separate `applicationId`s** and **separate signing keys**:
- **They do NOT share private app data**, Room databases, preferences, or Android Keystore secrets.
- Both editions can technically be installed side-by-side without overwriting each other, **but only one Android VPN service can be active at a time**.
- **Uninstalling an edition permanently deletes its local database, preferences, and Android Keystore secrets.**

### Safe Migration Steps
1. Open the currently installed CyberMux edition → **Profiles** → **Backup** to export a JSON profile bundle.
   - Note: Sensitive Android Keystore secrets (Cloudflare scoped API tokens, WARP private keys, Admin session tokens) are **never** exported in plaintext backups.
2. Install the target edition (Google Play `com.cybermux.vpn` or Direct `com.cybermux.vpn.direct`).
3. Open the new edition → **Profiles** → **Restore** and import your JSON profile bundle.
4. Re-connect your Cloudflare scoped API token (if used) and allow WARP to enroll a fresh device identity automatically.
5. Verify your tunnel connects cleanly before uninstalling the previous edition.

---

## 7. Security Audit (Manifest, Permissions & Dependencies)

### Manifest Audit (Both Play & Direct)
- Declared permissions in `app/src/main/AndroidManifest.xml`:
  - `android.permission.INTERNET` (install-time, required for VPN & checks)
  - `android.permission.ACCESS_NETWORK_STATE` (install-time, Wi-Fi/Cellular awareness)
  - `android.permission.FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE` (active VPN tunnel service with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE=vpn_tunnel`)
  - `android.permission.POST_NOTIFICATIONS` (runtime optional notification)
- Prohibited permissions absent from **both** builds:
  - No `REQUEST_INSTALL_PACKAGES`
  - No `QUERY_ALL_PACKAGES`
  - No `READ_EXTERNAL_STORAGE` / `READ_MEDIA_*`
- Hardening flags verified:
  - `android:allowBackup="false"`
  - `android:usesCleartextTraffic="false"`
  - `android:networkSecurityConfig="@xml/network_security_config"`
  - `CyberMuxVpnService` has `android:exported="false"` and `android:permission="android.permission.BIND_VPN_SERVICE"`.

### Dependency & Binary Audit
- **Play build (`-PcybermuxChannel=play`)**:
  - Includes `com.google.android.play:app-update:2.1.0` & `app-update-ktx:2.1.0` (validated allowed under Google Play SDK policies).
  - Excludes `DirectGithubUpdateController` from compilation completely.
- **Direct build (`-PcybermuxChannel=direct`)**:
  - Excludes `com.google.android.play:app-update*` dependencies completely.
  - Excludes `PlayStoreUpdateController` from compilation completely.
