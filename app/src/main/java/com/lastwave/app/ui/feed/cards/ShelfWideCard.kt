/*
 * WideCard: 16:9 thumbnail + title + info line ("Channel • 73M views").
 */
package com.lastwave.app.ui.feed.cards

import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircle
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

/**
 * Wide 16:9 video card. Used when an item declares a rectangular aspect ratio.
 * Shares identical cover height and two-line text with square cards.
 */
@Composable
fun ShelfWideCard(
    title: String,
    infoLine: String,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onPlayClick: (() -> Unit)? = null,
    fallbackIcon: ImageVector = Icons.Rounded.PlayCircle,
    cardWidth: Dp = rememberWideCardWidth(),
    queueTrack: (() -> PlayableTrack)? = null,
) {
    val context = LocalContext.current
    val coverHeight = rememberCoverHeight()
    val art = rememberArtworkCardWidth(artworkUrl, coverHeight, cardWidth)
    Column(
        modifier = modifier
            .width(art.width)
            .cardPressable(onClick = onClick, onLongClick = onLongClick, queueTrack = queueTrack),
    ) {
        Surface(
            shape = SkinCornerShape(CardTokens.coverCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 1.dp,
            modifier = Modifier.width(art.width).height(coverHeight),
        ) {
            // Album-art enrichment would replace this provider thumbnail with a square cover.
            SubcomposeAsyncImage(
                model = remember(artworkUrl, context) {
                    ImageRequest.Builder(context)
                        .data(artworkUrl?.let { if (it.startsWith("//")) "https:$it" else it })
                        .crossfade(300)
                        .build()
                },
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onSuccess = {
                    val size = it.painter.intrinsicSize
                    if (size.width > 0f && size.height > 0f) art.onAspect(size.width / size.height)
                },
                loading = { WideArtworkFallback(fallbackIcon, alpha = 0.35f) },
                error = { WideArtworkFallback(fallbackIcon, alpha = 0.6f) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(CardTokens.coverToTextGap))
        CardTextArea(title = title, infoLine = infoLine)
    }
}

@Composable
private fun WideArtworkFallback(icon: ImageVector, alpha: Float) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            modifier = Modifier.fillMaxSize(0.42f),
        )
    }
}
