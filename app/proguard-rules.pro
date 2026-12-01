# Keep JNI native bridge methods intact under R8
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.pyxelor.app.core.nativebridge.** { *; }
-keep class com.pyxelor.app.core.workers.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Google Tink / ErrorProne compile-time annotations
-dontwarn com.google.errorprone.annotations.**
