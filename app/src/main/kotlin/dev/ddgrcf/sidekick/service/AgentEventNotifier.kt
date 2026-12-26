package dev.ddgrcf.sidekick.service

import dev.ddgrcf.sidekick.i18n.tr
import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.MainActivity
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.SidekickApp
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.store.SecretPrefs
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.SessionTasks
import dev.ddgrcf.sidekick.data.taskSnapshot
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.data.attentionOrder
import dev.ddgrcf.sidekick.data.parseSessionActivity
import dev.ddgrcf.sidekick.nav.ActiveSessionTracker
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequest
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequestKind
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.ui.AgentIdentities
import dev.ddgrcf.sidekick.vm.toUi
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

internal fun SecretPrefs.offlineChannel(kind: String): String? = when (kind.lowercase()) {
    "test" -> SidekickApp.CHANNEL_AGENT_TURN
    "approval", "question" -> SidekickApp.CHANNEL_AGENT_APPROVAL.takeIf { notifyApprovals }
    "error" -> SidekickApp.CHANNEL_AGENT_ERROR.takeIf { notifyErrors }
    else -> when {
        !notifyTurnCompleted -> null
        notifyTurnSilent -> SidekickApp.CHANNEL_AGENT_TURN_SILENT
        else -> SidekickApp.CHANNEL_AGENT_TURN
    }
}

internal data class SessionUpdateOutcome(
    val replacedNotificationIds: List<Int>? = null,
    val turnCompleted: Boolean = false,
    val turnDurationMs: Long = 0L,
    val enteredError: Boolean = false,
    val errorDetail: String = "",
    val tool: String = "",
    val title: String = "",
    val cwd: String = "",
    val convId: String = "",
    val lastReplyPreview: String = "",
)

internal data class LiveSessionHeadline(
    val key: String,
    val bridgeId: String,
    val sid: String,
    val tool: String,
    val cwd: String,
    val title: String,
    val statusText: String,
    val state: SessionActivityState,
    val sinceMs: Long,
    val convId: String = "",
)

internal data class LiveWorkSummary(
    val workingCount: Int = 0,
    val approvalCount: Int = 0,
    val inputCount: Int = 0,
    val errorCount: Int = 0,
    val idleCount: Int = 0,
    val sessions: List<LiveSessionHeadline> = emptyList(),
) {
    val primarySession get() = sessions.firstOrNull()
}

/**
 * Global watcher turning bridge session lifecycle events into rich interactive system
 * notifications so users can act directly from the shade or lock screen:
 *
 * - turn completed (`WORKING -> IDLE` edge) -> MessagingStyle summary + inline reply
 * - approval / user-input requested -> high-priority heads-up + quick approve/decline or reply
 * - session error (`-> ERROR` edge) -> high-priority alert
 * - approval resolved elsewhere / session closed -> matching notification cancelled + summary updated
 */
internal class LiveSessionActivityRegistry {
    private data class PendingInput(val summary: String, val blocking: Boolean)

    private class SessionWatch(
        var bridgeId: String = "",
        var sid: String = "",
        var initialized: Boolean = false,
        var confirmedRunning: Boolean = false,
        var running: Boolean? = null, // null = not yet known; first config only seeds
        var tool: String = "",
        var title: String = "",
        var cwd: String = "",
        var convId: String = "",
        var instanceId: String = "",
        var lastReplyPreview: String = "",
        var turnStartedMs: Long = 0L,
        val approvalNotifIds: MutableMap<String, Int> = mutableMapOf(),
        val approvalToolNames: MutableMap<String, String> = mutableMapOf(),
        val pendingApprovals: LinkedHashMap<String, String> = LinkedHashMap(),
        val pendingInputs: LinkedHashMap<String, PendingInput> = LinkedHashMap(),
        var tasks: SessionTasks? = null,
        var baseState: SessionActivityState = SessionActivityState.IDLE,
        var statusText: String = "",
        var sinceMs: Long = 0L,
    )

    private val mu = Any()
    private val watches = HashMap<String, SessionWatch>()
    private val _liveActivities = MutableStateFlow<Map<String, SessionLiveActivity>>(emptyMap())
    val liveActivities: StateFlow<Map<String, SessionLiveActivity>> = _liveActivities.asStateFlow()

    private fun watchLocked(key: String): SessionWatch =
        watches.getOrPut(key) {
            val idx = key.indexOf(':')
            SessionWatch(
                bridgeId = if (idx > 0) key.substring(0, idx) else "",
                sid = if (idx > 0 && idx + 1 < key.length) key.substring(idx + 1) else "",
            )
        }

    /** 相同 sid 可能被新实例或另一段对话复用。临时编号首次转正时保留原来的请求。 */
    private fun bindLocked(key: String, session: Session, replaced: (List<Int>) -> Unit): SessionWatch {
        val before = watches[key]
        val conversation = session.conversation?.id.orEmpty().takeUnless { it.startsWith("_pending_") }.orEmpty()
        if (before != null && (
                (before.instanceId.isNotBlank() && session.instance_id.isNotBlank() && before.instanceId != session.instance_id) ||
                (before.tool.isNotBlank() && session.tool.isNotBlank() && !before.tool.equals(session.tool, true)) ||
                (before.convId.isNotBlank() && conversation.isNotBlank() && before.convId != conversation)
            )) {
            watches.remove(key)
            replaced(before.approvalNotifIds.values.toList())
        }
        return watchLocked(key).apply {
            if (session.instance_id.isNotBlank()) instanceId = session.instance_id
            if (session.tool.isNotBlank()) tool = session.tool
            if (session.title.isNotBlank()) title = session.title
            if (session.cwd.isNotBlank()) cwd = session.cwd
            if (session.last_reply_preview.isNotBlank()) lastReplyPreview = session.last_reply_preview
            if (conversation.isNotBlank()) convId = conversation
            tasks = session.taskSnapshot()
        }
    }

