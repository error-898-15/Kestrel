// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.content.Context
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
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

object KestrelImageLoading {

    /**
     * Controlled live by TV Advanced Settings -> "RGB565 Image Decoding".
     * When true, opaque TV posters & backdrops decode in 16-bit RGB_565 (~50% less RAM).
     */
    @Volatile
    var rgb565DecodingEnabled: Boolean = true

    fun install(context: Context, okHttpClient: OkHttpClient) {
        install(context) { okHttpClient }
    }

    fun install(context: Context, okHttpProvider: () -> OkHttpClient) {
        val appCtx = context.applicationContext
        // PERF: Register the SingletonImageLoader factory without constructing OkHttpClient,
        // thread pools, or disk caches on Application.onCreate() main thread.
        SingletonImageLoader.setSafe {
            val tvLowRam = TvDisplayPerformanceController.isLowRamTv(appCtx)
            // PERF: bigger in-memory poster cache -> scrolling back over rows never re-decodes posters.
            val memPercent = if (tvLowRam) 0.14 else 0.25
            // PERF: posters get their own dispatcher (same connection pool, DNS and cookies,
            // but separate and much higher concurrency limits so provider scrapes never starve posters).
            val imageThreadCounter = AtomicInteger(0)
            val imageExecutor = ThreadPoolExecutor(
                0, Int.MAX_VALUE, 60L, TimeUnit.SECONDS, SynchronousQueue(),
                ThreadFactory { task ->
                    Thread(
                        {
                            BackgroundThreadPriority.protectCurrentThread()
                            task.run()
                        },
                        "kestrel-img-${imageThreadCounter.incrementAndGet()}"
                    ).apply { isDaemon = true }
                }
            )
            val imageHttpClient = okHttpProvider().newBuilder()
                .dispatcher(
                    Dispatcher(imageExecutor).apply {
                        maxRequests = 96
                        maxRequestsPerHost = 24
                    }
                )
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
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
                        // PERF: bigger disk cache = far fewer re-downloads/re-decodes of posters.
                        .maxSizeBytes(250L * 1024L * 1024L)
                        .build()
                }
                .crossfade(120)
                .allowHardware(true)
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

    /**
     * Warms the memory + disk cache for a poster that is just off-screen, using the exact same
     * request shape as [rememberKestrelFadeRequest] so the real request is a memory-cache hit.
     */
    fun prefetchImage(
        context: Context,
        url: String?,
        headers: Map<String, String>,
        width: Int,
        height: Int
    ) {
        if (url.isNullOrBlank()) return
        val appCtx = context.applicationContext
        runCatching {
            val req = ImageRequest.Builder(appCtx)
                .data(url)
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
        if (url.isNullOrBlank()) return
        val appCtx = context.applicationContext
        runCatching {
            val req = ImageRequest.Builder(appCtx)
                .data(url)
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
    headers: Map<String, String>,
    width: Int,
    height: Int,
    crossfadeMs: Int = 0
): ImageRequest? {
    val context = LocalContext.current
    val useRgb565 = KestrelImageLoading.rgb565DecodingEnabled
    return remember(url, headers, width, height, crossfadeMs, useRgb565) {
        if (url.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(url)
                .size(width, height)
                // PERF: INEXACT lets Coil reuse an already cached bigger bitmap instead of re-decoding.
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(useRgb565)
                .crossfade(crossfadeMs)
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
const val POSTER_REQUEST_WIDTH = 280
const val POSTER_REQUEST_HEIGHT = 420

/**
 * Request for images that are shown through [KestrelFadeImage]: the card does its own (cheaper,
 * memory-cache aware) fade-in, so Coil's built-in crossfade is switched off to avoid two
 * animations fighting each other.
 */
@Composable
fun rememberKestrelFadeRequest(
    url: String?,
    headers: Map<String, String>,
    width: Int,
    height: Int
): ImageRequest? {
    val context = LocalContext.current
    return remember(url, headers, width, height) {
        if (url.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(url)
                .size(width, height)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(true)
                .crossfade(140)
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
    return remember(url, headers, width, height, fastScroll, useRgb565) {
        if (url.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(url)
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
    return remember(url, headers, retryNonce) {
        if (url.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(url)
                .size(Size.ORIGINAL)
                .apply {
                    if (retryNonce > 0) {
                        memoryCacheKey("${url}_$retryNonce")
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
