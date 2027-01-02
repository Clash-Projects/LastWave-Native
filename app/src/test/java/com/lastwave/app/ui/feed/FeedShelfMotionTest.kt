package com.lastwave.app.ui.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.theme.LocalRenderingPolicy
import com.lastwave.app.ui.theme.RenderingPolicy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class FeedShelfMotionTest {
    @get:Rule val compose = createComposeRule()

    private fun feed(rtl: Boolean = false, policy: RenderingPolicy = RenderingPolicy.Normal) {
        compose.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalRenderingPolicy provides policy,
            ) {
                HorizontalPager(rememberPagerState { 2 }) { page ->
                    if (page == 0) LazyColumn {
                        item {
                            Column {
                                Box(Modifier.fillMaxWidth().height(60.dp).testTag("header"))
                                Box(Modifier.fillMaxWidth().testTag("shelf")) {
                                    FeedMediaRow {
                                        items(5) { Box(Modifier.size(148.dp, 100.dp).testTag("card-$it")) }
                                    }
                                }
                            }
                        }
                        items(15) { Box(Modifier.fillMaxWidth().height(100.dp)) }
                    } else Box(Modifier.fillMaxWidth().height(200.dp).testTag("stats"))
                }
            }
        }
    }

    private fun left(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.left

    @Test fun pullingThenReversingMovesOnlyTheCardsAndKeepsScrolling() {
        feed()
        val row = compose.onNodeWithTag("shelf")
        val rest = left("card-0")
        val header = left("header")
        row.performTouchInput {
            down(Offset(width * 0.15f, center.y))
            moveBy(Offset(width * 0.45f, 0f))
        }
        val pull = left("card-0") - rest
        assertTrue(pull > 10f && pull < row.fetchSemanticsNode().size.width * 0.45f)
        assertEquals(header, left("header"), 0.5f)
        row.performTouchInput { moveBy(Offset(-pull / 2f, 0f)) }
        assertEquals(rest + pull / 2f, left("card-0"), 2f)
        row.performTouchInput { moveBy(Offset(-pull / 2f - 30f, 0f)); advanceEventTime(150); up() }
        compose.waitForIdle()
        assertTrue(left("card-0") < rest)
        assertEquals(header, left("header"), 0.5f)
    }

    @Test fun rtlPullReturnsToTheSameStartAfterCancel() {
        feed(rtl = true)
        val row = compose.onNodeWithTag("shelf")
        val rest = left("card-0")
        row.performTouchInput { down(center); moveBy(Offset(-width * 0.35f, 0f)) }
        assertTrue(left("card-0") < rest)
        row.performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(2000)
        assertEquals(rest, left("card-0"), 1f)
    }

    @Test fun performanceModeKeepsRegularScrollingWithoutSpring() {
        feed(policy = RenderingPolicy.Performance)
        val row = compose.onNodeWithTag("shelf")
        val rest = left("card-0")
        row.performTouchInput { down(center); moveBy(Offset(width * 0.35f, 0f)) }
        assertEquals(rest, left("card-0"), 1f)
        row.performTouchInput { up() }
        row.performTouchInput { swipeUp() }
        compose.onNodeWithTag("header").assertIsNotDisplayed()
    }

    @Test fun tabSwipeOutsideShelfStillWorks() {
        feed()
        compose.onNodeWithTag("header").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("stats").assertIsDisplayed()
    }
}
