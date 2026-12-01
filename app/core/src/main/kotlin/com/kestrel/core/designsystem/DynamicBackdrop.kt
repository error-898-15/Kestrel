// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Dynamic, image-driven screen background.
 *
 * The hero / poster image of a screen is sampled once (tiny bitmap, so it is cheap), a
 * dominant hue is picked and turned into a calm, dark-enough tint that keeps white text
 * readable. The returned [State] animates smoothly whenever the image changes
 * (e.g. when the hero pager swipes) and falls back to the normal theme canvas colour when
 * the feature is disabled or no colour could be extracted.
 *
 * Read the returned state only inside draw lambdas (drawBehind / graphicsLayer) so the
 * animation never triggers recomposition.
 */
private object BackdropTintCache {
    val map = ConcurrentHashMap<String, Color>()
}

@Composable
fun rememberDynamicBackdropColor(
    imageUrl: String?,
    headers: Map<String, String> = emptyMap(),
    enabled: Boolean = true
): State<Color> {
    val context = LocalContext.current
    val base = KestrelTheme.colors.canvas

    // Keep the previous tint while the next one is being extracted -> no black flash on swipe.
    var tint by remember { mutableStateOf(imageUrl?.let { BackdropTintCache.map[it] }) }

    LaunchedEffect(imageUrl, enabled) {
        if (!enabled || imageUrl.isNullOrBlank()) return@LaunchedEffect
        val cached = BackdropTintCache.map[imageUrl]
        if (cached != null) {
            tint = cached
            return@LaunchedEffect
        }
        val extracted = extractBackdropTint(context, imageUrl, headers)
        if (extracted != null) {
            BackdropTintCache.map[imageUrl] = extracted
            tint = extracted
        }
    }

    val target = if (enabled) (tint ?: base) else base

    var segment by remember { mutableStateOf(target to target) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(target) {
        val (from, to) = segment
        if (target == to) return@LaunchedEffect
        val current = lerp(from, to, progress.value)
        progress.snapTo(0f)
        segment = current to target
        progress.animateTo(1f, tween(durationMillis = 700))
    }

    return remember {
        derivedStateOf {
            val (from, to) = segment
            lerp(from, to, progress.value)
        }
    }
}

private suspend fun extractBackdropTint(
    context: Context,
    url: String,
    headers: Map<String, String>
): Color? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(Size(96, 96))
        .allowHardware(false) // pixels must be readable
        .apply {
            if (headers.isNotEmpty()) {
                val hb = NetworkHeaders.Builder()
                headers.forEach { (k, v) -> hb[k] = v }
                httpHeaders(hb.build())
            }
        }
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    val image = (result as? SuccessResult)?.image ?: return@runCatching null
    withContext(Dispatchers.Default) {
        val bitmap = image.toBitmap()
        tintFromBitmap(bitmap)
    }
}.getOrNull()

/**
 * Picks the most "colourful" hue range of the bitmap and returns a muted dark tint of it.
 * Near-grayscale artwork produces a soft neutral dark tint instead.
 */
private fun tintFromBitmap(source: Bitmap): Color? {
    if (source.width <= 0 || source.height <= 0) return null
    val targetW = 48
    val targetH = max(1, (48f * source.height / source.width).toInt()).coerceAtMost(96)
    val bmp = if (source.width == targetW && source.height == targetH) source
    else Bitmap.createScaledBitmap(source, targetW, targetH, true)

    val pixels = IntArray(bmp.width * bmp.height)
    bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)

    val buckets = 24 // 15 degrees each
    val weight = FloatArray(buckets)
    val hueSum = FloatArray(buckets)
    val satSum = FloatArray(buckets)
    val valSum = FloatArray(buckets)

    var allValSum = 0f
    var allCount = 0
    val hsv = FloatArray(3)

    for (p in pixels) {
        android.graphics.Color.colorToHSV(p, hsv)
        val h = hsv[0]
        val s = hsv[1]
        val v = hsv[2]
        allValSum += v
        allCount++
        if (s < 0.12f || v < 0.15f) continue
        val w = s * v + 0.02f
        val b = min((h / 360f * buckets).toInt(), buckets - 1)
        weight[b] += w
        hueSum[b] += h * w
        satSum[b] += s * w
        valSum[b] += v * w
    }
    if (allCount == 0) return null

    val total = weight.sum()
    val avgValAll = allValSum / allCount

    // Mostly grayscale / very dark artwork -> neutral soft tint.
    if (total < allCount * 0.035f) {
        val v = (avgValAll * 0.5f).coerceIn(0.14f, 0.30f)
        return Color(android.graphics.Color.HSVToColor(floatArrayOf(220f, 0.05f, v)))
    }

    var best = 0
    for (i in 1 until buckets) if (weight[i] > weight[best]) best = i
    val w = weight[best]
    if (w <= 0f) return null

    val hue = hueSum[best] / w
    val avgSat = satSum[best] / w
    val avgVal = valSum[best] / w

    val s = (avgSat * 0.85f).coerceIn(0.20f, 0.58f)
    val v = (avgVal * 0.52f).coerceIn(0.26f, 0.44f)
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, s, v)))
}
