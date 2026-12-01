// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf

val LocalKestrelColors = staticCompositionLocalOf { DefaultKestrelColors }
val LocalKestrelSpacing = staticCompositionLocalOf { DefaultKestrelSpacing }

object KestrelTheme {
    val colors: KestrelColorTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalKestrelColors.current

    val spacing: KestrelSpacingTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalKestrelSpacing.current
}

@Composable
fun KestrelTheme(
    colors: KestrelColorTokens = DefaultKestrelColors,
    spacing: KestrelSpacingTokens = DefaultKestrelSpacing,
    typography: Typography = KestrelTypography,
    content: @Composable () -> Unit
) {
    val colorScheme = remember(colors) { kestrelDarkColorSchemeFor(colors) }
    CompositionLocalProvider(
        LocalKestrelColors provides colors,
        LocalKestrelSpacing provides spacing
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = KestrelShapes,
            content = content
        )
    }
}
