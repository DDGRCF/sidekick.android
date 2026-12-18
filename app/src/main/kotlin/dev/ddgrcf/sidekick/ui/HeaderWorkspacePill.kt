package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
    val summary = branch.ifBlank { directory }.ifBlank { if (workspaceContext?.nvimConnected == true) "Neovim" else "" }
    val active = tasks != null && tasks.active > 0
    val tone = when {
        tasks?.status == "失败" -> colors.error
        tasks != null || changes > 0 -> colors.primary
        else -> colors.onSurfaceVariant
    }
    val label = if (tasks == null) "打开工作区" else "查看后台任务"
    Box(
        modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .testTag("header_workspace_pill"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (active) colors.primaryContainer else colors.surfaceContainerLow,
            border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
            modifier = Modifier.widthIn(max = 164.dp),
        ) {
            Box {
                Row(Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (tasks != null) {
                        val count = tasks.current.size
                        if (active) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        else Icon(when (tasks.status) {
                            "已完成" -> Icons.Rounded.CheckCircle
                            "失败" -> Icons.Rounded.ErrorOutline
                            "已停止" -> Icons.Rounded.StopCircle
                            else -> Icons.Rounded.Schedule
                        }, null, Modifier.size(16.dp), tint = tone)
                        val text = if (active) "${tasks.active}/$count" else "$count ${tasks.status}"
                        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                            modifier = Modifier.semantics {
                                contentDescription = "后台任务 $count 项，" + if (active) "${tasks.active} 项进行中" else tasks.status
                            })
                        if (active) (tasks.start ?: turnStartedMs)?.takeIf { it > 0 }?.let { WorkspaceTimer(it) }
                    } else {
                        Icon(if (branch.isNotBlank() || changes > 0) Icons.Rounded.AccountTree else Icons.Rounded.FolderOpen,
                            if (summary.isBlank()) "工作区" else null, Modifier.size(15.dp), tint = tone)
                        if (summary.isNotBlank()) Text(summary, Modifier.weight(1f, fill = false),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        if (changes > 0) Text(if (changes > 99) "99+" else changes.toString(),
                            Modifier.semantics { contentDescription = "$changes 个文件有改动" },
                            color = tone, style = MaterialTheme.typography.labelMedium)
                        else if (loading && summary.isBlank()) CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.5.dp)
                    }
                }
                if (active) Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp).testTag("task_time_bar"))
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
    Text(formatPulseDuration(now - start), style = MaterialTheme.typography.labelMedium, maxLines = 1)
}
