// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.kestrel.domain.model.AppAppearanceSettings
import com.kestrel.domain.model.AppThemeMode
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
    val amoledBlack: Boolean = true,
    val isLightTheme: Boolean = false,
    val useWhiteRepoCards: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.BLACK
) {
    /**
     * Produces the crisp White-Card-on-Deep-Backdrop token set used by the Repo Installs,
     * Plugin Download, and Novels & Manga Download screens when Purple Theme or White Theme
     * is active — matching the clean high-contrast white card layout.
     */
    fun forRepoCardScope(): KestrelColorTokens {
        if (!useWhiteRepoCards && !isLightTheme) return this
        val cardAccent = if (themeMode == AppThemeMode.PURPLE) Color(0xFF7C3AED) else accent
        return copy(
            surfaceLow = Color(0xFFFFFFFF),
            surface = Color(0xFFF4F5F8),
            surfaceHigh = Color(0xFFECEFF5),
            borderSubtle = Color(0xFFE2E6F0),
            borderStrong = Color(0xFFCBD2E0),
            textPrimary = Color(0xFF111216),
            textSecondary = Color(0xFF565C6E),
            textMuted = Color(0xFF7B8194),
            accent = cardAccent,
            onAccent = Color.White,
            accentDim = cardAccent.copy(alpha = 0.12f),
            accentBorder = cardAccent.copy(alpha = 0.42f),
            isLightTheme = true
        )
    }
}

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