    private fun deriveActivityLocked(w: SessionWatch): SessionLiveActivity = when {
        w.pendingApprovals.isNotEmpty() -> SessionLiveActivity(
            state = SessionActivityState.APPROVAL,
            statusText = w.pendingApprovals.values.lastOrNull().orEmpty(),
            sinceMs = w.sinceMs,
        )
        w.baseState == SessionActivityState.APPROVAL -> SessionLiveActivity(
            state = SessionActivityState.APPROVAL,
            statusText = w.statusText,
            sinceMs = w.sinceMs,
        )
        w.pendingInputs.isNotEmpty() &&
            (w.baseState != SessionActivityState.ERROR || w.pendingInputs.values.any { it.blocking }) -> {
            val request = w.pendingInputs.values.lastOrNull { it.blocking } ?: w.pendingInputs.values.last()
            SessionLiveActivity(
                state = SessionActivityState.INPUT,
                statusText = request.summary,
                sinceMs = w.sinceMs,
                blocking = request.blocking,
                running = w.running == true,
            )
        }
        w.baseState == SessionActivityState.INPUT -> SessionLiveActivity(
            state = SessionActivityState.INPUT,
            statusText = w.statusText,
            sinceMs = w.sinceMs,
        )
        w.running == true || w.baseState == SessionActivityState.WORKING -> SessionLiveActivity(
            state = SessionActivityState.WORKING,
            statusText = w.statusText.ifBlank { tr(R.string.docklet_working) },
            sinceMs = w.sinceMs,
        )
        w.baseState == SessionActivityState.ERROR -> SessionLiveActivity(
            state = SessionActivityState.ERROR,
            statusText = w.statusText,
            sinceMs = w.sinceMs,
        )
        else -> SessionLiveActivity(
            state = SessionActivityState.IDLE,
            statusText = "",
            sinceMs = w.sinceMs,
        )
    }

    private fun publishActivitiesLocked() {
        val next = watches.mapValues { (_, w) ->
            deriveActivityLocked(w).copy(tasks = w.tasks, tool = w.tool, conversation = w.convId)
        }
        if (next != _liveActivities.value) {
            _liveActivities.value = next
        }
    }

    private fun consumeTurnDurationLocked(w: SessionWatch, nowMs: Long = System.currentTimeMillis()): Long {
        val start = w.turnStartedMs
        w.turnStartedMs = 0L
        return if (start > 0L) (nowMs - start).coerceAtLeast(0L) else 0L
    }

    fun seedFromSessions(bridgeId: String, sessions: List<Session>): Map<String, List<Int>> {
        if (bridgeId.isBlank()) return emptyMap()
        val prefix = "$bridgeId:"
        val liveKeys = HashSet<String>(sessions.size)
        val removed = mutableMapOf<String, List<Int>>()
        val nowMs = System.currentTimeMillis()
        synchronized(mu) {
            for (s in sessions) {
                if (!s.live) continue
                val key = "$bridgeId:${s.id}"
                liveKeys += key
                val w = bindLocked(key, s) { removed[key] = it }
                w.initialized = true
                val seededState = parseSessionActivity(s.activity.name)
                w.confirmedRunning = seededState == SessionActivityState.WORKING
                w.baseState = seededState
                w.statusText = s.status_text
                if (s.activity_since_unix_ms > 0L) {
                    w.sinceMs = s.activity_since_unix_ms
                }
                when (seededState) {
                    SessionActivityState.WORKING -> {
                        w.running = true
                        if (w.turnStartedMs <= 0L) {
                            w.turnStartedMs = if (s.activity_since_unix_ms > 0L) s.activity_since_unix_ms else nowMs
                        }
                    }
                    SessionActivityState.IDLE, SessionActivityState.ERROR -> {
                        w.running = false
                        w.turnStartedMs = 0L
                        if (seededState == SessionActivityState.IDLE) w.statusText = ""
                    }
                    else -> Unit
                }
            }
            val stale = watches.keys.filter { it.startsWith(prefix) && it !in liveKeys }
            stale.associateWithTo(removed) { watches.remove(it)?.approvalNotifIds?.values.orEmpty().toList() }
            publishActivitiesLocked()
            return removed
        }
    }

    /** Applies a `SessionEvent.updated` snapshot and returns transition metadata. */
    internal fun onSessionUpdatedRich(key: String, u: Session): SessionUpdateOutcome = synchronized(mu) {
        var replaced: List<Int>? = null
        val w = bindLocked(key, u) { replaced = it }
        val wasInitialized = w.initialized
        w.initialized = true
        val prevBase = w.baseState
        val wasRunning = w.running == true || w.confirmedRunning
        val nowMs = System.currentTimeMillis()
        val specified = u.activity != dev.ddgrcf.sidekick.proto.v1.SessionActivity.SESSION_ACTIVITY_UNSPECIFIED
        val act = if (specified) parseSessionActivity(u.activity.name) else prevBase
        if (specified) {
            if (act == SessionActivityState.WORKING) w.confirmedRunning = true
            if (act == SessionActivityState.IDLE || act == SessionActivityState.ERROR) w.confirmedRunning = false
            w.baseState = act
            w.statusText = if (act == SessionActivityState.IDLE) "" else u.status_text
            if (u.activity_since_unix_ms > 0L) w.sinceMs = u.activity_since_unix_ms
            when (act) {
                SessionActivityState.WORKING -> {
                    w.running = true
                    if (w.turnStartedMs <= 0L) {
                        w.turnStartedMs = if (u.activity_since_unix_ms > 0L) u.activity_since_unix_ms else nowMs
                    }
                }
                SessionActivityState.IDLE, SessionActivityState.ERROR -> w.running = false
                else -> Unit
            }
        }
        publishActivitiesLocked()

        val turnCompleted = specified && wasRunning && act == SessionActivityState.IDLE
        val durationMs = when {
            turnCompleted -> consumeTurnDurationLocked(w, nowMs)
            specified && (act == SessionActivityState.IDLE || act == SessionActivityState.ERROR) -> {
                w.turnStartedMs = 0L
                0L
            }
            else -> 0L
        }
        val enteredError = wasInitialized && act == SessionActivityState.ERROR && prevBase != SessionActivityState.ERROR
        SessionUpdateOutcome(
            replacedNotificationIds = replaced,
            turnCompleted = turnCompleted,
            turnDurationMs = durationMs,
            enteredError = enteredError,
            errorDetail = if (enteredError) u.status_text.ifBlank { tr(R.string.docklet_session_stopped_unexpectedly) } else "",
            tool = w.tool,
            title = w.title,
            cwd = w.cwd,
            convId = w.convId,
            lastReplyPreview = w.lastReplyPreview,
        )
    }

