# Kestrel is a plugin HOST (CloudStream / Hikari / Aniyomi / Nuvio / SkyStream): plugins are loaded
# later by name, so R8 cannot see which of our classes they use. Same approach as Hikari:
# shrink, but never rename.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,MethodParameters,Exceptions,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations

# Kestrel data that is read/written reflectively (Room, Gson, kotlinx.serialization)
-keep class com.kestrel.domain.** { *; }
-keep class com.kestrel.data.local.** { *; }
-keep class com.kestrel.data.remote.** { *; }
-keep class com.kestrel.pluginhost.** { *; }

# Host Activity & Application companion shims (CloudStream / Hikari plugins resolve these reflectively)
-keep class com.kestrel.app.MainActivity { *; }
-keep class com.kestrel.app.KestrelApplication { *; }
-keep class com.hikari.app.** { *; }
-keep class com.hikari.app.HikariApp { *; }
-keep class com.hikari.app.HikariApp$Companion { *; }
-keepclassmembers class com.hikari.app.HikariApp {
    public static ** Companion;
}

# Plugin APIs (see also :plugin-host consumer-rules.pro)
-keep class com.lagradost.** { *; }
-keep interface com.lagradost.** { *; }
-keep enum com.lagradost.** { *; }
-keep class com.hikari.** { *; }
-keep interface com.hikari.** { *; }
-keep enum com.hikari.** { *; }
-keep class eu.kanade.** { *; }
-keep interface eu.kanade.** { *; }
-keep enum eu.kanade.** { *; }
-keep class tachiyomi.** { *; }
-keep interface tachiyomi.** { *; }
-keep enum tachiyomi.** { *; }
-keep class ireader.** { *; }
-keep interface ireader.** { *; }
-keep enum ireader.** { *; }
-keep class uy.kohesive.injekt.** { *; }
-keep interface uy.kohesive.injekt.** { *; }
-keep class rx.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class com.dokar.quickjs.** { *; }
-keep class app.cash.quickjs.** { *; }

# Third-party libraries plugin bytecode links against by name
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep class kotlinx.datetime.** { *; }
-keep class kotlin.time.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class org.jsoup.** { *; }
-keep class com.fleeksoft.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class com.google.gson.** { *; }
-keep class io.ktor.** { *; }

# AndroidX / Material surfaces that CloudStream .cs3 BottomSheetDialogFragment / Preference settings UIs use
# (Prevents R8 full-mode NoSuchMethodError / InflateException crashes when opening plugin settings)
-keep class androidx.appcompat.** { *; }
-keep class androidx.fragment.** { *; }
-keep class androidx.recyclerview.** { *; }
-keep class androidx.preference.** { *; }
-keep class androidx.cardview.** { *; }
-keep class androidx.viewbinding.** { *; }
-keep class androidx.annotation.** { *; }
-keep class androidx.activity.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class androidx.webkit.** { *; }
-keep class androidx.media3.** { *; }
-keep class androidx.core.** { *; }
-keep class androidx.legacy.** { *; }
-keep class androidx.customview.** { *; }
-keep class androidx.cursoradapter.** { *; }
-keep class androidx.coordinatorlayout.** { *; }
-keep class androidx.constraintlayout.** { *; }
-keep class androidx.vectordrawable.** { *; }
-keep class androidx.transition.** { *; }
-keep class androidx.savedstate.** { *; }
-keep class androidx.arch.core.** { *; }
-keep class androidx.collection.** { *; }
-keep class androidx.loader.** { *; }
-keep class androidx.versionedparcelable.** { *; }
-keep class com.google.android.material.** { *; }

# Reflection anchors for XML-inflated plugin views, JS bridges, enums, Parcelables, and serializers
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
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
-dontwarn ireader.**
-dontwarn kotlinx.datetime.**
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
-dontwarn java.lang.management.**
-dontwarn jdk.dynalink.**
-dontwarn io.ktor.**
-dontwarn org.mozilla.javascript.**

# Media3 FFmpeg audio decoder (instantiated via reflection by DefaultRenderersFactory)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-dontwarn androidx.media3.decoder.ffmpeg.**

# Compose & Material3 / Material runtime classes used dynamically by .cs3 plugin ComposeView settings sheets
-keep class androidx.compose.** { *; }
-keep interface androidx.compose.** { *; }
-keep enum androidx.compose.** { *; }
-keep class androidx.lifecycle.viewmodel.compose.** { *; }
-dontwarn androidx.compose.**

# ktor-client-okhttp (IReader/Tsundoku runtime) pulls okhttp-sse:4.12, which references okhttp3.internal.Util
# that no longer exists in OkHttp 5.x. SSE is never used, so silence the missing-class check for it.
-dontwarn okhttp3.internal.Util
-dontwarn okhttp3.internal.sse.**
-dontwarn okhttp3.sse.**

# Echo extensions (.eapk/.apk) are loaded at runtime and bind to the official Echo common ABI by class name
-keep class dev.brahmkshatriya.echo.common.** { *; }
-dontwarn dev.brahmkshatriya.echo.**
# Chicory WebAssembly runtime (Aidoku .aix)
-keep class com.dylibso.chicory.** { *; }
-dontwarn com.dylibso.chicory.**
