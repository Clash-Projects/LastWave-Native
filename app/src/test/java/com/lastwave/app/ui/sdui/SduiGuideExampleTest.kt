package com.lastwave.app.ui.sdui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.sdui.SduiAction
import com.lastwave.app.data.sdui.SduiParser
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The campaign file the server's guide shows to agents, as it reaches a phone after import. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SduiGuideExampleTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the guide's example draws its words and its button works`() {
        val json = checkNotNull(javaClass.getResource("/sdui/from-guide.json")).readText()
        val campaign = checkNotNull(SduiParser.document(json)).campaigns.single()
        val acted = mutableListOf<SduiAction>()
        compose.setContent {
            MaterialTheme {
                SduiLayout(campaign.root, SduiContext(tablet = false, dark = true, language = "hi", play = false, now = { 0L }, act = { acted += it }))
            }
        }
        compose.onNodeWithText("नए मिक्स आ गए").assertIsDisplayed()
        compose.onNodeWithText("Listen").performClick()
        compose.runOnIdle { assertThat(acted.single().type).isEqualTo("open") }
    }
}