    /** Applies a `SessionEvent.updated` snapshot and returns true on WORKING -> IDLE turn completion. */
    fun onSessionUpdated(key: String, u: Session): Boolean = onSessionUpdatedRich(key, u).turnCompleted

    internal fun onConfigUpdatedRich(key: String, nowRunning: Boolean): SessionUpdateOutcome = synchronized(mu) {
        val w = watchLocked(key)
        w.initialized = true
        val was = w.running == true || w.confirmedRunning
        w.confirmedRunning = nowRunning
        val nowMs = System.currentTimeMillis()
        w.running = nowRunning
        if (was != nowRunning) {
            w.sinceMs = nowMs
        }
        if (nowRunning) {
            w.baseState = SessionActivityState.WORKING
            if (w.statusText.isBlank()) w.statusText = tr(R.string.docklet_working)
            if (w.turnStartedMs <= 0L) w.turnStartedMs = nowMs
        } else {
            w.baseState = SessionActivityState.IDLE
            w.statusText = ""
        }
        publishActivitiesLocked()
        val turnCompleted = was && !nowRunning
        val durationMs = if (turnCompleted) consumeTurnDurationLocked(w, nowMs) else 0L
        SessionUpdateOutcome(
            turnCompleted = turnCompleted,
            turnDurationMs = durationMs,
            tool = w.tool,
            title = w.title,
            cwd = w.cwd,
            convId = w.convId,
            lastReplyPreview = w.lastReplyPreview,
        )
    }

    /** Applies a `SessionEvent.config_updated` running edge and returns true on true -> false completion. */
    fun onConfigUpdated(key: String, nowRunning: Boolean): Boolean = onConfigUpdatedRich(key, nowRunning).turnCompleted

    fun onDraft(key: String, active: Boolean, status: String) {
        val cleanStatus = status.trim()
        val nowMs = System.currentTimeMillis()
        synchronized(mu) {
            val w = watchLocked(key)
            w.initialized = true
            if (active) {
                if (w.running == true && w.baseState == SessionActivityState.WORKING &&
                    (cleanStatus.isEmpty() || w.statusText == cleanStatus) && w.turnStartedMs > 0L && w.sinceMs > 0L
                ) return
                w.running = true
                if (w.baseState != SessionActivityState.APPROVAL && w.baseState != SessionActivityState.INPUT) {
                    w.baseState = SessionActivityState.WORKING
                }
                if (cleanStatus.isNotEmpty()) {
                    w.statusText = cleanStatus
                }
                if (w.sinceMs <= 0L) w.sinceMs = nowMs
                if (w.turnStartedMs <= 0L) w.turnStartedMs = nowMs
            } else if (w.confirmedRunning) {
                // A tool boundary can end the draft while the parent is still waiting.
                w.running = true
                if (w.baseState == SessionActivityState.WORKING) w.statusText = tr(R.string.docklet_working)
            } else {
                w.running = false
                // 待答卡片单独保留。草稿结束后再回答非阻塞问题，不能复活已经结束的工作。
                if (w.baseState == SessionActivityState.WORKING) {
                    w.baseState = SessionActivityState.IDLE
                    w.statusText = ""
                }
            }
            publishActivitiesLocked()
        }
    }

    fun onRuntimeRequest(key: String, req: RuntimeRequest) {
        synchronized(mu) {
            val w = watchLocked(key)
            if (req.resolved) {
                w.pendingApprovals.remove(req.request_id)
                w.pendingInputs.remove(req.request_id)
                w.approvalToolNames.remove(req.request_id)
                if (w.pendingApprovals.isEmpty() && w.baseState == SessionActivityState.APPROVAL) {
                    w.baseState = if (w.running == true) SessionActivityState.WORKING else SessionActivityState.IDLE
                }
                if (w.pendingInputs.isEmpty() && w.baseState == SessionActivityState.INPUT) {
                    w.baseState = if (w.running == true) SessionActivityState.WORKING else SessionActivityState.IDLE
                }
            } else {
                val summary = when {
                    req.kind == RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL ->
                        req.title.ifBlank {
                            if (req.tool_name.isNotBlank()) tr(R.string.docklet_request_to_run, req.tool_name) else tr(R.string.docklet_awaiting_approval)
                        }
                    req.questions.isNotEmpty() -> tr(R.string.docklet_questions_awaiting_your_answer, req.questions.size)
                    else -> req.title.ifBlank { tr(R.string.docklet_awaiting_your_choice) }
                }
                if (req.kind == RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL) {
                    w.pendingApprovals[req.request_id] = summary
                } else {
                    w.pendingInputs[req.request_id] = PendingInput(summary, req.toUi().blocking)
                }
                if (req.tool_name.isNotBlank()) {
                    w.approvalToolNames[req.request_id] = req.tool_name
                }
                w.sinceMs = System.currentTimeMillis()
            }
            publishActivitiesLocked()
        }
    }

    fun onClosed(key: String): List<Int> = synchronized(mu) {
        val ids = watches.remove(key)?.approvalNotifIds?.values?.toList() ?: emptyList()
        publishActivitiesLocked()
        ids
    }

