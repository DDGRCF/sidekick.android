package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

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

/** 仅当前内容订阅能确认的阶段。没有细分时沿用轻量通知流的会话状态。 */
enum class SessionWorkPhase { THINKING, OUTPUT, COMPACTING, INTERRUPTING }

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
    val blocking: Boolean = state == SessionActivityState.APPROVAL || state == SessionActivityState.INPUT,
    val running: Boolean = state == SessionActivityState.WORKING,
    val phase: SessionWorkPhase? = null,
    val tool: String = "",
    val conversation: String = "",
) {
    internal fun matches(agent: String, convId: String): Boolean =
        (tool.isBlank() || agent.isBlank() || tool.equals(agent, ignoreCase = true)) &&
            (conversation.isBlank() || convId.isBlank() || convId.startsWith("_pending_") || conversation == convId)
}

/** 来自经过订阅游标校验的前台状态，不携带正文、思考内容、工具参数或结果。 */
internal data class SessionWorkDetail(val tool: String, val conversation: String, val phase: SessionWorkPhase)

/** 共用已有通知订阅。每个详情页只在订阅存活时叠加自己的阶段，旧页面退出不能清掉新页面。 */
internal class SessionActivityFeed(live: Flow<Map<String, SessionLiveActivity>>) {
    private data class Source(val owner: Any, val detail: SessionWorkDetail)
    private val details = MutableStateFlow<Map<String, Source>>(emptyMap())

    val snapshots = combine(live, details) { sessions, sources ->
        if (sources.isEmpty()) return@combine sessions
        val merged = sessions.toMutableMap()
        for ((key, source) in sources) {
            val detail = source.detail
            val activity = sessions[key] ?: continue
            if (!activity.matches(detail.tool, detail.conversation) || activity.blocking ||
                activity.state == SessionActivityState.ERROR) continue
            // 压缩操作有独立的进度，可能早于运行中的配置回执。
            if (!activity.running && detail.phase != SessionWorkPhase.COMPACTING) continue
            merged[key] = activity.copy(phase = detail.phase)
        }
        merged
    }

    fun observe(bridgeId: String, sid: String, tool: String, convId: String): Flow<SessionLiveActivity?> =
        snapshots.map { sessions ->
            if (sid.startsWith("_resume_") && convId.isNotBlank()) {
                sessions.entries.singleOrNull { (key, activity) ->
                    key.startsWith("$bridgeId:") && activity.conversation == convId &&
                        activity.tool.equals(tool, ignoreCase = true)
                }?.value
            } else sessions["$bridgeId:$sid"]?.takeIf { it.matches(tool, convId) }
        }.distinctUntilChanged()

    suspend fun publish(bridgeId: String, sid: String, phases: Flow<SessionWorkDetail?>) {
        val key = "$bridgeId:$sid"
        val owner = Any()
        fun remove() = details.update { if (it[key]?.owner === owner) it - key else it }
        try {
            phases.distinctUntilChanged().collect { value ->
                if (value == null) remove() else details.update { it + (key to Source(owner, value)) }
            }
        } finally {
            remove()
        }
    }
}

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
    tool = tool,
    conversation = convId.orEmpty(),
)
