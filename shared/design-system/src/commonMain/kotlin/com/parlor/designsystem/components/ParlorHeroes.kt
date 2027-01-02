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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ForceDarkStatusBar
import com.parlor.designsystem.theme.LocalParlorColors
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
    error: String? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    ForceDarkStatusBar()
    val colors = ParlorTheme.colors
    val coverColors = if (colors.isLight) CozyNoirPalette else colors
    val coverGradient = remember(coverColors.accentEmberDeep, coverColors.surfaceInset) {
        Brush.verticalGradient(listOf(coverColors.accentEmberDeep, coverColors.surfaceInset))
    }
    val fontScale = LocalDensity.current.fontScale
    CompositionLocalProvider(LocalParlorColors provides coverColors) {
        BoxWithConstraints(
            modifier.fillMaxSize().background(coverColors.coverScreen),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .then(scrollModifier)
                    .parlorSafeContentPadding(20.dp)
                    .heightIn(min = maxHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            ) {
                val coverAccent = coverColors.accentEmber
                Column(
                    Modifier.fillMaxWidth().clip(PrivacyCoverCardShape)
                        .background(coverGradient)
                        .border(1.dp, coverAccent.copy(alpha = .52f), PrivacyCoverCardShape),
                ) {
                    CatalogCover(artwork, Modifier.fillMaxWidth().height(if (fontScale >= 1.5f) 64.dp else 112.dp))
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ContextRibbon(label, "", ParlorContextTone.Private, inverted = true)
                        eyebrow?.let {
                            Text(it.uppercase(), color = coverColors.coverScreenTextSecondary,
                                style = ParlorTheme.typography.labelMedium, textAlign = TextAlign.Center)
                        }
                        Text(title, Modifier.fillMaxWidth().semantics { heading() },
                            style = if (fontScale >= 1.3f) ParlorTheme.typography.headingLarge
                                else ParlorTheme.typography.displayMedium,
                            color = coverColors.coverScreenTextPrimary, textAlign = TextAlign.Center)
                        Text(subtitle, color = coverColors.coverScreenTextSecondary,
                            style = ParlorTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        error?.let {
                            Text(
                                text = it,
                                style = ParlorTheme.typography.bodyMedium,
                                color = coverColors.coverScreenTextPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        ParlorButton(revealLabel, onReveal, revealDescription, Modifier.fillMaxWidth(),
                            enabled = enabled, illuminated = true)
                    }
                }
                if (detail.isNotEmpty()) {
                    Text(detail, Modifier.background(coverColors.surfaceElevated, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
                        color = coverColors.coverScreenTextSecondary, style = ParlorTheme.typography.labelMedium,
                        textAlign = TextAlign.Center)
                }
                footer?.invoke()
            }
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
        Column {
            artwork?.invoke()
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        eyebrow?.let {
                            val eyebrowModifier = if (eyebrowHeading) Modifier.semantics { heading() } else Modifier
                            Text(it, eyebrowModifier, color = colors.accentEmber, style = ParlorTheme.typography.labelLarge)
                        }
                        Text(title, Modifier.semantics { heading() }, color = colors.textPrimary,
                            style = if (largeText) ParlorTheme.typography.headingMedium else ParlorTheme.typography.headingLarge)
                    }
                    if (!largeText) HeroEmblem(ParlorIcons.Trophy, colors.accentEmber, colors.accentEmber)
                }
                if (subtitle.isNotBlank()) {
                    Text(subtitle, Modifier.fillMaxWidth(), color = colors.textSecondary, style = ParlorTheme.typography.bodyLarge)
                }
                if (stats.isNotEmpty()) {
                    SectionDivider()
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
}

@Composable
private fun HeroEmblem(icon: ImageVector, ink: Color, accent: Color) {
    Box(Modifier.size(90.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(68.dp).rotate(-12f).background(accent.copy(alpha = .14f), HeroEmblemShape)
            .border(2.dp, accent, HeroEmblemShape))
        Icon(icon, null, Modifier.size(38.dp), tint = ink)
    }
}

/** Layer the light inside the card so the surrounding canvas stays neutral. */
@Composable
fun ParlorSpotlight(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    ParlorCard(modifier.fillMaxWidth(), contentPadding = 20.dp, hero = true) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

private val PrivacyCoverCardShape = RoundedCornerShape(26.dp)
private val HeroEmblemShape = RoundedCornerShape(21.dp)
