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

    /** Adaptive brand accent, overridable by each game. */
    val accentEmber: Color,
    /** Lighter accent — used for subtle highlights / focus glows. */
    val accentEmberGlow: Color,
    /** Deeper accent — used for pressed-state accents and rare emphasis. */
    val accentEmberDeep: Color,
    /** Secondary brand accent for notices and host indicators. */
    val accentBrass: Color,
    /** High-contrast surface highlight. */
    val accentParchment: Color,

    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textOnAccent: Color,
    /** Narration and quoted text. */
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

/** Dark shell and shared game surfaces use deep teal with mint controls. */
val CozyNoirPalette = ParlorColors(
    surfaceCanvas = Color(0xFF101C20),
    surfaceElevated = Color(0xFF1B3034),
    surfaceHigher = Color(0xFF284247),
    surfaceInset = Color(0xFF142629),
    surfaceHero = Color(0xFF214649),
    surfacePaper = Color(0xFFFFF3BC),
    textOnPaper = Color(0xFF201A37),
    textOnPaperSecondary = Color(0xFF574960),

    accentEmber = Color(0xFF7DF3D4),
    accentEmberGlow = Color(0xFFBEFFEC),
    accentEmberDeep = Color(0xFF215B52),
    accentBrass = Color(0xFFFFBC84),
    accentParchment = Color(0xFFFFFAF0),

    textPrimary = Color(0xFFFFFAF0),
    textSecondary = Color(0xFFD4E5E1),
    textTertiary = Color(0xFFA7C3BF),
    textOnAccent = Color(0xFF102622),
    textNarration = Color(0xFFE1F7EE),

    semanticSuccess = Color(0xFF65E6BD),
    semanticDanger = Color(0xFFFF8C9B),
    semanticMuted = Color(0xFF3A5256),

    borderSubtle = Color(0xFF354E50),
    borderElevated = Color(0xFF557677),
    borderGlow = Color(0x337DF3D4),
    borderAccent = Color(0xFF7DF3D4),

    transparent = Color(0x00000000),
    overlayScrim = Color(0xD9000000),
    coverScreen = Color(0xFF000000),
    coverScreenTextPrimary = Color(0xFFFFFAF0),
    coverScreenTextSecondary = Color(0xFFD4E5E1),
    coverScreenTextTertiary = Color(0xFF919098),
)

/** Light shell uses evergreen ink on cream. */
val LightCozyNoirPalette = ParlorColors(
    surfaceCanvas = Color(0xFFFFF8E9),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceHigher = Color(0xFFF5EAD5),
    surfaceInset = Color(0xFFF5EDD9),
    surfaceHero = Color(0xFFFFEAC9),
    surfacePaper = Color(0xFFFFF3BC),
    textOnPaper = Color(0xFF201A37),
    textOnPaperSecondary = Color(0xFF574960),

    accentEmber = Color(0xFF006753),
    accentEmberGlow = Color(0xFF005345),
    accentEmberDeep = Color(0xFF003E36),
    accentBrass = Color(0xFF674126),
    accentParchment = Color(0xFF182623),

    textPrimary = Color(0xFF182623),
    textSecondary = Color(0xFF3C504C),
    textTertiary = Color(0xFF53625B),
    textOnAccent = Color(0xFFFFFFFF),
    textNarration = Color(0xFF3C504C),

    semanticSuccess = Color(0xFF09654D),
    semanticDanger = Color(0xFFA92047),
    semanticMuted = Color(0xFFB9B7D2),

    borderSubtle = Color(0xFFE0D8C7),
    borderElevated = Color(0xFFCCBFA9),
    borderGlow = Color(0x33006753),
    borderAccent = Color(0xFF006753),

    transparent = Color(0x00000000),
    overlayScrim = Color(0x99000000),
    coverScreen = Color(0xFF000000),
    coverScreenTextPrimary = Color(0xFFFFFAF0),
    coverScreenTextSecondary = Color(0xFFD4E5E1),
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
