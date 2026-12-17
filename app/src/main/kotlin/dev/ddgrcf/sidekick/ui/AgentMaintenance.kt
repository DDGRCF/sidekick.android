package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.vm.AgentMaintenanceUi

@Composable
internal fun AgentVersionButton(
    state: AgentMaintenanceUi,
    onCheckVersion: () -> Unit,
    onInstallVersion: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = {
        open = true
        if (!state.checking && state.installed.isBlank()) onCheckVersion()
    }) {
        Icon(
            Icons.Rounded.SystemUpdateAlt,
            contentDescription = "Agent 版本与更新",
            tint = if (state.updateAvailable) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Agent 版本") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.installed.isNotBlank()) Text("当前版本  ${state.installed}")
                when {
                    state.checking -> {
                        Text("正在检查更新…")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    state.error.isNotBlank() -> Text(state.error, color = MaterialTheme.colorScheme.error)
                    state.updateAvailable -> Text("可用版本  ${state.latest}")
                    state.latest.isNotBlank() -> Text("已是最新版本")
                    else -> Text("会话建立后可检查更新")
                }
            }
        },
        confirmButton = {
            if (!state.checking && state.updateAvailable && state.error.isBlank()) {
                TextButton(onClick = { open = false; onInstallVersion(state.latest) }) { Text("更新至 ${state.latest}") }
            } else if (!state.checking) {
                TextButton(onClick = onCheckVersion) { Text("重新检查") }
            }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("关闭") } },
    )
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
