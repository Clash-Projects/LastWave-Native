package com.lastwave.app.ui.wrapped.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.IosShare
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.ui.wrapped.state.WrappedStoryTiming
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette

/** Reserves status-bar + cutout insets plus persistent WrappedHeader height for slide foregrounds. */
@Composable
fun Modifier.wrappedHeaderClearance(): Modifier =
    windowInsetsPadding(
        WindowInsets.statusBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ).padding(top = 88.dp)

/**
 * Persistent story header outside the slide transition: rounded progress pills, the LastWave mark
 * with the chapter name, and tonal share / close buttons. Colours follow the current slide palette.
 */
@Composable
fun WrappedHeader(
    slideIndex: Int,
    totalSlides: Int,
    label: String,
    activeProgressProvider: () -> Float,
    isCompleted: Boolean = false,
    onGoTo: (Int) -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
) {
    val palette = LocalWrappedPalette.current
    val fg by animateColorAsState(palette.fg, tween(600), label = "hdrFg")
    val showChapter = slideIndex != WrappedStoryTiming.INTRO_INDEX

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
            .padding(top = 8.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showChapter) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0 until totalSlides) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(20.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                            onClick = { onGoTo(i) },
                        )
                        .semantics { contentDescription = "Slide ${i + 1}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                        val radius = CornerRadius(size.height / 2f)
                        drawRoundRect(color = fg.copy(alpha = 0.22f), cornerRadius = radius)
                        val fill = when {
                            i < slideIndex -> 1f
                            i == slideIndex -> if (isCompleted) 1f else activeProgressProvider().coerceIn(0f, 1f)
                            else -> 0f
                        }
                        if (fill > 0f) {
                            drawRoundRect(color = fg, size = Size(size.width * fill, size.height), cornerRadius = radius)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showChapter) {
                Image(
                    painter = painterResource(R.drawable.wrapped_logo_default),
                    contentDescription = "LastWave",
                    modifier = Modifier.size(26.dp),
                )
                Text(
                    text = label,
                    style = Xp.title.copy(fontSize = Xp.label.fontSize * 1.15f),
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (onToggleMute != null) HeaderButton(
                if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                if (muted) "Unmute Wrapped music" else "Mute Wrapped music",
                onToggleMute,
            )
            if (showChapter) HeaderButton(Icons.Rounded.IosShare, "Share slide", onShare)
            HeaderButton(Icons.Rounded.Close, "Close recap", onClose)
        }
    }
}

@Composable
private fun HeaderButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    val palette = LocalWrappedPalette.current
    FilledTonalIconButton(
        onClick = onClick,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = palette.fg.copy(alpha = 0.14f),
            contentColor = palette.fg,
        ),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}
