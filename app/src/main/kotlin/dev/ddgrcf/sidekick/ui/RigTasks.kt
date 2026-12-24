package dev.ddgrcf.sidekick.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.RigPlan
import dev.ddgrcf.sidekick.proto.v1.RigRequest
import dev.ddgrcf.sidekick.proto.v1.RigResponse
import dev.ddgrcf.sidekick.proto.v1.RigTask
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalRigTarget = staticCompositionLocalOf { "" }
private val calendars = linkedMapOf("once" to R.string.rig_once, "daily" to R.string.rig_daily,
    "weekdays" to R.string.rig_weekdays, "weekly" to R.string.rig_weekly)
private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private fun instant(seconds: Long, zone: ZoneId = ZoneId.systemDefault()) = Instant.ofEpochSecond(seconds).atZone(zone)
private fun zone(id: String) = runCatching { ZoneId.of(id) }.getOrDefault(ZoneId.systemDefault())

// 时间提示只预填表单。用户确认预览后才向工作站创建计划。
private fun clockNumber(raw: String): Int? {
    raw.toIntOrNull()?.let { return it }
    val numerals = "零一二三四五六七八九"
    val parts = raw.replace('两', '二').split('十')
    fun digit(part: String) = numerals.indexOf(part).takeIf { part.length == 1 && it >= 0 }
    if (parts.size == 1) return digit(parts[0])
    if (parts.size != 2) return null
    val tens = if (parts[0].isEmpty()) 1 else digit(parts[0]) ?: return null
    val units = if (parts[1].isEmpty()) 0 else digit(parts[1]) ?: return null
    return tens * 10 + units
}

