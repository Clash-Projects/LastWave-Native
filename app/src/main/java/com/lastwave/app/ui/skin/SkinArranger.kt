package com.lastwave.app.ui.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.skin.SkinPlayer
import com.lastwave.app.data.skin.SkinPlayerElement
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A small stand-in for the free-form page: drag a part to move it, tap it to change it. */
@Composable
internal fun SkinArranger(player: SkinPlayer, viewModel: SkinEditorViewModel) {
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    var pageIndex by remember { mutableIntStateOf(0) }
    var selected by remember { mutableIntStateOf(-1) }
    val raw = pages.getOrNull(pageIndex).orEmpty()

    // Reads the page as it is now, not as it was when a gesture or text edit began.
    fun change(index: Int, values: Map<String, JsonElement>) {
        val now = viewModel.pages.value.getOrNull(pageIndex) ?: return
        val element = now.getOrNull(index) ?: return
        viewModel.setPage(pageIndex, now.toMutableList().also { it[index] = JsonObject(element + values) })
    }

    if (pages.size > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pages.indices.forEach { i ->
                FilterChip(
                    selected = i == pageIndex,
                    onClick = {
                        pageIndex = i
                        selected = -1
                    },
                    label = { Text(stringResource(R.string.skin_ed_page, i + 1)) },
                )
            }
        }
    }
    Text(stringResource(R.string.skin_ed_arrange_hint), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val ink = player.foreground?.toColor() ?: Color.White
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth(PREVIEW_SCALE)
                .aspectRatio(0.5f)
                .background(player.background.color?.toColor() ?: Color(0xFF202020))
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .clipToBounds()
                .onSizeChanged { size = it },
        ) {
            raw.forEachIndexed { index, json ->
                val element = remember(json) { SkinParser.element(json) }
                if (element != null) {
                    key(pageIndex, index) {
                        ArrangedPart(
                            element, player, ink, selected == index,
                            onSelect = { selected = index },
                            onMoved = { by ->
                                if (size.width > 0 && size.height > 0) {
                                    change(
                                        index,
                                        // Kept on the page, or it could not be grabbed again.
                                        mapOf(
                                            "x" to JsonPrimitive((element.x + by.x / size.width).coerceIn(0f, 1f)),
                                            "y" to JsonPrimitive((element.y + by.y / size.height).coerceIn(0f, 1f)),
                                        ),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    Choices(R.string.skin_ed_add, AddableParts, selected = null) { type ->
        val part = buildMap<String, JsonElement> {
            put("type", JsonPrimitive(type))
            if (type == "text") put("text", JsonPrimitive("{title}"))
            if (type == "box") {
                put("width", JsonPrimitive(0.5f))
                put("height", JsonPrimitive(0.1f))
            }
            if (type == "lyrics" || type == "queue") put("height", JsonPrimitive(0.4f))
        }
        viewModel.setPage(pageIndex, raw + JsonObject(part))
        selected = raw.size
    }
    val element = raw.getOrNull(selected)?.let { json -> remember(json) { SkinParser.element(json) } }
    if (element != null) {
        key(pageIndex, selected) {
            val index = selected
            PartControls(
                element = element,
                onChange = { name, value -> change(index, mapOf(name to value)) },
                // A page without parts would fall back to the column layout.
                onRemove = if (raw.size < 2) null else {
                    {
                        selected = -1
                        viewModel.setPage(pageIndex, raw.filterIndexed { i, _ -> i != index })
                    }
                },
            )
        }
    }
}

@Composable
private fun ArrangedPart(
    element: SkinElement,
    player: SkinPlayer,
    ink: Color,
    selected: Boolean,
    onSelect: () -> Unit,
    onMoved: (Offset) -> Unit,
) {
    var drag by remember { mutableStateOf(Offset.Zero) }
    val select by rememberUpdatedState(onSelect)
    val moved by rememberUpdatedState(onMoved)
    val isText = element.type == SkinPlayerElement.TEXT
    val isArt = element.type == SkinPlayerElement.ARTWORK
    Box(
        Modifier
            .placeOnPage(element, element.pageWidth(player))
            // The drag moves the part in the page's directions, whatever way the part is turned.
            .graphicsLayer {
                translationX = drag.x
                translationY = drag.y
            }
            // Keyed on nothing that a save changes, so a drag is never cut off half way.
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { select() },
                    onDragEnd = {
                        moved(drag)
                        drag = Offset.Zero
                    },
                    onDragCancel = { drag = Offset.Zero },
                ) { change, by ->
                    change.consume()
                    drag += by
                }
            }
            .clickable { select() }
            .graphicsLayer { rotationZ = element.rotation }
            .then(if (isArt) Modifier.aspectRatio(1f) else Modifier)
            .background(element.color?.toColor()?.takeIf { element.type == SkinPlayerElement.BOX } ?: ink.copy(alpha = 0.12f))
            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else ink.copy(alpha = 0.4f))
            .heightIn(min = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val textSize = if (isText) element.textSize * PREVIEW_SCALE else 11f
        Text(
            if (isText) element.text else element.type.key,
            color = element.color?.toColor()?.takeIf { isText } ?: ink,
            fontSize = textSize.sp,
            lineHeight = (textSize * 1.25f).sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PartControls(element: SkinElement, onChange: (String, JsonElement) -> Unit, onRemove: (() -> Unit)?) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(element.type.key, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (onRemove != null) TextButton(onClick = onRemove) { Text(stringResource(R.string.skin_ed_remove)) }
        }
        if (element.type == SkinPlayerElement.TEXT) {
            var text by remember(element.text) { mutableStateOf(element.text) }
            LaunchedEffect(text) {
                // Each save restyles the app, so it waits for a pause in typing.
                delay(TYPING_PAUSE_MS)
                if (text != element.text) onChange("text", JsonPrimitive(text))
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(200) },
                label = { Text(stringResource(R.string.skin_ed_text)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Amount(R.string.skin_ed_text_size, element.textSize, 6f..80f) { onChange("textSize", JsonPrimitive(it)) }
        }
        if (element.type == SkinPlayerElement.TEXT || element.type == SkinPlayerElement.BOX) {
            ColorRow(R.string.skin_ed_color, element.color, Color.White) { onChange("color", JsonPrimitive(it.orEmpty())) }
        }
        Amount(R.string.skin_ed_width, element.width ?: 0.88f, 0.05f..1f) { onChange("width", JsonPrimitive(it)) }
        if (element.type in SizedParts) {
            Amount(R.string.skin_ed_height, element.height ?: 0.1f, 0.005f..1f) { onChange("height", JsonPrimitive(it)) }
        }
        Amount(R.string.skin_ed_rotation, element.rotation, 0f..359f) { onChange("rotation", JsonPrimitive(it)) }
    }
}

/** The preview is this much of the screen's width, so text is drawn this much smaller. */
private const val PREVIEW_SCALE = 0.7f
private const val TYPING_PAUSE_MS = 400L

private val SizedParts =
    setOf(SkinPlayerElement.BOX, SkinPlayerElement.VISUALIZER, SkinPlayerElement.LYRICS, SkinPlayerElement.QUEUE)
private val AddableParts = listOf("text", "box", "visualizer", "artwork", "info", "seekbar", "controls", "actions", "topbar", "lyrics", "queue")
