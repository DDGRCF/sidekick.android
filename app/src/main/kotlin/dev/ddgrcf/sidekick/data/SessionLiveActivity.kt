package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionTask

enum class SessionActivityState {
    APPROVAL,
    INPUT,
    WORKING,
    ERROR,
    IDLE,
}

/** Notification order. Lower comes first. */
internal val SessionActivityState.attentionOrder: Int
    get() = when (this) {
        SessionActivityState.APPROVAL -> 0
        SessionActivityState.INPUT -> 1
        SessionActivityState.WORKING -> 2
        SessionActivityState.ERROR -> 3
        SessionActivityState.IDLE -> 4
    }

data class SessionTasks(val tool: String, val conversation: String, val rows: List<SessionTask>)

internal fun Session.taskSnapshot(): SessionTasks? {
    val parent = conversation?.id?.takeIf(String::isNotBlank) ?: return null
    if (tasks.isEmpty() || tool.isBlank()) return null
    return SessionTasks(tool, parent, tasks)
}

data class SessionLiveActivity(
    val state: SessionActivityState,
    val statusText: String = "",
    val sinceMs: Long = 0L,
    val tasks: SessionTasks? = null,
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
