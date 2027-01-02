package com.parlor.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.parlor.designsystem.tokens.CozyNoirPalette
import com.parlor.designsystem.tokens.LightCozyNoirPalette
import com.parlor.designsystem.tokens.ParlorColors
import com.parlor.designsystem.tokens.isLight

/**
 * Game-neutral stage accents. Feature modules choose a semantic accent; shared
 * session and networking code never needs to know which game is being shown.
 */
enum class ParlorAccent {
    Amber,
    Crimson,
    Indigo,
    Cobalt,
    Copper,
    Espresso,
}

/**
 * Applies one game accent to design-system and Material components below it.
 * Surface, semantic, and privacy colors are deliberately unchanged.
 */
@Composable
fun ParlorAccentScope(
    accent: ParlorAccent,
    content: @Composable () -> Unit,
) {
    val baseColors = ParlorTheme.colors
    val baseScheme = MaterialTheme.colorScheme
    val accentedColors = remember(baseColors, accent) { baseColors.withAccent(accent) }
    val materialColors = remember(baseScheme, accentedColors, accent) {
        when {
            baseScheme === LightParlorMaterialColorScheme &&
                accentedColors === LightAccentedColors[accent.ordinal] ->
                LightAccentedSchemes[accent.ordinal]
            baseScheme === DarkParlorMaterialColorScheme &&
                accentedColors === DarkAccentedColors[accent.ordinal] ->
                DarkAccentedSchemes[accent.ordinal]
            else -> baseScheme.withAccentedColors(accentedColors)
        }
    }
    CompositionLocalProvider(
        LocalParlorColors provides accentedColors,
        LocalContentColor provides accentedColors.textPrimary,
    ) {
        MaterialTheme(colorScheme = materialColors, content = content)
    }
}

internal fun ParlorColors.withAccent(accent: ParlorAccent): ParlorColors = when (this) {
    LightCozyNoirPalette -> LightAccentedColors[accent.ordinal]
    CozyNoirPalette -> DarkAccentedColors[accent.ordinal]
    else -> applyAccent(accent)
}

private fun ParlorColors.applyAccent(accent: ParlorAccent): ParlorColors {
    val values = when (accent) {
        ParlorAccent.Amber -> if (isLight) LightAmberAccent else DarkAmberAccent
        ParlorAccent.Indigo -> if (isLight) LightIndigo else DarkIndigo
        ParlorAccent.Cobalt -> if (isLight) LightCobalt else DarkCobalt
        ParlorAccent.Espresso -> if (isLight) LightEspresso else DarkEspresso
        ParlorAccent.Copper -> if (isLight) LightCopper else DarkCopper
        ParlorAccent.Crimson -> if (isLight) LightCrimsonAccent else DarkCrimsonAccent
    }
    return copy(
        accentEmber = values.primary,
        accentEmberGlow = values.glow,
        accentEmberDeep = values.deep,
        borderGlow = values.primary.copy(alpha = ACCENT_GLOW_ALPHA),
        borderAccent = values.primary,
    )
}

private fun ColorScheme.withAccentedColors(accentedColors: ParlorColors): ColorScheme = copy(
    primary = accentedColors.accentEmber,
    onPrimary = accentedColors.textOnAccent,
    outline = accentedColors.borderElevated,
    outlineVariant = accentedColors.borderSubtle,
)

private data class AccentValues(
    val primary: Color,
    val glow: Color,
    val deep: Color,
)

private val LightAmberAccent = AccentValues(Color(0xFF773D03), Color(0xFF754006), Color(0xFF603904))
private val DarkAmberAccent = AccentValues(Color(0xFFE1C18C), Color(0xFFF4D79E), Color(0xFF6E460D))

private val DarkCrimsonAccent = AccentValues(
    primary = Color(0xFFDBA5B9),
    glow = Color(0xFFE5C2CC),
    deep = Color(0xFF7D2728),
)

private val LightCrimsonAccent = AccentValues(
    primary = Color(0xFF903C5F),
    glow = Color(0xFF7E1D20),
    deep = Color(0xFF701719),
)

private val LightIndigo = AccentValues(Color(0xFF5E508B), Color(0xFF39346D), Color(0xFF312B58))

private val DarkIndigo = AccentValues(Color(0xFFBDB1DE), Color(0xFFD8D2FF), Color(0xFF514A76))

private val LightCobalt = AccentValues(Color(0xFF395D89), Color(0xFF133985), Color(0xFF19346E))

private val DarkCobalt = AccentValues(Color(0xFF9EBFD8), Color(0xFFD0DDFF), Color(0xFF2F4B90))

private val LightCopper = AccentValues(Color(0xFF824531), Color(0xFF6E2910), Color(0xFF5B2816))

private val DarkCopper = AccentValues(Color(0xFFE1B09D), Color(0xFFFFD1AB), Color(0xFF68341F))

private val LightEspresso = AccentValues(Color(0xFF654C85), Color(0xFF573224), Color(0xFF43261C))
private val DarkEspresso = AccentValues(Color(0xFFDDC49B), Color(0xFFF2D8BB), Color(0xFF654C85))

private const val ACCENT_GLOW_ALPHA = 0.20f

private val LightAccentedColors: Array<ParlorColors> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    Array(ParlorAccent.entries.size) { index ->
        LightCozyNoirPalette.applyAccent(ParlorAccent.entries[index])
    }
}

private val DarkAccentedColors: Array<ParlorColors> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    Array(ParlorAccent.entries.size) { index ->
        CozyNoirPalette.applyAccent(ParlorAccent.entries[index])
    }
}

private val LightAccentedSchemes: Array<ColorScheme> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    Array(ParlorAccent.entries.size) { index ->
        LightParlorMaterialColorScheme.withAccentedColors(LightAccentedColors[index])
    }
}

private val DarkAccentedSchemes: Array<ColorScheme> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    Array(ParlorAccent.entries.size) { index ->
        DarkParlorMaterialColorScheme.withAccentedColors(DarkAccentedColors[index])
    }
}
