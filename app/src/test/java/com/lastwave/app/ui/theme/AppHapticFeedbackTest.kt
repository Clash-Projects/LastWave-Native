package com.lastwave.app.ui.theme

import android.view.HapticFeedbackConstants
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The tick a control asks for must reach the motor, not the device's
 * haptic-constant table, and long press must keep the view path. Each test pins
 * one branch of that decision.
 */
class AppHapticFeedbackTest {

    private val viewConstants = mutableListOf<Int>()
    private var ticks = 0
    private var tickLands = true

    private fun feedback() = AppHapticFeedback(
        viewHaptic = { constant ->
            viewConstants += constant
            true
        },
        clickTick = {
            ticks++
            tickLands
        },
    )

    @Test
    fun contextClick_drivesTheMotor_andNeverAsksTheView() {
        feedback().performHapticFeedback(HapticFeedbackType.ContextClick)

        assertThat(ticks).isEqualTo(1)
        assertThat(viewConstants).isEmpty()
    }

    @Test
    fun toggleAndSegmentTypes_driveTheMotor() {
        val feedback = feedback()

        feedback.performHapticFeedback(HapticFeedbackType.ToggleOn)
        feedback.performHapticFeedback(HapticFeedbackType.ToggleOff)
        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)

        assertThat(ticks).isEqualTo(4)
        assertThat(viewConstants).isEmpty()
    }

    @Test
    fun noMotor_fallsBackToTheView_withTheUniversallyImplementedConstant() {
        tickLands = false

        feedback().performHapticFeedback(HapticFeedbackType.ToggleOn)

        assertThat(viewConstants).containsExactly(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    @Test
    fun noMotor_keepsContextClick_asContextClick() {
        tickLands = false

        feedback().performHapticFeedback(HapticFeedbackType.ContextClick)

        assertThat(viewConstants).containsExactly(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    @Test
    fun longPress_staysOnTheView_andNeverDrivesTheMotor() {
        feedback().performHapticFeedback(HapticFeedbackType.LongPress)

        assertThat(viewConstants).containsExactly(HapticFeedbackConstants.LONG_PRESS)
        assertThat(ticks).isEqualTo(0)
    }

    @Test
    fun textHandleMove_staysOnTheView() {
        feedback().performHapticFeedback(HapticFeedbackType.TextHandleMove)

        assertThat(viewConstants).containsExactly(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
        assertThat(ticks).isEqualTo(0)
    }
}