fun kestrelColorTokensFor(
    appearance: AppAppearanceSettings,
    systemInDarkTheme: Boolean = true
): KestrelColorTokens {
    val resolvedMode = when (appearance.themeMode) {
        AppThemeMode.SYSTEM -> if (systemInDarkTheme) AppThemeMode.BLACK else AppThemeMode.WHITE
        else -> appearance.themeMode
    }
    val userAccent = when (appearance.themePreset) {
        AppThemePreset.CUSTOM -> parseAccentHex(appearance.customAccentHex)
        else -> Color(appearance.themePreset.swatchHex)
    }

    return when (resolvedMode) {
        AppThemeMode.WHITE -> {
            val lightAccent = if (userAccent.luminance() > 0.78f) Color(0xFF181A20) else userAccent
            val onAccent = computeOnAccent(lightAccent)
            KestrelColorTokens(
                canvas = Color(0xFFF5F6FA),
                surfaceLow = Color(0xFFFFFFFF),
                surface = Color(0xFFEEF0F6),
                surfaceHigh = Color(0xFFE4E7F0),
                borderSubtle = Color(0xFFDDE2EE),
                borderStrong = Color(0xFFC4CCD9),
                textPrimary = Color(0xFF111318),
                textSecondary = Color(0xFF545B6C),
                textMuted = Color(0xFF7D8496),
                accent = lightAccent,
                onAccent = onAccent,
                accentDim = lightAccent.copy(alpha = 0.12f),
                accentBorder = lightAccent.copy(alpha = 0.42f),
                accentAmber = lightAccent,
                accentAmberDim = lightAccent.copy(alpha = 0.16f),
                accentTeal = Color(0xFF0D9488),
                accentTealDim = Color(0x220D9488),
                statusSuccess = Color(0xFF16A34A),
                statusWarning = Color(0xFFD97706),
                statusError = Color(0xFFDC2626),
                statusErrorDim = Color(0x22DC2626),
                scrim = Color(0x990F121A),
                amoledBlack = false,
                isLightTheme = true,
                useWhiteRepoCards = true,
                themeMode = AppThemeMode.WHITE
            )
        }

        AppThemeMode.PURPLE -> {
            val purpleAccent = Color(0xFF9333EA)
            KestrelColorTokens(
                canvas = Color(0xFF090612),
                surfaceLow = Color(0xFF140F22),
                surface = Color(0xFF1D1631),
                surfaceHigh = Color(0xFF281F42),
                borderSubtle = Color(0xFF322750),
                borderStrong = Color(0xFF493A73),
                textPrimary = Color(0xFFF6F3FF),
                textSecondary = Color(0xFFB5A9D4),
                textMuted = Color(0xFF7D71A1),
                accent = purpleAccent,
                onAccent = Color.White,
                accentDim = purpleAccent.copy(alpha = 0.22f),
                accentBorder = purpleAccent.copy(alpha = 0.56f),
                accentAmber = Color(0xFFA855F7),
                accentAmberDim = Color(0x33A855F7),
                accentTeal = Color(0xFF38BDF8),
                accentTealDim = Color(0x2938BDF8),
                statusSuccess = Color(0xFF34D399),
                statusWarning = Color(0xFFFBBF24),
                statusError = Color(0xFFF87171),
                statusErrorDim = Color(0x29F87171),
                scrim = Color(0xCC07040F),
                amoledBlack = false,
                isLightTheme = false,
                useWhiteRepoCards = true,
                themeMode = AppThemeMode.PURPLE
            )
        }

        else -> {
            val onAccent = computeOnAccent(userAccent)
            val amoled = appearance.amoledBlack
            KestrelColorTokens(
                canvas = if (amoled) Color(0xFF000000) else Color(0xFF0C0E14),
                surfaceLow = if (amoled) Color(0xFF101116) else Color(0xFF141822),
                surface = if (amoled) Color(0xFF171920) else Color(0xFF1C2230),
                surfaceHigh = if (amoled) Color(0xFF222530) else Color(0xFF272F42),
                borderSubtle = if (amoled) Color(0xFF242632) else Color(0xFF2D364B),
                borderStrong = if (amoled) Color(0xFF383C4D) else Color(0xFF424E6A),
                textPrimary = Color(0xFFF5F5F7),
                textSecondary = Color(0xFFA0A5B6),
                textMuted = Color(0xFF6B7084),
                accent = userAccent,
                onAccent = onAccent,
                accentDim = userAccent.copy(alpha = 0.18f),
                accentBorder = userAccent.copy(alpha = 0.48f),
                accentAmber = userAccent,
                accentAmberDim = userAccent.copy(alpha = 0.20f),
                accentTeal = Color(0xFF2DD4BF),
                accentTealDim = Color(0x292DD4BF),
                statusSuccess = Color(0xFF34D399),
                statusWarning = Color(0xFFFBBF24),
                statusError = Color(0xFFF87171),
                statusErrorDim = Color(0x29F87171),
                scrim = Color(0xCC06080C),
                amoledBlack = amoled,
                isLightTheme = false,
                useWhiteRepoCards = false,
                themeMode = AppThemeMode.BLACK
            )
        }
    }
}

fun kestrelColorSchemeFor(tokens: KestrelColorTokens): ColorScheme =
    if (tokens.isLightTheme) {
        lightColorScheme(
            primary = tokens.accent,
            onPrimary = tokens.onAccent,
            primaryContainer = tokens.accentDim,
            onPrimaryContainer = tokens.accent,
            secondary = tokens.accentTeal,
            onSecondary = Color.White,
            secondaryContainer = tokens.accentTealDim,
            onSecondaryContainer = tokens.accentTeal,
            background = tokens.canvas,
            onBackground = tokens.textPrimary,
            surface = tokens.surfaceLow,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surface,
            onSurfaceVariant = tokens.textSecondary,
            surfaceContainerLowest = tokens.surfaceLow,
            surfaceContainerLow = tokens.surfaceLow,
            surfaceContainer = tokens.surface,
            surfaceContainerHigh = tokens.surfaceHigh,
            outline = tokens.borderStrong,
            outlineVariant = tokens.borderSubtle,
            error = tokens.statusError,
            onError = Color.White,
            errorContainer = tokens.statusErrorDim,
            onErrorContainer = tokens.statusError,
            scrim = tokens.scrim
        )
    } else {
        kestrelDarkColorSchemeFor(tokens)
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
