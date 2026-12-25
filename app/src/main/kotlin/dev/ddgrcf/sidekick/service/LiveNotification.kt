package dev.ddgrcf.sidekick.service

import dev.ddgrcf.sidekick.i18n.tr
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.SidekickApp
import dev.ddgrcf.sidekick.data.SessionActivityState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object LivePromotion {
    private val permission = MutableStateFlow(false)
    val allowed = permission.asStateFlow()

    fun refresh(context: Context) {
        if (Build.VERSION.SDK_INT < 36) return
        permission.value = runCatching {
            context.getSystemService(NotificationManager::class.java)?.canPostPromotedNotifications() == true
        }.getOrDefault(false)
    }
}

// Use the standard template and its theme-dependent foreground on translucent system panels.
internal fun connectionNotification(
    context: Context, target: PendingIntent, title: String, text: String,
    host: String = "", connecting: Boolean = false,
): Notification = Notification.Builder(context, SidekickApp.CHANNEL_RELAY)
    .setSmallIcon(R.drawable.ic_stat_sidekick)
    .setColorized(false)
    .setContentTitle(title)
    .setContentText(text)
    .setStyle(Notification.BigTextStyle().bigText(text))
    .setContentIntent(target)
    .setOngoing(true)
    .setOnlyAlertOnce(true)
    .setShowWhen(false)
    .apply {
        if (host.isNotBlank()) setSubText(host)
        if (connecting) setProgress(0, 0, true)
    }
    .build()

private fun SessionActivityState.notificationState() = when (this) {
    SessionActivityState.APPROVAL -> tr(R.string.docklet_needs_approval) to NotificationVisuals.COLOR_APPROVAL_AMBER
    SessionActivityState.INPUT -> tr(R.string.docklet_needs_an_answer) to NotificationVisuals.COLOR_INPUT_INDIGO
    SessionActivityState.ERROR -> tr(R.string.docklet_unexpected_interruptions) to NotificationVisuals.COLOR_ERROR_CORAL
    SessionActivityState.WORKING -> tr(R.string.docklet_running) to NotificationVisuals.COLOR_WORKING_JADE
    SessionActivityState.IDLE -> tr(R.string.docklet_connected) to NotificationVisuals.COLOR_NEUTRAL_SLATE
}

internal fun LiveWorkSummary.notificationCopy(preview: Boolean): Pair<String, String> {
    val row = primarySession ?: return tr(R.string.docklet_connected) to tr(R.string.docklet_encrypted_connection_ready)
    val state = row.state.notificationState().first
    val multiple = totalTasks > 1
    val fallback = if (multiple) tr(R.string.docklet_tasks, totalTasks) else state
    if (!preview) return fallback to if (multiple) countLabel() else tr(R.string.docklet_tap_to_view_session)
    val name = row.title.notificationTitle(row.tool, NotificationVisuals.repoNameFromCwd(row.cwd).ifBlank { state })
    val action = row.statusText.trim().lineSequence().first().take(160)
    val detail = state.takeUnless { row.state == SessionActivityState.WORKING }.orEmpty()
    val title = if (multiple) fallback else name
    val body = listOf(name, detail, action).filter { it.isNotBlank() && it != title }
        .distinct().joinToString(" · ").take(240)
    return title to body.ifBlank { if (title != state) state else tr(R.string.docklet_tap_to_view_session) }
}

internal fun LiveWorkSummary.countLabel(): String = buildList {
    if (approvalCount > 0) add(tr(R.string.docklet_awaiting_approval_2, approvalCount))
    if (inputCount > 0) add(tr(R.string.docklet_awaiting_answers, inputCount))
    if (errorCount > 0) add(tr(R.string.docklet_errors, errorCount))
    if (workingCount > 0) add(tr(R.string.docklet_running_2, workingCount))
}.joinToString(" · ")

// The registry retains at most four headlines. Counts cover the entire workspace.
private val LiveWorkSummary.totalTasks get() = workingCount + approvalCount + inputCount + errorCount

