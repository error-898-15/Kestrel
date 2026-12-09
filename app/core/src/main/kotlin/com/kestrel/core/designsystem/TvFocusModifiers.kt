// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kestrel.domain.model.AppDeviceMode

/**
 * When true (Advanced -> Fast Horizontal Navigation), TV focus scale and border transitions
 * drop from 110ms to 35ms for instant D-Pad key-repeat responsiveness across rows.
 */
val LocalTvFastNavigation = staticCompositionLocalOf { false }

@Composable
fun rememberIsTvLayout(deviceMode: AppDeviceMode): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(deviceMode, configuration.uiMode, context) {
        when (deviceMode) {
            AppDeviceMode.PHONE -> false
            AppDeviceMode.TV -> true
            AppDeviceMode.AUTO -> detectAndroidTv(context, configuration)
        }
    }
}

fun detectAndroidTv(context: Context, configuration: Configuration): Boolean {
    val uiModeType = configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    if (uiModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val pm = context.packageManager
    @Suppress("DEPRECATION")
    if (pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
        pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    ) {
        if (!pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) return true
    }
    return false
}

fun Modifier.tvFocusable(
    shape: Shape = RoundedCornerShape(14.dp),
    focusedScale: Float = 1.045f,
    focusedBorderColor: Color = Color.White,
    unfocusedBorderColor: Color = Color.Transparent,
    focusedBorderWidth: Dp = 2.5.dp,
    unfocusedBorderWidth: Dp = 1.dp,
    focusedBackground: Color? = null,
    unfocusedBackground: Color? = null,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    // Optional: when null, this modifier only draws the TV focus ring/scale and lets the
    // wrapped component (Button, IconButton, etc.) handle its own clicks and D-Pad center.
    onClick: (() -> Unit)? = null
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val fastNav = LocalTvFastNavigation.current
    val interactionSource = remember { MutableInteractionSource() }
    val latestOnFocused = rememberUpdatedState(onFocused)
    val latestOnClick = rememberUpdatedState(onClick)

    val scaleAnimMs = if (fastNav) 35 else 110
    val borderAnimMs = if (fastNav) 30 else 100

    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = tween(durationMillis = scaleAnimMs),
        label = "tvFocusScale"
    )
    val borderColorState = animateColorAsState(
        targetValue = if (isFocused) focusedBorderColor else unfocusedBorderColor,
        animationSpec = tween(durationMillis = borderAnimMs),
        label = "tvFocusBorder"
    )

    this
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .clip(shape)
        .drawBehind {
            val bg = if (isFocused) focusedBackground else unfocusedBackground
            if (bg != null) {
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(outline = outline, color = bg)
            }
        }
        .drawWithContent {
            drawContent()
            val borderColor = borderColorState.value
            if (borderColor.alpha > 0f) {
                val strokePx = (if (isFocused) focusedBorderWidth else unfocusedBorderWidth).toPx()
                if (strokePx > 0f) {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    drawOutline(
                        outline = outline,
                        color = borderColor,
                        style = Stroke(width = strokePx)
                    )
                }
            }
        }
        .onFocusChanged { focusState ->
            val nowFocused = focusState.isFocused || focusState.hasFocus
            if (nowFocused != isFocused) {
                isFocused = nowFocused
                if (nowFocused) {
                    latestOnFocused.value?.invoke()
                }
            }
        }
        .then(
            if (onClick != null) {
                Modifier
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp &&
                            (event.key == Key.DirectionCenter ||
                                event.key == Key.Enter ||
                                event.key == Key.NumPadEnter)
                        ) {
                            latestOnClick.value?.invoke()
                            true
                        } else {
                            false
                        }
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { latestOnClick.value?.invoke() }
                    )
            } else {
                Modifier
            }
        )
}

@Composable
fun TvFocusableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    focusedScale: Float = 1.03f,
    focusedBorderColor: Color = Color.White,
    unfocusedBorderColor: Color = KestrelTheme.colors.borderSubtle,
    focusedBackground: Color = KestrelTheme.colors.surfaceHigh,
    unfocusedBackground: Color = KestrelTheme.colors.surfaceLow,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    content: @Composable (isFocused: Boolean) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = shape,
                focusedScale = focusedScale,
                focusedBorderColor = focusedBorderColor,
                unfocusedBorderColor = unfocusedBorderColor,
                focusedBackground = focusedBackground,
                unfocusedBackground = unfocusedBackground,
                focusRequester = focusRequester,
                onFocused = {
                    isFocused = true
                    onFocused?.invoke()
                },
                onClick = onClick
            )
            .padding(0.dp)
    ) {
        content(isFocused)
    }
}

val LocalTvOpenSidebar = staticCompositionLocalOf<(() -> Unit)?> { null }
