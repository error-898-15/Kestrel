# Kestrel is a plugin HOST (CloudStream / Hikari / Aniyomi / Nuvio / SkyStream): plugins are loaded
# later by name, so R8 cannot see which of our classes they use. Same approach as Hikari:
# shrink, but never rename.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,MethodParameters,Exceptions,RuntimeVisibleAnnotations

# Kestrel data that is read/written reflectively (Room, Gson, kotlinx.serialization)
-keep class com.kestrel.domain.** { *; }
-keep class com.kestrel.data.local.** { *; }
-keep class com.kestrel.data.remote.** { *; }
-keep class com.kestrel.pluginhost.** { *; }

# Plugin APIs (see also :plugin-host consumer-rules.pro)
-keep class com.lagradost.** { *; }
-keep class com.hikari.** { *; }
-keep class eu.kanade.** { *; }
-keep class tachiyomi.** { *; }
-keep class uy.kohesive.injekt.** { *; }
-keep class rx.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class com.dokar.quickjs.** { *; }
-keep class app.cash.quickjs.** { *; }

# kotlinx.serialization
-keep,includedescriptorclasses class **$$serializer { *; }
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# Baseline profile installer must survive shrinking
-keep class androidx.profileinstaller.** { *; }
-keep class androidx.startup.** { *; }

-dontwarn com.lagradost.**
-dontwarn com.hikari.**
-dontwarn eu.kanade.**
-dontwarn tachiyomi.**
-dontwarn uy.kohesive.injekt.**
-dontwarn com.dokar.quickjs.**
-dontwarn app.cash.quickjs.**
-dontwarn org.slf4j.**
-dontwarn org.apache.**
-dontwarn org.codehaus.**
-dontwarn javax.**
-dontwarn java.awt.**
-dontwarn java.beans.**
-dontwarn sun.misc.**
-dontwarn org.w3c.**
-dontwarn org.xml.**
-dontwarn org.ietf.**
-dontwarn org.jetbrains.**
-dontwarn androidx.**
-dontwarn com.google.android.material.**
-dontwarn org.brotli.**
-dontwarn com.squareup.zstd.**

# R8 "Missing classes" fix: these are desktop-JVM only classes that Android does not have.
# Rhino (org.mozilla.javascript) references jdk.dynalink, ktor references java.lang.management.
# They are never used on Android, so R8 can safely ignore them.
-dontwarn java.lang.management.**
-dontwarn jdk.dynalink.**
-dontwarn io.ktor.**
-dontwarn org.mozilla.javascript.**

# Media3 FFmpeg audio decoder (instantiated via reflection by DefaultRenderersFactory)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-dontwarn androidx.media3.decoder.ffmpeg.**
