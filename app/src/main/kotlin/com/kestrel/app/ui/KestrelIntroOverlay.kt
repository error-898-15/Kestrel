// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.app.BuildConfig
import com.kestrel.core.designsystem.KestrelTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val KESTREL_LETTERS = listOf("K", "e", "s", "t", "r", "e", "l")

/**
 * Polished ~4-second cinematic intro overlay for both Android Phone and Android TV.
 *
 * - Draws immediately on frame 1 (before heavy app shell / ViewModel initialization) so there is
 *   no multi-second black screen on cold start.
 * - Drops each letter of "Kestrel" smoothly from the top into center alignment with staggered
 *   spring physics, inspired by the Flix Vision intro experience.
 * - Dynamically styles the leading "K" with [KestrelTheme.colors.accent] so it always matches
 *   the user's selected theme accent color (Red, Blue, Teal, Custom, etc.).
 * - Dynamically displays the actual installed application version underneath (never hardcoded)
 *   alongside a subtle loading indicator while Home loads cleanly in the background.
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
    val letterDropPx = with(density) { (if (isTvLayout) -220.dp else -170.dp).toPx() }
    val versionDropPx = with(density) { (if (isTvLayout) -24.dp else -18.dp).toPx() }

    val letterOffsets = remember { List(KESTREL_LETTERS.size) { Animatable(letterDropPx) } }
    val letterAlphas = remember { List(KESTREL_LETTERS.size) { Animatable(0f) } }
    val letterScales = remember { List(KESTREL_LETTERS.size) { Animatable(1.18f) } }
    val glowAlpha = remember { Animatable(0f) }
    val accentBarProgress = remember { Animatable(0f) }
    val versionOffsetY = remember { Animatable(versionDropPx) }
    val versionAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        // Phase 1 (~1.25s): Soft ambient aura + staggered top-down letter drop ("K" -> "l")
        coroutineScope {
            launch {
                glowAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 900, easing = LinearOutSlowInEasing)
                )
            }
            KESTREL_LETTERS.indices.forEach { index ->
                val startDelay = 90L + index * 95L
                launch {
                    delay(startDelay)
                    launch {
                        letterAlphas[index].animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 320, easing = LinearOutSlowInEasing)
                        )
                    }
                    launch {
                        letterOffsets[index].animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.68f,
                                stiffness = Spring.StiffnessLow
                            )
                        )
                    }
                    launch {
                        letterScales[index].animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
                        )
                    }
                }
            }

            // Phase 2 (~1.1s–1.8s): Accent bar sweep + version & loader reveal underneath
            launch {
                delay(920L)
                accentBarProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
                )
            }
            launch {
                delay(1_100L)
                launch {
                    versionOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    versionAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 460, easing = LinearOutSlowInEasing)
                    )
                }
            }
        }

        // Phase 3 (~1.85s hold -> total ~3.55s): Hold cleanly while Home loads behind overlay
        delay(1_700L)

        // Phase 4 (450ms fade-out -> total ~4.0s): Smooth dissolve into the ready Home screen
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 450, easing = FastOutLinearInEasing)
        )
        onFinished()
    }

    val titleSize = if (isTvLayout) 78.sp else 54.sp
    val accentKSize = if (isTvLayout) 86.sp else 60.sp
    val versionSize = if (isTvLayout) 16.sp else 13.sp
    val barWidth = if (isTvLayout) 164.dp else 118.dp
    val barHeight = if (isTvLayout) 3.5.dp else 3.dp
    val glowRadiusPx = with(density) { (if (isTvLayout) 380.dp else 240.dp).toPx() }
    val accentShadow = remember(accent) {
        Shadow(
            color = accent.copy(alpha = 0.65f),
            offset = Offset(0f, 0f),
            blurRadius = 30f
        )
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
                .graphicsLayer { alpha = glowAlpha.value * 0.34f }
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.48f),
                            accent.copy(alpha = 0.14f),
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
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                KESTREL_LETTERS.forEachIndexed { index, letter ->
                    val isLeadingK = index == 0
                    Text(
                        text = letter,
                        style = if (isLeadingK) {
                            TextStyle(
                                color = accent,
                                fontSize = accentKSize,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp,
                                shadow = accentShadow
                            )
                        } else {
                            TextStyle(
                                color = Color.White,
                                fontSize = titleSize,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.6.sp
                            )
                        },
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer {
                            translationY = letterOffsets[index].value
                            alpha = letterAlphas[index].value
                            val s = letterScales[index].value
                            scaleX = s
                            scaleY = s
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isTvLayout) 16.dp else 12.dp))

            // Dynamic accent underline progress bar
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(barHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .graphicsLayer { alpha = letterAlphas.first().value }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = accentBarProgress.value.coerceIn(0f, 1f)
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.65f),
                                    accent,
                                    Color.White.copy(alpha = 0.88f)
                                )
                            )
                        )
                )
            }

            Spacer(modifier = Modifier.height(if (isTvLayout) 18.dp else 14.dp))

            Text(
                text = versionLabel,
                color = Color.White.copy(alpha = 0.68f),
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

        // Subtle Flix Vision-style bottom loader indicator while home initializes underneath
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isTvLayout) 44.dp else 40.dp)
                .graphicsLayer { alpha = versionAlpha.value * 0.78f },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                color = accent,
                trackColor = Color.White.copy(alpha = 0.14f),
                strokeWidth = if (isTvLayout) 2.6.dp else 2.2.dp,
                modifier = Modifier.size(if (isTvLayout) 24.dp else 20.dp)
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
