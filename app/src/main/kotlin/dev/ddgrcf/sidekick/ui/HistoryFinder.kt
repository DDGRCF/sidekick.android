// 2026-12-22 历史定位、组合筛选、最近查看和日期快速滚动。
package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import org.json.JSONArray

/** 只持久化标识，列表按当前可见记录解析，隐藏记录不会重新出现。 */
internal fun recentVisits(context: Context, bridge: String): List<String> {
    val raw = context.getSharedPreferences("conversation_view", 0).getString("visits:$bridge", null)
        ?: return emptyList()
    val ids = JSONArray(raw)
    return List(ids.length()) { ids.getString(it) }
}

/** 同一会话多次打开只保留一次，按电脑分开。 */
internal fun visitOrder(previous: List<String>, key: String) =
    (listOf(key) + previous.filterNot { it == key }).take(50)

/** 记录真正进入的会话，包括从活动会话页和通知进入的记录。 */
internal fun rememberHistoryVisit(context: Context, bridge: String, tool: String, id: String) {
    if (bridge.isBlank() || id.isBlank()) return
    val recent = visitOrder(recentVisits(context, bridge), "$bridge:$tool:$id")
    context.getSharedPreferences("conversation_view", 0).edit()
        .putString("visits:$bridge", JSONArray(recent).toString()).apply()
}

/** 以本地日历日为界，跨年或夏令时切换仍包含今天。 */
internal fun historySince(today: LocalDate, days: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
    if (days == 0) Long.MIN_VALUE else today.minusDays(days - 1L).atStartOfDay(zone).toInstant().toEpochMilli()

/** 滚动位置跟随稳定标识，原行被删除时保留附近的位置。 */
internal fun historyAnchorIndex(groups: List<HistoryGroup>, key: String, fallback: Int): Int {
    val index = groups.indexOfFirst { it.main.branchKey() == key || it.related.any { row -> row.branchKey() == key } }
    return if (index >= 0) index else fallback.coerceIn(0, groups.lastIndex.coerceAtLeast(0))
}

/** 搜索结果在深浅主题下使用同一组强调色。 */
@Composable
internal fun historyHighlight(line: String, query: String): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(line, query, colors) {
        buildAnnotatedString {
            append(line)
            val term = query.trim()
            if (term.isNotEmpty()) {
                var at = line.indexOf(term, ignoreCase = true)
                while (at >= 0) {
                    addStyle(SpanStyle(color = colors.onPrimaryContainer, background = colors.primaryContainer,
                        fontWeight = FontWeight.SemiBold), at, at + term.length)
                    at = line.indexOf(term, at + term.length, ignoreCase = true)
                }
            }
        }
    }
}

/** 紧凑的选择器保留当前选项，完整路径只在展开时显示。 */
@Composable
internal fun HistoryMenu(
    label: String, icon: ImageVector, selected: String, choices: List<Pair<String, String>>, change: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected.isNotEmpty(), onClick = { expanded = true }, shape = CircleShape,
            leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) },
            trailingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp)) },
            label = { Text(label, Modifier.widthIn(max = 132.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            for ((key, text) in choices) {
                DropdownMenuItem(
                    text = { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = { if (selected == key) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) },
                    onClick = { expanded = false; change(key) },
                )
            }
        }
    }
}

/** 仅在历史页占一行，筛选按需展开。 */
@Composable
internal fun HistoryFilters(
    projects: List<ConversationProject>, group: String, onGroup: (String) -> Unit, rows: List<HistoryEntity>, recent: Boolean, days: Int, project: String, tool: String,
    onRecent: (Boolean) -> Unit, onDays: (Int) -> Unit, onProject: (String) -> Unit, onTool: (String) -> Unit,
) {
    val directories = remember(rows) { rows.map { it.cwd }.filter(String::isNotBlank).distinct().sorted().map { it to it } }
    val tools = remember(rows) { rows.map { it.tool }.distinct().sorted().map { it to ToolVisuals.label(it) } }
    val dates = listOf("" to tr(R.string.docklet_all_dates), "1" to tr(R.string.docklet_today), "7" to tr(R.string.docklet_last_7_days), "30" to tr(R.string.docklet_last_30_days))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = recent, onClick = { onRecent(!recent) }, shape = CircleShape,
            leadingIcon = { Icon(if (recent) Icons.Rounded.Check else Icons.Rounded.History, null, Modifier.size(16.dp)) },
            label = { Text(tr(R.string.docklet_recently_viewed)) })
        if (projects.isNotEmpty()) HistoryMenu(projects.find { it.id == group }?.name ?: tr(R.string.docklet_project), Icons.Rounded.AccountTree,
            group, listOf("" to tr(R.string.docklet_all_projects)) + projects.map { it.id to it.name }, onGroup)
        HistoryMenu(dates.find { it.first == days.toString() }?.second ?: tr(R.string.docklet_date), Icons.Rounded.DateRange,
            if (days == 0) "" else days.toString(), dates) { onDays(it.toIntOrNull() ?: 0) }
        HistoryMenu(if (project.isEmpty()) tr(R.string.docklet_directory) else project.trimEnd('/').substringAfterLast('/').ifBlank { "/" },
            Icons.Rounded.Folder, project, listOf("" to tr(R.string.docklet_all_directories)) + directories, onProject)
        HistoryMenu(if (tool.isEmpty()) tr(R.string.docklet_tool) else ToolVisuals.label(tool), Icons.Rounded.Layers,
            tool, listOf("" to tr(R.string.docklet_all_tools)) + tools, onTool)
    }
}

/** 长列表仅在右侧保留细小拖柄，拖动时显示日期，不占用整条列表的触摸区域。 */
@Composable
internal fun BoxScope.HistoryDateHandle(state: LazyListState, groups: List<HistoryGroup>, headers: Int) {
    if (groups.size < 20) return
    var dragging by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(0f) }
    val tint by animateColorAsState(MaterialTheme.colorScheme.primary.copy(alpha = if (dragging) .94f else .35f))
    val date = remember { DateTimeFormatter.ofPattern("yyyy · MM · dd") }
    BoxWithConstraints(Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(top = 4.dp, bottom = 88.dp)) {
        val track = with(LocalDensity.current) { (maxHeight - 48.dp).toPx().coerceAtLeast(1f) }
        val visible by remember(state, groups.size, headers) {
            derivedStateOf { ((state.firstVisibleItemIndex - headers).coerceAtLeast(0).toFloat() /
                (groups.size - state.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)).coerceIn(0f, 1f) }
        }
        Row(Modifier.offset { IntOffset(0, (track * if (dragging) fraction else visible).roundToInt()) },
            verticalAlignment = Alignment.CenterVertically) {
            if (dragging) {
                val row = groups[(fraction * groups.lastIndex).roundToInt()].main
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface) {
                    Text(Instant.ofEpochMilli(row.updatedMs).atZone(ZoneId.systemDefault()).format(date),
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
            Box(Modifier.size(32.dp, 48.dp).semantics { contentDescription = tr(R.string.docklet_drag_to_select_a_date) }
                .draggable(rememberDraggableState { delta ->
                    fraction = (fraction + delta / track).coerceIn(0f, 1f)
                    state.requestScrollToItem(if (fraction == 0f) 0 else headers + (fraction * groups.lastIndex).roundToInt())
                }, Orientation.Vertical, onDragStarted = { fraction = visible; dragging = true },
                    onDragStopped = { dragging = false }), contentAlignment = Alignment.CenterEnd) {
                Spacer(Modifier.padding(end = 3.dp).size(if (dragging) 7.dp else 4.dp, 34.dp).background(tint, CircleShape))
            }
        }
    }
}
