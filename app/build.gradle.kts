plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.cybermux.app"
    compileSdk = 36

    val baseVersionCode = System.getenv("CYBERMUX_VERSION_CODE")?.toIntOrNull() ?: 20100
    val resolvedVersionName = System.getenv("CYBERMUX_VERSION_NAME") ?: "2.1.0"

    defaultConfig {
        applicationId = "com.cybermux.vpn"
        minSdk = 29
        targetSdk = 35
        versionCode = baseVersionCode
        versionName = resolvedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    splits {
        abi {
            isEnable = true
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
        val baseCode = System.getenv("CYBERMUX_VERSION_CODE")?.toIntOrNull() ?: 20100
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

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
