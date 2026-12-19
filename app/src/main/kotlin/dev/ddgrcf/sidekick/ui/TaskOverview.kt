package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import dev.ddgrcf.sidekick.data.normalizeToolName
import dev.ddgrcf.sidekick.data.taskToolNames
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal data class BackgroundTask(
    val id: String,
    val title: String,
    val status: String,
    val history: HistoryEntity? = null,
    val startedMs: Long = 0,
    val current: Boolean = false,
    val nativeState: Boolean = false,
    val summary: String = "",
) {
    val running get() = status == "进行中" || status == "启动中"
}

private fun JsonObject?.text(key: String) = (this?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject?.firstText(vararg keys: String) =
    keys.firstNotNullOfOrNull { text(it).takeIf(String::isNotBlank) }.orEmpty()

private fun JsonObject?.taskId() = firstText("task_id", "taskId", "TaskId", "backgroundTaskId", "agentId", "agent_id",
    "sessionId", "sessionID", "session_id")

private fun taskStatus(raw: String, live: Boolean): String? = when (raw.lowercase()) {
    "running", "started", "in_progress", "inprogress", "working" -> if (live) "进行中" else "上次运行中"
    "pending", "pendinginit", "queued", "starting" -> if (live) "启动中" else "已派发"
    "done", "finished", "success", "succeeded", "completed" -> "已完成"
    "failed", "errored", "error" -> "失败"
    "cancelled", "canceled", "stopped", "shutdown", "interrupted", "notfound", "killed" -> "已停止"
    else -> null
}

internal fun backgroundTasks(
    activities: Sequence<TranslatedToolActivity>,
    children: List<HistoryEntity>,
    running: Boolean,
    previousCount: Int = 0,
    live: Boolean = running,
): List<BackgroundTask> {
    val tasks = linkedMapOf<String, BackgroundTask>()
    for (child in children) {
        tasks[child.convId] = BackgroundTask(child.convId, child.title.orEmpty(), "只读记录", child)
    }
    val childIds = children.filter { it.tool == "claude" }.associate { it.convId.substringAfterLast(":agent-") to it.convId }
    val aliases = mutableMapOf<String, String>()
    for ((index, a) in activities.withIndex()) {
        val current = index >= previousCount
        val name = normalizeToolName(a.rawToolName)
        if (a.kind != ToolActivityKind.AGENT && name !in taskToolNames && !a.detached &&
            !a.detailInput.contains("run_in_background")) continue
        val input = parseJsonObject(a.detailInput)
        val output = parseJsonObject(a.detailOutput)
        if (name == "subagent_call" || name == "subagent_activity" || name == "wait_agent" ||
            (name == "spawn_agent" && (output.text("agent_id").isNotBlank() || output?.get("states") != null))) {
            val states = (output?.get("states") ?: output?.get("status")) as? JsonObject
            val ids = linkedSetOf(input.text("agentThreadId"), output.text("agent_id"), input.text("agent_id"))
            for (obj in listOf(input, output)) {
                (obj?.get("receiverThreadIds") as? JsonArray)?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let(ids::add) }
            }
            ids.addAll(states?.keys.orEmpty())
            for (id in ids.filter(String::isNotBlank)) {
                val old = tasks[id]
                val state = states?.get(id)
                val raw = (state as? JsonPrimitive)?.contentOrNull
                    ?: (state as? JsonObject)?.let { it.text("status").ifBlank { it.keys.firstOrNull() } }
                    ?: output.text("status").ifBlank { input.text("kind") }
                val status = taskStatus(raw, current && running) ?: when {
                    a.isError -> "失败"
                    old != null && old.status != "只读记录" -> old.status
                    else -> "已派发"
                }
                val title = old?.title?.takeIf(String::isNotBlank) ?: input.text("agentPath").ifBlank {
                    input.text("prompt").ifBlank { input.text("message") }
                }
                tasks[id] = BackgroundTask(id, title.take(160), status, old?.history,
                    old?.startedMs?.takeIf { it > 0 } ?: a.startedMs, current)
            }
        } else {
            val signal = name == "background_task_state"
            val detached = a.detached || input.text("run_in_background") == "true"
            if (!detached && a.kind != ToolActivityKind.AGENT && name !in taskToolNames) continue
            val operation = name in setOf("manage_task", "taskoutput", "taskstop", "task_output", "task_stop")
            val source = if (signal) input else output
            val nativeId = source.taskId().ifBlank { input.taskId() }
            val callId = if (signal) input.text("callId") else a.callId
            val linked = childIds[nativeId] ?: nativeId
            val id = aliases[linked] ?: linked.ifBlank { aliases[callId] ?: callId }
            if (id.isBlank() || (operation && nativeId.isBlank() && !detached)) continue
            val prior = if (callId.isNotBlank() && callId != id) tasks.remove(callId) else null
            if (callId.isNotBlank()) aliases[callId] = id
            val old = tasks[id]
            val previous = prior ?: old
            val reported = taskStatus(source.firstText("taskStatus", "state", "status", "Status"),
                live && (signal || current))
            val status = when {
                old?.nativeState == true && (!signal || old.status in setOf("已完成", "失败", "已停止")) -> old.status
                a.isError && operation -> old?.status ?: "状态未知"
                a.isError -> "失败"
                reported != null -> reported
                operation -> old?.status ?: "状态未知"
                detached && a.hasResult -> "已派发"
                a.isRunning && current && running -> "进行中"
                a.isRunning -> "状态未知"
                detached || name == "background_task" || name == "spawn_agent" -> "已派发"
                else -> "已完成"
            }
            val title = old?.title?.takeIf(String::isNotBlank) ?: prior?.title?.takeIf(String::isNotBlank)
                ?: if (signal || operation) "" else a.target
            val summary = when {
                signal || a.detailOutput.isBlank() -> previous?.summary.orEmpty()
                output == null -> a.detailOutput
                else -> output.firstText("text", "summary", "message", "error")
            }
            tasks[id] = BackgroundTask(id, title.take(160), status, old?.history ?: prior?.history,
                previous?.startedMs?.takeIf { it > 0 } ?: a.startedMs, current, signal || old?.nativeState == true,
                summary.take(512))
        }
    }
    return tasks.values.sortedByDescending { it.running }
}

