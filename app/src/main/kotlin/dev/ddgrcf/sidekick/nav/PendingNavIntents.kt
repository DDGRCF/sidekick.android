package dev.ddgrcf.sidekick.nav

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Process-wide handoff point for notification deep links. MainActivity writes
 * tap intents here; the nav host consumes them once the user is logged in.
 * A singleton is used because the back stack lives inside the composable nav
 * host and cannot be reached from the activity/service layer directly.
 */
object PendingNavIntents {
    data class SessionTarget(val bridgeId: String, val sid: String)

    val sessionRequests = MutableStateFlow<SessionTarget?>(null)

    fun requestSession(bridgeId: String, sid: String) {
        if (bridgeId.isNotBlank() && sid.isNotBlank()) {
            sessionRequests.value = SessionTarget(bridgeId, sid)
        }
    }

    fun consume() {
        sessionRequests.value = null
    }
}

/**
 * Tracks which session the user is currently looking at, so the background
 * notifier can suppress notifications for events the user is already watching
 * unfold. Notifications for OTHER sessions still fire while the app is open —
 * and ALL of them fire once the screen is off or the app is in the background,
 * because an open-but-invisible session screen cannot be watched.
 */
object ActiveSessionTracker {
    @Volatile
    var currentKey: String? = null

    @Volatile
    var appForeground: Boolean = true

    fun key(bridgeId: String, sid: String) = "$bridgeId:$sid"

    fun isViewing(bridgeId: String, sid: String): Boolean =
        appForeground && currentKey == key(bridgeId, sid)

    fun enter(bridgeId: String, sid: String) {
        currentKey = key(bridgeId, sid)
    }

    fun leave(bridgeId: String, sid: String) {
        if (currentKey == key(bridgeId, sid)) {
            currentKey = null
        }
    }
}
