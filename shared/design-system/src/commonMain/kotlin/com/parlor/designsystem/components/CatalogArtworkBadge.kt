package com.parlor.designsystem.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.painterResource

/** A matte printed cover. The parent supplies all live text and interaction. */
@Composable
fun CatalogArtworkBadge(artwork: ParlorArtwork, modifier: Modifier = Modifier) {
    CatalogCover(artwork, modifier)
}


/** Minimalist cover used by the shell catalog and Setup. */
@Composable
fun CatalogCover(artwork: ParlorArtwork, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(artwork.cover),
        contentDescription = null,
        modifier = modifier.size(ParlorTheme.spacing.xxxl).clearAndSetSemantics { },
        contentScale = ContentScale.Crop,
    )
}
