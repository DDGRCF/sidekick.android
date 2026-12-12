package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.store.SessionEntity

enum class SessionActivityState {
    APPROVAL,
    INPUT,
    WORKING,
    ERROR,
    IDLE,
}

/** Shared by the workstation briefing and the notification shade. Lower comes first. */
internal val SessionActivityState.attentionOrder: Int
    get() = when (this) {
        SessionActivityState.APPROVAL -> 0
        SessionActivityState.INPUT -> 1
        SessionActivityState.ERROR -> 2
        SessionActivityState.WORKING -> 3
        SessionActivityState.IDLE -> 4
    }

data class SessionLiveActivity(
    val state: SessionActivityState,
    val statusText: String = "",
    val sinceMs: Long = 0L,
)

fun parseSessionActivity(raw: String): SessionActivityState = when (raw.uppercase()) {
    "SESSION_ACTIVITY_WAITING_APPROVAL", "WAITING_APPROVAL", "APPROVAL" -> SessionActivityState.APPROVAL
    "SESSION_ACTIVITY_WAITING_INPUT", "WAITING_INPUT", "INPUT" -> SessionActivityState.INPUT
    "SESSION_ACTIVITY_WORKING", "WORKING" -> SessionActivityState.WORKING
    "SESSION_ACTIVITY_ERROR", "ERROR" -> SessionActivityState.ERROR
    else -> SessionActivityState.IDLE
}

fun SessionEntity.toFallbackActivity(): SessionLiveActivity = SessionLiveActivity(
    state = parseSessionActivity(activity),
    statusText = statusText,
    sinceMs = activitySinceMs,
)
