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

/** Dark shell and shared game surfaces use black with soft periwinkle highlights. */
val CozyNoirPalette = ParlorColors(
    surfaceCanvas = Color(0xFF000000),
    surfaceElevated = Color(0xFF19191F),
    surfaceHigher = Color(0xFF292932),
    surfaceInset = Color(0xFF121216),
    surfaceHero = Color(0xFF292939),
    surfacePaper = Color(0xFFFFF3BC),
    textOnPaper = Color(0xFF201A37),
    textOnPaperSecondary = Color(0xFF574960),

    accentEmber = Color(0xFFB9B9E5),
    accentEmberGlow = Color(0xFFD2D1EC),
    accentEmberDeep = Color(0xFF484863),
    accentBrass = Color(0xFFD6B997),
    accentParchment = Color(0xFFF5F4F8),

    textPrimary = Color(0xFFF5F4F8),
    textSecondary = Color(0xFFC9C8D2),
    textTertiary = Color(0xFFA7A6B4),
    textOnAccent = Color(0xFF171721),
    textNarration = Color(0xFFDFDEEB),

    semanticSuccess = Color(0xFF98C9B6),
    semanticDanger = Color(0xFFEDA1AD),
    semanticMuted = Color(0xFF202026),

    borderSubtle = Color(0xFF363640),
    borderElevated = Color(0xFF535360),
    borderGlow = Color(0x33B9B9E5),
    borderAccent = Color(0xFFB9B9E5),

    transparent = Color(0x00000000),
    overlayScrim = Color(0xD9000000),
    coverScreen = Color(0xFF000000),
    coverScreenTextPrimary = Color(0xFFF5F4F8),
    coverScreenTextSecondary = Color(0xFFC9C8D2),
    coverScreenTextTertiary = Color(0xFF919098),
)

/** Light shell uses slate ink on white. */
val LightCozyNoirPalette = ParlorColors(
    surfaceCanvas = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF5F5F9),
    surfaceHigher = Color(0xFFE8E8F1),
    surfaceInset = Color(0xFFEFEFF5),
    surfaceHero = Color(0xFFE8E8F4),
    surfacePaper = Color(0xFFFFF3BC),
    textOnPaper = Color(0xFF201A37),
    textOnPaperSecondary = Color(0xFF574960),

    accentEmber = Color(0xFF535387),
    accentEmberGlow = Color(0xFF41416E),
    accentEmberDeep = Color(0xFF303052),
    accentBrass = Color(0xFF685131),
    accentParchment = Color(0xFF20202C),

    textPrimary = Color(0xFF20202C),
    textSecondary = Color(0xFF464653),
    textTertiary = Color(0xFF585866),
    textOnAccent = Color(0xFFFFFFFF),
    textNarration = Color(0xFF464653),

    semanticSuccess = Color(0xFF316953),
    semanticDanger = Color(0xFF9A304D),
    semanticMuted = Color(0xFFE4E4EB),

    borderSubtle = Color(0xFFDADAE5),
    borderElevated = Color(0xFFC3C3D2),
    borderGlow = Color(0x33535387),
    borderAccent = Color(0xFF535387),

    transparent = Color(0x00000000),
    overlayScrim = Color(0x99000000),
    coverScreen = Color(0xFF000000),
    coverScreenTextPrimary = Color(0xFFF5F4F8),
    coverScreenTextSecondary = Color(0xFFC9C8D2),
    coverScreenTextTertiary = Color(0xFF919098),
)

/** Mango gold separates enabled actions from muted, outlined disabled controls on dark tables. */
val ParlorColors.actionFill: Color
    get() = if (isLight) accentEmber else Color(0xFFFFBA5C)

val ParlorColors.secondaryActionFill: Color
    get() = if (isLight) surfaceHigher else Color(0xFF422657)

val ParlorColors.actionEdge: Color
    get() = if (isLight) accentEmber.copy(alpha = 0.42f) else Color(0xFFFFD087)

val ParlorColors.secondaryActionEdge: Color
    get() = if (isLight) transparent else Color(0xFF9966B4)

val ParlorColors.secondaryPressTint: Color
    get() = if (isLight) accentEmber else Color.White

val ParlorColors.actionInk: Color
    get() = if (isLight) textOnAccent else Color(0xFF301730)

val ParlorColors.actionPressTint: Color
    get() = if (isLight) accentEmberGlow.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.12f)

/** True iff the palette is the light variant (used by the theme to pick a Material 3 scheme). */
val ParlorColors.isLight: Boolean
    get() = surfaceCanvas.luminance() > 0.5f

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue


val NeonDarkShellPalette = CozyNoirPalette
internal val NeonLightShellPalette = LightCozyNoirPalette

internal val ParlorColors.neonShell: ParlorColors
    get() = if (isLight) NeonLightShellPalette else NeonDarkShellPalette
