package com.parlor.designsystem.tokens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.Font
import parlor.shared.design_system.generated.resources.Res
import parlor.shared.design_system.generated.resources.inter
import parlor.shared.design_system.generated.resources.jakarta_bold
import parlor.shared.design_system.generated.resources.jakarta_extrabold
import parlor.shared.design_system.generated.resources.jakarta_medium
import parlor.shared.design_system.generated.resources.jakarta_semibold
import parlor.shared.design_system.generated.resources.jetbrains_mono
import parlor.shared.design_system.generated.resources.plex_arabic_bold
import parlor.shared.design_system.generated.resources.plex_arabic_medium
import parlor.shared.design_system.generated.resources.plex_arabic_regular
import parlor.shared.design_system.generated.resources.plex_arabic_semibold

@Immutable
data class ParlorTypography(
    val displayHero: TextStyle,
    val displayLarge: TextStyle,
    val displayMedium: TextStyle,
    val headingLarge: TextStyle,
    val headingMedium: TextStyle,
    val bodyLarge: TextStyle,
    val bodyMedium: TextStyle,
    val bodySmall: TextStyle,
    val labelLarge: TextStyle,
    val labelMedium: TextStyle,
    val labelSmall: TextStyle,
    val timerLarge: TextStyle,
    val timerMedium: TextStyle,
    val narration: TextStyle,
)

@Composable
fun rememberParlorTypography(): ParlorTypography {
    val arabic = LocalLayoutDirection.current == LayoutDirection.Rtl
    val arabicSans = if (arabic) FontFamily(
        Font(Res.font.plex_arabic_regular, weight = FontWeight.Normal),
        Font(Res.font.plex_arabic_medium, weight = FontWeight.Medium),
        Font(Res.font.plex_arabic_semibold, weight = FontWeight.SemiBold),
        Font(Res.font.plex_arabic_bold, weight = FontWeight.Bold),
    ) else null
    val displaySans = arabicSans ?: FontFamily(
        Font(Res.font.jakarta_medium, weight = FontWeight.Medium),
        Font(Res.font.jakarta_semibold, weight = FontWeight.SemiBold),
        Font(Res.font.jakarta_bold, weight = FontWeight.Bold),
        Font(Res.font.jakarta_extrabold, weight = FontWeight.ExtraBold),
    )
    val bodySans = arabicSans ?: bodySansFamily()
    val timerMono = timerMonoFamily()
    return remember(displaySans, bodySans, timerMono, arabic) {
        buildParlorTypography(displaySans, bodySans, timerMono, arabic)
    }
}

@Composable
private fun bodySansFamily(): FontFamily = FontFamily(
    Font(
        resource = Res.font.inter,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = NormalWeightVariation,
    ),
    Font(
        resource = Res.font.inter,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = MediumWeightVariation,
    ),
    Font(
        resource = Res.font.inter,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = SemiBoldWeightVariation,
    ),
    Font(
        resource = Res.font.inter,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = BoldWeightVariation,
    ),
)

@Composable
private fun timerMonoFamily(): FontFamily = FontFamily(
    Font(
        resource = Res.font.jetbrains_mono,
        weight = FontWeight.Light,
        style = FontStyle.Normal,
        variationSettings = LightWeightVariation,
    ),
    Font(
        resource = Res.font.jetbrains_mono,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = NormalWeightVariation,
    ),
    Font(
        resource = Res.font.jetbrains_mono,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = MediumWeightVariation,
    ),
)

private val LightWeightVariation = FontVariation.Settings(FontVariation.weight(FontWeight.Light.weight))
private val NormalWeightVariation = FontVariation.Settings(FontVariation.weight(FontWeight.Normal.weight))
private val MediumWeightVariation = FontVariation.Settings(FontVariation.weight(FontWeight.Medium.weight))
private val SemiBoldWeightVariation = FontVariation.Settings(FontVariation.weight(FontWeight.SemiBold.weight))
private val BoldWeightVariation = FontVariation.Settings(FontVariation.weight(FontWeight.Bold.weight))

private fun buildParlorTypography(
    displaySans: FontFamily,
    bodySans: FontFamily,
    timerMono: FontFamily,
    arabic: Boolean = false,
): ParlorTypography = ParlorTypography(
    displayHero = TextStyle(
        fontFamily = displaySans,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 48.sp,
        lineHeight = if (arabic) 58.sp else 52.sp,
        letterSpacing = if (arabic) 0.sp else (-0.25).sp,
    ),
    displayLarge = TextStyle(
        fontFamily = displaySans,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = if (arabic) 45.sp else 41.sp,
        letterSpacing = if (arabic) 0.sp else (-0.25).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = displaySans,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        lineHeight = if (arabic) 37.sp else 34.sp,
        letterSpacing = if (arabic) 0.sp else (-0.55).sp,
    ),
    headingLarge = TextStyle(
        fontFamily = displaySans,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = if (arabic) 33.sp else 28.sp,
        letterSpacing = if (arabic) 0.sp else (-0.55).sp,
    ),
    headingMedium = TextStyle(
        fontFamily = displaySans,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 18.sp,
        lineHeight = if (arabic) 29.sp else 24.sp,
        letterSpacing = if (arabic) 0.sp else (-0.55).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = bodySans,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = bodySans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = bodySans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = if (arabic) 23.sp else 18.sp,
        letterSpacing = 0.0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = bodySans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.0.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = bodySans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = if (arabic) 23.sp else 18.sp,
        letterSpacing = 0.0.sp,
    ),
    labelSmall = TextStyle(
        // Editorial-style eyebrow: small, uppercase-spaced, tight tracking.
        fontFamily = bodySans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = if (arabic) 19.sp else 15.sp,
        letterSpacing = if (arabic) 0.sp else 1.8.sp,
    ),
    timerLarge = TextStyle(
        fontFamily = timerMono,
        fontWeight = FontWeight.Light,
        fontSize = 52.sp,
        lineHeight = 58.sp,
    ),
    timerMedium = TextStyle(
        fontFamily = timerMono,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 30.sp,
    ),
    narration = TextStyle(
        // Editorial direction: no italic serif narration. Quote-style
        // body in regular weight.
        fontFamily = bodySans,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.0.sp,
    ),
)

/**
 * System-font fallback for previews / early theme init before the
 * Compose resource runtime is available.
 */
val DefaultParlorTypography: ParlorTypography = buildParlorTypography(
    displaySans = FontFamily.SansSerif,
    bodySans = FontFamily.SansSerif,
    timerMono = FontFamily.Monospace,
)
