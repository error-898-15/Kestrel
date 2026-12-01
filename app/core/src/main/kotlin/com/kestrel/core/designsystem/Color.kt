// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.kestrel.domain.model.AppAppearanceSettings
import com.kestrel.domain.model.AppThemePreset

@Immutable
data class KestrelColorTokens(
    val canvas: Color = Color(0xFF000000),
    val surfaceLow: Color = Color(0xFF111216),
    val surface: Color = Color(0xFF181920),
    val surfaceHigh: Color = Color(0xFF22242E),
    val borderSubtle: Color = Color(0xFF262834),
    val borderStrong: Color = Color(0xFF3A3E50),
    val textPrimary: Color = Color(0xFFF5F5F7),
    val textSecondary: Color = Color(0xFFA0A4B4),
    val textMuted: Color = Color(0xFF6B7082),
    val accent: Color = Color(0xFFE53935),
    val onAccent: Color = Color.White,
    val accentDim: Color = Color(0xFF2B1416),
    val accentBorder: Color = Color(0x66E53935),
    val accentAmber: Color = Color(0xFFE53935),
    val accentAmberDim: Color = Color(0x33E53935),
    val accentTeal: Color = Color(0xFF2DD4BF),
    val accentTealDim: Color = Color(0x292DD4BF),
    val statusSuccess: Color = Color(0xFF34D399),
    val statusWarning: Color = Color(0xFFFBBF24),
    val statusError: Color = Color(0xFFF87171),
    val statusErrorDim: Color = Color(0x29F87171),
    val scrim: Color = Color(0xCC06080C),
    val amoledBlack: Boolean = true
)

val DefaultKestrelColors = KestrelColorTokens()

fun parseAccentHex(hex: String, fallback: Color = Color(0xFFEC2E47)): Color {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6 && clean.length != 8) return fallback
    val value = clean.toLongOrNull(16) ?: return fallback
    val argb = if (clean.length == 6) (0xFF000000L or value) else value
    return Color(argb)
}

fun computeOnAccent(accent: Color): Color =
    if (accent.luminance() > 0.56f) Color(0xFF0A0A0D) else Color.White

fun kestrelColorTokensFor(appearance: AppAppearanceSettings): KestrelColorTokens {
    val accent = when (appearance.themePreset) {
        AppThemePreset.CUSTOM -> parseAccentHex(appearance.customAccentHex)
        else -> Color(appearance.themePreset.swatchHex)
    }
    val onAccent = computeOnAccent(accent)
    val amoled = appearance.amoledBlack

    return KestrelColorTokens(
        canvas = if (amoled) Color(0xFF000000) else Color(0xFF0C0E14),
        surfaceLow = if (amoled) Color(0xFF101116) else Color(0xFF141822),
        surface = if (amoled) Color(0xFF171920) else Color(0xFF1C2230),
        surfaceHigh = if (amoled) Color(0xFF222530) else Color(0xFF272F42),
        borderSubtle = if (amoled) Color(0xFF242632) else Color(0xFF2D364B),
        borderStrong = if (amoled) Color(0xFF383C4D) else Color(0xFF424E6A),
        textPrimary = Color(0xFFF5F5F7),
        textSecondary = Color(0xFFA0A5B6),
        textMuted = Color(0xFF6B7084),
        accent = accent,
        onAccent = onAccent,
        accentDim = accent.copy(alpha = 0.18f),
        accentBorder = accent.copy(alpha = 0.48f),
        accentAmber = accent,
        accentAmberDim = accent.copy(alpha = 0.20f),
        accentTeal = Color(0xFF2DD4BF),
        accentTealDim = Color(0x292DD4BF),
        statusSuccess = Color(0xFF34D399),
        statusWarning = Color(0xFFFBBF24),
        statusError = Color(0xFFF87171),
        statusErrorDim = Color(0x29F87171),
        scrim = Color(0xCC06080C),
        amoledBlack = amoled
    )
}

fun kestrelDarkColorSchemeFor(tokens: KestrelColorTokens): ColorScheme = darkColorScheme(
    primary = tokens.accent,
    onPrimary = tokens.onAccent,
    primaryContainer = tokens.accentDim,
    onPrimaryContainer = tokens.accent,
    secondary = tokens.accentTeal,
    onSecondary = Color(0xFF04201C),
    secondaryContainer = tokens.accentTealDim,
    onSecondaryContainer = tokens.accentTeal,
    background = tokens.canvas,
    onBackground = tokens.textPrimary,
    surface = tokens.surfaceLow,
    onSurface = tokens.textPrimary,
    surfaceVariant = tokens.surface,
    onSurfaceVariant = tokens.textSecondary,
    surfaceContainerLowest = tokens.canvas,
    surfaceContainerLow = tokens.surfaceLow,
    surfaceContainer = tokens.surface,
    surfaceContainerHigh = tokens.surfaceHigh,
    outline = tokens.borderStrong,
    outlineVariant = tokens.borderSubtle,
    error = tokens.statusError,
    onError = Color(0xFF2B0606),
    errorContainer = tokens.statusErrorDim,
    onErrorContainer = tokens.statusError,
    scrim = tokens.scrim
)

val KestrelDarkColorScheme = kestrelDarkColorSchemeFor(DefaultKestrelColors)
