package dev.ddgrcf.sidekick.service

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
    SessionActivityState.APPROVAL -> "待审批" to NotificationVisuals.COLOR_APPROVAL_AMBER
    SessionActivityState.INPUT -> "待回答" to NotificationVisuals.COLOR_INPUT_INDIGO
    SessionActivityState.ERROR -> "异常中断" to NotificationVisuals.COLOR_ERROR_CORAL
    SessionActivityState.WORKING -> "运行中" to NotificationVisuals.COLOR_WORKING_JADE
    SessionActivityState.IDLE -> "已连接" to NotificationVisuals.COLOR_NEUTRAL_SLATE
}

internal fun LiveWorkSummary.notificationCopy(preview: Boolean): Pair<String, String> {
    val row = primarySession ?: return "已连接" to "加密通道已就绪"
    val state = row.state.notificationState().first
    val multiple = totalTasks > 1
    val fallback = if (multiple) "${totalTasks} 个任务" else state
    if (!preview) return fallback to if (multiple) countLabel() else "点按查看会话"
    val name = row.title.notificationTitle(row.tool, NotificationVisuals.repoNameFromCwd(row.cwd).ifBlank { state })
    val action = row.statusText.trim().lineSequence().first().take(160)
    val detail = state.takeUnless { row.state == SessionActivityState.WORKING }.orEmpty()
    val title = if (multiple) fallback else name
    val body = listOf(name, detail, action).filter { it.isNotBlank() && it != title }
        .distinct().joinToString(" · ").take(240)
    return title to body.ifBlank { if (title != state) state else "点按查看会话" }
}

internal fun LiveWorkSummary.countLabel(): String = buildList {
    if (approvalCount > 0) add("$approvalCount 待审批")
    if (inputCount > 0) add("$inputCount 待回答")
    if (errorCount > 0) add("$errorCount 异常")
    if (workingCount > 0) add("$workingCount 运行中")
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
        if (tool != null) builder.setLargeIcon(NotificationVisuals.agentIcon(context, tool))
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
    return LiveCard(
        title, text, detail, source, primary.tool.takeIf { preview && !multiple }, color, chip,
        primary.sinceMs.takeIf { !multiple && primary.state == SessionActivityState.WORKING } ?: 0L,
    )
}
