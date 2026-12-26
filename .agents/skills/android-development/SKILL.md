---
name: android-development
description: Core Android platform architecture, Gradle Kotlin DSL multi-module builds, SDK 34-36 compatibility, foreground services, and release engineering for CyberMux.
---
# Android Development (CyberMux)

## Purpose
Establish production Android engineering standards for the CyberMux native Kotlin/Compose VPN platform targeting Android API 26+ (compileSdk 35/36, targetSdk 35), ensuring reliable Gradle Kotlin DSL builds, clean multi-module separation, and Android 14/15/16 behavioral compliance.

## Relevant Documentation
- Android Developers Guide: https://developer.android.com/guide
- Foreground Service Types (Android 14+): https://developer.android.com/develop/background-work/services/fg-service-types
- 16 KB Page Size Compatibility (Android 15+): https://developer.android.com/guide/practices/page-sizes
- Gradle Version Catalogs (`gradle/libs.versions.toml`): https://docs.gradle.org/current/userguide/platforms.html

## Engineering Rules
1. Use Gradle Kotlin DSL (`build.gradle.kts`) and a centralized `gradle/libs.versions.toml` version catalog.
2. Keep `app/`, `core/*`, `vpn/*`, and `feature/*` strictly decoupled; feature modules must depend on domain interfaces, never concrete VPN process implementations.
3. Declare `android:foregroundServiceType="specialUse"` with `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="vpn_tunnel"/>` for VPN and Tor services on Android 14+.
4. Use `android:extractNativeLibs="true"` when executing bundled native engine binaries (`libaether.so`, `libsingbox.so`, `libtor.so`) from `applicationInfo.nativeLibraryDir`.
5. Target JDK 17 bytecode compatibility (`JavaVersion.VERSION_17`) across all Android and JVM modules.
6. Never perform blocking network or disk I/O on `Dispatchers.Main`.

## Implementation Procedures
1. Define all module coordinates in `settings.gradle.kts` (`:app`, `:core:model`, `:core:designsystem`, `:core:security`, `:core:network`, `:core:database`, `:core:localization`, `:vpn:engine`, `:vpn:scanner`, `:vpn:config`, `:feature:*`).
2. Configure `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35` in Android modules.
3. Manage background work with structured coroutine scopes tied to `Service` lifecycle (`SupervisorJob() + Dispatchers.IO`) and cancel cleanly in `onDestroy()`.
4. Keep ProGuard / R8 rules explicit (`proguard-rules.pro`) for JNI classes (`hev.htproxy.TProxyService`), Kotlinx Serialization models, Room entities, and BouncyCastle providers.

## Testing Requirements
- `./gradlew testDebugUnitTest` must pass across all modules.
- `./gradlew lintDebug` must complete with zero fatal errors.
- `./gradlew assembleDebug` and `./gradlew assembleRelease` must produce valid APKs with verified native libraries per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`).

## Common Errors & Troubleshooting
- **`MissingForegroundServiceTypeException` on Android 14+**: Add `FOREGROUND_SERVICE_SPECIAL_USE` permission and `ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE` when calling `startForeground()`.
- **`EACCES` / SELinux exec denial on Android 10+**: Place native executables in `jniLibs/<abi>/lib<name>.so`, set `extractNativeLibs="true"`, and execute from `context.applicationInfo.nativeLibraryDir`.
- **Duplicate `META-INF` packaging errors**: Exclude `META-INF/{AL2.0,LGPL2.1,versions/9/OSGI-INF/MANIFEST.MF}` in `packaging.resources`.

## Security Considerations
- Set `android:allowBackup="false"` and explicit `dataExtractionRules` so encrypted credentials, WireGuard private keys, and Cloudflare tokens are never leaked to cloud backups.
- Export only the launcher `MainActivity` and required `VpnService` (guarded by `android.permission.BIND_VPN_SERVICE`).
- Enforce `android:usesCleartextTraffic="false"` globally; allow cleartext only on `127.0.0.1` via `network_security_config.xml` for local loopback proxies.
