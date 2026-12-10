# Preserve CloudStream, Hikari, Injekt, and Tachiyomi/Aniyomi plugin API classes under original package names for runtime DexClassLoader / PathClassLoader resolution
-keep class com.lagradost.cloudstream3.** { *; }
-keep interface com.lagradost.cloudstream3.** { *; }
-keep enum com.lagradost.cloudstream3.** { *; }
-keep class com.lagradost.api.** { *; }
-keep class com.lagradost.nicehttp.** { *; }
-keep class com.hikari.ext.** { *; }
-keep interface com.hikari.ext.** { *; }
-keep enum com.hikari.ext.** { *; }
-keep class com.hikari.app.** { *; }
-keep class com.hikari.app.HikariApp { *; }
-keep class com.hikari.app.HikariApp$Companion { *; }
-keepclassmembers class com.hikari.app.HikariApp {
    public static ** Companion;
}
-keep class eu.kanade.tachiyomi.** { *; }
-keep interface eu.kanade.tachiyomi.** { *; }
-keep enum eu.kanade.tachiyomi.** { *; }
-keep class uy.kohesive.injekt.** { *; }
-keep interface uy.kohesive.injekt.** { *; }
-keep class rx.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class com.google.gson.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class org.jsoup.** { *; }
-keep class com.fleeksoft.ksoup.** { *; }
-keep class io.ktor.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep class kotlinx.datetime.** { *; }
-keep class kotlin.time.** { *; }

# Keep AndroidX & Material UI classes used reflectively / via XML inflation inside plugin settings sheets
-keep class androidx.appcompat.** { *; }
-keep class androidx.fragment.** { *; }
-keep class androidx.recyclerview.** { *; }
-keep class androidx.preference.** { *; }
-keep class androidx.cardview.** { *; }
-keep class androidx.core.** { *; }
-keep class androidx.constraintlayout.** { *; }
-keep class androidx.coordinatorlayout.** { *; }
-keep class com.google.android.material.** { *; }
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keepclasseswithmembers class * {
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,MethodParameters,Exceptions
-dontwarn com.lagradost.cloudstream3.**
-dontwarn com.hikari.**
-dontwarn eu.kanade.**
-dontwarn uy.kohesive.injekt.**
-dontwarn com.google.android.material.**
-dontwarn androidx.**

# Compose & Material3 / Material runtime classes used dynamically by .cs3 plugin ComposeView settings sheets
-keep class androidx.compose.** { *; }
-keep interface androidx.compose.** { *; }
-keep enum androidx.compose.** { *; }
-keep class androidx.lifecycle.viewmodel.compose.** { *; }
-dontwarn androidx.compose.**

# IReader native novel extension runtime shims (ireader.core.*) - IReader APKs resolve these by original package name via PathClassLoader
-keep class ireader.** { *; }
-keep interface ireader.** { *; }
-keep enum ireader.** { *; }
-dontwarn ireader.**
-dontwarn io.ktor.**
-dontwarn com.fleeksoft.ksoup.**
-dontwarn kotlinx.datetime.**
