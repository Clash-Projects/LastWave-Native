package com.lastwave.app.ui.home

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HomeHeaderSettingsButtonTest {
    @Test
    fun settingsButtonHasAccessibleLabel() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        var clicked = false
        activity.setContent {
            SettingsHeaderButton(onClick = { clicked = true }) {
                Box(Modifier.size(38.dp))
            }
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))

        val owner = checkNotNull(findSemanticsOwner(activity.window.decorView))
        val button = checkNotNull(
            owner.rootSemanticsNode.allNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull() == "Settings"
            },
        ) { "No semantics node labelled Settings" }

        assertTrue(button.config.contains(SemanticsActions.OnClick))
        checkNotNull(button.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
        assertTrue(clicked)
        assertEquals(1, owner.rootSemanticsNode.allNodes().count {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull() == "Settings"
        })
    }

    private fun SemanticsNode.allNodes(): Sequence<SemanticsNode> =
        sequenceOf(this) + children.asSequence().flatMap { it.allNodes() }

    // Compose's root view is not public API; its semanticsOwner getter is reachable by name.
    private fun findSemanticsOwner(view: View): SemanticsOwner? {
        view.javaClass.methods
            .firstOrNull { it.name == "getSemanticsOwner" && it.parameterCount == 0 }
            ?.let { return it.invoke(view) as SemanticsOwner }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findSemanticsOwner(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
