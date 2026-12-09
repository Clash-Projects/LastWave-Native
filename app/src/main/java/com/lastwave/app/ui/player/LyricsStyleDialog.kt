package com.lastwave.app.ui.player

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.lastwave.app.R
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveSegmentedGroup
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.groupPositionFor

/**
 * Modal bottom sheet for selecting a [LyricsStyle].
 * Tapping any row immediately applies the selection.
 */
@Composable
fun LyricsStyleDialog(
    currentStyle: LyricsStyle,
    onSelectStyle: (LyricsStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val textContext = LocalContext.current
    val styles = LyricsStyle.entries

    ExpressiveModalSheet(
        title = textContext.getString(R.string.common_lyrics_style),
        icon = Icons.Rounded.Lyrics,
        onDismiss = onDismiss,
        scrollable = true,
    ) {
        ExpressiveSegmentedGroup {
            styles.forEachIndexed { index, style ->
                ExpressiveSegmentedOptionRow(
                    selected = style == currentStyle,
                    position = groupPositionFor(index, styles.size),
                    title = style.displayName,
                    onClick = { onSelectStyle(style) },
                )
            }
        }
    }
}
