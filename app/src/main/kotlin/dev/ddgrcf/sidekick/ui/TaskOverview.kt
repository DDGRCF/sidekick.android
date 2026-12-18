package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.data.ToolActivityKind
import dev.ddgrcf.sidekick.data.parseJsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal data class BackgroundTask(
    val id: String,
    val title: String,
    val status: String,
    val history: HistoryEntity? = null,
) {
    val running get() = status == "进行中" || status == "启动中"
}

private fun JsonObject?.text(key: String) = (this?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun backgroundTasks(
    activities: Sequence<TranslatedToolActivity>,
    children: List<HistoryEntity>,
    running: Boolean,
): List<BackgroundTask> {
    val tasks = linkedMapOf<String, BackgroundTask>()
    for (child in children) {
        tasks[child.convId] = BackgroundTask(child.convId, child.title.orEmpty(), "只读记录", child)
    }
    for (a in activities) {
        val name = a.rawToolName.lowercase()
        if (a.kind != ToolActivityKind.AGENT && name !in setOf("manage_task", "spawn_agent", "wait_agent") &&
            !a.detailInput.contains("run_in_background")) continue
        val input = parseJsonObject(a.detailInput)
        val output = parseJsonObject(a.detailOutput)
        if (name == "subagent_call" || name == "subagent_activity" || name in setOf("spawn_agent", "wait_agent")) {
            val states = (output?.get("states") ?: output?.get("status")) as? JsonObject
            val ids = linkedSetOf(input.text("agentThreadId"), output.text("agent_id"), input.text("agent_id"))
            for (obj in listOf(input, output)) {
                (obj?.get("receiverThreadIds") as? JsonArray)?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let(ids::add) }
            }
            ids.addAll(states?.keys.orEmpty())
            for (id in ids.filter(String::isNotBlank)) {
                val old = tasks[id]
                val state = states?.get(id)
                val raw = (state as? JsonPrimitive)?.contentOrNull ?: (state as? JsonObject)?.keys?.firstOrNull() ?: input.text("kind")
                val status = when (raw) {
                    "started", "running" -> if (running) "进行中" else "上次运行中"
                    "pendingInit" -> if (running) "启动中" else "已派发"
                    "completed" -> "已完成"
                    "errored", "failed" -> "失败"
                    "shutdown", "interrupted", "notFound" -> "已停止"
                    else -> old?.status ?: "已派发"
                }
                val title = old?.title?.takeIf(String::isNotBlank) ?: input.text("agentPath").ifBlank {
                    input.text("prompt").ifBlank { input.text("message") }
                }
                tasks[id] = BackgroundTask(id, title.take(160), status, old?.history)
            }
        } else {
            val detached = input.text("run_in_background") == "true"
            if (!detached && a.kind != ToolActivityKind.AGENT && name != "manage_task") continue
            val status = when {
                a.isError -> "失败"
                a.isRunning && running -> "进行中"
                a.isRunning -> "状态未知"
                detached || name == "manage_task" -> "已派发"
                else -> "已完成"
            }
            tasks[a.callId] = BackgroundTask(a.callId, a.target.take(160), status)
        }
    }
    return tasks.values.sortedByDescending { it.running }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskOverview(
    turns: List<ChatTurn>,
    children: List<HistoryEntity>,
    running: Boolean,
    refresh: () -> Unit,
    open: (HistoryEntity) -> Unit,
) {
    val tasks = remember(turns, children, running) {
        backgroundTasks(turns.asSequence().filterIsInstance<ChatTurn.Assistant>().flatMap { it.activities }, children, running)
    }
    if (tasks.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val active = tasks.count { it.running }
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { expanded = true; refresh() },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        color = if (active > 0) colors.secondaryContainer else colors.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.AccountTree, null, Modifier.size(18.dp))
            Text("后台任务 · ${tasks.size}", style = MaterialTheme.typography.labelLarge)
            Text(if (active > 0) "$active 项进行中" else "查看记录", Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ChevronRight, "查看后台任务", Modifier.size(18.dp))
        }
    }
    if (expanded) ModalBottomSheet(onDismissRequest = { expanded = false }) {
        Text("后台任务", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tasks, key = { it.id }) { task ->
                val history = task.history
                val tone = when {
                    task.running -> colors.primary
                    task.status == "失败" -> colors.error
                    else -> colors.onSurfaceVariant
                }
                Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().then(if (history == null) Modifier else Modifier.clickable {
                        expanded = false
                        open(history)
                    }).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (task.running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(when (task.status) {
                            "已完成" -> Icons.Rounded.CheckCircle
                            "失败" -> Icons.Rounded.ErrorOutline
                            else -> Icons.Rounded.Schedule
                        }, null, Modifier.size(20.dp), tint = tone)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(task.title.ifBlank { "子任务 ${task.id.take(8)}" },
                                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(task.status + if (history != null && task.status != "只读记录") " · 查看记录" else "",
                                color = tone, style = MaterialTheme.typography.labelMedium)
                        }
                        if (history != null) Icon(Icons.Rounded.ChevronRight, "查看子任务", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
