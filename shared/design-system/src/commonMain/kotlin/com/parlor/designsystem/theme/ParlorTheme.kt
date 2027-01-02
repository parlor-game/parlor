package com.parlor.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.parlor.designsystem.motion.DefaultParlorMotion
import com.parlor.designsystem.motion.ParlorMotion
import com.parlor.designsystem.motion.forReducedMotion
import com.parlor.designsystem.tokens.CozyNoirPalette
import com.parlor.designsystem.tokens.DefaultParlorBlur
import com.parlor.designsystem.tokens.DefaultParlorBorders
import com.parlor.designsystem.tokens.DefaultParlorElevation
import com.parlor.designsystem.tokens.DefaultParlorIconSize
import com.parlor.designsystem.tokens.DefaultParlorRadii
import com.parlor.designsystem.tokens.DefaultParlorSpacing
import com.parlor.designsystem.tokens.DefaultParlorTypography
import com.parlor.designsystem.tokens.LightCozyNoirPalette
import com.parlor.designsystem.tokens.ParlorBlur
import com.parlor.designsystem.tokens.ParlorBorders
import com.parlor.designsystem.tokens.ParlorColors
import com.parlor.designsystem.tokens.ParlorElevation
import com.parlor.designsystem.tokens.ParlorIconSize
import com.parlor.designsystem.tokens.ParlorRadii
import com.parlor.designsystem.tokens.ParlorSpacing
import com.parlor.designsystem.tokens.ParlorTypography
import com.parlor.designsystem.tokens.isLight
import com.parlor.designsystem.tokens.rememberParlorTypography

/**
 * Parlor's design-system entry point. Wraps Material 3 with our token system
 * so existing M3 components inherit the warm editorial palette while we layer Parlor's
 * custom components on top.
 *
 * Access tokens inside Composable code via `ParlorTheme.colors`, `.typography`,
 * `.spacing`, `.elevation`, `.radii`, `.blur`, `.motion`, `.themeMode`.
 */
object ParlorTheme {
    val colors: ParlorColors
        @Composable @ReadOnlyComposable get() = LocalParlorColors.current
    val typography: ParlorTypography
        @Composable @ReadOnlyComposable get() = LocalParlorTypography.current
    val spacing: ParlorSpacing
        @Composable @ReadOnlyComposable get() = LocalParlorSpacing.current
    val elevation: ParlorElevation
        @Composable @ReadOnlyComposable get() = LocalParlorElevation.current
    val radii: ParlorRadii
        @Composable @ReadOnlyComposable get() = LocalParlorRadii.current
    val blur: ParlorBlur
        @Composable @ReadOnlyComposable get() = LocalParlorBlur.current
    val borders: ParlorBorders
        @Composable @ReadOnlyComposable get() = LocalParlorBorders.current
    val iconSize: ParlorIconSize
        @Composable @ReadOnlyComposable get() = LocalParlorIconSize.current
    val motion: ParlorMotion
        @Composable @ReadOnlyComposable get() = LocalParlorMotion.current
    val reducedMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReducedMotion.current
    val themeMode: ThemeMode
        @Composable @ReadOnlyComposable get() = LocalThemeMode.current
}

/**
 * Root theme. Resolves [themeMode] to a concrete palette and Material 3 color
 * scheme (light or dark), and wires CompositionLocals for all token groups.
 *
 * `themeMode = ThemeMode.System` follows the host OS (via
 * [isSystemInDarkTheme]). `Light` and `Dark` force the corresponding palette.
 *
 * Each palette supplies a shell action color; a game may
 * override that accent below the root theme without changing semantic colors.
 */
