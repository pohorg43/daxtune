package com.daxtune.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Global toggle for DaxTune's taptic / haptic feedback (controlled in Settings).
 */
val LocalHapticEnabled = compositionLocalOf { true }

class DaxHaptics(
    private val view: View,
    private val enabled: Boolean
) {
    /** Crisp micro-tick for stepped sliders and EQ band dragging. */
    fun tick() {
        if (!enabled) return
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(code)
    }

    /** Clean tactile confirmation tap for buttons, tiles, and connected segments. */
    fun click() {
        if (!enabled) return
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(code)
    }

    /** Expressive toggle feedback (distinct on/off feel on Android 14+). */
    fun toggle(checked: Boolean) {
        if (!enabled) return
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(code)
    }

    /** Stronger detent feedback for destructive / reset actions. */
    fun reset() {
        if (!enabled) return
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }
}

@Composable
fun rememberDaxHaptics(): DaxHaptics {
    val view = LocalView.current
    val enabled = LocalHapticEnabled.current
    return remember(view, enabled) { DaxHaptics(view, enabled) }
}
