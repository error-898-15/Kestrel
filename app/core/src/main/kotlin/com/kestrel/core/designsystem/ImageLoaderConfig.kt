// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.content.Context
import android.os.Process
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Size
import com.kestrel.core.perf.BackgroundThreadPriority
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

object KestrelImageLoading {

    private const val IMAGE_BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /**
     * When true, opaque posters & backdrops decode in 16-bit RGB_565 (~50% less RAM & 2x faster
     * GPU texture upload on 120Hz/160Hz screens).
     */
    @Volatile
    var rgb565DecodingEnabled: Boolean = true

    fun normalizeImageUrl(rawUrl: String?): String? {
        val clean = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when {
            clean.startsWith("//") -> "https:$clean"
            else -> clean
        }
    }

    fun install(context: Context, okHttpClient: OkHttpClient) {
        install(context) { okHttpClient }
    }

    fun install(context: Context, okHttpProvider: () -> OkHttpClient) {
        val appCtx = context.applicationContext
        // PERF: Register SingletonImageLoader lazily without touching disk caches or OkHttp
        // on Application.onCreate() main thread -> eliminates cold-start lag.
        SingletonImageLoader.setSafe {
            val tvLowRam = TvDisplayPerformanceController.isLowRamTv(appCtx)
            val memPercent = if (tvLowRam) 0.16 else 0.28
            val imageThreadCounter = AtomicInteger(0)
            // Keep decode/network workers at background priority so Compose UI & RenderThread
            // never miss a 6.25ms frame deadline on 160Hz displays.
            val imageExecutor = ThreadPoolExecutor(
                3, 6, 45L, TimeUnit.SECONDS, LinkedBlockingQueue(),
                ThreadFactory { task ->
                    Thread(
                        {
                            runCatching {
                                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                            }
                            BackgroundThreadPriority.protectCurrentThread()
                            task.run()
                        },
                        "kestrel-img-${imageThreadCounter.incrementAndGet()}"
                    ).apply {
                        isDaemon = true
                        priority = Thread.MIN_PRIORITY + 1
                    }
                }
            ).apply { allowCoreThreadTimeOut(true) }

            val imageHttpClient = okHttpProvider().newBuilder()
                .dispatcher(
                    Dispatcher(imageExecutor).apply {
                        maxRequests = 40
                        maxRequestsPerHost = 10
                    }
                )
                .addInterceptor { chain ->
                    val original = chain.request()
                    val builder = original.newBuilder()
                    if (original.header("User-Agent").isNullOrBlank()) {
                        builder.header("User-Agent", IMAGE_BROWSER_UA)
                    }
                    if (original.header("Accept").isNullOrBlank()) {
                        builder.header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    }
                    chain.proceed(builder.build())
                }
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .build()

            ImageLoader.Builder(appCtx)
                .components {
                    add(OkHttpNetworkFetcherFactory(callFactory = { imageHttpClient }))
                }
                .memoryCache {
                    MemoryCache.Builder()
                        .maxSizePercent(appCtx, memPercent)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(appCtx.cacheDir, "image_cache"))
                        .maxSizeBytes(300L * 1024L * 1024L)
                        .build()
                }
                .crossfade(false)
                .allowHardware(true)
                .allowRgb565(true)
                .build()
        }
    }

    fun trimMemoryForTvPlayback(context: Context) {
        runCatching {
            SingletonImageLoader.get(context.applicationContext).memoryCache?.clear()
        }
    }

    fun diskCacheSizeBytes(context: Context): Long {
        return runCatching {
            val dir = File(context.applicationContext.cacheDir, "image_cache")
            if (!dir.exists()) 0L
            else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    fun clearAllCaches(context: Context): Long {
        val appCtx = context.applicationContext
        val freedBytes = diskCacheSizeBytes(appCtx)
        runCatching {
            val loader = SingletonImageLoader.get(appCtx)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        runCatching {
            val dir = File(appCtx.cacheDir, "image_cache")
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
        return freedBytes
    }

    fun prefetchImage(
        context: Context,
        url: String?,
        headers: Map<String, String>,
        width: Int,
        height: Int
    ) {
        val cleanUrl = normalizeImageUrl(url) ?: return
        val appCtx = context.applicationContext
        runCatching {
            val req = ImageRequest.Builder(appCtx)
                .data(cleanUrl)
                .size(width, height)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(true)
                .crossfade(false)
                .apply {
                    if (headers.isNotEmpty()) {
                        val hb = NetworkHeaders.Builder()
                        headers.forEach { (k, v) -> hb[k] = v }
                        httpHeaders(hb.build())
                    }
                }
                .build()
            SingletonImageLoader.get(appCtx).enqueue(req)
        }
    }

    fun prefetchTvImage(
        context: Context,
        url: String?,
        headers: Map<String, String>,
        width: Int,
        height: Int
    ) {
        val cleanUrl = normalizeImageUrl(url) ?: return
        val appCtx = context.applicationContext
        runCatching {
            val req = ImageRequest.Builder(appCtx)
                .data(cleanUrl)
                .size(width, height)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(rgb565DecodingEnabled)
                .crossfade(false)
                .apply {
                    if (headers.isNotEmpty()) {
                        val hb = NetworkHeaders.Builder()
                        headers.forEach { (k, v) -> hb[k] = v }
                        httpHeaders(hb.build())
                    }
                }
                .build()
            SingletonImageLoader.get(appCtx).enqueue(req)
        }
    }
}

@Composable
fun rememberKestrelImageRequest(
    url: String?,
    headers: Map<String, String> = emptyMap(),
    width: Int = 512,
    height: Int = 512,
    crossfade: Boolean = false
): ImageRequest? {
    val context = LocalContext.current
    val cleanUrl = KestrelImageLoading.normalizeImageUrl(url)
    return remember(cleanUrl, headers, width, height, crossfade) {
        if (cleanUrl == null) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(cleanUrl)
                .size(width, height)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(true)
                .crossfade(if (crossfade) 90 else 0)
                .apply {
                    if (headers.isNotEmpty()) {
                        val hb = NetworkHeaders.Builder()
                        headers.forEach { (k, v) -> hb[k] = v }
                        httpHeaders(hb.build())
                    }
                }
                .build()
        }
    }
}

/** Poster / thumbnail size used by [MediaPosterCard] (2:3). */
const val POSTER_REQUEST_WIDTH = 260
const val POSTER_REQUEST_HEIGHT = 390

@Composable
fun rememberKestrelFadeRequest(
    url: String?,
    headers: Map<String, String>,
    width: Int,
    height: Int
): ImageRequest? {
    val context = LocalContext.current
    val cleanUrl = KestrelImageLoading.normalizeImageUrl(url)
    return remember(cleanUrl, headers, width, height) {
        if (cleanUrl == null) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(cleanUrl)
                .size(width, height)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(true)
                .crossfade(false)
                .apply {
                    if (headers.isNotEmpty()) {
                        val hb = NetworkHeaders.Builder()
                        headers.forEach { (k, v) -> hb[k] = v }
                        httpHeaders(hb.build())
                    }
                }
                .build()
        }
    }
}

@Composable
fun rememberKestrelTvImageRequest(
    url: String?,
    headers: Map<String, String>,
    width: Int,
    height: Int,
    fastScroll: Boolean = false
): ImageRequest? {
    val context = LocalContext.current
    val useRgb565 = KestrelImageLoading.rgb565DecodingEnabled
    val cleanUrl = KestrelImageLoading.normalizeImageUrl(url)
    return remember(cleanUrl, headers, width, height, fastScroll, useRgb565) {
        if (cleanUrl == null) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(cleanUrl)
                .size(width, height)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(useRgb565)
                .crossfade(if (fastScroll) 0 else 80)
                .apply {
                    if (headers.isNotEmpty()) {
                        val hb = NetworkHeaders.Builder()
                        headers.forEach { (k, v) -> hb[k] = v }
                        httpHeaders(hb.build())
                    }
                }
                .build()
        }
    }
}

@Composable
fun rememberKestrelOriginalImageRequest(
    url: String?,
    headers: Map<String, String>,
    retryNonce: Int = 0
): ImageRequest? {
    val context = LocalContext.current
    val cleanUrl = KestrelImageLoading.normalizeImageUrl(url)
    return remember(cleanUrl, headers, retryNonce) {
        if (cleanUrl == null) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(cleanUrl)
                .size(Size.ORIGINAL)
                .apply {
                    if (retryNonce > 0) {
                        memoryCacheKey("${cleanUrl}_$retryNonce")
                    }
                    if (headers.isNotEmpty()) {
                        val hb = NetworkHeaders.Builder()
                        headers.forEach { (k, v) -> hb[k] = v }
                        httpHeaders(hb.build())
                    }
                }
                .build()
        }
    }
}