internal fun rigPlanDraft(text: String, skill: String, now: ZonedDateTime): RigPlan {
    val match = Regex("""^(每个工作日|每工作日|工作日|每天|明天|今天|每周[一二三四五六日天])\s*(上午|下午|晚上|早上)?\s*([0-9]{1,2}|[零一二三四五六七八九十两]{1,3})(?:[:：]([0-9]{2})|点(?:(半|[0-9]{1,2}|[零一二三四五六七八九十两]{1,3})分?)?)\s*[,，]?\s*(.+)$""").matchEntire(text.trim())
    val parts = match?.groupValues
    val fallback = now.plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0)
    val initial = RigPlan(goal = text, cadence = "once", next_at = fallback.toEpochSecond(),
        zone = now.zone.id, policy = "read", skill = skill)
    if (parts == null) return initial
    val period = parts[1]
    var hour = clockNumber(parts[3]) ?: return initial
    val minute = when (val raw = parts[4] + parts[5]) {
        "" -> 0
        "半" -> 30
        else -> clockNumber(raw) ?: return initial
    }
    if (hour !in 0..23 || minute !in 0..59) return initial
    if (parts[2] in listOf("上午", "早上") && hour == 12) hour = 0
    if (parts[2] in listOf("下午", "晚上") && hour < 12) hour += 12
    val cadence = when {
        period.endsWith("工作日") -> "weekdays"
        period == "每天" -> "daily"
        period.startsWith("每周") -> "weekly"
        else -> "once"
    }
    var date = now.toLocalDate()
    if (period == "明天") date = date.plusDays(1)
    val wanted = "一二三四五六日".indexOf(period.last()).let { if (it < 0) 7 else it + 1 }
    repeat(8) {
        val due = date.atTime(hour, minute).atZone(now.zone)
        if ((due > now || cadence == "once") &&
            (cadence != "weekdays" || due.dayOfWeek.value <= 5) &&
            (cadence != "weekly" || due.dayOfWeek.value == wanted)) {
            return initial.copy(goal = parts[6], cadence = cadence, next_at = due.toEpochSecond())
        }
        date = date.plusDays(1)
    }
    return initial
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RigTasks(
    cwd: String, text: String, skill: String, target: String, phase: String, refresh: Int,
    preview: RigPlan?, request: suspend (RigRequest) -> RigResponse, dismiss: () -> Unit,
    onCreated: (String) -> Unit, onInspect: (RigTask) -> Unit, onSendNow: () -> Unit,
) {
    var snapshot by remember { mutableStateOf<RigResponse?>(null) }
    var editing by remember { mutableStateOf(preview) }
    var cancelling by remember { mutableStateOf<RigPlan?>(null) }
    var expanded by remember { mutableStateOf(target) }
    var failure by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(phase, refresh, reload, saving) {
        if (saving) return@LaunchedEffect
        try {
            snapshot = request(RigRequest(cwd = cwd, action = "tasks"))
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failure = true }
    }
    fun commit(action: String, plan: RigPlan) {
        if (saving) return
        saving = true
        failure = false
        scope.launch {
            try {
                snapshot = request(RigRequest(cwd = cwd, action = action, plan = plan))
                if (action == "schedule" && plan.id.isEmpty()) onCreated(text)
                editing = null
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failure = true }
            finally { saving = false }
        }
    }
    ModalBottomSheet(onDismissRequest = { if (!saving) dismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.86f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(if (editing == null) R.string.rig_tasks else R.string.rig_schedule),
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (editing == null) {
                    IconButton(enabled = !saving, onClick = { failure = false; reload++ }) {
                        Icon(Icons.Rounded.Refresh, tr(R.string.rig_retry))
                    }
                    FilledTonalButton(enabled = !saving && snapshot != null, onClick = {
                        editing = rigPlanDraft(text, skill, ZonedDateTime.now())
                        failure = false
                    }) { Text(tr(R.string.rig_plan_new)) }
                } else TextButton(enabled = !saving, onClick = { if (preview == null) editing = null else dismiss(); failure = false }) {
                    Text(tr(R.string.rig_cancel))
                }
            }
            if (saving || (snapshot == null && !failure)) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (failure) Text(tr(R.string.rig_task_error), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
            val editor = editing
            val data = snapshot
            if (editor != null) {
                PlanEditor(editor, !saving, { editing = it }, if (preview != null && editor == preview) onSendNow else null) {
                    commit("schedule", it)
                }
            } else if (data != null) {
                val history = data.tasks.asReversed()
                val focused = history.firstOrNull { it.key == target }
                val inspect: ((RigTask) -> Unit)? = if (phase == "idle" && !saving) onInspect else null
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                    if (focused != null) item(key = "r" + target) {
                        TaskCard(focused, expanded == target, inspect) { expanded = if (expanded == target) "" else target }
                    }
                    item { Text(tr(R.string.rig_plans), style = MaterialTheme.typography.titleSmall) }
                    if (data.plans.isEmpty()) item { Note(tr(R.string.rig_no_plans)) }
                    items(data.plans.sortedBy { it.next_at }, key = { "p" + it.id }) { plan ->
                        val localZone = ZoneId.systemDefault().id
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, SidekickThemeExtras.colors.hairline),
                        ) {
                            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(plan.goal, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                val meta = buildList {
                                    add(calendars[plan.cadence]?.let { tr(it) } ?: plan.cadence)
                                    add(stamp.format(instant(plan.next_at, zone(plan.zone))))
                                    if (plan.zone != localZone) add(plan.zone)
                                    add(tr(if (plan.policy == "read") R.string.rig_policy_read else R.string.rig_policy_review))
                                }.joinToString(" · ")
                                Text(
                                    meta,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (plan.skill.isNotEmpty()) Note(plan.skill)
                                if (plan.paused) Text(tr(R.string.rig_paused), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary)
                                Row(Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(enabled = !saving, onClick = { editing = plan },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                                        Text(tr(R.string.rig_plan_edit))
                                    }
                                    TextButton(enabled = !saving, onClick = { commit(if (plan.paused) "resume" else "pause", plan) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                                        Text(tr(if (plan.paused) R.string.rig_plan_resume else R.string.rig_plan_pause))
                                    }
                                    TextButton(enabled = !saving, onClick = { cancelling = plan },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                                        Text(tr(R.string.rig_plan_delete), color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                    if (focused == null || history.size > 1) item { Text(tr(R.string.rig_runs), style = MaterialTheme.typography.titleSmall) }
                    if (history.isEmpty()) item { Note(tr(R.string.rig_no_runs)) }
                    if (target.isNotEmpty() && history.none { it.key == target }) item { Note(tr(R.string.rig_task_expired)) }
                    items(history.filterNot { it.key == target }, key = { "r" + it.key }) { task ->
                        TaskCard(task, expanded == task.key, inspect) { expanded = if (task.key == expanded) "" else task.key }
                    }
                }
            }
        }
    }
    cancelling?.let { plan ->
        AlertDialog(onDismissRequest = { cancelling = null }, title = { Text(tr(R.string.rig_plan_delete)) },
            text = { Text(tr(R.string.rig_delete_note)) },
            confirmButton = { TextButton(onClick = { cancelling = null; commit("cancel", plan) }) { Text(tr(R.string.rig_plan_delete)) } },
            dismissButton = { TextButton(onClick = { cancelling = null }) { Text(tr(R.string.rig_cancel)) } })
    }
}

@Composable
private fun Note(value: String) {
    Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TaskCard(task: RigTask, expanded: Boolean, inspect: ((RigTask) -> Unit)?, toggle: () -> Unit) {
    val status = when (task.status) {
        "running" -> R.string.rig_task_running
        "answered" -> R.string.rig_task_answered
        "checked" -> R.string.rig_task_checked
        "done" -> R.string.rig_task_executed
        "failed" -> R.string.rig_failed
        "stopped" -> R.string.rig_stopped
        else -> R.string.rig_unknown
    }
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, SidekickThemeExtras.colors.hairline),
    ) {
        Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = toggle).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val statusColor = when (task.status) {
                    "running" -> MaterialTheme.colorScheme.primary
                    "failed", "unknown" -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = statusColor)) { append(tr(status)) }
                        append(" · ")
                        append(stamp.format(instant(task.started_at)))
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(task.goal, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        if (expanded) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                task.steps.forEachIndexed { i, step -> Note("${i+1}. $step") }
                if (task.status == "unknown") Text(tr(R.string.rig_unknown_note), color = MaterialTheme.colorScheme.error)
                if (task.summary.isNotBlank()) SelectionContainer { Text(task.summary) }
                if (task.status == "unknown" || task.status == "failed") {
                    OutlinedButton(enabled = inspect != null, onClick = { inspect?.invoke(task) }) {
                        Text(tr(R.string.rig_inspect))
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun PlanEditor(value: RigPlan, enabled: Boolean, update: (RigPlan) -> Unit, sendNow: (() -> Unit)?, save: (RigPlan) -> Unit) {
    val context = LocalContext.current
    val date = instant(value.next_at, zone(value.zone))
    val weekend = value.cadence == "weekdays" && date.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    val past = value.next_at <= Instant.now().epochSecond
    val valid = value.goal.isNotBlank() && value.goal.toByteArray().size <= 8192 && !weekend && !past
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value.goal, { update(value.copy(goal = it)) }, enabled = enabled,
            label = { Text(tr(R.string.rig_goal)) }, maxLines = 5, modifier = Modifier.fillMaxWidth().testTag("rig_goal"))
        if (value.skill.isNotEmpty()) InputChip(
            selected = true, enabled = enabled, onClick = { update(value.copy(skill = "")) },
            label = { Text(value.skill, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Rounded.Close, tr(R.string.rig_skill_clear), Modifier.size(16.dp)) }
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            calendars.forEach { (key, label) ->
                FilterChip(value.cadence == key, onClick = { update(value.copy(cadence = key)) },
                    enabled = enabled, label = { Text(tr(label)) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(enabled = enabled, onClick = {
                DatePickerDialog(context, { _, y, m, d ->
                    val next = java.time.LocalDate.of(y, m + 1, d).atTime(date.toLocalTime()).atZone(date.zone)
                    update(value.copy(next_at = next.toEpochSecond()))
                }, date.year, date.monthValue - 1, date.dayOfMonth).show()
            }) { Text(date.toLocalDate().toString()) }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(enabled = enabled, onClick = {
                TimePickerDialog(context, { _, h, m ->
                    update(value.copy(next_at = date.withHour(h).withMinute(m).toEpochSecond()))
                }, date.hour, date.minute, true).show()
            }) { Text(date.toLocalTime().toString()) }
        }
        Note(tr(R.string.rig_next) + " · " + stamp.format(date) + " · " + value.zone)
        if (weekend || past) Text(tr(R.string.rig_invalid_date), color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (key in listOf("read", "review")) {
                FilterChip(value.policy == key, onClick = { update(value.copy(policy = key)) }, enabled = enabled,
                    label = { Text(tr(if (key == "read") R.string.rig_policy_read else R.string.rig_policy_review)) })
            }
        }
        Note(tr(if (value.policy == "read") R.string.rig_schedule_read else R.string.rig_schedule_review))
        Note(tr(R.string.rig_storage))
        Button(onClick = { save(value) }, enabled = enabled && valid, modifier = Modifier.fillMaxWidth()) {
            Text(tr(R.string.rig_plan_save))
        }
        if (sendNow != null) TextButton(onClick = sendNow, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(tr(R.string.rig_send_instead))
        }
    }
}
