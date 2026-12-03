package com.lastwave.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import com.lastwave.app.data.artwork.ArtistImageRepository

/** The photo URL for an artist name (saved answer straight away, looked up once if unknown). Null while unknown or when there is none. */
@Composable
fun rememberArtistImageUrl(name: String): String? {
    val repo = ArtistImageRepository.get(LocalContext.current)
    var url by remember(name) { mutableStateOf(repo.peek(name)) }
    LaunchedEffect(name) { if (url == null) url = repo.url(name) }
    return url
}

/** An artist's photo, falling back to [fallbackUrl] (e.g. one of their covers) and then a person icon. Use anywhere an artist is shown. */
@Composable
fun ArtistImage(
    name: String,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    fallbackUrl: String? = null,
) {
    val url = rememberArtistImageUrl(name) ?: fallbackUrl
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (!url.isNullOrBlank()) {
            AsyncImage(model = url, contentDescription = name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
