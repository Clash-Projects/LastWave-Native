package com.lastwave.app.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest

internal class TvFocusMemory {
    var lastFocused by mutableStateOf<String?>(null)
}

internal val LocalTvFocusMemory = staticCompositionLocalOf { TvFocusMemory() }

/** Each destination owns its saved focus identity, independently of the navigation rail. */
@Composable
internal fun TvFocusScope(content: @Composable () -> Unit) {
    var lastFocused by rememberSaveable { mutableStateOf<String?>(null) }
    val memory = remember { TvFocusMemory().apply { this.lastFocused = lastFocused } }
    val fallback = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(memory.lastFocused) { lastFocused = memory.lastFocused }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!hasFocus) fallback.requestFocus()
    }
    CompositionLocalProvider(LocalTvFocusMemory provides memory) {
        Box(Modifier.fillMaxSize().focusRequester(fallback).onFocusChanged { hasFocus = it.hasFocus }.focusRestorer().focusGroup()) { content() }
    }
}

@Composable
private fun TvAction(
    identity: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val memory = LocalTvFocusMemory.current
    val inDialog = LocalView.current.parent is DialogWindowProvider
    val slot = currentCompositeKeyHash
    val focusIdentity = "$slot:$identity"
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focusIdentity) {
        if (!inDialog) {
            if (focused) memory.lastFocused = focusIdentity
            else if (memory.lastFocused == focusIdentity) requester.requestFocus()
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = modifier
            .graphicsLayer { scaleX = if (focused) 1.025f else 1f; scaleY = scaleX }
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused && !inDialog) memory.lastFocused = focusIdentity
            }
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (focused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (focused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(2.dp, if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer),
    ) { content() }
}

@Composable
fun TvButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TvAction(label, onClick, modifier.defaultMinSize(minHeight = 52.dp)) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun TvHeading(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = 12.dp))
}

@Composable
fun TvMessage(text: String, onRetry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        if (onRetry != null) TvButton("Retry", onRetry)
    }
}

@Composable
fun TvArtwork(url: String?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(url).size(640).crossfade(false).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

@Composable
fun TvCard(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvAction("$title:$subtitle", onClick, modifier.width(180.dp)) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TvArtwork(artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f))
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun TvTrackRow(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TvAction("$title:$subtitle", onClick, Modifier.weight(1f).heightIn(min = 72.dp)) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvArtwork(artworkUrl, Modifier.size(60.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        trailing?.invoke()
    }
}
