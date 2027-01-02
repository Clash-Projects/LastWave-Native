package com.lastwave.app.ui.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.skin.SkinSurfaceControls

/** A surface's keys over its frames: a d-pad bottom left, buttons bottom right, fullscreen top right. */
@Composable
internal fun SkinCodePad(
    controls: SkinSurfaceControls,
    color: Color,
    fullscreen: Boolean,
    onKey: (String, Boolean) -> Unit,
    onFullscreen: () -> Unit,
) {
    val unit = 48.dp * controls.size
    Box((if (fullscreen) Modifier.safeDrawingPadding() else Modifier).fillMaxSize().padding(8.dp).alpha(controls.opacity)) {
        IconButton(onFullscreen, Modifier.align(Alignment.TopEnd)) {
            Icon(
                if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                stringResource(if (fullscreen) R.string.skin_code_exit_fullscreen else R.string.skin_code_fullscreen),
                tint = color,
            )
        }
        if (controls.dpad) {
            Box(Modifier.align(Alignment.BottomStart).size(unit * 3)) {
                Arrows.forEach { (name, place) ->
                    PadKey(name, stringResource(place.label), unit, color, onKey, Modifier.align(place.alignment)) {
                        Icon(Icons.Rounded.KeyboardArrowUp, null, Modifier.rotate(place.turn), tint = color)
                    }
                }
            }
        }
        if (controls.buttons.isNotEmpty()) {
            Column(Modifier.align(Alignment.BottomEnd), horizontalAlignment = Alignment.End) {
                controls.buttons.chunked(3).forEach { row ->
                    Row {
                        row.forEach { name ->
                            PadKey(name, stringResource(R.string.skin_code_button, name.uppercase()), unit, color, onKey) {
                                Text(name.uppercase(), color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Sends down when touched and up when let go or slid off; screen readers get a press and release per tap. */
@Composable
private fun PadKey(
    name: String,
    label: String,
    unit: Dp,
    color: Color,
    onKey: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var held by remember { mutableStateOf(false) }
    Box(
        modifier
            .size(unit)
            .padding(2.dp)
            .background(color.copy(alpha = if (held) 0.45f else 0.2f), CircleShape)
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onKey(name, true)
                    onKey(name, false)
                    true
                }
            }
            .pointerInput(name) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    held = true
                    onKey(name, true)
                    waitForUpOrCancellation()?.consume()
                    held = false
                    onKey(name, false)
                }
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

private class Arrow(val label: Int, val alignment: Alignment, val turn: Float)

private val Arrows = listOf(
    "up" to Arrow(R.string.skin_code_key_up, Alignment.TopCenter, 0f),
    "right" to Arrow(R.string.skin_code_key_right, AbsoluteAlignment.CenterRight, 90f),
    "down" to Arrow(R.string.skin_code_key_down, Alignment.BottomCenter, 180f),
    "left" to Arrow(R.string.skin_code_key_left, AbsoluteAlignment.CenterLeft, 270f),
)
