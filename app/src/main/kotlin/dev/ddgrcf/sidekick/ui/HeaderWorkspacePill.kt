package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.WorkspaceContextUi
import kotlinx.coroutines.delay

@Composable
internal fun HeaderWorkspacePill(
    workspaceContext: WorkspaceContextUi?,
    turnStartedMs: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    tasks: TaskOverview? = null,
) {
    val colors = MaterialTheme.colorScheme
    val directory = workspaceContext?.cwd.orEmpty().trimEnd('/').substringAfterLast('/')
        .ifBlank { if (workspaceContext?.cwd == "/") "/" else "" }
    val branch = workspaceContext?.gitBranch.orEmpty()
    val changes = workspaceContext?.changedFiles?.size ?: 0
    val summary = branch.ifBlank { directory }
    val tone = when {
        tasks?.status == BackgroundTaskStatus.FAILED -> colors.error
        else -> colors.secondary
    }
    val label = if (tasks == null) tr(R.string.docklet_open_workspace) else tr(R.string.docklet_view_background_tasks)
    val background by animateColorAsState(
        if (tasks?.status == BackgroundTaskStatus.FAILED) colors.errorContainer else colors.secondaryContainer,
        tween(SidekickMotion.Swap), label = "workspaceBackground",
    )
    // Clickable Surface keeps the minimum touch target and clips its ripple to the pill.
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = background,
        contentColor = tone,
        border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
        modifier = modifier.widthIn(max = 164.dp)
            .testTag("header_workspace_pill")
            .semantics {
                role = Role.Button
                onClick(label = label, action = null)
            },
    ) {
        AnimatedContent(
            targetState = tasks,
            contentKey = { it?.status },
            transitionSpec = { (fadeIn(tween(SidekickMotion.Swap)) togetherWith fadeOut(tween(120))).using(null) },
            contentAlignment = Alignment.Center,
            label = "workspaceMode",
        ) { overview ->
            val running = overview != null && overview.active > 0
            Box {
                Row(Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (overview != null) {
                        val count = overview.current.size
                        if (running) Icon(Icons.Rounded.AccountTree, null, Modifier.size(16.dp), tint = tone)
                        else Icon(when (overview.status) {
                            BackgroundTaskStatus.COMPLETED -> Icons.Rounded.CheckCircle
                            BackgroundTaskStatus.FAILED -> Icons.Rounded.ErrorOutline
                            BackgroundTaskStatus.STOPPED -> Icons.Rounded.StopCircle
                            else -> Icons.Rounded.Schedule
                        }, null, Modifier.size(16.dp), tint = tone)
                        val text = if (running) "${overview.active}/$count" else "$count ${tr(overview.status.labelRes)}"
                        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1,
                            modifier = Modifier.semantics {
                                contentDescription = tr(R.string.docklet_background_tasks, count) + if (running) tr(R.string.docklet_in_progress_2, overview.active) else tr(overview.status.labelRes)
                            })
                        if (running) (overview.start ?: turnStartedMs)?.takeIf { it > 0 }?.let { WorkspaceTimer(it) }
                    } else {
                        Icon(if (branch.isNotBlank() || changes > 0) Icons.Rounded.AccountTree else Icons.Rounded.FolderOpen,
                            if (summary.isBlank()) tr(R.string.docklet_workspace) else null, Modifier.size(15.dp), tint = tone)
                        if (summary.isNotBlank()) Text(summary, Modifier.weight(1f, fill = false),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        if (changes > 0) Text(if (changes > 99) "99+" else changes.toString(),
                            Modifier.semantics { contentDescription = quantity(R.plurals.docklet_files_changed, changes) },
                            color = tone, style = MaterialTheme.typography.labelMedium)
                        else if (loading && summary.isBlank()) CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.5.dp)
                    }
                }
                if (running) Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp).testTag("task_time_bar"), color = colors.secondary)
                }
            }
        }
    }
}

@Composable
private fun WorkspaceTimer(start: Long) {
    var now by remember(start) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(start) {
        while (true) {
            delay(1_000L)
            now = System.currentTimeMillis()
        }
    }
    val seconds = (now - start).coerceAtLeast(0L) / 1000L
    val minutes = seconds / 60
    val clock = if (minutes < 60) "%02d:%02d".format(minutes, seconds % 60)
        else "%d:%02d:%02d".format(minutes / 60, minutes % 60, seconds % 60)
    Text(clock, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1)
}
