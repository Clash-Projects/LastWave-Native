package com.lastwave.app.ui.skin

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A tap that flashes the pressed area and flickers out in a few hard frames,
 * in place of the ripple. Used for clickables that take the theme's indication.
 */
internal data class FlickerIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FlickerNode(interactionSource, color)
}

private class FlickerNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
) : Modifier.Node(), DrawModifierNode {

    private var alpha = 0f
    private var flicker: Job? = null

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                if (interaction is PressInteraction.Press) {
                    flicker?.cancel()
                    flicker = coroutineScope.launch {
                        for (frame in Frames) {
                            alpha = frame
                            invalidateDraw()
                            delay(FRAME_MS)
                        }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (alpha > 0f) drawRect(color.copy(alpha = color.alpha * alpha))
    }

    private companion object {
        val Frames = floatArrayOf(0.45f, 0f, 0.32f, 0f, 0.18f, 0f)
        const val FRAME_MS = 45L
    }
}
