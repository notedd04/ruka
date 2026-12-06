# ProGuard / R8 rules for AIO Mobile

# Preserve Room entities, DAOs, and database
-keep class androidx.room.** { *; }
-dontwarn androidx.room.**

# Preserve Moshi adapters and JSON models
-keep class com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
}

# Preserve App models, DAOs, ViewModel state, and database entities
-keep class com.example.data.local.** { *; }
-keep class com.example.data.remote.** { *; }
-keep class com.example.ai.** { *; }
-keep class com.example.core.** { *; }
-keep class com.example.engine.** { *; }
-keep class com.example.voice.** { *; }
-keep class com.example.viewmodel.** { *; }
-keep class com.example.ui.** { *; }

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**

# Firebase & Google Services
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.credentials.**
-keepattributes SourceFile,LineNumberTable
