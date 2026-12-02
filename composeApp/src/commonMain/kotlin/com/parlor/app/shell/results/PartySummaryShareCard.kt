package com.parlor.app.shell.results

import androidx.compose.runtime.Composable
import com.parlor.networking.protocol.PublicPartyPlaylist

@Composable
internal fun PartySummaryShareCard(playlist: PublicPartyPlaylist) {
    playlist.completedHighlights()?.let { formatPartyShareCard(it) }?.let { SummaryShareCard(it) }
}
