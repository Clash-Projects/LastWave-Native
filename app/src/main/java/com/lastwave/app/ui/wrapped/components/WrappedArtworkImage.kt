package com.lastwave.app.ui.wrapped.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.lastwave.app.ui.wrapped.data.WrappedArtist
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedTrack
import java.util.Locale

@Composable
fun WrappedTrackArtwork(
    track: WrappedTrack?,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val url = track?.coverUrl?.takeIf(String::isNotBlank)
    val res = track?.coverRes
    when {
        url != null -> {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(url)
                    .crossfade(false)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier,
                loading = {
                    if (res != null) {
                        Image(
                            painter = painterResource(res),
                            contentDescription = contentDescription,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        TrackArtworkFallback(modifier = Modifier.fillMaxSize())
                    }
                },
                error = {
                    if (res != null) {
                        Image(
                            painter = painterResource(res),
                            contentDescription = contentDescription,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        TrackArtworkFallback(modifier = Modifier.fillMaxSize())
                    }
                },
            )
        }
        res != null -> {
            Image(
                painter = painterResource(res),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier,
            )
        }
        else -> TrackArtworkFallback(modifier = modifier)
    }
}

@Composable
fun WrappedArtistPortrait(
    artist: WrappedArtist?,
    contentDescription: String,
    accentColor: Color = WrappedColors.OceanicJadeAccent,
    modifier: Modifier = Modifier,
) {
    val url = artist?.portraitUrl?.takeIf(String::isNotBlank)
    val res = artist?.portraitRes
    val align = artist?.portraitAlignment ?: Alignment.TopCenter
    val initials = artist?.name.orEmpty()
        .split(' ')
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifBlank { "?" }
        .uppercase(Locale.ROOT)

    when {
        url != null -> {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(url)
                    .crossfade(false)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                alignment = align,
                modifier = modifier,
                loading = {
                    if (res != null) {
                        Image(
                            painter = painterResource(res),
                            contentDescription = contentDescription,
                            contentScale = ContentScale.Crop,
                            alignment = align,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        ArtistPortraitFallback(initials, accentColor, Modifier.fillMaxSize())
                    }
                },
                error = {
                    if (res != null) {
                        Image(
                            painter = painterResource(res),
                            contentDescription = contentDescription,
                            contentScale = ContentScale.Crop,
                            alignment = align,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        ArtistPortraitFallback(initials, accentColor, Modifier.fillMaxSize())
                    }
                },
            )
        }
        res != null -> {
            Image(
                painter = painterResource(res),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                alignment = align,
                modifier = modifier,
            )
        }
        else -> ArtistPortraitFallback(initials, accentColor, modifier)
    }
}

@Composable
private fun TrackArtworkFallback(modifier: Modifier = Modifier) {
    val palette = com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette.current
    Box(modifier = modifier.background(palette.accent.copy(alpha = 0.28f)), contentAlignment = Alignment.Center) {
        Icon(imageVector = Icons.Rounded.MusicNote, contentDescription = null, tint = palette.fg)
    }
}

@Composable
private fun ArtistPortraitFallback(
    initials: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette.current
    Box(modifier = modifier.background(accentColor.copy(alpha = 0.32f)), contentAlignment = Alignment.Center) {
        Text(text = initials, style = Xp.hero(24.sp, weight = 760), color = palette.fg)
    }
}