    fun convIdOf(key: String): String = synchronized(mu) {
        watches[key]?.convId.orEmpty()
    }

    fun metaForNotificationRich(key: String): Triple<String, String, String> = synchronized(mu) {
        val w = watches[key]
        Triple(w?.title.orEmpty(), w?.tool.orEmpty(), w?.cwd.orEmpty())
    }

    fun metaForNotification(key: String): Pair<String, String> = synchronized(mu) {
        val w = watches[key]
        (w?.title.orEmpty()) to (w?.tool.orEmpty())
    }

    fun registerApprovalNotif(key: String, requestId: String, notifId: Int, toolName: String = ""): String = synchronized(mu) {
        val w = watchLocked(key)
        w.approvalNotifIds[requestId] = notifId
        if (toolName.isNotBlank()) {
            w.approvalToolNames[requestId] = toolName
        }
        w.tool
    }

    fun removeApprovalNotif(key: String, requestId: String): Int? = synchronized(mu) {
        watches[key]?.approvalNotifIds?.remove(requestId)
    }

    fun resolveApprovalsByAction(key: String, requestId: String, decision: String, toolName: String): List<Int> =
        synchronized(mu) {
            val w = watches[key] ?: return emptyList()
            val targetIds = LinkedHashSet<String>()
            targetIds += requestId
            if (decision == "acceptForSession" && toolName.isNotBlank()) {
                for ((id, tn) in w.approvalToolNames) {
                    if (tn == toolName) targetIds += id
                }
            }
            val cancelledNotifs = ArrayList<Int>(targetIds.size)
            for (id in targetIds) {
                w.pendingApprovals.remove(id)
                w.pendingInputs.remove(id)
                w.approvalToolNames.remove(id)
                w.approvalNotifIds.remove(id)?.let { cancelledNotifs += it }
            }
            if (w.pendingApprovals.isEmpty() && w.baseState == SessionActivityState.APPROVAL) {
                w.baseState = if (w.running == true) SessionActivityState.WORKING else SessionActivityState.IDLE
            }
            if (w.pendingInputs.isEmpty() && w.baseState == SessionActivityState.INPUT) {
                w.baseState = if (w.running == true) SessionActivityState.WORKING else SessionActivityState.IDLE
            }
            publishActivitiesLocked()
            cancelledNotifs
        }

    fun liveWorkSummary(): LiveWorkSummary = synchronized(mu) {
        var working = 0
        var approval = 0
        var input = 0
        var error = 0
        var idle = 0
        val rows = ArrayList<LiveSessionHeadline>(5)
        val order = compareBy<LiveSessionHeadline> { it.state.attentionOrder }
            .thenByDescending { it.sinceMs }.thenBy { it.key }

        for ((k, w) in watches) {
            val act = deriveActivityLocked(w)
            when (act.state) {
                SessionActivityState.APPROVAL -> approval++
                SessionActivityState.INPUT -> input++
                SessionActivityState.WORKING -> working++
                SessionActivityState.ERROR -> error++
                SessionActivityState.IDLE -> idle++
            }
            if (act.state == SessionActivityState.IDLE) continue
            val row = LiveSessionHeadline(
                key = k,
                bridgeId = w.bridgeId,
                sid = w.sid,
                tool = w.tool,
                cwd = w.cwd,
                title = w.title,
                statusText = act.statusText,
                state = act.state,
                sinceMs = act.sinceMs,
                convId = w.convId,
            )
            val index = rows.binarySearch(row, order).inv()
            if (index in 0..3) {
                rows.add(index, row)
                if (rows.size > 4) rows.removeAt(4)
            }
        }
        LiveWorkSummary(
            workingCount = working,
            approvalCount = approval,
            inputCount = input,
            errorCount = error,
            idleCount = idle,
            sessions = rows,
        )
    }
}

