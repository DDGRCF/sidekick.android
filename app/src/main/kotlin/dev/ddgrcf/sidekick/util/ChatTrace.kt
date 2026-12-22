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

    // Only these metadata-only events are available for manual export. Never
    // copy arbitrary logcat output, exceptions or message bodies into the buffer.
    private val exportable = setOf(
        "output.first", "output.frame", "question.event", "question.card", "question.reply", "input.request", "input.ack", "input.failed", "vm.optimistic",
        "desktop.preview", "ai.summary", "history.reset", "history.merge", "ui.timeline", "repo.incoming", "vm.incoming", "event.sequence",
    )
    private val recent = ArrayDeque<Pair<Long, String>>()

    private fun rememberEvent(area: String, message: String) {
        if (area !in exportable) return
        synchronized(recent) {
            if (recent.size == 120) recent.removeFirst()
            recent.addLast(System.currentTimeMillis() to "[$area] ${message.take(384).replace('\n', ' ')}")
        }
    }

    fun snapshot(): String {
        val events = synchronized(recent) { recent.toList() }
        val clock = java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS Z", java.util.Locale.ROOT)
        return events.joinToString("\n") { (time, event) -> "${clock.format(java.util.Date(time))} $event" }
    }

    fun clear() = synchronized(recent) { recent.clear() }

    /** Always-on decision log. Use for anything that changes what the user sees. */
    fun i(area: String, message: String) {
        rememberEvent(area, message)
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
        rememberEvent(area, message)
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
}
