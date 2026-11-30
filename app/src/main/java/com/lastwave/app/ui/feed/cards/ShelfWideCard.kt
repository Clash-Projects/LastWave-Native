/*
 * WideCard: 16:9 thumbnail + title + info line ("Channel • 73M views").
 */
package com.lastwave.app.ui.feed.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp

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
) {
    val coverHeight = rememberCoverHeight()
    val art = rememberArtworkCardWidth(artworkUrl, coverHeight, cardWidth)
    Column(
        modifier = modifier
            .width(art.width)
            .cardPressable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier
                .width(art.width)
                .height(coverHeight),
        ) {
            CardArtwork(
                title = title,
                subtitle = infoLine,
                artworkUrl = artworkUrl,
                fallbackIcon = fallbackIcon,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = CardTokens.coverCornerRadius,
                onAspect = art.onAspect,
            )
        }
        Spacer(Modifier.height(CardTokens.coverToTextGap))
        CardTextArea(title = title, infoLine = infoLine)
    }
}
