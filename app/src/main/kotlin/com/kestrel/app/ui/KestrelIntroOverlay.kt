// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.app.BuildConfig
import com.kestrel.core.designsystem.KestrelTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Polished cinematic intro overlay for both Android Phone and Android TV.
 *
 * - Runs on top of [com.kestrel.app.navigation.KestrelAppShell] without delaying
 *   home screen composition or background provider warm-up.
 * - Smoothly animates the "Kestrel" brand wordmark down from the top into center focus.
 * - Dynamically styles the leading "K" with [KestrelTheme.colors.accent] so it always
 *   matches the user's selected theme accent color (Red, Blue, Teal, Custom, etc.).
 * - Dynamically displays the installed application version underneath (never hardcoded).
 */
@Composable
fun KestrelIntroOverlay(
    isTvLayout: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val accent = colors.accent
    val canvasColor = if (colors.amoledBlack) Color(0xFF000000) else Color(0xFF090B10)
    val context = LocalContext.current
    val versionLabel = remember(context) { resolveInstalledVersionLabel(context) }

    val density = LocalDensity.current
    val initialDropPx = with(density) { (if (isTvLayout) -110.dp else -88.dp).toPx() }
    val versionDropPx = with(density) { (if (isTvLayout) -22.dp else -18.dp).toPx() }

    val brandOffsetY = remember { Animatable(initialDropPx) }
    val brandAlpha = remember { Animatable(0f) }
    val brandScale = remember { Animatable(0.94f) }
    val glowAlpha = remember { Animatable(0f) }
    val accentBarProgress = remember { Animatable(0f) }
    val versionOffsetY = remember { Animatable(versionDropPx) }
    val versionAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        // Phase 1: Soft ambient glow + prominent "Kestrel" drop-in from the top
        coroutineScope {
            launch {
                glowAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 520, easing = LinearOutSlowInEasing)
                )
            }
            launch {
                brandOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing)
                )
            }
            launch {
                brandAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 420, easing = LinearOutSlowInEasing)
                )
            }
            launch {
                brandScale.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing)
                )
            }
            launch {
                delay(220)
                accentBarProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing)
                )
            }
            launch {
                delay(260)
                versionOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
                )
            }
            launch {
                delay(260)
                versionAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 360, easing = LinearOutSlowInEasing)
                )
            }
        }

        // Phase 2: Brief hold so branding & version are clearly legible
        delay(560)

        // Phase 3: Smooth fade-out revealing the already-rendered app shell underneath
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 300, easing = FastOutLinearInEasing)
        )
        onFinished()
    }

    val titleSize = if (isTvLayout) 74.sp else 52.sp
    val accentKSize = if (isTvLayout) 82.sp else 58.sp
    val versionSize = if (isTvLayout) 16.sp else 13.sp
    val barWidth = if (isTvLayout) 136.dp else 96.dp
    val barHeight = if (isTvLayout) 3.5.dp else 3.dp
    val glowRadiusPx = with(density) { (if (isTvLayout) 340.dp else 220.dp).toPx() }

    val brandText = remember(accent, accentKSize, titleSize) {
        buildAnnotatedString {
            withStyle(
                SpanStyle(
                    color = accent,
                    fontSize = accentKSize,
                    fontWeight = FontWeight.Black,
                    shadow = Shadow(
                        color = accent.copy(alpha = 0.55f),
                        offset = Offset(0f, 0f),
                        blurRadius = 26f
                    )
                )
            ) {
                append("K")
            }
            withStyle(
                SpanStyle(
                    color = Color.White,
                    fontSize = titleSize,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.5.sp
                )
            ) {
                append("estrel")
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(canvasColor),
        contentAlignment = Alignment.Center
    ) {
        // Subtle cinematic radial accent aura behind the wordmark
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = glowAlpha.value * 0.32f }
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.45f),
                            accent.copy(alpha = 0.12f),
                            Color.Transparent
                        ),
                        radius = glowRadiusPx
                    )
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = brandText,
                style = TextStyle(letterSpacing = 1.2.sp),
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    translationY = brandOffsetY.value
                    alpha = brandAlpha.value
                    scaleX = brandScale.value
                    scaleY = brandScale.value
                }
            )

            Spacer(modifier = Modifier.height(if (isTvLayout) 14.dp else 10.dp))

            // Dynamic accent underline progress bar
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(barHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .graphicsLayer { alpha = brandAlpha.value }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = accentBarProgress.value.coerceIn(0f, 1f)
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.65f),
                                    accent,
                                    Color.White.copy(alpha = 0.85f)
                                )
                            )
                        )
                )
            }

            Spacer(modifier = Modifier.height(if (isTvLayout) 16.dp else 12.dp))

            Text(
                text = versionLabel,
                color = Color.White.copy(alpha = 0.62f),
                fontSize = versionSize,
                fontWeight = FontWeight.Medium,
                letterSpacing = 2.0.sp,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    translationY = versionOffsetY.value
                    alpha = versionAlpha.value
                }
            )
        }
    }
}

private fun resolveInstalledVersionLabel(context: Context): String {
    val pkgVersion = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        info.versionName?.trim().orEmpty()
    }.getOrDefault("")
    val resolved = pkgVersion.ifBlank { BuildConfig.VERSION_NAME.trim() }
    return if (resolved.isBlank()) "" else "v$resolved"
}
