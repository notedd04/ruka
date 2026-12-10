# ProGuard / R8 rules for AIO Mobile v3
-dontoptimize

# Keep @Keep annotated classes & members (Firestore DTOs, serialization helpers)
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Preserve WebView JavascriptInterface runtime bridges
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve Room entities, DAOs, and database
-keep class androidx.room.** { *; }
-keep class com.example.data.local.*Entity { *; }
-dontwarn androidx.room.**

# Preserve Firestore remote models
-keep class com.example.data.remote.** { *; }

# Preserve Moshi adapters and JSON models
-keep class com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
}

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**

# Firebase & Google Services
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.credentials.**
-keepattributes SourceFile,LineNumberTable