@Singleton
class AgentEventNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val socketManager: RelaySocketManager,
    private val db: SidekickDatabase,
    private val secretStore: SecretStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val registry = LiveSessionActivityRegistry()
    private val json = Json { ignoreUnknownKeys = true }

    val liveActivities: StateFlow<Map<String, SessionLiveActivity>> = registry.liveActivities

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            socketManager.events.collect { ev ->
                runCatching { onEvent(ev.bridgeId, ev.frame) }
            }
        }
    }

    private fun key(bridgeId: String, sid: String) = "$bridgeId:$sid"

    fun seedFromSessions(bridgeId: String, sessions: List<Session>) {
        val identities = AgentIdentities(context, bridgeId)
        sessions.forEach(identities::reconcileStart)
        val stale = registry.seedFromSessions(bridgeId, sessions)
        cancelStaleNotifications(stale)
    }

    private fun cancelStaleNotifications(stale: Map<String, List<Int>>) {
        if (stale.isEmpty()) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        stale.forEach { (key, ids) ->
            ids.forEach { nm.cancel(it) }
            nm.cancel(turnNotifId(key))
            nm.cancel(errorNotifId(key))
            nm.cancel(offlineRequestId(key))
        }
        updateGroupSummary(nm)
    }

    internal fun liveWorkSummary(): LiveWorkSummary = registry.liveWorkSummary()

    internal suspend fun onEvent(bridgeId: String, frame: dev.ddgrcf.sidekick.proto.v1.Frame) {
        val se = frame.event ?: return
        val sid = se.session_id
        if (sid.isBlank()) return
        val key = key(bridgeId, sid)

        when {
            se.updated != null -> {
                if (se.updated!!.id == sid) AgentIdentities(context, bridgeId).reconcileStart(se.updated!!)
                val outcome = registry.onSessionUpdatedRich(key, se.updated!!)
                outcome.replacedNotificationIds?.let { cancelStaleNotifications(mapOf(key to it)) }
                if (!isViewing(key)) {
                    if (outcome.turnCompleted) {
                        postTurnCompleted(bridgeId, sid, key, outcome)
                    } else if (outcome.enteredError) {
                        postSessionError(bridgeId, sid, key, outcome)
                    }
                }
            }

            se.config_updated != null -> {
                val outcome = registry.onConfigUpdatedRich(key, se.config_updated!!.is_running)
                if (outcome.turnCompleted && !isViewing(key)) {
                    postTurnCompleted(bridgeId, sid, key, outcome)
                }
            }

            se.draft != null -> {
                val d = se.draft!!
                registry.onDraft(key, d.active, d.status)
            }

            se.runtime_request != null -> {
                val req = se.runtime_request!!
                registry.onRuntimeRequest(key, req)
                if (req.resolved) {
                    cancelApproval(key, req.request_id)
                } else if (!isViewing(key)) {
                    postApproval(bridgeId, sid, key, req)
                }
            }

            se.closed != null -> {
                val ids = registry.onClosed(key)
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                ids.forEach { nm.cancel(it) }
                nm.cancel(turnNotifId(key))
                nm.cancel(errorNotifId(key))
                nm.cancel(offlineRequestId(key))
                updateGroupSummary(nm)
            }
        }
    }

    fun onSessionOpened(bridgeId: String, sid: String) {
        if (bridgeId.isBlank() || sid.isBlank()) return
        val key = key(bridgeId, sid)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(turnNotifId(key))
        nm.cancel(errorNotifId(key))
        nm.cancel(offlineRequestId(key))
        updateGroupSummary(nm)
    }

    internal fun onApprovalActionHandled(
        bridgeId: String,
        sid: String,
        requestId: String,
        decision: String,
        toolName: String,
    ) {
        val key = key(bridgeId, sid)
        val cancelledIds = registry.resolveApprovalsByAction(key, requestId, decision, toolName)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val fallbackId = approvalNotifId(key, requestId)
        (cancelledIds + fallbackId).distinct().forEach { nm.cancel(it) }
        updateGroupSummary(nm)
    }

    internal fun onInlineReplySent(bridgeId: String, sid: String, notifId: Int) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val key = key(bridgeId, sid)
        nm.cancel(if (notifId != 0) notifId else turnNotifId(key))
        updateGroupSummary(nm)
    }

    internal fun onActionFailed(
        bridgeId: String,
        sid: String,
        notifId: Int,
        tool: String,
        errorText: String,
    ) {
        if (!hasNotifyPermission() || notifId == 0) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val convId = registry.convIdOf(key(bridgeId, sid))
        val notification = Notification.Builder(context, SidekickApp.CHANNEL_AGENT_APPROVAL)
            .setContentTitle(tr(R.string.docklet_action_incomplete))
            .setContentText(errorText)
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setLargeIcon(NotificationVisuals.sessionIcon(context, bridgeId, convId, sid, tool, mood = "failed"))
            .setColor(NotificationVisuals.COLOR_ERROR_CORAL)
            .setContentIntent(buildDeepLinkPendingIntent(bridgeId, sid))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_SIDEKICK)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .build()
        nm.notify(notifId, notification)
        updateGroupSummary(nm)
    }

    private fun isViewing(key: String): Boolean {
        val idx = key.indexOf(':')
        if (idx < 0) return false
        return ActiveSessionTracker.isViewing(key.substring(0, idx), key.substring(idx + 1))
    }

    private fun hasNotifyPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun turnNotifId(key: String) = 100000 + abs(key.hashCode() % 100000)
    private fun approvalNotifId(key: String, requestId: String) =
        200000 + abs((key + "|" + requestId).hashCode() % 600000)
    private fun errorNotifId(key: String) = 800000 + abs(key.hashCode() % 100000)

    private suspend fun loadPrefs(): SecretPrefs =
        runCatching { secretStore.current() }.getOrDefault(SecretPrefs())

    private suspend fun sessionMeta(
        bridgeId: String,
        sid: String,
        key: String,
        outcome: SessionUpdateOutcome? = null,
    ): Triple<String, String, String> {
        val (regTitle, regTool, regCwd) = registry.metaForNotificationRich(key)
        var title = outcome?.title?.ifBlank { regTitle } ?: regTitle
        var tool = outcome?.tool?.ifBlank { regTool } ?: regTool
        var cwd = outcome?.cwd?.ifBlank { regCwd } ?: regCwd
        if (title.isBlank() || tool.isBlank() || cwd.isBlank()) {
            val entity = runCatching { db.sessionDao().getOne(bridgeId, sid) }.getOrNull()
            if (entity != null) {
                if (title.isBlank()) title = entity.title.orEmpty()
                if (tool.isBlank()) tool = entity.tool
                if (cwd.isBlank()) cwd = entity.cwd
            }
        }
        return Triple(title.ifBlank { NotificationVisuals.displayToolName(tool) }, tool, cwd)
    }

    private suspend fun fallbackPreviewFromDb(bridgeId: String, convId: String): String {
        if (convId.isBlank()) return ""
        val rows = runCatching { db.messageDao().latestMessages(bridgeId, convId, 4) }.getOrNull().orEmpty()
        for (row in rows) {
            if (!row.role.contains("ASSISTANT", ignoreCase = true)) continue
            val parts = runCatching { json.decodeFromString<List<UiPart>>(row.partsJson) }.getOrNull().orEmpty()
            val text = parts.filterIsInstance<UiPart.Text>()
                .joinToString(" ") { it.text.trim() }
                .replace(Regex("\\s+"), " ")
                .trim()
            if (text.isNotEmpty()) {
                return if (text.length > 180) text.take(179).trimEnd() + "…" else text
            }
        }
        return ""
    }

    internal fun buildDeepLinkPendingIntent(bridgeId: String, sid: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NAV_BRIDGE_ID, bridgeId)
            putExtra(MainActivity.EXTRA_NAV_SESSION_ID, sid)
        }
        return PendingIntent.getActivity(
            context,
            (bridgeId + "|" + sid).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildApprovalAction(
        requestCodeSeed: String,
        action: String,
        label: String,
        bridgeId: String,
        sid: String,
        requestId: String,
        toolName: String,
        agentTool: String,
        notifId: Int,
    ): Notification.Action {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationActionReceiver.EXTRA_BRIDGE_ID, bridgeId)
            putExtra(NotificationActionReceiver.EXTRA_SESSION_ID, sid)
            putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, requestId)
            putExtra(NotificationActionReceiver.EXTRA_TOOL_NAME, toolName)
            putExtra(NotificationActionReceiver.EXTRA_AGENT_TOOL, agentTool)
            putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            (requestCodeSeed + "|" + action).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(null, label, pi).build()
    }

    private fun buildInlineReplyAction(
        requestCodeSeed: String,
        label: String,
        hint: String,
        bridgeId: String,
        sid: String,
        agentTool: String,
        notifId: Int,
        requestId: String = "",
        questionId: String = "",
        toolName: String = "",
    ): Notification.Action {
        val remoteInput = RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY_TEXT)
            .setLabel(hint)
            .build()
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_INLINE_REPLY
            putExtra(NotificationActionReceiver.EXTRA_BRIDGE_ID, bridgeId)
            putExtra(NotificationActionReceiver.EXTRA_SESSION_ID, sid)
            putExtra(NotificationActionReceiver.EXTRA_AGENT_TOOL, agentTool)
            putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
            if (requestId.isNotBlank()) putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, requestId)
            if (questionId.isNotBlank()) putExtra(NotificationActionReceiver.EXTRA_QUESTION_ID, questionId)
            if (toolName.isNotBlank()) putExtra(NotificationActionReceiver.EXTRA_TOOL_NAME, toolName)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            (requestCodeSeed + "|reply|" + requestId).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return Notification.Action.Builder(null, label, pi)
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .build()
    }

    private suspend fun postTurnCompleted(
        bridgeId: String,
        sid: String,
        key: String,
        outcome: SessionUpdateOutcome,
    ) {
        if (!hasNotifyPermission()) return
        val prefs = loadPrefs()
        if (!prefs.notifyTurnCompleted) return
        val minMs = prefs.notifyMinTurnSeconds * 1000L
        if (minMs > 0L && outcome.turnDurationMs in 1L until minMs) return

        val (sessionTitle, tool, cwd) = sessionMeta(bridgeId, sid, key, outcome)
        val preview = if (prefs.notifyPreview) {
            outcome.lastReplyPreview.ifBlank { fallbackPreviewFromDb(bridgeId, outcome.convId) }
        } else {
            ""
        }
        val bodyText = preview.ifBlank { tr(R.string.docklet_this_turn_is_complete) }
        val durationText = NotificationVisuals.formatDurationCompact(outcome.turnDurationMs)
        val bridgeName = prefs.bridgeNames.notificationHost(bridgeId)
        val subText = NotificationVisuals.formatNotificationSubText(bridgeName, cwd.takeIf { prefs.notifyPreview }.orEmpty(), durationText)
        val convTitle = eventTitle(tr(R.string.docklet_completed), sessionTitle, tool, prefs.notifyPreview)
        val notifId = turnNotifId(key)

        val channel = if (prefs.notifyTurnSilent) {
            SidekickApp.CHANNEL_AGENT_TURN_SILENT
        } else {
            SidekickApp.CHANNEL_AGENT_TURN
        }
        val convId = outcome.convId.ifBlank { registry.convIdOf(key) }
        val msgStyle = Notification.MessagingStyle(NotificationVisuals.userPerson())
            .setConversationTitle(convTitle)
            .setGroupConversation(false)
            .addMessage(bodyText, System.currentTimeMillis(), NotificationVisuals.sessionPerson(context, bridgeId, convId, sid, tool, convTitle, mood = "done"))

        val builder = Notification.Builder(context, channel)
            .setContentTitle(convTitle)
            .setContentText(bodyText)
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setLargeIcon(NotificationVisuals.sessionIcon(context, bridgeId, convId, sid, tool, mood = "done"))
            .setColor(NotificationVisuals.COLOR_TURN_EMERALD)
            .setStyle(msgStyle)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentIntent(buildDeepLinkPendingIntent(bridgeId, sid))
            .setAutoCancel(true)
            .setGroup(GROUP_SIDEKICK)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .addAction(
                buildInlineReplyAction(
                    requestCodeSeed = key,
                    label = tr(R.string.docklet_quick_reply),
                    hint = tr(R.string.docklet_continue_the_conversation),
                    bridgeId = bridgeId,
                    sid = sid,
                    agentTool = tool,
                    notifId = notifId,
                ),
            )
        if (subText.isNotBlank()) {
            builder.setSubText(subText)
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.notify(notifId, builder.build())
        updateGroupSummary(nm)
    }

    private suspend fun postApproval(
        bridgeId: String,
        sid: String,
        key: String,
        req: RuntimeRequest,
    ) {
        if (!hasNotifyPermission()) return
        val prefs = loadPrefs()
        if (!prefs.notifyApprovals) return

        val notifId = approvalNotifId(key, req.request_id)
        val (sessionTitle, tool, cwd) = sessionMeta(bridgeId, sid, key)
        val request = req.toUi()
        val remaining = request.deadlineMs?.minus(System.currentTimeMillis())
        if (remaining != null && remaining <= 0) return
        registry.registerApprovalNotif(key, req.request_id, notifId, req.tool_name)
        val bridgeName = prefs.bridgeNames.notificationHost(bridgeId)
        val subText = if (prefs.notifyPreview) NotificationVisuals.formatNotificationSubText(bridgeName, cwd) else bridgeName
        val isUserInput = req.kind == RuntimeRequestKind.RUNTIME_REQUEST_KIND_USER_INPUT

        val openSession = buildDeepLinkPendingIntent(bridgeId, sid)
        val status = when {
            !isUserInput -> tr(R.string.docklet_needs_approval)
            request.blocking -> tr(R.string.docklet_needs_an_answer)
            else -> tr(R.string.docklet_answer_later)
        }
        val title = eventTitle(status, sessionTitle, tool, prefs.notifyPreview)
        val convId = registry.convIdOf(key).ifBlank {
            runCatching { db.sessionDao().getOne(bridgeId, sid)?.convId.orEmpty() }.getOrDefault("")
        }
        val mood = if (isUserInput) "question" else "approval"
        val builder = Notification.Builder(context, SidekickApp.CHANNEL_AGENT_APPROVAL)
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setLargeIcon(NotificationVisuals.sessionIcon(context, bridgeId, convId, sid, tool, mood = mood))
            .setContentIntent(openSession)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setGroup(GROUP_SIDEKICK)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
        if (subText.isNotBlank()) {
            builder.setSubText(subText)
        }

        if (remaining != null) builder.setTimeoutAfter(remaining)
        if (isUserInput) {
            val firstQ = req.questions.firstOrNull()
            val subtitle = when {
                !prefs.notifyPreview -> tr(R.string.docklet_tap_to_view_the_question)
                firstQ != null -> firstQ.question.ifBlank { firstQ.header_ }.ifBlank { tr(R.string.docklet_tap_to_view_the_question) }
                else -> req.title.ifBlank { tr(R.string.docklet_tap_to_view_the_question) }
            }.take(400)
            val bigText = if (prefs.notifyPreview && req.questions.size > 1) {
                req.questions.take(3).mapIndexed { index, question ->
                    "${index + 1}. ${question.question.ifBlank { question.header_ }.take(128)}"
                }.joinToString("\n")
            } else subtitle

            builder
                .setContentTitle(title)
                .setContentText(subtitle)
                .setColor(NotificationVisuals.COLOR_INPUT_INDIGO)
                .setStyle(Notification.BigTextStyle().setBigContentTitle(title).bigText(bigText))

            builder.addAction(Notification.Action.Builder(null, tr(R.string.docklet_answer), openSession).build())
            if (req.questions.size == 1 && firstQ != null && firstQ.allow_custom_answer) {
                builder.addAction(
                    buildInlineReplyAction(
                        requestCodeSeed = "$key|${req.request_id}",
                        label = tr(R.string.docklet_quick_answer),
                        hint = tr(R.string.docklet_enter_your_answer_and_submit),
                        bridgeId = bridgeId,
                        sid = sid,
                        agentTool = tool,
                        notifId = notifId,
                        requestId = req.request_id,
                        questionId = firstQ.id,
                        toolName = req.tool_name,
                    ),
                )
            }
        } else {
            val summaryText = when {
                !prefs.notifyPreview -> tr(R.string.docklet_tap_to_view_action_details)
                req.title.isNotBlank() -> req.title.take(160)
                req.tool_name.isNotBlank() -> tr(R.string.docklet_request_to_run, req.tool_name.take(48))
                else -> tr(R.string.docklet_tap_to_view_action_details)
            }
            val bigText = if (prefs.notifyPreview && request.detail.isNotBlank() && request.detail != req.title) {
                "$summaryText\n${request.detail}".take(400)
            } else {
                summaryText.take(400)
            }
            val reqSeed = "$key|${req.request_id}"

            builder
                .setContentTitle(title)
                .setContentText(summaryText)
                .setColor(NotificationVisuals.COLOR_APPROVAL_AMBER)
                .setStyle(Notification.BigTextStyle().setBigContentTitle(title).bigText(bigText))
                .addAction(Notification.Action.Builder(null, tr(R.string.docklet_review_request), openSession).build())

            // Broader grants require reviewing the request in the conversation.
            for (option in request.approvalOptions.distinctBy { it.id }) {
                val (action, fallback) = when (option.id) {
                    "accept" -> NotificationActionReceiver.ACTION_APPROVE_ONCE to tr(R.string.docklet_allow_once)
                    "decline" -> NotificationActionReceiver.ACTION_DECLINE to tr(R.string.docklet_deny)
                    else -> continue
                }
                builder.addAction(
                    buildApprovalAction(
                        requestCodeSeed = reqSeed,
                        action = action,
                        label = option.label.takeIf { prefs.notifyPreview && it.isNotBlank() && it != option.id } ?: fallback,
                        bridgeId = bridgeId,
                        sid = sid,
                        requestId = req.request_id,
                        toolName = req.tool_name,
                        agentTool = tool,
                        notifId = notifId,
                    ),
                )
            }
        }

        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(offlineRequestId(key))
        nm.notify(notifId, builder.build())
        updateGroupSummary(nm)
    }

    private suspend fun postSessionError(
        bridgeId: String,
        sid: String,
        key: String,
        outcome: SessionUpdateOutcome,
    ) {
        if (!hasNotifyPermission()) return
        val prefs = loadPrefs()
        if (!prefs.notifyErrors) return

        val (sessionTitle, tool, cwd) = sessionMeta(bridgeId, sid, key, outcome)
        val bridgeName = prefs.bridgeNames.notificationHost(bridgeId)
        val subText = if (prefs.notifyPreview) NotificationVisuals.formatNotificationSubText(bridgeName, cwd) else bridgeName
        val detail = outcome.errorDetail.takeIf { prefs.notifyPreview && it.isNotBlank() } ?: tr(R.string.docklet_stopped_unexpectedly_tap_for_details)
        val notifId = errorNotifId(key)

        val convId = outcome.convId.ifBlank { registry.convIdOf(key) }
        val builder = Notification.Builder(context, SidekickApp.CHANNEL_AGENT_ERROR)
            .setContentTitle(if (prefs.notifyPreview) sessionTitle.notificationTitle(tool, tr(R.string.docklet_unexpected_interruptions)) else tr(R.string.docklet_unexpected_interruptions))
            .setContentText(detail)
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setLargeIcon(NotificationVisuals.sessionIcon(context, bridgeId, convId, sid, tool, mood = "failed"))
            .setColor(NotificationVisuals.COLOR_ERROR_CORAL)
            .setStyle(Notification.BigTextStyle().bigText(detail.take(400)))
            .setCategory(Notification.CATEGORY_ERROR)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(buildDeepLinkPendingIntent(bridgeId, sid))
            .setAutoCancel(true)
            .setGroup(GROUP_SIDEKICK)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
        if (subText.isNotBlank()) {
            builder.setSubText(subText)
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.notify(notifId, builder.build())
        updateGroupSummary(nm)
    }

    private fun cancelApproval(key: String, requestId: String) {
        val notifId = registry.removeApprovalNotif(key, requestId) ?: approvalNotifId(key, requestId)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(notifId)
        nm.cancel(offlineRequestId(key))
        updateGroupSummary(nm)
    }

    private fun updateGroupSummary(nm: NotificationManager) {
        val children = runCatching {
            nm.activeNotifications.filter { sbn ->
                sbn.id != NOTIF_ID_SUMMARY &&
                    sbn.id != FOREGROUND_NOTIF_ID &&
                    sbn.notification.group == GROUP_SIDEKICK
            }
        }.getOrDefault(emptyList())

        if (children.size < 2) {
            nm.cancel(NOTIF_ID_SUMMARY)
            return
        }

        val inbox = Notification.InboxStyle()
            .setBigContentTitle(tr(R.string.docklet_unread_alerts, children.size))
        children.take(6).forEach { sbn ->
            val extras = sbn.notification.extras
            val t = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val c = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            val line = listOf(t, c).filter { it.isNotBlank() }.distinct().joinToString(" · ").take(160)
            if (line.isNotBlank()) inbox.addLine(line)
        }

        val openAppIntent = PendingIntent.getActivity(
            context,
            NOTIF_ID_SUMMARY,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val summary = Notification.Builder(context, SidekickApp.CHANNEL_AGENT_TURN_SILENT)
            .setContentTitle(tr(R.string.docklet_unread_alerts, children.size))
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setColor(NotificationVisuals.COLOR_WORKING_JADE)
            .setStyle(inbox)
            .setGroup(GROUP_SIDEKICK)
            .setGroupSummary(true)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()
        nm.notify(NOTIF_ID_SUMMARY, summary)
    }

    internal suspend fun postOfflinePushWakeup(
        kind: String,
        bridgeId: String,
        bridgeName: String,
        sid: String,
        tool: String,
    ) {
        if (!hasNotifyPermission()) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val prefs = loadPrefs()
        val prefix = if (prefs.bridgeNames.size > 1 && bridgeName.isNotBlank()) "$bridgeName · " else ""
        val eventKind = kind.lowercase()
        val channelId = prefs.offlineChannel(eventKind) ?: return
        val target = if (bridgeId.isNotBlank() && sid.isNotBlank()) key(bridgeId, sid) else null
        if (target != null && eventKind != "test" && isViewing(target)) return
        val (title, body, accent) = when (eventKind) {
            "approval" -> Triple(
                tr(R.string.docklet_approval_needed, prefix),
                tr(R.string.docklet_an_action_on_your_computer_needs),
                NotificationVisuals.COLOR_APPROVAL_AMBER,
            )
            "question" -> Triple(
                tr(R.string.docklet_answer_needed, prefix),
                tr(R.string.docklet_an_agent_has_a_question_tap),
                NotificationVisuals.COLOR_INPUT_INDIGO,
            )
            "error" -> Triple(
                tr(R.string.docklet_session_error, prefix),
                tr(R.string.docklet_an_agent_session_encountered_an_error),
                NotificationVisuals.COLOR_ERROR_CORAL,
            )
            "test" -> Triple(
                tr(R.string.docklet_docklet_offline_push_test_passed),
                tr(R.string.docklet_offline_alerts_are_working_you_can),
                NotificationVisuals.COLOR_TURN_EMERALD,
            )
            else -> Triple(
                tr(R.string.docklet_turn_complete_2, prefix),
                tr(R.string.docklet_the_agent_finished_this_turn_tap),
                NotificationVisuals.COLOR_TURN_EMERALD,
            )
        }
        val contentIntent = if (bridgeId.isNotBlank() && sid.isNotBlank()) {
            buildDeepLinkPendingIntent(bridgeId, sid)
        } else {
            PendingIntent.getActivity(
                context,
                NOTIF_ID_OFFLINE_BASE,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val notifId = when {
            target == null || eventKind == "test" -> NOTIF_ID_OFFLINE_BASE
            eventKind == "error" -> errorNotifId(target)
            eventKind == "approval" || eventKind == "question" -> offlineRequestId(target)
            else -> turnNotifId(target)
        }
        val pushConvId = if (target != null) {
            registry.convIdOf(target).ifBlank {
                runCatching { db.sessionDao().getOne(bridgeId, sid)?.convId.orEmpty() }.getOrDefault("")
            }
        } else ""
        val pushMood = when (eventKind) {
            "approval" -> "approval"
            "question" -> "question"
            "error" -> "failed"
            else -> "done"
        }
        val notification = Notification.Builder(context, channelId)
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setLargeIcon(NotificationVisuals.sessionIcon(context, bridgeId, pushConvId, sid, tool, mood = pushMood))
            .setColor(accent)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setGroup(GROUP_SIDEKICK)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .build()
        nm.notify(notifId, notification)
        updateGroupSummary(nm)
    }

    private fun offlineRequestId(key: String) = NOTIF_ID_OFFLINE_BASE + 1 + abs(key.hashCode() % 50000)

    companion object {
        const val GROUP_SIDEKICK = "dev.ddgrcf.sidekick.GROUP_AGENTS"
        private const val NOTIF_ID_SUMMARY = 1000
        private const val FOREGROUND_NOTIF_ID = 101
        private const val NOTIF_ID_OFFLINE_BASE = 900000
    }
}