@Composable
fun ParlorTheme(
    themeMode: ThemeMode = ThemeMode.Default,
    darkPalette: ParlorColors = CozyNoirPalette,
    lightPalette: ParlorColors = LightCozyNoirPalette,
    typography: ParlorTypography = rememberParlorTypography(),
    spacing: ParlorSpacing = DefaultParlorSpacing,
    elevation: ParlorElevation = DefaultParlorElevation,
    radii: ParlorRadii = DefaultParlorRadii,
    blur: ParlorBlur = DefaultParlorBlur,
    borders: ParlorBorders = DefaultParlorBorders,
    iconSize: ParlorIconSize = DefaultParlorIconSize,
    motion: ParlorMotion = DefaultParlorMotion,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val colors = if (isDark) darkPalette else lightPalette
    val effectiveMotion = remember(motion, reducedMotion) { motion.forReducedMotion(reducedMotion) }
    val m3Scheme = remember(colors) {
        when (colors) {
            LightCozyNoirPalette -> LightParlorMaterialColorScheme
            CozyNoirPalette -> DarkParlorMaterialColorScheme
            else -> parlorMaterialColorScheme(colors)
        }
    }

    CompositionLocalProvider(
        LocalParlorColors provides colors,
        LocalParlorTypography provides typography,
        LocalParlorSpacing provides spacing,
        LocalParlorElevation provides elevation,
        LocalParlorRadii provides radii,
        LocalParlorBlur provides blur,
        LocalParlorBorders provides borders,
        LocalParlorIconSize provides iconSize,
        LocalParlorMotion provides effectiveMotion,
        LocalReducedMotion provides reducedMotion,
        LocalThemeMode provides themeMode,
        LocalContentColor provides colors.textPrimary,
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            content = content,
        )
    }
}

internal val LightParlorMaterialColorScheme: ColorScheme = parlorMaterialColorScheme(LightCozyNoirPalette)
internal val DarkParlorMaterialColorScheme: ColorScheme = parlorMaterialColorScheme(CozyNoirPalette)

internal fun parlorMaterialColorScheme(colors: ParlorColors): ColorScheme = if (colors.isLight) {
    lightColorScheme(
        background = colors.surfaceCanvas,
        surface = colors.surfaceElevated,
        surfaceVariant = colors.surfaceHigher,
        surfaceContainer = colors.surfaceElevated,
        surfaceContainerLow = colors.surfaceElevated,
        surfaceContainerHigh = colors.surfaceHigher,
        surfaceContainerHighest = colors.surfaceHigher,
        surfaceTint = colors.transparent,
        onSurfaceVariant = colors.textSecondary,
        outline = colors.borderElevated,
        outlineVariant = colors.borderSubtle,
        onBackground = colors.textPrimary,
        onSurface = colors.textPrimary,
        primary = colors.accentEmber,
        onPrimary = colors.textOnAccent,
        secondary = colors.accentBrass,
        onSecondary = colors.textOnAccent,
        error = colors.semanticDanger,
        onError = colors.textOnAccent,
    )
} else {
    darkColorScheme(
        background = colors.surfaceCanvas,
        surface = colors.surfaceElevated,
        surfaceVariant = colors.surfaceHigher,
        surfaceContainer = colors.surfaceElevated,
        surfaceContainerLow = colors.surfaceElevated,
        surfaceContainerHigh = colors.surfaceHigher,
        surfaceContainerHighest = colors.surfaceHigher,
        surfaceTint = colors.transparent,
        onSurfaceVariant = colors.textSecondary,
        outline = colors.borderElevated,
        outlineVariant = colors.borderSubtle,
        onBackground = colors.textPrimary,
        onSurface = colors.textPrimary,
        primary = colors.accentEmber,
        onPrimary = colors.textOnAccent,
        secondary = colors.accentBrass,
        onSecondary = colors.textOnAccent,
        error = colors.semanticDanger,
        onError = colors.textOnAccent,
    )
}

internal val LocalParlorColors = staticCompositionLocalOf<ParlorColors> {
    error("ParlorColors not provided. Wrap your content with ParlorTheme.")
}
private val LocalParlorTypography = staticCompositionLocalOf { DefaultParlorTypography }
private val LocalParlorSpacing = staticCompositionLocalOf { DefaultParlorSpacing }
private val LocalParlorElevation = staticCompositionLocalOf { DefaultParlorElevation }
private val LocalParlorRadii = staticCompositionLocalOf { DefaultParlorRadii }
private val LocalParlorBlur = staticCompositionLocalOf { DefaultParlorBlur }
private val LocalParlorBorders = staticCompositionLocalOf { DefaultParlorBorders }
private val LocalParlorIconSize = staticCompositionLocalOf { DefaultParlorIconSize }
private val LocalParlorMotion = staticCompositionLocalOf { DefaultParlorMotion }
private val LocalReducedMotion = staticCompositionLocalOf { false }
private val LocalThemeMode = staticCompositionLocalOf { ThemeMode.Default }
