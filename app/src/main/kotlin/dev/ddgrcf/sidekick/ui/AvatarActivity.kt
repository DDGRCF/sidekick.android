package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.data.RestoreStatus
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.SessionWorkPhase

/** 只读取已确认的会话信号。没有实时会话的历史头像也有自己的作息。 */
internal fun avatarPhase(
    activity: SessionLiveActivity?,
    online: Boolean = true,
    connecting: Boolean = false,
    restore: RestoreStatus? = null,
    approval: Boolean = false,
    question: Boolean = false,
    interrupting: Boolean = false,
    compacting: Boolean = false,
    thinking: Boolean = false,
    running: Boolean = false,
    children: Boolean = false,
): String {
    val state = activity?.state
    val phase = activity?.phase
    return when {
        restore == RestoreStatus.FAILED -> "failed"
        restore == RestoreStatus.RUNNING || restore == RestoreStatus.RETRYING || connecting -> "connecting"
        !online -> "disconnected"
        approval || state == SessionActivityState.APPROVAL -> "approval"
        question || (state == SessionActivityState.INPUT && activity.blocking) -> "question"
        state == SessionActivityState.ERROR -> "failed"
        interrupting || phase == SessionWorkPhase.INTERRUPTING -> "interrupting"
        compacting || phase == SessionWorkPhase.COMPACTING -> "summarizing"
        thinking || phase == SessionWorkPhase.THINKING -> "thinking"
        running || state == SessionActivityState.WORKING || activity?.running == true -> "working"
        children || activity?.tasks?.rows?.any { it.state == "starting" || it.state == "running" } == true -> "monitoring"
        else -> "idle"
    }
}

internal fun String.isAvatarWorking() = this == "working" || this == "thinking" || this == "summarizing"
