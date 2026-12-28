# CyberMux R8 / ProGuard Keep Rules (Minimal & Precision-Targeted)

# Keep JNI native bridge for hev-socks5-tunnel (invoked from native C code)
-keep class hev.htproxy.TProxyService { *; }

# Psiphon tunnel-core (gomobile bind invokes these classes from native code via JNI)
-keep class ca.psiphon.** { *; }
-dontwarn ca.psiphon.**

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.cybermux.**$$serializer { *; }
-keepclassmembers class com.cybermux.** {
    *** Companion;
}
-keepclasseswithmembers class com.cybermux.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Remove verbose Android Log.d/v calls in release builds for privacy and smaller DEX
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# BouncyCastle & OkHttp optional platform class warnings (R8 still tree-shakes 95%+ unused BouncyCastle classes)
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
-dontwarn java.lang.management.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
