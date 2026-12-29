plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.cybermux.app"
    compileSdk = 36

    val baseVersionCode = System.getenv("CYBERMUX_VERSION_CODE")?.toIntOrNull() ?: 20600
    val resolvedVersionName = System.getenv("CYBERMUX_VERSION_NAME") ?: "2.6.0"

    // Compile-time distribution channel selection: "play" (default for debug) or "direct".
    // Pass -PcybermuxChannel=play|direct or CYBERMUX_DISTRIBUTION_CHANNEL=play|direct.
    val explicitChannel = providers.gradleProperty("cybermuxChannel").orNull
        ?: System.getenv("CYBERMUX_DISTRIBUTION_CHANNEL")
    val isReleaseTaskRequested = gradle.startParameter.taskNames.any { task ->
        task.contains("Release", ignoreCase = true)
    }
    if (isReleaseTaskRequested && explicitChannel.isNullOrBlank()) {
        throw GradleException(
            "Explicit distribution channel is required for release builds. " +
                "Pass -PcybermuxChannel=play (Google Play AAB/APK) or -PcybermuxChannel=direct (GitHub Direct APK)."
        )
    }
    val rawDistributionChannel = (explicitChannel ?: "play").trim().lowercase()
    require(rawDistributionChannel == "play" || rawDistributionChannel == "direct") {
        "Invalid cybermuxChannel '$rawDistributionChannel'. Expected 'play' or 'direct'."
    }
    val isPlayChannel = rawDistributionChannel == "play"
    val isDirectChannel = rawDistributionChannel == "direct"
    val distributionChannelConst = if (isDirectChannel) "DIRECT" else "PLAY"

    // Independently pinned signing certificate SHA-256 for Direct APK verification (supplied at CI build time).
    val trustedDirectCertSha256 = (
        providers.gradleProperty("cybermuxDirectCertSha256").orNull
            ?: System.getenv("CYBERMUX_DIRECT_CERT_SHA256")
            ?: ""
        ).trim().replace(":", "").lowercase().filter { it in '0'..'9' || it in 'a'..'f' }

    // Protected build-time Psiphon Forge partner config injection (Base64 JSON, supplied ONLY via CI secrets or local gradle.properties).
    // Never committed to source control and never exposed to end users in the UI.
    val psiphonPartnerConfigB64 = (
        providers.gradleProperty("muxvpnPsiphonConfigB64").orNull
            ?: System.getenv("MUXVPN_PSIPHON_CONFIG_B64")
            ?: ""
        ).trim().filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '+' || it == '/' || it == '=' || it == '-' || it == '_' }
    val psiphonEmbeddedServersB64 = (
        providers.gradleProperty("muxvpnPsiphonServersB64").orNull
            ?: System.getenv("MUXVPN_PSIPHON_EMBEDDED_SERVERS_B64")
            ?: ""
        ).trim().filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '+' || it == '/' || it == '=' || it == '-' || it == '_' }

    defaultConfig {
        applicationId = if (isDirectChannel) "com.cybermux.vpn.direct" else "com.cybermux.vpn"
        minSdk = 29
        targetSdk = 35
        versionCode = baseVersionCode
        versionName = resolvedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "DISTRIBUTION_CHANNEL", "\"$distributionChannelConst\"")
        buildConfigField("boolean", "ENABLE_DIRECT_GITHUB_UPDATER", isDirectChannel.toString())
        buildConfigField("boolean", "ENABLE_PLAY_IN_APP_UPDATES", isPlayChannel.toString())
        buildConfigField(
            "String",
            "PLAY_STORE_URL",
            "\"https://play.google.com/store/apps/details?id=com.cybermux.vpn\""
        )
        buildConfigField("String", "TRUSTED_DIRECT_CERT_SHA256", "\"$trustedDirectCertSha256\"")
        buildConfigField("String", "PSIPHON_PARTNER_CONFIG_B64", "\"$psiphonPartnerConfigB64\"")
        buildConfigField("String", "PSIPHON_EMBEDDED_SERVERS_B64", "\"$psiphonEmbeddedServersB64\"")
    }

    sourceSets {
        getByName("main") {
            // Strict compile-time channel isolation: Play builds never compile Direct updater code;
            // Direct builds never compile Play Core In-App Updates code.
            java.srcDir(if (isPlayChannel) "src/play/kotlin" else "src/direct/kotlin")
        }
    }

    androidResources {
        // Strip 80+ unused AndroidX translations; CyberMux officially ships English & Persian
        localeFilters += listOf("en", "fa")
    }

    val keystorePath = System.getenv("CYBERMUX_KEYSTORE_PATH")
    val keystorePassword = System.getenv("CYBERMUX_KEYSTORE_PASSWORD")
    val keyAlias = System.getenv("CYBERMUX_KEY_ALIAS")
    val keyPassword = System.getenv("CYBERMUX_KEY_PASSWORD")
    val hasSigningSecrets = !keystorePath.isNullOrBlank() &&
        file(keystorePath).exists() &&
        !keystorePassword.isNullOrBlank() &&
        !keyAlias.isNullOrBlank() &&
        !keyPassword.isNullOrBlank()

    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
        if (hasSigningSecrets) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    val isBundleTaskRequested = gradle.startParameter.taskNames.any { task ->
        task.contains("bundle", ignoreCase = true)
    }
    splits {
        abi {
            // Google Play splits ABIs natively from the AAB; AGP 8.13 requires disabling APK splits for bundle tasks.
            isEnable = !isBundleTaskRequested
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasSigningSecrets) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            // Exclude x86 (32-bit) where upstream Aether/sing-box have no binary, preventing universal APK leaks & crashes
            excludes += setOf("**/x86/**")
        }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/androidx/**",
                "org/bouncycastle/pqc/**",
                "org/bouncycastle/x509/**",
                "DebugProbesKt.bin"
            )
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        disable += setOf("ObsoleteLintCustomCheck", "GradleDependency", "NewerVersionAvailable")
    }
}

// Assign deterministic, distinct versionCode per ABI split so upgrades & split installs never collide
val abiVersionOffsets = mapOf(
    "armeabi-v7a" to 1,
    "arm64-v8a" to 2,
    "x86_64" to 3
)

androidComponents {
    onVariants { variant ->
        val baseCode = System.getenv("CYBERMUX_VERSION_CODE")?.toIntOrNull() ?: 20600
        variant.outputs.forEach { output ->
            val abiFilter = output.filters.find {
                it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI
            }?.identifier
            val offset = abiVersionOffsets[abiFilter] ?: 0
            output.versionCode.set(baseCode + offset)
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:security"))
    implementation(project(":core:localization"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":vpn:config"))
    implementation(project(":vpn:scanner"))
    implementation(project(":vpn:engines"))
    implementation(files("../vpn/engines/libs/hev-socks5-tunnel.aar"))
    implementation(files("../vpn/engines/libs/psiphontunnel.aar"))
    implementation(project(":feature:home"))
    implementation(project(":feature:cleanip"))
    implementation(project(":feature:cloudflare"))
    implementation(project(":feature:aether"))
    implementation(project(":feature:tor"))
    implementation(project(":feature:ai"))
    implementation(project(":feature:admin"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:telegram"))
    implementation(project(":feature:psiphon"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    // Google Play Core In-App Updates is included strictly in Google Play builds only.
    val depChannel = (
        providers.gradleProperty("cybermuxChannel").orNull
            ?: System.getenv("CYBERMUX_DISTRIBUTION_CHANNEL")
            ?: "play"
        ).trim().lowercase()
    if (depChannel == "play") {
        implementation(libs.play.app.update)
        implementation(libs.play.app.update.ktx)
    }

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
