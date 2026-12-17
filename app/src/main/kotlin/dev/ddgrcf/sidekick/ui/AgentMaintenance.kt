package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.vm.AgentMaintenanceUi

@Composable
internal fun AgentVersionRow(
    state: AgentMaintenanceUi,
    onCheckVersion: () -> Unit,
    onInstallVersion: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Agent 版本 " + state.installed, style = MaterialTheme.typography.titleSmall)
            Text(
                when {
                    state.checking -> "正在检查更新…"
                    state.error.isNotBlank() -> state.error
                    state.updateAvailable -> "有新版本可用"
                    state.latest.isNotBlank() -> "已是最新版本"
                    else -> "点击刷新检查更新"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.error.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.error,
            )
        }
        if (state.checking) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            if (state.updateAvailable) {
                TextButton(onClick = { onInstallVersion(state.latest) }) { Text("更新至 ${state.latest}") }
            }
            IconButton(onClick = onCheckVersion) { Icon(Icons.Rounded.Refresh, "检查 Agent 更新") }
        }
    }
}

@Composable
internal fun AgentRestartDialog(
    tool: String, version: String, running: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    val update = version.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (update) "更新 $tool 至 $version？" else "重启当前会话？") },
        text = {
            Text(when {
                running -> "请等待当前任务结束后再试。"
                update -> "将更新此工作站的 $tool，并原地重启当前会话。其他会话下次启动时使用新版本。"
                else -> "将重新启动 $tool 并恢复当前对话。页面和输入草稿会保留。"
            })
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !running) { Text(if (update) "更新并重启" else "重启") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
internal fun AgentProgressDialog(phase: String) {
    AlertDialog(
        onDismissRequest = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(16.dp))
                Text(phase)
            }
        },
        confirmButton = {},
    )
}
