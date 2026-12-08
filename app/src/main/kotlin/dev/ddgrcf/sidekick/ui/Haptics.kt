package dev.ddgrcf.sidekick.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Reliable, layered tactile feedback helpers for Android linear motors.
 *
 * Uses modern Android 11+/14+ constants (CONFIRM, SEGMENT_TICK) when supported so slider detents,
 * confirmation submits, light toggles, and destructive actions each have a distinct physical feel,
 * while falling back cleanly to universally felt constants on older Android versions and OEM ROMs.
 */
internal object SidekickHaptics {
    /** Light mechanical tick: option/tab/switch toggles, row taps, copy/expand. */
    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /** Crisp mechanical detent: discrete slider notch crossings & stepped scrubbers. */
    fun detent(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(code)
    }

    /** Crisp button click: primary actions, FABs, send/open triggers. */
    fun click(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Positive confirmation pulse: approve, launch session, save settings, confirm queued send. */
    fun confirm(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(code)
    }

    /** Heavy pulse: long-press menus, stop/decline/delete/revoke actions. */
    fun heavy(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}
