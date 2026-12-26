package com.parlor.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ForceDarkStatusBar
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.tokens.CozyNoirPalette
import com.parlor.designsystem.tokens.isLight

/** Use only public handoff instructions here. The caller owns the reveal transition. */
@Composable
fun ParlorPrivacyCover(
    label: String,
    title: String,
    subtitle: String,
    revealLabel: String,
    onReveal: () -> Unit,
    artwork: ParlorArtwork,
    scrollModifier: Modifier,
    modifier: Modifier = Modifier,
    detail: String = "",
    enabled: Boolean = true,
    revealDescription: String = revealLabel,
    eyebrow: String? = null,
    emblem: ImageVector = ParlorIcons.Lock,
    error: String? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    ForceDarkStatusBar()
    val colors = ParlorTheme.colors
    val shape = RoundedCornerShape(26.dp)
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier.fillMaxSize().background(colors.coverScreen).parlorSafeContentPadding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().then(scrollModifier).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                CatalogArtworkBadge(artwork, Modifier.size(44.dp))
                ContextRibbon(label, "", ParlorContextTone.Private, Modifier.weight(1f, fill = false), inverted = true)
                if (fontScale < 1.5f) {
                    Spacer(Modifier.size(44.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            val coverAccent = if (colors.isLight) CozyNoirPalette.accentEmber else colors.accentEmber
            Column(
                Modifier.fillMaxWidth().clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF25232C), Color(0xFF121217))))
                    .border(1.dp, coverAccent.copy(alpha = .52f), shape)
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.size(104.dp, 3.dp).background(coverAccent, CircleShape))
                Spacer(Modifier.height(6.dp))
                HeroEmblem(emblem, colors.coverScreenTextPrimary, coverAccent)
                eyebrow?.let {
                    Text(it.uppercase(), color = colors.coverScreenTextSecondary,
                        style = ParlorTheme.typography.labelMedium, textAlign = TextAlign.Center)
                }
                Text(title, Modifier.fillMaxWidth().semantics { heading() },
                    style = if (fontScale >= 1.3f) ParlorTheme.typography.headingLarge
                        else ParlorTheme.typography.displayMedium,
                    color = colors.coverScreenTextPrimary, textAlign = TextAlign.Center)
                Text(subtitle, color = colors.coverScreenTextSecondary,
                    style = ParlorTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                error?.let { Text(it, color = colors.coverScreenTextPrimary, textAlign = TextAlign.Center) }
                Spacer(Modifier.height(16.dp))
            }
            Spacer(Modifier.weight(1f))
            ParlorButton(revealLabel, onReveal, revealDescription, Modifier.fillMaxWidth(), enabled = enabled, illuminated = true)
            if (detail.isNotEmpty()) {
                Text(detail, Modifier.background(Color(0xFF1E1C24), CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
                    color = colors.coverScreenTextSecondary, style = ParlorTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
            footer?.invoke()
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
    eyebrowHeading: Boolean = false,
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
            eyebrow?.let {
                val eyebrowModifier = if (eyebrowHeading) Modifier.semantics { heading() } else Modifier
                Text(it, eyebrowModifier, color = colors.accentEmber, style = ParlorTheme.typography.labelLarge,
                    textAlign = TextAlign.Center)
            }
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
    val shape = RoundedCornerShape(21.dp)
    Box(Modifier.size(90.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(68.dp).rotate(45f).border(1.dp, accent, shape).padding(6.dp)
            .border(1.dp, accent.copy(alpha = .45f), shape))
        Icon(icon, null, Modifier.size(34.dp), tint = ink)
    }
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
            Modifier.fillMaxWidth().background(colors.surfaceElevated)
                .border(1.dp, colors.borderAccent.copy(alpha = .35f), RoundedCornerShape(ParlorTheme.radii.card))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}
