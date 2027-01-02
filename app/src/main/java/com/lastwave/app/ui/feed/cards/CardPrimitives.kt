/*
 * Shared primitives for the native shelf card system (liquid-glass style).
 * Press scale, haptics, crossfade artwork with soft placeholder, info line.
 */
package com.lastwave.app.ui.feed.cards

import com.lastwave.app.ui.common.trackClicks
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.ExplicitTitle
import com.lastwave.app.ui.common.explicitTitleWidth
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.common.ArtworkImage

/** Modifier that adds the shared press-scale + haptic + click/long-click. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.cardPressable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    queueTrack: (() -> PlayableTrack)? = null,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "cardPressScale",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .trackClicks(
            track = queueTrack,
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            onLongClick = onLongClick?.let {
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    it()
                }
            },
        )
}

/** Rounded-corner artwork surface with the app's crossfade loader + fallback. */
@Composable
internal fun CardArtwork(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    fallbackIcon: ImageVector,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CardTokens.coverCornerRadius,
    decodeSizePx: Int? = null,
    onAspect: ((Float) -> Unit)? = null,
) {
    Surface(
        shape = SkinCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
        modifier = modifier,
    ) {
        Box(Modifier.fillMaxSize().clip(SkinCornerShape(cornerRadius))) {
            ArtworkImage(
                name = title,
                artist = subtitle,
                embeddedUrl = artworkUrl,
                fallbackIcon = fallbackIcon,
                decodeSizePx = decodeSizePx,
                onAspect = onAspect,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Exactly two text lines per card, both limited to the cover width:
 * Title (1 line, 14sp medium, ellipsis) and Info line (1 line, 12sp muted, ellipsis).
 * Fixed container height ensures cards with short, long, or missing info lines
 * maintain identical total height without shifting or clipping.
 */
@Composable
internal fun CardTextArea(
    title: String,
    infoLine: String? = "",
    modifier: Modifier = Modifier,
    isExplicit: Boolean = false,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = CardTokens.textAreaHeight)
            .padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        ExplicitTitle(isExplicit) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = CardTokens.titleFontSize,
                    fontWeight = FontWeight.Medium,
                    lineHeight = CardTokens.titleLineHeight,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.explicitTitleWidth(isExplicit),
            )
        }
        if (!infoLine.isNullOrBlank()) {
            Spacer(Modifier.height(CardTokens.titleToInfoGap))
            Text(
                text = infoLine,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = CardTokens.infoFontSize,
                    lineHeight = CardTokens.infoLineHeight,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Bold card title, ellipsized. */
@Composable
internal fun CardTitle(text: String, maxLines: Int = 1, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** One-line muted info line (artist, type, plays/views). */
@Composable
internal fun CardInfoLine(text: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        modifier = modifier,
    )
}
