package com.parlor.designsystem.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.painterResource

/** A matte printed cover. The parent supplies all live text and interaction. */
@Composable
fun CatalogArtworkBadge(artwork: ParlorArtwork, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(percent = 24)
    CatalogCover(artwork, modifier.clip(shape).border(1.dp, ParlorTheme.colors.borderSubtle, shape))
}


/** Minimalist cover used by the shell catalog and Setup. */
@Composable
fun CatalogCover(artwork: ParlorArtwork, modifier: Modifier = Modifier) {
    val filter = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.76f) }) }
    Image(
        painter = painterResource(artwork.cover),
        contentDescription = null,
        modifier = modifier.size(ParlorTheme.spacing.xxxl).clearAndSetSemantics { }
            .background(artwork.pigment)
            .drawWithCache {
                // Preserve the full height of each 320 × 190 print. Feather only its outer rays
                // into the matching pigment when the frame is wider than the illustration.
                val margin = (size.width - size.height * PRINT_RATIO) / 2
                val clear = artwork.pigment.copy(alpha = 0f)
                val edge = if (margin > 0f && size.height > 0f) {
                    val start = margin / size.width
                    val end = start + size.height * 0.25f / size.width
                    Brush.horizontalGradient(
                        start to artwork.pigment, end to clear,
                        1f - end to clear, 1f - start to artwork.pigment,
                    )
                } else null
                onDrawWithContent {
                    drawContent()
                    if (edge != null) drawRect(edge)
                }
            },
        contentScale = ContentScale.FillHeight,
        colorFilter = filter,
    )
}

private const val PRINT_RATIO = 320f / 190f
