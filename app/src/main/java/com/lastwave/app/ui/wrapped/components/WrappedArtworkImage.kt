package com.lastwave.app.ui.wrapped.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.wrapped.data.WrappedArtist
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedTrack
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette

/** A song cover, fetched and cached exactly like covers everywhere else in the app. */
@Composable
fun WrappedTrackArtwork(
    track: WrappedTrack?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    decodeSizePx: Int = ROW_DECODE_PX,
) {
    val res = track?.coverRes
    if (res != null) {
        Image(painterResource(res), contentDescription, modifier, contentScale = ContentScale.Crop)
        return
    }
    ArtworkImage(
        name = track?.title.orEmpty(),
        artist = track?.artist.orEmpty(),
        embeddedUrl = track?.coverUrl,
        fallbackIcon = Icons.Rounded.MusicNote,
        decodeSizePx = decodeSizePx,
        modifier = modifier.background(LocalWrappedPalette.current.accent.copy(alpha = 0.28f)),
    )
}

/** An artist photo, fetched and cached exactly like artist images everywhere else in the app. */
@Composable
fun WrappedArtistPortrait(
    artist: WrappedArtist?,
    contentDescription: String,
    accentColor: Color = WrappedColors.OceanicJadeAccent,
    modifier: Modifier = Modifier,
    decodeSizePx: Int = ROW_DECODE_PX,
) {
    val align = artist?.portraitAlignment ?: Alignment.TopCenter
    val res = artist?.portraitRes
    if (res != null) {
        Image(painterResource(res), contentDescription, modifier, alignment = align, contentScale = ContentScale.Crop)
        return
    }
    val name = artist?.name.orEmpty()
    ArtworkImage(
        name = "artist:$name",
        artist = name,
        embeddedUrl = artist?.portraitUrl,
        fallbackIcon = Icons.Rounded.Person,
        alignment = align,
        decodeSizePx = decodeSizePx,
        modifier = modifier.background(accentColor.copy(alpha = 0.32f)),
    )
}

/** Decode covers at display size: full 1200px covers in every row ran the phone out of memory. */
const val ROW_DECODE_PX = 256
const val HERO_DECODE_PX = 900
