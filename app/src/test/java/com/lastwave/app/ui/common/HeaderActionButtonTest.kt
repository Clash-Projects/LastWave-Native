package com.lastwave.app.ui.common

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
@Config(sdk = [34], application = android.app.Application::class)
class HeaderActionButtonTest {
    @Test
    fun customHeaderActionIsALabelledClickableButton() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val mainLooper = shadowOf(Looper.getMainLooper())
        var clicked = false

        try {
            activity.setContent {
                HeaderActionButton(label = "Settings", onClick = { clicked = true }) {
                    Box(Modifier.size(38.dp))
                }
            }
            mainLooper.idleFor(Duration.ofMillis(200))

            val owner = checkNotNull(findSemanticsOwner(activity.window.decorView))
            val labelled = owner.rootSemanticsNode.allNodes().filter {
                it.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.singleOrNull() == "Settings"
            }.toList()
            assertEquals(1, labelled.size)
            val button = labelled.single()
            assertEquals(
                Role.Button,
                button.config.getOrNull(SemanticsProperties.Role),
            )
            assertTrue(button.config.contains(SemanticsActions.OnClick))
            checkNotNull(button.config.getOrNull(SemanticsActions.OnClick)?.action).invoke()
            assertTrue(clicked)
        } finally {
            activity.setContentView(View(activity))
            controller.pause().stop().destroy()
            mainLooper.idleFor(Duration.ofMillis(200))
        }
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
