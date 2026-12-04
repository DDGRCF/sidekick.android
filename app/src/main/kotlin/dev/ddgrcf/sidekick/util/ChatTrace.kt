package dev.ddgrcf.sidekick.util

import android.util.Log

/**
 * Single log tag for every chat-routing decision.
 *
 * Chat "cross-talk" (a message from another session/conversation rendered in the wrong place)
 * cannot be diagnosed from a screenshot: the symptom only shows up after several async hops
 * (relay -> event -> Room -> turn grouping -> list keys). Every hop that decides *where* a
 * message belongs logs here, so `adb logcat -s SidekickChat` reconstructs the whole routing
 * decision for one message.
 *
 * Filter examples:
 *   adb logcat -s SidekickChat
 *   adb logcat -s SidekickChat | grep -E "sid=abc|conv=xyz"
 */
object ChatTrace {
    const val TAG = "SidekickChat"

    /** Always-on decision log. Use for anything that changes what the user sees. */
    fun i(area: String, message: String) {
        // Wrapped: chat grouping is pure logic that also runs under plain JVM unit tests, where
        // android.util.Log is an unimplemented stub.
        runCatching { Log.i(TAG, "[$area] $message") }
    }

    /** High-volume detail (per draft tick, per row). Enable with [verbose]. */
    fun d(area: String, message: String) {
        if (verbose) runCatching { Log.d(TAG, "[$area] $message") }
    }

    /** Something is inconsistent but the app recovered (wrong sid for a conv, duplicate convs). */
    fun w(area: String, message: String, error: Throwable? = null) {
        runCatching {
            if (error != null) Log.w(TAG, "[$area] $message", error) else Log.w(TAG, "[$area] $message")
        }
    }

    /** A message was dropped or could not be routed. Always logged. */
    fun e(area: String, message: String, error: Throwable? = null) {
        runCatching {
            if (error != null) Log.e(TAG, "[$area] $message", error) else Log.e(TAG, "[$area] $message")
        }
    }

    /**
     * Verbose switch for the per-tick draft/row logs. On by default in debug builds so a bug
     * report reproduces with full detail; off in release. Flip at runtime from a debug build with
     * `ChatTrace.verbose = false`.
     */
    @Volatile
    var verbose: Boolean = runCatching { dev.ddgrcf.sidekick.BuildConfig.DEBUG }.getOrDefault(false)

    /** `sid=… conv=…` prefix shared by every line of one screen. */
    fun scope(bridgeId: String, sid: String, convId: String): String =
        "bridge=${bridgeId.take(8)} sid=$sid conv=$convId"

    /** Short, stable preview of user text for matching logs (never log full prompts). */
    fun preview(text: String, max: Int = 24): String {
        val flat = text.replace('\n', ' ').trim()
        return if (flat.length <= max) flat else flat.take(max) + "…"
    }
}
