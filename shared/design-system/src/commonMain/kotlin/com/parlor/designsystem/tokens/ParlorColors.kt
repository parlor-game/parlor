package com.parlor.designsystem.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Clubhouse surfaces. Private handoffs use the same opaque black cover in both modes. */
@Immutable
data class ParlorColors(
    val surfaceCanvas: Color,
    val surfaceElevated: Color,
    val surfaceHigher: Color,
    val surfaceInset: Color,
    /** Attention-grabbing surface for the hero card on a screen. */
    val surfaceHero: Color,
    /** High-contrast evidence/card stock used for public read-aloud content. */
    val surfacePaper: Color,
    val textOnPaper: Color,
    val textOnPaperSecondary: Color,

    /** Primary brand/game accent. Amber by default; overridable by a game scope. */
    val accentEmber: Color,
    /** Lighter accent — used for subtle highlights / focus glows. */
    val accentEmberGlow: Color,
    /** Deeper accent — used for pressed-state accents and rare emphasis. */
    val accentEmberDeep: Color,
    /** Neutral mid-grey, retained for back-compat. Editorial: a muted grey. */
    val accentBrass: Color,
    /** High-contrast surface highlight. Editorial: pure white-tone on dark; deep ink on light. */
    val accentParchment: Color,

    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textOnAccent: Color,
    /** Quoted / narration body — same as textSecondary in editorial direction. */
    val textNarration: Color,

    val semanticSuccess: Color,
    val semanticDanger: Color,
    val semanticMuted: Color,

    val borderSubtle: Color,
    val borderElevated: Color,
    /** Soft accent glow — used sparingly for focus rings, not decoration. */
    val borderGlow: Color,
    /** Strong accent rim — used on hero affordances. */
    val borderAccent: Color,

    /** Explicit fully-transparent token. Use instead of `Color.Transparent`. */
    val transparent: Color,
    /** Modal overlay scrim. Use instead of `Color.Black.copy(alpha=...)`. */
    val overlayScrim: Color,
    /** Cover-screen body. Pure black in both modes — used by the "hide the dossier" beats. */
    val coverScreen: Color,
    /** Light text colour readable on [coverScreen]. Identical across light + dark palettes. */
    val coverScreenTextPrimary: Color,
    /** Secondary text on [coverScreen]. */
    val coverScreenTextSecondary: Color,
    /** Tertiary / hint text on [coverScreen]. */
    val coverScreenTextTertiary: Color,
)

/** Dark shell and shared game surfaces use violet ink with lime controls. */
val CozyNoirPalette = ParlorColors(
    surfaceCanvas = Color(0xFF121125),
    surfaceElevated = Color(0xFF201F39),
    surfaceHigher = Color(0xFF2B2948),
    surfaceInset = Color(0xFF19182E),
    surfaceHero = Color(0xFF302C50),
    surfacePaper = Color(0xFFFFF3BC),
    textOnPaper = Color(0xFF201A37),
    textOnPaperSecondary = Color(0xFF574960),

    accentEmber = Color(0xFFC4FA68),
    accentEmberGlow = Color(0xFFDCFFA3),
    accentEmberDeep = Color(0xFF496620),
    accentBrass = Color(0xFFBEB3FF),
    accentParchment = Color(0xFFFAF9FF),

    textPrimary = Color(0xFFFAF9FF),
    textSecondary = Color(0xFFD0CFE5),
    textTertiary = Color(0xFFADABC9),
    textOnAccent = Color(0xFF16152A),
    textNarration = Color(0xFFE1DAFF),

    semanticSuccess = Color(0xFF65E6BD),
    semanticDanger = Color(0xFFFF8C9B),
    semanticMuted = Color(0xFF474560),

    borderSubtle = Color(0xFF343252),
    borderElevated = Color(0xFF514D74),
    borderGlow = Color(0x33C4FA68),
    borderAccent = Color(0xFFC4FA68),

    transparent = Color(0x00000000),
    overlayScrim = Color(0xD9000000),
    coverScreen = Color(0xFF000000),
    coverScreenTextPrimary = Color(0xFFFAF9FF),
    coverScreenTextSecondary = Color(0xFFD0CFE5),
    coverScreenTextTertiary = Color(0xFF919098),
)

/** Light shell uses indigo ink on lilac. */
val LightCozyNoirPalette = ParlorColors(
    surfaceCanvas = Color(0xFFF4F3FF),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceHigher = Color(0xFFEAE8FB),
    surfaceInset = Color(0xFFEEECFC),
    surfaceHero = Color(0xFFE9E5FF),
    surfacePaper = Color(0xFFFFF3BC),
    textOnPaper = Color(0xFF201A37),
    textOnPaperSecondary = Color(0xFF574960),

    accentEmber = Color(0xFF5331BC),
    accentEmberGlow = Color(0xFF4727A9),
    accentEmberDeep = Color(0xFF31216D),
    accentBrass = Color(0xFF4B4573),
    accentParchment = Color(0xFF191633),

    textPrimary = Color(0xFF191633),
    textSecondary = Color(0xFF484464),
    textTertiary = Color(0xFF585474),
    textOnAccent = Color(0xFFFFFFFF),
    textNarration = Color(0xFF484464),

    semanticSuccess = Color(0xFF09654D),
    semanticDanger = Color(0xFFA92047),
    semanticMuted = Color(0xFFB9B7D2),

    borderSubtle = Color(0xFFDBD8EF),
    borderElevated = Color(0xFFC1BDDF),
    borderGlow = Color(0x335331BC),
    borderAccent = Color(0xFF5331BC),

    transparent = Color(0x00000000),
    overlayScrim = Color(0x99000000),
    coverScreen = Color(0xFF000000),
    coverScreenTextPrimary = Color(0xFFFAF9FF),
    coverScreenTextSecondary = Color(0xFFD0CFE5),
    coverScreenTextTertiary = Color(0xFF919098),
)

/** True iff the palette is the light variant (used by the theme to pick a Material 3 scheme). */
val ParlorColors.isLight: Boolean
    get() = surfaceCanvas.luminance() > 0.5f

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue


val NeonDarkShellPalette = CozyNoirPalette
internal val NeonLightShellPalette = LightCozyNoirPalette

internal val ParlorColors.neonShell: ParlorColors
    get() = if (isLight) NeonLightShellPalette else NeonDarkShellPalette
