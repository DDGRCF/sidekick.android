package dev.ddgrcf.sidekick.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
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
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.parseSessionActivity
import dev.ddgrcf.sidekick.nav.ActiveSessionTracker
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequestKind
import dev.ddgrcf.sidekick.proto.v1.Session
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

/**
 * Global watcher turning bridge session lifecycle events into system notifications,
 * so the user can actually leave the app while agents work:
 *
 * - turn completed (is_running true→false edge) → normal notification
 * - approval/user-input requested → high-priority heads-up notification
 * - approval resolved elsewhere / session closed → matching notification cancelled
 *
 * Events the user is already watching (the currently open session) are suppressed.
 * The state machine is edge-triggered, so reconnect replays do not re-alert:
 * the first config seen for a session only seeds state, and approval notifications
 * use stable ids + onlyAlertOnce.
 */
@Singleton
class AgentEventNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val socketManager: RelaySocketManager,
    private val db: SidekickDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)

    private class SessionWatch(
        var running: Boolean? = null, // null = not yet known; first config only seeds
        var tool: String = "",
        var title: String = "",
        var convId: String = "",
        val approvalNotifIds: MutableMap<String, Int> = mutableMapOf(),
        val pendingApprovals: LinkedHashMap<String, String> = LinkedHashMap(),
        val pendingInputs: LinkedHashMap<String, String> = LinkedHashMap(),
        var baseState: SessionActivityState = SessionActivityState.IDLE,
        var statusText: String = "",
        var sinceMs: Long = 0L,
    )

    private val mu = Any()
    private val watches = HashMap<String, SessionWatch>()
    private val _liveActivities = MutableStateFlow<Map<String, SessionLiveActivity>>(emptyMap())
    val liveActivities: StateFlow<Map<String, SessionLiveActivity>> = _liveActivities.asStateFlow()

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            socketManager.events.collect { ev ->
                runCatching { onEvent(ev.bridgeId, ev.frame) }
            }
        }
    }

    private fun key(bridgeId: String, sid: String) = "$bridgeId:$sid"

    private fun watchLocked(key: String): SessionWatch =
        watches.getOrPut(key) { SessionWatch() }

    private fun deriveActivityLocked(w: SessionWatch): SessionLiveActivity = when {
        w.pendingApprovals.isNotEmpty() -> SessionLiveActivity(
            state = SessionActivityState.APPROVAL,
            statusText = w.pendingApprovals.values.lastOrNull().orEmpty(),
            sinceMs = w.sinceMs,
        )
        w.pendingInputs.isNotEmpty() -> SessionLiveActivity(
            state = SessionActivityState.INPUT,
            statusText = w.pendingInputs.values.lastOrNull().orEmpty(),
            sinceMs = w.sinceMs,
        )
        w.baseState == SessionActivityState.APPROVAL -> SessionLiveActivity(
            state = SessionActivityState.APPROVAL,
            statusText = w.statusText,
            sinceMs = w.sinceMs,
        )
        w.baseState == SessionActivityState.INPUT -> SessionLiveActivity(
            state = SessionActivityState.INPUT,
            statusText = w.statusText,
            sinceMs = w.sinceMs,
        )
        w.running == true || w.baseState == SessionActivityState.WORKING -> SessionLiveActivity(
            state = SessionActivityState.WORKING,
            statusText = w.statusText.ifBlank { "正在处理…" },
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
        _liveActivities.value = watches.mapValues { (_, w) -> deriveActivityLocked(w) }
    }

    fun seedFromSessions(bridgeId: String, sessions: List<Session>) {
        if (bridgeId.isBlank()) return
        val prefix = "$bridgeId:"
        val liveKeys = HashSet<String>(sessions.size)
        synchronized(mu) {
            for (s in sessions) {
                if (!s.live) continue
                val key = key(bridgeId, s.id)
                liveKeys += key
                val w = watchLocked(key)
                if (s.tool.isNotBlank()) w.tool = s.tool
                if (s.title.isNotBlank()) w.title = s.title
                s.conversation?.id?.takeIf { it.isNotBlank() }?.let { w.convId = it }
                val seededState = parseSessionActivity(s.activity.name)
                w.baseState = seededState
                w.statusText = s.status_text
                if (s.activity_since_unix_ms > 0L) {
                    w.sinceMs = s.activity_since_unix_ms
                }
                when (seededState) {
                    SessionActivityState.WORKING -> w.running = true
                    SessionActivityState.IDLE, SessionActivityState.ERROR -> w.running = false
                    else -> Unit
                }
            }
            val stale = watches.keys.filter { it.startsWith(prefix) && it !in liveKeys }
            stale.forEach { watches.remove(it) }
            publishActivitiesLocked()
        }
    }

    private suspend fun onEvent(bridgeId: String, frame: dev.ddgrcf.sidekick.proto.v1.Frame) {
        val se = frame.event ?: return
        val sid = se.session_id
        if (sid.isBlank()) return
        val key = key(bridgeId, sid)

        when {
            se.updated != null -> {
                val u = se.updated!!
                synchronized(mu) {
                    val w = watchLocked(key)
                    if (u.tool.isNotBlank()) w.tool = u.tool
                    if (u.title.isNotBlank()) w.title = u.title
                    u.conversation?.id?.takeIf { it.isNotBlank() }?.let { w.convId = it }
                    val act = parseSessionActivity(u.activity.name)
                    if (u.activity != dev.ddgrcf.sidekick.proto.v1.SessionActivity.SESSION_ACTIVITY_UNSPECIFIED) {
                        w.baseState = act
                        w.statusText = u.status_text
                        if (u.activity_since_unix_ms > 0L) w.sinceMs = u.activity_since_unix_ms
                    }
                    publishActivitiesLocked()
                }
            }

            se.config_updated != null -> {
                val nowRunning = se.config_updated!!.is_running
                var fireComplete = false
                synchronized(mu) {
                    val w = watchLocked(key)
                    val was = w.running
                    w.running = nowRunning
                    if (was != nowRunning) {
                        w.sinceMs = System.currentTimeMillis()
                    }
                    if (nowRunning) {
                        w.baseState = SessionActivityState.WORKING
                        if (w.statusText.isBlank()) w.statusText = "正在处理…"
                    } else {
                        w.baseState = SessionActivityState.IDLE
                        w.statusText = ""
                    }
                    publishActivitiesLocked()
                    // Edge-triggered: only an observed true→false transition completes a
                    // turn. First-seen state (including reconnect replays) only seeds.
                    if (was == true && !nowRunning) fireComplete = true
                }
                if (fireComplete && !isViewing(key)) {
                    postTurnCompleted(bridgeId, sid, key)
                }
            }

            se.draft != null -> {
                val d = se.draft!!
                val status = d.status.trim()
                if (d.active && status.isNotEmpty()) {
                    synchronized(mu) {
                        val w = watchLocked(key)
                        w.statusText = status
                        if (w.sinceMs <= 0L) w.sinceMs = System.currentTimeMillis()
                        publishActivitiesLocked()
                    }
                }
            }

            se.runtime_request != null -> {
                val req = se.runtime_request!!
                synchronized(mu) {
                    val w = watchLocked(key)
                    if (req.resolved) {
                        w.pendingApprovals.remove(req.request_id)
                        w.pendingInputs.remove(req.request_id)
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
                                    if (req.tool_name.isNotBlank()) "申请执行 ${req.tool_name}" else "等待审批"
                                }
                            req.questions.isNotEmpty() -> "${req.questions.size} 个问题等待你的选择"
                            else -> req.title.ifBlank { "等待你的选择" }
                        }
                        if (req.kind == RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL) {
                            w.pendingApprovals[req.request_id] = summary
                        } else {
                            w.pendingInputs[req.request_id] = summary
                        }
                        w.sinceMs = System.currentTimeMillis()
                    }
                    publishActivitiesLocked()
                }
                if (req.resolved) {
                    cancelApproval(key, req.request_id)
                } else if (!isViewing(key)) {
                    postApproval(bridgeId, sid, key, req.request_id, req.title, req.detail, req.tool_name)
                }
            }

            se.closed != null -> {
                val ids: List<Int>
                synchronized(mu) {
                    ids = watches.remove(key)?.approvalNotifIds?.values?.toList() ?: emptyList()
                    publishActivitiesLocked()
                }
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                ids.forEach { nm.cancel(it) }
                nm.cancel(turnNotifId(key))
            }
        }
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
        200000 + abs((key + "|" + requestId).hashCode() % 700000)

    private suspend fun sessionLabel(bridgeId: String, sid: String, key: String): String {
        val w = synchronized(mu) { watches[key] }
        if (w != null) {
            val base = w.title.ifBlank { w.tool }
            if (base.isNotBlank()) return base
        }
        val entity = runCatching { db.sessionDao().getOne(bridgeId, sid) }.getOrNull()
        return entity?.title?.takeIf { it.isNotBlank() }
            ?: entity?.tool?.takeIf { it.isNotBlank() }
            ?: "Agent"
    }

    private fun deepLinkIntent(bridgeId: String, sid: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NAV_BRIDGE_ID, bridgeId)
            putExtra(MainActivity.EXTRA_NAV_SESSION_ID, sid)
        }
        return PendingIntent.getActivity(
            context,
            (bridgeId + sid).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private suspend fun postTurnCompleted(bridgeId: String, sid: String, key: String) {
        if (!hasNotifyPermission()) return
        val label = sessionLabel(bridgeId, sid, key)
        val tool = synchronized(mu) { watches[key]?.tool.orEmpty() }
        val title = if (tool.isNotBlank()) "$tool · 回合完成" else "回合完成"
        val notification = Notification.Builder(context, SidekickApp.CHANNEL_AGENT_TURN)
            .setContentTitle(title)
            .setContentText(label)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(deepLinkIntent(bridgeId, sid))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java)
            ?.notify(turnNotifId(key), notification)
    }

    private fun postApproval(
        bridgeId: String,
        sid: String,
        key: String,
        requestId: String,
        reqTitle: String,
        reqDetail: String,
        toolName: String,
    ) {
        if (!hasNotifyPermission()) return
        val notifId = approvalNotifId(key, requestId)
        synchronized(mu) {
            watchLocked(key).approvalNotifIds[requestId] = notifId
        }
        val tool = synchronized(mu) { watches[key]?.tool.orEmpty() }
        val title = if (tool.isNotBlank()) "$tool · 等待审批" else "等待审批"
        val text = buildString {
            append(reqTitle.ifBlank { "Agent 请求确认" })
            if (toolName.isNotBlank()) append(" · ").append(toolName)
        }
        val builder = Notification.Builder(context, SidekickApp.CHANNEL_AGENT_APPROVAL)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(deepLinkIntent(bridgeId, sid))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
        if (reqDetail.isNotBlank() && reqDetail != reqTitle) {
            builder.setStyle(Notification.BigTextStyle().bigText("$text\n$reqDetail".take(240)))
        }
        context.getSystemService(NotificationManager::class.java)
            ?.notify(notifId, builder.build())
    }

    private fun cancelApproval(key: String, requestId: String) {
        val notifId = synchronized(mu) {
            watches[key]?.approvalNotifIds?.remove(requestId)
        } ?: approvalNotifId(key, requestId)
        context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
    }
}