internal data class TaskOverview(
    val current: List<BackgroundTask>,
    val history: List<BackgroundTask>,
) {
    val active = current.count { it.running }
    val start = current.filter { it.running && it.startedMs > 0 }.minOfOrNull { it.startedMs }
    val status = when {
        active > 0 -> "进行中"
        current.any { it.status == "失败" } -> "失败"
        current.any { it.status == "已停止" } -> "已停止"
        current.isNotEmpty() && current.all { it.status == "已完成" } -> "已完成"
        else -> "查看记录"
    }
}

internal fun taskOverview(
    turns: List<ChatTurn>,
    children: List<HistoryEntity>,
    running: Boolean,
    live: Boolean = running,
): TaskOverview {
    val boundary = turns.indexOfLast { it is ChatTurn.User }.coerceAtLeast(0)
    val previousCount = turns.subList(0, boundary).sumOf { (it as? ChatTurn.Assistant)?.activities?.size ?: 0 }
    val activities = turns.asSequence().filterIsInstance<ChatTurn.Assistant>().flatMap { it.activities }
    val (current, history) = backgroundTasks(activities, children, running, previousCount, live)
        .partition { it.current || it.running }
    return TaskOverview(current, history)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskSheet(
    overview: TaskOverview,
    dismiss: () -> Unit,
    open: (HistoryEntity) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("后台任务", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, tasks) in listOf("本轮任务" to overview.current, "历史任务" to overview.history)) {
                if (tasks.isEmpty()) continue
                item {
                    Text("$label · ${tasks.size}", Modifier.padding(4.dp), style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant)
                }
                items(tasks, key = { it.id }) { task ->
                    TaskRow(task) { dismiss(); open(it) }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: BackgroundTask, open: (HistoryEntity) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val history = task.history
    val tone = when {
        task.running -> colors.secondary
        task.status == "失败" -> colors.error
        else -> colors.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().then(if (history == null) Modifier else Modifier.clickable {
            open(history)
        }).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (task.running) CircularProgressIndicator(Modifier.size(20.dp), color = tone, strokeWidth = 2.dp)
            else Icon(when (task.status) {
                "已完成" -> Icons.Rounded.CheckCircle
                "失败" -> Icons.Rounded.ErrorOutline
                else -> Icons.Rounded.Schedule
            }, null, Modifier.size(20.dp), tint = tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(task.title.ifBlank { "子任务 ${task.id.take(8)}" },
                    style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (history == null && task.summary.isNotBlank()) {
                    Text(task.summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Text(task.status + if (history != null && task.status != "只读记录") " · 查看记录" else "",
                    color = tone, style = MaterialTheme.typography.labelMedium)
            }
            if (history != null) Icon(Icons.Rounded.ChevronRight, "查看子任务", Modifier.size(18.dp))
        }
    }
}
