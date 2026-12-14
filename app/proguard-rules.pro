# ProGuard / R8 rules for AIO Mobile v5

# Keep @Keep annotated classes & members (Firestore DTOs, serialization helpers)
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Preserve WebView JavascriptInterface runtime bridges
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve kotlinx.serialization runtime & generated serializers
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** { *; }
-dontwarn kotlinx.serialization.json.**
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve Room entities, DAOs, and database
-keep class * extends androidx.room.RoomDatabase
-keep class com.example.data.local.** { *; }
-dontwarn androidx.room.**

# Preserve Firestore remote models & Firebase AI / Auth / AppCheck
-keep class com.example.data.remote.** { *; }
-keep class com.example.ai.**Model* { *; }
-keep class com.example.ai.**Response* { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.credentials.**
-dontwarn org.conscrypt.**

# Preserve Moshi adapters and JSON models
-keep class com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
    @com.squareup.moshi.JsonClass *;
}

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**

-keepattributes SourceFile,LineNumberTable
