package com.lastwave.app.tv

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.TrackDetailsViewModel

@Composable
internal fun TvPlayerTrackDetailsDialog(
    track: PlayableTrack,
    onDismiss: () -> Unit,
    viewModel: TrackDetailsViewModel = hiltViewModel(),
) {
    val specs by viewModel.specs.collectAsStateWithLifecycle()
    LaunchedEffect(track) {
        viewModel.load(track.title, track.artist, track.album, track.artworkUrl, track.videoId, track.durationMs)
    }
    TvPlayerDialog("Audio details and metadata", onDismiss) {
        val details = specs
        if (details == null || details.title != track.title || details.artist != track.artist) {
            item { TvMessage("Resolving track details…") }
        } else {
            val rows = listOfNotNull(
                "Title" to details.title,
                "Artist" to details.artist,
                details.album?.let { "Album" to it },
                "Quality" to details.qualityBadge,
                "Audio codec" to details.audioCodec,
                "Resolution" to details.bitDepthSampleRate,
                details.bitrate?.let { "Bitrate" to it },
                "Provider" to details.provider,
                details.canvasSource?.let { "Canvas" to it },
                "Duration" to details.durationText,
                if (details.downloadedEntity != null) "Download" to "Saved on this device" else if (details.isDownloading) "Download" to "In progress" else null,
                details.genre?.let { "Genre" to it },
                details.composer?.let { "Composer" to it },
                details.releaseDate?.let { "Release date" to it },
                details.label?.let { "Label" to it },
                details.trackNumber?.let { "Track number" to "$it${details.trackCount?.let { total -> " of $total" }.orEmpty()}" },
                details.discNumber?.let { "Disc number" to "$it${details.discCount?.let { total -> " of $total" }.orEmpty()}" },
                details.contentRating?.let { "Content rating" to it },
                if (details.isScrobbleStatsLoaded) "Your plays" to details.userPlayCount.toString() else null,
                if (details.isScrobbleStatsLoaded) "Global plays" to details.globalPlayCount.toString() else null,
                if (details.isScrobbleStatsLoaded) "Listeners" to details.listenersCount.toString() else null,
                details.lastPlayedText?.let { "Last played" to it },
                details.wikiSummary?.let { "About this track" to it },
            )
            items(rows, key = { it.first }) { (label, value) -> TvTrackDetailRow(label, value) }
        }
    }
}

@Composable
private fun TvTrackDetailRow(label: String, value: String) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            .border(2.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
            .focusable().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
