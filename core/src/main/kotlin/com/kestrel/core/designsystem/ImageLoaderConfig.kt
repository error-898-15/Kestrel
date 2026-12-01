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
import okhttp3.OkHttpClient
import java.io.File

object KestrelImageLoading {

    fun install(context: Context, okHttpClient: OkHttpClient) {
        val appCtx = context.applicationContext
        val tvLowRam = TvDisplayPerformanceController.isLowRamTv(appCtx)
        val memPercent = if (tvLowRam) 0.14 else 0.20
        SingletonImageLoader.setSafe {
            ImageLoader.Builder(appCtx)
                .components {
                    add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
                }
                .memoryCache {
                    MemoryCache.Builder()
                        .maxSizePercent(appCtx, memPercent)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(appCtx.cacheDir, "image_cache"))
                        .maxSizeBytes(100L * 1024L * 1024L)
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
}

@Composable
fun rememberKestrelImageRequest(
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
    return remember(url, headers, width, height, fastScroll) {
        if (url.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(url)
                .size(width, height)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(true)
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
