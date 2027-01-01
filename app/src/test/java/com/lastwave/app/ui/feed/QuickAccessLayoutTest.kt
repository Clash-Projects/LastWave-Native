package com.lastwave.app.ui.feed

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.feed.FeedQuickTile
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuickAccessLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val liked = FeedQuickTile(title = "Liked Songs", subtitle = "Saved songs", isLiked = true)

    @Test
    fun phoneCardsWrapTheirContentInsteadOfFillingTheFeedHeight() {
        showTiles(fontScale = 1f)

        val height = compose.onNode(hasText(liked.title) and hasClickAction())
            .getUnclippedBoundsInRoot().height
        println("Quick access card at font scale 1.0: ${height.value} dp")
        assertThat(height.value).isAtLeast(48f)
        assertThat(height.value).isAtMost(200f)
    }

    @Test
    fun largeTextCardsRemainContentSizedAndClickable() {
        var selected: FeedQuickTile? = null
        showTiles(fontScale = 2f, onClick = { selected = it })

        val card = compose.onNode(hasText(liked.title) and hasClickAction())
        println("Quick access card at font scale 2.0: ${card.getUnclippedBoundsInRoot().height.value} dp")
        assertThat(card.getUnclippedBoundsInRoot().height.value).isAtMost(280f)
        compose.onNodeWithText(liked.title).performClick()
        assertThat(selected).isEqualTo(liked)
    }

    private fun showTiles(fontScale: Float, onClick: (FeedQuickTile) -> Unit = {}) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                MaterialTheme {
                    Box(Modifier.size(360.dp, 640.dp)) {
                        QuickTilesGrid(tiles = listOf(liked), onTileClick = onClick)
                    }
                }
            }
        }
    }
}
