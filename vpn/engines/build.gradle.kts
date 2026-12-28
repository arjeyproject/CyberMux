plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.cybermux.vpn.engines"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:security"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:localization"))
    implementation(project(":vpn:config"))
    implementation(project(":vpn:scanner"))

    // Verified native TUN-to-SOCKS5 bridge (MIT License, packaged directly by :app)
    compileOnly(files("libs/hev-socks5-tunnel.aar"))
    testImplementation(files("libs/hev-socks5-tunnel.aar"))

    // Official Psiphon-Labs psiphon-tunnel-core v2.0.44 (GPL-3.0, SHA-256-pinned by
    // scripts/fetch-native-engines.sh; packaged directly by :app)
    compileOnly(files("libs/psiphontunnel.aar"))
    testImplementation(files("libs/psiphontunnel.aar"))

    // Official Guardian Project Tor Android library (BSD-3-Clause, bundles libtor.so)
    implementation(libs.tor.android)

    implementation(libs.androidx.core.ktx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
