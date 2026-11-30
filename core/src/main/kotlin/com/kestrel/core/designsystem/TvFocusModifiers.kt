// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
import kotlinx.coroutines.launch

/**
 * Resolves whether Kestrel should render the TV remote-first UI or the touch-first Phone UI.
 * - AUTO checks Android TV UI mode / Leanback feature.
 * - PHONE forces the existing Phone UI regardless of screen size.
 * - TV forces the TV remote UI even on phones or tablets.
 */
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
        // Guard against tablets/phones that report Leanback without touchscreen
        if (!pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) return true
    }
    return false
}

/**
 * Remote-optimized D-Pad focus modifier for Android TV cards, pills, and settings rows.
 * Handles:
 * - Crisp scale animation on focus
 * - High-contrast border glow (white or theme accent)
 * - Automatic BringIntoView scrolling so focused items never hide off-screen
 * - DPAD_CENTER / ENTER key activation alongside touch click
 */
@OptIn(ExperimentalFoundationApi::class)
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
    onClick: () -> Unit
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "tvFocusScale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) focusedBorderColor else unfocusedBorderColor,
        label = "tvFocusBorder"
    )

    val bgColor = if (isFocused) focusedBackground else unfocusedBackground

    this
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .bringIntoViewRequester(bringIntoViewRequester)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .then(if (bgColor != null) Modifier.background(bgColor) else Modifier)
        .border(
            width = if (isFocused) focusedBorderWidth else unfocusedBorderWidth,
            color = borderColor,
            shape = shape
        )
        .onFocusChanged { focusState ->
            val nowFocused = focusState.isFocused || focusState.hasFocus
            if (nowFocused != isFocused) {
                isFocused = nowFocused
                if (nowFocused) {
                    onFocused?.invoke()
                    coroutineScope.launch {
                        bringIntoViewRequester.bringIntoView()
                    }
                }
            }
        }
        .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyUp &&
                (event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter)
            ) {
                onClick()
                true
            } else {
                false
            }
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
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

/**
 * Provided by the TV full-screen overlay sidebar shell so top-level TV screens can open
 * the navigation sidebar from a top-left breadcrumb pill (e.g. `< Home`, `< Search`).
 */
val LocalTvOpenSidebar = staticCompositionLocalOf<(() -> Unit)?> { null }