internal data class LiveCard(
    val title: String,
    val text: String,
    val detail: String,
    val source: String,
    val tool: String?,
    val color: Int,
    val chip: String?,
    val since: Long,
    val bridgeId: String = "",
    val convId: String = "",
    val sid: String = "",
    val mood: String = "working",
) {
    fun notification(context: Context, target: PendingIntent, allowed: Boolean): Notification {
        val builder = Notification.Builder(context, SidekickApp.CHANNEL_RELAY)
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setColorized(false)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(detail))
            .setContentIntent(target)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setShowWhen(false)
        if (source.isNotBlank()) builder.setSubText(source)
        if (tool != null) {
            val icon = if (bridgeId.isNotBlank() && (convId.isNotBlank() || sid.isNotBlank())) {
                NotificationVisuals.sessionIcon(context, bridgeId, convId, sid, tool, mood = mood)
            } else {
                NotificationVisuals.agentIcon(context, tool)
            }
            builder.setLargeIcon(icon)
        }
        if (allowed && chip != null && Build.VERSION.SDK_INT >= 36) {
            builder.setColor(color)
            // API 36.0 supports the extra but lacks the 36.1 builder method.
            builder.extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
            builder.setShortCriticalText(chip)
        } else if (since > 0L) {
            // OriginOS puts the template chronometer directly against the title.
            // Keep the system frame and let SystemUI tick the clock in its own column.
            val base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - since).coerceAtLeast(0L)
            fun content(body: String, lines: Int) = RemoteViews(context.packageName, R.layout.notification_running).apply {
                setTextViewText(R.id.running_title, title)
                setTextViewText(R.id.running_status, body)
                setInt(R.id.running_status, "setMaxLines", lines)
                setChronometer(R.id.running_elapsed, base, null, true)
            }
            builder.setWhen(since)
                .setStyle(Notification.DecoratedCustomViewStyle())
                .setCustomContentView(content(text, 1))
                .setCustomBigContentView(content(detail, 4))
        }
        val notification = builder.build()
        // Early Android 16 accepted only colorized cards. Newer builds reject them.
        // Probe the local framework without posting a second notification.
        if (allowed && chip != null && Build.VERSION.SDK_INT == 36 && !notification.hasPromotableCharacteristics()) {
            val legacy = builder.setColorized(true).build()
            if (legacy.hasPromotableCharacteristics()) return legacy
            return builder.setColorized(false).build()
        }
        return notification
    }
}

internal fun LiveWorkSummary.liveCard(preview: Boolean, host: String): LiveCard {
    val primary = requireNotNull(primarySession)
    val (state, color) = primary.state.notificationState()
    val count = when (primary.state) {
        SessionActivityState.APPROVAL -> approvalCount
        SessionActivityState.INPUT -> inputCount
        SessionActivityState.WORKING -> workingCount
        else -> 0
    }
    val multiple = totalTasks > 1
    val chip = when {
        count <= 0 -> null
        !multiple -> state
        count > 99 -> "99+$state"
        else -> "$count $state"
    }
    val (title, text) = notificationCopy(preview)
    val detail = if (multiple && preview) {
        sessions.joinToString("\n") { row ->
            val label = row.state.notificationState().first
            val agent = NotificationVisuals.displayToolName(row.tool)
            val name = row.title.notificationTitle(row.tool, agent)
            listOf(label, name, agent).distinct().joinToString(" · ")
        }
    } else text
    val source = if (preview && !multiple) {
        val repo = NotificationVisuals.repoNameFromCwd(primary.cwd)
        NotificationVisuals.formatNotificationSubText(host, repo.takeUnless { it == title }.orEmpty())
    } else ""
    val liveMood = when (primary.state) {
        SessionActivityState.APPROVAL -> "approval"
        SessionActivityState.INPUT -> "question"
        SessionActivityState.ERROR -> "failed"
        else -> "working"
    }
    return LiveCard(
        title, text, detail, source, primary.tool.takeIf { preview && !multiple }, color, chip,
        primary.sinceMs.takeIf { !multiple && primary.state == SessionActivityState.WORKING } ?: 0L,
        bridgeId = primary.bridgeId.takeIf { !multiple }.orEmpty(),
        convId = primary.convId.takeIf { !multiple }.orEmpty(),
        sid = primary.sid.takeIf { !multiple }.orEmpty(),
        mood = liveMood,
    )
}
