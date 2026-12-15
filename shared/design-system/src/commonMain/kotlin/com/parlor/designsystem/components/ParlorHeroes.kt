package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme

/** Use only public handoff instructions here. The caller owns the reveal transition. */
@Composable
fun ParlorPrivacyCover(
    label: String,
    title: String,
    subtitle: String,
    revealLabel: String,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String = "",
    enabled: Boolean = true,
    revealDescription: String = revealLabel,
    eyebrow: String? = null,
    emblem: ImageVector = ParlorIcons.Lock,
    error: String? = null,
) {
    val colors = ParlorTheme.colors
    Box(modifier.fillMaxSize().background(colors.coverScreen), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).parlorSafeContentPadding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HeroEmblem(emblem, colors.coverScreenTextPrimary, colors.accentEmber)
            ContextRibbon(label, detail, ParlorContextTone.Private, inverted = true)
            eyebrow?.let {
                Text(it.uppercase(), color = colors.coverScreenTextSecondary,
                    style = ParlorTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
            Text(title, Modifier.semantics { heading() }, style = ParlorTheme.typography.displayMedium,
                color = colors.coverScreenTextPrimary, textAlign = TextAlign.Center)
            Text(subtitle, color = colors.coverScreenTextSecondary, style = ParlorTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            error?.let { Text(it, color = colors.coverScreenTextPrimary, textAlign = TextAlign.Center) }
            ParlorButton(revealLabel, onReveal, revealDescription, Modifier.fillMaxWidth().padding(top = 12.dp),
                enabled = enabled, illuminated = true)
        }
    }
}

@Composable
fun ParlorResultsHero(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    stats: List<String> = emptyList(),
    eyebrow: String? = null,
    artwork: (@Composable () -> Unit)? = null,
) {
    val colors = ParlorTheme.colors
    val largeText = LocalDensity.current.fontScale >= 1.5f
    ParlorCard(modifier.fillMaxWidth(), hero = true, contentPadding = 0.dp) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            artwork?.invoke()
            if (!largeText) HeroEmblem(ParlorIcons.Trophy, colors.accentEmber, colors.accentEmber)
            eyebrow?.let { Text(it, color = colors.accentEmber, style = ParlorTheme.typography.labelLarge, textAlign = TextAlign.Center) }
            Text(title, Modifier.semantics { heading() }, color = colors.textPrimary,
                style = if (largeText) ParlorTheme.typography.headingMedium else ParlorTheme.typography.displayMedium,
                textAlign = TextAlign.Center)
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = colors.textSecondary, style = ParlorTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            if (stats.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    stats.forEach { stat ->
                        Text(stat, Modifier.background(colors.surfaceInset, CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
                            color = colors.textPrimary, style = ParlorTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroEmblem(icon: ImageVector, ink: Color, accent: Color) {
    val glow = Brush.radialGradient(listOf(accent.copy(alpha = 0.20f), accent.copy(alpha = 0f)))
    Icon(icon, null, Modifier.size(88.dp).background(glow, CircleShape)
        .border(1.dp, accent.copy(alpha = 0.20f), CircleShape).padding(7.dp)
        .border(1.dp, accent.copy(alpha = 0.55f), CircleShape).padding(18.dp), tint = ink)
}

/** Layer the light inside the card so the surrounding canvas stays neutral. */
@Composable
fun ParlorSpotlight(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ParlorTheme.colors
    ParlorCard(modifier.fillMaxWidth(), contentPadding = 0.dp, hero = true) {
        Column(
            Modifier.fillMaxWidth().background(
                Brush.radialGradient(
                    listOf(colors.accentEmber.copy(alpha = .16f), colors.semanticDanger.copy(alpha = .08f), Color.Transparent),
                ),
            ).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}
