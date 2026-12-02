package com.parlor.designsystem.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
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
    val accentedColors = ParlorTheme.colors.withAccent(accent)
    val materialColors = MaterialTheme.colorScheme.copy(
        primary = accentedColors.accentEmber,
        onPrimary = accentedColors.textOnAccent,
        outline = accentedColors.borderElevated,
        outlineVariant = accentedColors.borderSubtle,
    )
    CompositionLocalProvider(
        LocalParlorColors provides accentedColors,
        LocalContentColor provides accentedColors.textPrimary,
    ) {
        MaterialTheme(colorScheme = materialColors, content = content)
    }
}

internal fun ParlorColors.withAccent(accent: ParlorAccent): ParlorColors {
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

private data class AccentValues(
    val primary: Color,
    val glow: Color,
    val deep: Color,
)

private val LightAmberAccent = AccentValues(Color(0xFF82480C), Color(0xFF754006), Color(0xFF603904))
private val DarkAmberAccent = AccentValues(Color(0xFFE7B45D), Color(0xFFF4D79E), Color(0xFF6E460D))

private val DarkCrimsonAccent = AccentValues(
    primary = Color(0xFFEF625E),
    glow = Color(0xFFFFB1AD),
    deep = Color(0xFF7D2728),
)

private val LightCrimsonAccent = AccentValues(
    primary = Color(0xFFB42F31),
    glow = Color(0xFF7E1D20),
    deep = Color(0xFF701719),
)

private val LightIndigo = AccentValues(Color(0xFF48407E), Color(0xFF39346D), Color(0xFF312B58))

private val DarkIndigo = AccentValues(Color(0xFFC4BAFF), Color(0xFFD8D2FF), Color(0xFF514A76))

private val LightCobalt = AccentValues(Color(0xFF2149AF), Color(0xFF133985), Color(0xFF19346E))

private val DarkCobalt = AccentValues(Color(0xFFA9C1FF), Color(0xFFD0DDFF), Color(0xFF2F4B90))

private val LightCopper = AccentValues(Color(0xFF853A1C), Color(0xFF6E2910), Color(0xFF5B2816))

private val DarkCopper = AccentValues(Color(0xFFFFB078), Color(0xFFFFD1AB), Color(0xFF68341F))

private val LightEspresso = AccentValues(Color(0xFF643D30), Color(0xFF573224), Color(0xFF43261C))
private val DarkEspresso = AccentValues(Color(0xFFE6BF94), Color(0xFFF2D8BB), Color(0xFF643D30))

private const val ACCENT_GLOW_ALPHA = 0.20f
