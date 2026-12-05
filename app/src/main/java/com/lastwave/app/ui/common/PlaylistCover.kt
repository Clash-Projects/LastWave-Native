package com.lastwave.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.SavedPlaylist

/** Custom/remote cover first, then the earliest track carrying real artwork metadata. */
@Composable
fun PlaylistCover(
    playlist: SavedPlaylist,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius)
    val directCover = playlist.customCoverUri?.takeIf(String::isNotBlank)
        ?: playlist.remoteArtworkUrl?.takeIf(String::isNotBlank)
    var lastSuccessfulPainter by remember(playlist.id) { mutableStateOf<Painter?>(null) }
    var lastValidCover by remember(playlist.id) { mutableStateOf(directCover?.takeIf(String::isNotBlank)) }
    LaunchedEffect(directCover) {
        if (!directCover.isNullOrBlank()) {
            lastValidCover = directCover
        }
    }
    val effectiveCover = directCover?.takeIf(String::isNotBlank) ?: lastValidCover
    var customCoverFailed by remember(effectiveCover) { mutableStateOf(false) }

    val automaticTrack = remember(playlist.tracks) {
        playlist.tracks.firstOrNull { ArtworkNormalizer.isRealImage(it.artworkUrl) }
            ?: playlist.tracks.firstOrNull()
    }

    val fallbackIcon = if (playlist.mode == LOCAL_SONGS_MODE) Icons.Rounded.Folder else Icons.Rounded.MusicNote

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            fallbackIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!effectiveCover.isNullOrBlank() && (!customCoverFailed || lastSuccessfulPainter != null)) {
            val imageRequest = remember(effectiveCover, context) {
                ImageRequest.Builder(context)
                    .data(effectiveCover)
                    .size(512)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = localizationContext.getString(com.lastwave.app.R.string.ui_1_s_cover_7b0a7f, (playlist.title).toString()),
                contentScale = ContentScale.Crop,
                placeholder = lastSuccessfulPainter,
                error = lastSuccessfulPainter,
                onSuccess = { lastSuccessfulPainter = it.painter },
                onError = { customCoverFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (automaticTrack != null) {
            ArtworkImage(
                name = automaticTrack.name,
                artist = automaticTrack.artist,
                embeddedUrl = automaticTrack.artworkUrl,
                fallbackIcon = fallbackIcon,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
