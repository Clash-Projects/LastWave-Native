package com.lastwave.app.ui.theme

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/** Swallows every haptic request; provided app-wide when Settings > Haptic Feedback is off. */
internal object SilentHapticFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

/**
 * Control feedback that does not depend on the device's haptic-constant table.
 *
 * Compose's stock Android implementation forwards every [HapticFeedbackType] to
 * `View.performHapticFeedback(HapticFeedbackConstants.*)`, and those constants are
 * device-defined: a vendor may leave CONTEXT_CLICK, TOGGLE_ON, SEGMENT_TICK and the
 * other types Compose 1.8 added unimplemented, while `performHapticFeedback` still
 * reports success, so the app cannot tell that nothing happened. On such a phone
 * every tap is silent even though a long press still buzzes, which reads as
 * "haptic feedback is broken".
 *
 * So a control tick goes to the Vibrator with a predefined platform effect, which
 * every device with a motor implements, and the view path is kept only where the OS
 * behaviour is the right one (long press, text-handle drag). Both the app setting
 * (the caller chooses whether to use this at all) and the system touch-feedback
 * setting gate it.
 *
 * The two effects are injected so the decision logic is testable without a device.
 */
internal class AppHapticFeedback(
    private val viewHaptic: (Int) -> Boolean,
    private val clickTick: () -> Boolean,
) : HapticFeedback {

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        when (hapticFeedbackType) {
            HapticFeedbackType.LongPress -> viewHaptic(HapticFeedbackConstants.LONG_PRESS)
            HapticFeedbackType.TextHandleMove -> viewHaptic(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
            // A control tick: the motor first, the view only when there is no motor
            // to drive (a haptics-capable screen can still respond).
            else -> if (!clickTick()) viewHaptic(fallbackConstant(hapticFeedbackType))
        }
    }

    internal companion object {
        /**
         * VIRTUAL_KEY is implemented by every device, so it is the honest fallback;
         * the type-specific constants are the ones that go missing.
         */
        internal fun fallbackConstant(type: HapticFeedbackType): Int = when (type) {
            HapticFeedbackType.ContextClick -> HapticFeedbackConstants.CONTEXT_CLICK
            else -> HapticFeedbackConstants.VIRTUAL_KEY
        }
    }
}

/** The app-wide provider: the app setting first, then the system one, per request. */
@Composable
internal fun rememberAppHapticFeedback(enabled: Boolean): HapticFeedback {
    val view = LocalView.current
    val context = LocalContext.current
    return remember(view, context, enabled) {
        if (!enabled) {
            SilentHapticFeedback
        } else {
            val vibrator = defaultVibrator(context)
            AppHapticFeedback(
                viewHaptic = { constant ->
                    runCatching { view.performHapticFeedback(constant) }.getOrDefault(false)
                },
                clickTick = {
                    val motor = vibrator?.takeIf { runCatching { it.hasVibrator() }.getOrDefault(false) }
                    motor != null && systemTouchFeedbackEnabled(context) && vibrateClick(motor)
                },
            )
        }
    }
}

/**
 * The system "touch interaction" toggle. The view path honours it on its own; a
 * motor call does not, so it is checked here instead of vibrating over a user's
 * decision to turn touch feedback off.
 */
private fun systemTouchFeedbackEnabled(context: Context): Boolean = runCatching {
    Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
}.getOrDefault(true)

private const val CLICK_MS = 15L

/** A short click, expressed the way each API level allows (releases ship minSdk 24). */
private fun vibrateClick(vibrator: Vibrator): Boolean = runCatching {
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
            vibrator.vibrate(VibrationEffect.createOneShot(CLICK_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        else -> @Suppress("DEPRECATION") vibrator.vibrate(CLICK_MS)
    }
    true
}.getOrDefault(false)

private fun defaultVibrator(context: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
