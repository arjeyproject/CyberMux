# CyberMux R8 / ProGuard Keep Rules

# Keep JNI native bridges
-keep class hev.htproxy.TProxyService { *; }
-keep class com.wireguard.android.backend.** { *; }
-keep class org.torproject.jni.** { *; }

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

# BouncyCastle crypto primitives used dynamically
-keep class org.bouncycastle.crypto.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
-dontwarn java.lang.management.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
