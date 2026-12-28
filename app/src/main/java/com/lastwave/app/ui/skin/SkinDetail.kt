package com.lastwave.app.ui.skin

import com.lastwave.app.ui.common.trackClicks
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.skin.SkinDetailLayout
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.ExplicitTitle
import com.lastwave.app.ui.common.ExpressiveGroupTrackRow
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.common.swipeToQueue

@Composable
internal fun skinDetailLayout(): SkinDetailLayout = LocalSkin.current?.chrome?.detailLayout ?: SkinDetailLayout.DEFAULT

/** Room above an album or playlist header: the default leaves the cover behind it in view. */
@Composable
internal fun skinDetailHeroGap(): Dp = if (skinDetailLayout() == SkinDetailLayout.DEFAULT) 150.dp else 72.dp

/** The terminal layout frames the header in a plain line. */
@Composable
internal fun Modifier.skinDetailFrame(): Modifier =
    if (skinDetailLayout() == SkinDetailLayout.TERMINAL) border(1.dp, MaterialTheme.colorScheme.outline, RectangleShape).padding(12.dp) else this

/** Monospace type over an album or playlist page in the terminal layout. */
@Composable
internal fun SkinDetailTheme(content: @Composable () -> Unit) {
    if (skinDetailLayout() != SkinDetailLayout.TERMINAL) {
        content()
        return
    }
    val typography = MaterialTheme.typography
    // MaterialTheme would put Material's ripple back over the skin's own press effect.
    val indication = LocalIndication.current
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        shapes = MaterialTheme.shapes,
        typography = remember(typography) { typography.withFontFamily(FontFamily.Monospace) },
        motionScheme = MaterialTheme.motionScheme,
    ) {
        CompositionLocalProvider(LocalIndication provides indication, content = content)
    }
}

/**
 * A song row of an album or playlist page in the skin's layout; the default is LastWave's row.
 * The others keep the tap, long press, swipe to queue and [trailing] menu, so every action stays.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SkinDetailTrackRow(
    title: String,
    subtitle: String,
    position: GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    queueTrack: (() -> PlayableTrack)? = null,
    isExplicit: Boolean = false,
    leading: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val layout = skinDetailLayout()
    if (layout == SkinDetailLayout.DEFAULT) {
        ExpressiveGroupTrackRow(title, subtitle, position, onClick, modifier, isPlaying, onLongClick, contentPadding, queueTrack, isExplicit, leading, trailing)
        return
    }
    val colors = MaterialTheme.colorScheme
    val ink = if (isPlaying) colors.primary else colors.onSurface
    Row(
        modifier
            .swipeToQueue(queueTrack)
            .fillMaxWidth()
            .trackClicks(queueTrack, onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (layout == SkinDetailLayout.TERMINAL) {
            Box(Modifier.weight(1f)) { ExplicitTitle(isExplicit) { Text(
                (if (isPlaying) "> " else "  ") + title + subtitle.takeIf { it.isNotBlank() }?.let { "  $it" }.orEmpty(),
                color = ink,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            ) } }
        } else {
            // A leading picture sized for LastWave's row is held to the dense one.
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)), Alignment.Center) { leading() }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                ExplicitTitle(isExplicit) { Text(title, color = ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

/** The root of an album or playlist page, under the skin's detail type. */
@Composable
internal fun SkinDetailBox(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    SkinDetailTheme { Box(modifier, content = content) }
}
