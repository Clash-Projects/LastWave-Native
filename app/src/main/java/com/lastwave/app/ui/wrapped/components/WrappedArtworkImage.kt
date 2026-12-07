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
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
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
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(Color(0xFF1A2234), Color(0xFF0A0E19)),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = WrappedColors.IridescentPlatinum.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun ArtistPortraitFallback(
    initials: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(
            Brush.radialGradient(
                listOf(accentColor.copy(alpha = 0.22f), Color(0xFF07131D)),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = PlayfairDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 44.sp,
                letterSpacing = (-1).sp,
            ),
            color = WrappedColors.IridescentPlatinum.copy(alpha = 0.72f),
        )
    }
}
