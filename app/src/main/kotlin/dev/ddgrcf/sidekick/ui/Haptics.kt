package dev.ddgrcf.sidekick.ui

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Reliable tactile feedback helpers for Android linear motors.
 * Compose's default HapticFeedbackType.TextHandleMove maps to TEXT_HANDLE_MOVE,
 * which is silent or imperceptible on many OEM ROMs (e.g. Android 14-16 OriginOS).
 */
internal object SidekickHaptics {
    /** Light mechanical tick: slider grab/settle, option/tab/switch toggles, copy/expand. */
    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /** Crisp button click / detent notch: primary actions, slider notch crossings, send/approve. */
    fun click(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Heavy pulse: long-press menus, stop/decline/delete actions. */
    fun heavy(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}
