package com.lastwave.app.ui.player.lyricsshare

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import kotlin.math.min
import kotlin.math.roundToInt

/** Drag and pinch the photo behind a frame of the card's shape; the frame's content becomes the background. */
@Composable
internal fun PhotoCropScreen(
    bitmap: Bitmap,
    photo: SharePhoto,
    shape: ShareShape,
    onDone: (SharePhoto, ShareShape) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var part by rememberSaveable { mutableStateOf(photo) }
    var frameShape by rememberSaveable { mutableStateOf(shape) }
    val aspect = frameShape.width.toFloat() / frameShape.height
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    BackHandler(onBack = onCancel)

    Column(modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Text(
            stringResource(R.string.lyshare_photo_hint),
            color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        )
        val label = stringResource(R.string.lyshare_backdrop_photo)
        // The same moves for people who cannot drag.
        val steps = listOf(
            R.string.lyshare_photo_left to Offset(1f, 0f), R.string.lyshare_photo_right to Offset(-1f, 0f),
            R.string.mod_move_up_cd to Offset(0f, 1f), R.string.mod_move_down_cd to Offset(0f, -1f),
        ).map { (name, way) ->
            CustomAccessibilityAction(stringResource(name)) {
                part = part.moved(bitmap.width, bitmap.height, aspect, 1f, way.x * 0.15f, way.y * 0.15f)
                true
            }
        }
        Canvas(
            Modifier.weight(1f).fillMaxWidth().clipToBounds()
                .semantics {
                    contentDescription = label
                    customActions = steps
                }
                .pointerInput(bitmap, aspect) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val frame = cropFrame(Size(size.width.toFloat(), size.height.toFloat()), aspect, 20.dp.toPx())
                        val at = centroid - frame.center
                        part = part.moved(bitmap.width, bitmap.height, aspect, frame.width, pan.x, pan.y, zoom, at.x, at.y)
                    }
                },
        ) {
            val frame = cropFrame(size, aspect, 20.dp.toPx())
            val window = part.window(bitmap.width, bitmap.height, aspect)
            val scale = frame.width / window.width
            drawImage(
                image,
                dstOffset = IntOffset((frame.left - window.left * scale).roundToInt(), (frame.top - window.top * scale).roundToInt()),
                dstSize = IntSize((bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt()),
            )
            clipRect(frame.left, frame.top, frame.right, frame.bottom, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.65f)) }
            for (third in 1..2) {
                val x = frame.left + frame.width * third / 3
                val y = frame.top + frame.height * third / 3
                drawLine(Color.White.copy(alpha = 0.35f), Offset(x, frame.top), Offset(x, frame.bottom), 1.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.35f), Offset(frame.left, y), Offset(frame.right, y), 1.dp.toPx())
            }
            drawRect(Color.White, frame.topLeft, frame.size, style = Stroke(2.dp.toPx()))
        }
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Dial(R.string.lyshare_photo_zoom, part.zoom, 1f..MAX_PHOTO_ZOOM, Color.White) {
                part = part.moved(bitmap.width, bitmap.height, aspect, 1f, 0f, 0f, by = it / part.zoom)
            }
            ChipRow { ShareShape.entries.forEach { Chip(stringResource(it.label), it == frameShape, Color.White) { frameShape = it } } }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onCancel, modifier = Modifier.weight(1f).height(52.dp)) {
                Text(stringResource(R.string.common_cancel), color = Color.White, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onDone(part, frameShape) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text(stringResource(R.string.common_done), fontWeight = FontWeight.Bold) }
        }
    }
}

/** The largest frame of [aspect] in [area] with [margin] around it. */
private fun cropFrame(area: Size, aspect: Float, margin: Float): Rect {
    val width = min(area.width - 2 * margin, (area.height - 2 * margin) * aspect).coerceAtLeast(1f)
    return Rect(Offset((area.width - width) / 2, (area.height - width / aspect) / 2), Size(width, width / aspect))
}
