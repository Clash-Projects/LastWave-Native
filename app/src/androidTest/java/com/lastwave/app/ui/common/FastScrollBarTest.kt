package com.lastwave.app.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FastScrollBarTest {
    @get:Rule val compose = createComposeRule()

    private fun setList(state: LazyListState, count: Int) {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                        items(count) { index ->
                            Text(
                                text = "Local song ${index + 1}",
                                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                            )
                        }
                    }
                    FastScrollBar(
                        state = state,
                        contentDescription = "Fast scroll through local songs",
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 24.dp),
                    )
                }
            }
        }
    }

    @Test fun draggingTheTrackJumpsThroughALongSongList() {
        val state = LazyListState()
        setList(state, count = 400)
        compose.waitForIdle()
        assertEquals(0, state.firstVisibleItemIndex)

        compose.onNodeWithTag(FastScrollBarTestTag).performTouchInput {
            down(Offset(center.x, 4f))
            moveTo(Offset(center.x, center.y))
            moveTo(Offset(center.x, bottom - 2f))
            up()
        }
        compose.waitForIdle()
        val jumpedTo = state.firstVisibleItemIndex
        assertTrue("Dragging to the bottom should jump deep into the list, was $jumpedTo", jumpedTo > 150)

        val output = InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("fast-scroll-tests")!!.apply { mkdirs() }
        File(output, "after-drag.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        compose.onNodeWithTag(FastScrollBarTestTag).performTouchInput {
            down(Offset(center.x, center.y))
            moveTo(Offset(center.x, 2f))
            up()
        }
        compose.waitForIdle()
        assertTrue("Dragging to the top should return near the start", state.firstVisibleItemIndex < 20)
    }

    @Test fun barIsAbsentWhenEverySongAlreadyFits() {
        setList(LazyListState(), count = 3)
        compose.waitForIdle()
        compose.onNodeWithTag(FastScrollBarTestTag).assertDoesNotExist()
    }
    private fun setPaddedList(state: LazyListState, count: Int) {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    LazyColumn(
                        state = state,
                        contentPadding = PaddingValues(top = 72.dp, bottom = 120.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(count) { index ->
                            Text(
                                text = "Local song ${index + 1}",
                                modifier = Modifier.fillMaxWidth().height(53.dp).padding(horizontal = 16.dp),
                            )
                        }
                    }
                    FastScrollBar(
                        state = state,
                        contentDescription = "Fast scroll through local songs",
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(top = 60.dp, bottom = 36.dp),
                    )
                }
            }
        }
    }

    @Test fun draggingToTheBottomShowsTheLastSongWithPaddingAndPartlyVisibleRows() {
        val state = LazyListState()
        val count = 120
        setPaddedList(state, count)
        compose.waitForIdle()
        assertEquals(0, state.firstVisibleItemIndex)

        compose.onNodeWithTag(FastScrollBarTestTag).performTouchInput {
            down(Offset(center.x, center.y))
            moveTo(Offset(center.x, bottom - 2f))
            up()
        }
        compose.waitForIdle()
        val visible = state.layoutInfo.visibleItemsInfo
        assertEquals(count - 1, visible.last().index)
        assertTrue("The final song must be fully visible", visible.last().offset + visible.last().size <= state.layoutInfo.viewportEndOffset)
    }

    @Test fun accessibilitySetProgressCanJumpToTheEnd() {
        val state = LazyListState()
        val count = 400
        setList(state, count)
        compose.waitForIdle()

        compose.onNodeWithTag(FastScrollBarTestTag)
            .performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        compose.waitForIdle()
        assertEquals(count - 1, state.layoutInfo.visibleItemsInfo.last().index)
    }

}
