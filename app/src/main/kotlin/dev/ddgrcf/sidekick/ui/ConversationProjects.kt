// 2026-12-23 工程长按菜单、改名与展开动效。
// 2026-12-22 以持久对话标识管理会话工程，归属与工作目录无关。
package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.toFallbackActivity
import kotlinx.serialization.Serializable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import java.util.UUID

/** 每台电脑独立保存一组文件夹，改名不会改变关联键。 */
@Serializable
internal data class ConversationProject(
    val id: String, val name: String, val members: Set<String>, val tint: String = "默认",
    val automatic: Boolean = false, val anchor: String? = null,
    val icon: String = "folder",
)

/** 工具和标识种类分开编码，避免不同来源的同名标识合并。 */
private fun member(tool: String, id: String, temporary: Boolean = false) =
    "${tool.length}:$tool:${if (temporary) "s" else "c"}:$id"

/** 没有对话编号的运行实例先按 sid 整理。 */
internal fun SessionEntity.memberKey() = sessionMemberKey(tool, sid, convId)

internal fun sessionMemberKey(tool: String, sid: String, convId: String?) = convId?.takeIf { it.isNotBlank() && !it.startsWith("_pending_") }
    ?.let { member(tool, it) } ?: member(tool, sid, true)

/** 手动顺序与工程使用同一个临时标识。 */
internal fun SessionEntity.temporaryMemberKey() = member(tool, sid, true)

/** 历史和已恢复实例共用同一个成员键。 */
internal fun HistoryEntity.memberKey() = member(tool, convId)

/** 正式编号已有归属时优先尊重历史中的选择。 */
internal fun List<ConversationProject>.bindSessions(sessions: List<SessionEntity>): List<ConversationProject> {
    if (isEmpty()) return this
    val known = flatMap { it.members }.toMutableSet()
    val changes = mutableMapOf<String, String?>()
    for (s in sessions) {
        val old = member(s.tool, s.sid, true)
        val next = s.memberKey()
        if (old != next && old in known) changes[old] = next.takeIf { known.add(it) }
    }
    if (changes.isEmpty()) return this
    return map { p -> p.copy(anchor = changes[p.anchor] ?: p.anchor, members = p.members.mapNotNullTo(mutableSetOf()) { if (it in changes) changes[it] else it }) }
}

/** 一次完成改名、移出及跨工程移动，不改变其他对话。 */
internal fun List<ConversationProject>.putProject(project: ConversationProject): List<ConversationProject> {
    require(project.name.isNotBlank() && none { it.id != project.id && it.name.equals(project.name, true) })
    val old = find { it.id == project.id }
    val next = if (old != null && (old.name != project.name || old.tint != project.tint || old.icon != project.icon)) {
        project.copy(automatic = false)
    } else project
    val updated = map { if (it.id == project.id) next else it.copy(members = it.members - project.members) }
    return (if (old == null) updated + next else updated).retainProjects()
}

/** 拖出、管理面板和跨组移动共用相同的解散规则。 */
internal fun List<ConversationProject>.retainProjects() = filter { !it.automatic || it.members.size >= 2 }

/** 解除单条归属，未定制的小组会同时放回最后一个成员。 */
internal fun List<ConversationProject>.removeMember(key: String) =
    map { if (key in it.members) it.copy(members = it.members - key) else it }.retainProjects()

/** 以目标会话所在位置为工程落点，普通会话沿用原有排序。 */
internal data class ProjectBlock(val folder: ConversationProject?, val rows: List<SessionEntity>)

/** 将相邻独立会话合为一段，避免每帧重建列表或在合并后跳到顶部。 */
internal fun projectBlocks(rows: List<SessionEntity>, projects: List<ConversationProject>,
    owners: Map<String, ConversationProject>): List<ProjectBlock> {
    val grouped = rows.groupBy { owners[it.memberKey()]?.id }
    val blocks = mutableListOf<ProjectBlock>()
    val anchors = mutableMapOf<String, SessionEntity>()
    for (folder in projects) {
        val members = grouped[folder.id].orEmpty()
        if (members.isEmpty()) blocks.add(ProjectBlock(folder, emptyList()))
        else anchors[folder.id] = members.find { it.memberKey() == folder.anchor } ?: members.first()
    }
    var plain = mutableListOf<SessionEntity>()
    fun flush() {
        if (plain.isNotEmpty()) blocks.add(ProjectBlock(null, plain))
        plain = mutableListOf()
    }
    for (row in rows) {
        val folder = owners[row.memberKey()]
        if (folder == null) plain.add(row)
        else if (anchors[folder.id] == row) {
            flush()
            blocks.add(ProjectBlock(folder, grouped.getValue(folder.id)))
        }
    }
    flush()
    return blocks
}

/** 工程内外的会话和拖动预览共用同一列。 */
internal val ProjectTileShape = RoundedCornerShape(27)
internal val ProjectIconSlot = 34.dp
internal val ProjectInset = 18.dp
internal val ProjectGap = 13.dp
internal val ProjectCenter = ProjectInset + ProjectIconSlot / 2

/** 保存稳定标识，显示名称和图标资源可以独立调整。 */
internal enum class ProjectIcon(val key: String, private val labelId: Int, val image: ImageVector) {
    Folder("folder", R.string.docklet_folder, FolderIcon),
    Code("code", R.string.docklet_code, ProjectIcons.Code),
    Terminal("terminal", R.string.docklet_terminal, TerminalIcon),
    Database("database", R.string.docklet_database, ProjectIcons.Database),
    Server("server", R.string.docklet_server, ProjectIcons.Server),
    Phone("phone", R.string.docklet_phone, ProjectIcons.Phone),
    Desktop("desktop", R.string.docklet_computer, ProjectIcons.Desktop),
    Web("web", R.string.docklet_web, ProjectIcons.Web),
    Robot("robot", R.string.docklet_robot, ProjectIcons.Robot),
    Cloud("cloud", R.string.docklet_cloud, ProjectIcons.Cloud),
    Document("document", R.string.docklet_document, DocumentIcon),
    Bookmark("bookmark", R.string.docklet_bookmark, ProjectIcons.Bookmark),
    Star("star", R.string.docklet_star, ProjectIcons.Star),
    Tools("tools", R.string.docklet_tool, ProjectIcons.Tools),
    Science("science", R.string.docklet_lab, ProjectIcons.Science);

    val label: String get() = tr(labelId)
}

internal val ConversationProject?.symbol: ProjectIcon
    get() = ProjectIcon.entries.firstOrNull { it.key == this?.icon } ?: ProjectIcon.Folder

@Composable
private fun ProjectSymbol(project: ConversationProject) {
    Icon(project.symbol.image, null, Modifier.size(18.dp), tint = projectColor(project.tint))
}

@Composable
internal fun SessionProjectPicker(
    projects: List<ConversationProject>, selectedId: String?, creating: Boolean,
    select: (String?) -> Unit, create: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selected = projects.find { it.id == selectedId }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surfaceContainer)
            .clickable { open = true }.padding(horizontal = 12.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(selected.symbol.image, null, Modifier.size(20.dp), tint = projectColor(selected?.tint))
            Spacer(Modifier.width(10.dp))
            Text(tr(R.string.docklet_project_3), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.weight(1f))
            Text(if (creating) tr(R.string.docklet_new_project_2) else selected?.name ?: tr(R.string.docklet_no_project), Modifier.widthIn(max = 160.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.width(268.dp).heightIn(max = 320.dp), shape = RoundedCornerShape(16.dp)) {
            DropdownMenuItem(onClick = { open = false; create() },
                leadingIcon = { Icon(Icons.Rounded.Add, null, tint = colors.secondary) },
                text = { Text(tr(R.string.docklet_new_project_2), color = colors.secondary) })
            HorizontalDivider()
            for (folder in listOf(null) + projects) {
                DropdownMenuItem(onClick = { open = false; select(folder?.id) },
                    leadingIcon = { Icon(if (folder == null) Icons.Rounded.Close else folder.symbol.image,
                        null, tint = projectColor(folder?.tint)) },
                    text = { Text(folder?.name ?: tr(R.string.docklet_no_project), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = { if (!creating && folder == selected) Icon(Icons.Rounded.Check, tr(R.string.docklet_selected_2), tint = colors.secondary) })
            }
        }
    }
}

/** 工程标题只占一行，运行数量在折叠后仍可见。 */
@Composable
internal fun ProjectFolder(project: ConversationProject, rows: List<SessionEntity>, expanded: Boolean,
    activities: Map<String, SessionLiveActivity>, onOpen: () -> Unit, onMenu: () -> Unit,
    onLongPress: () -> Unit, motion: FolderMotion? = null) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val working = rows.count {
        it.live && (activities[it.sid] ?: it.toFallbackActivity()).state == SessionActivityState.WORKING
    }
    val counts = tr(R.string.docklet_current_sessions_conversations_total, rows.size, project.members.size)
    Row(Modifier.fillMaxWidth()
        .combinedClickable(onClick = onOpen, onLongClick = { SidekickHaptics.heavy(view); onLongPress() })
        .semantics { heading() }
        .padding(start = 14.dp, end = 6.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.ChevronRight,
            if (expanded) tr(R.string.docklet_collapse_project) else tr(R.string.docklet_open_project),
            Modifier.size(17.dp).graphicsLayer {
                rotationZ = 90f * (motion?.progress?.value ?: if (expanded) 1f else 0f)
            }, tint = colors.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        ProjectSymbol(project)
        Spacer(Modifier.width(8.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(project.name, Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(rows.size.toString(), Modifier.clearAndSetSemantics { contentDescription = counts },
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (working > 0) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(6.dp).background(SidekickThemeExtras.colors.runningDot, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(tr(R.string.docklet_running_5, working), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onMenu) {
            Icon(Icons.Rounded.MoreHoriz, tr(R.string.docklet_project_actions, project.name),
                Modifier.size(19.dp), tint = colors.onSurfaceVariant)
        }
    }
}

/** 工程只保留一个操作菜单。移动和选成员分别只处理当前选择。 */
internal sealed interface ProjectDialog {
    data class Actions(val id: String) : ProjectDialog
    data class Members(val id: String) : ProjectDialog
    data class Create(val include: String? = null) : ProjectDialog
    data class Move(val key: String) : ProjectDialog
}

@Composable
internal fun MoveToProject(
    projects: List<ConversationProject>, member: String, create: () -> Unit,
    save: (List<ConversationProject>) -> Unit, dismiss: () -> Unit,
) {
    fun apply(next: List<ConversationProject>) { save(next); dismiss() }
    AlertDialog(onDismissRequest = dismiss, modifier = Modifier.width(400.dp).padding(horizontal = 20.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false), title = { Text(tr(R.string.docklet_move_to_project)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
            item { SheetActionRow(Icons.Rounded.CreateNewFolder, tr(R.string.docklet_new_project_2), onClick = create) }
            if (projects.any { member in it.members }) item {
                SheetActionRow(Icons.Rounded.Close, tr(R.string.docklet_remove_from_project)) { apply(projects.removeMember(member)) }
            }
            items(projects, key = { it.id }) { p ->
                SheetActionRow(if (member in p.members) Icons.Rounded.Check else p.symbol.image,
                    p.name, subtitle = quantity(R.plurals.docklet_conversations, p.members.size)) {
                    apply(projects.putProject(p.copy(members = p.members + member)))
                }
            }
        }
    }, confirmButton = { TextButton(dismiss) { Text(tr(R.string.docklet_cancel)) } })
}

/** 只在新建时填写名称。保留筛选范围外的成员，点保存后才更新归属。 */
@Composable
internal fun CreateProjectRow(
    projects: List<ConversationProject>, include: String?,
    save: (List<ConversationProject>) -> Unit, dismiss: () -> Unit,
) {
    var name by remember(include) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val duplicate = projects.any { it.name.equals(name.trim(), true) }
    val valid = name.isNotBlank() && !duplicate
    fun create() {
        if (!valid) return
        val project = ConversationProject(UUID.randomUUID().toString(), name.trim(), setOfNotNull(include))
        save(projects.putProject(project))
    }
    androidx.activity.compose.BackHandler(onBack = dismiss)
    LaunchedEffect(focus) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(name, { name = it.take(36) }, Modifier.weight(1f).focusRequester(focus),
            singleLine = true, label = { Text(tr(R.string.docklet_project_name)) }, shape = RoundedCornerShape(14.dp),
            isError = duplicate, supportingText = if (duplicate) ({ Text(tr(R.string.docklet_a_project_with_this_name_already)) }) else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { create() }))
        TextButton(onClick = dismiss) { Text(tr(R.string.docklet_cancel)) }
        TextButton(enabled = valid, onClick = ::create) { Text(tr(R.string.docklet_create)) }
    }
}

@Composable
internal fun ProjectMembers(
    projects: List<ConversationProject>, prompt: ProjectDialog.Members, choices: Map<String, String>,
    save: (List<ConversationProject>) -> Unit, dismiss: () -> Unit,
) {
    val target = projects.find { it.id == prompt.id } ?: return
    var chosen by remember(prompt) { mutableStateOf(target.members) }
    var filter by remember(prompt) { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    val owner = remember(projects) { projects.flatMap { p -> p.members.map { it to p } }.toMap() }
    val filtered = remember(choices, filter, target) {
        choices.entries.filter { it.value.contains(filter.trim(), true) }
            .sortedByDescending { it.key in target.members }
    }
    AlertDialog(onDismissRequest = dismiss, modifier = Modifier.width(400.dp).padding(horizontal = 20.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false), title = {
        Text(tr(R.string.docklet_manage_conversations, target.name), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }, text = {
        Column(Modifier.fillMaxWidth()) {
            OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                placeholder = { Text(tr(R.string.docklet_find_sessions_or_history)) },
                leadingIcon = { Icon(ActionIcons.Search, null) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedLeadingIconColor = colors.primary,
                    unfocusedLeadingIconColor = if (filter.isBlank()) colors.onSurfaceVariant else colors.primary,
                ),
                shape = CircleShape,
            )
            Text(quantity(R.plurals.docklet_conversations_selected, chosen.size), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 210.dp)) {
                items(filtered, key = { it.key }) { (key, title) ->
                    val selected = key in chosen
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                        chosen = if (selected) chosen - key else chosen + key
                    }.padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            owner[key]?.takeIf { it.id != target.id }?.let {
                                Text(tr(R.string.docklet_from, it.name), style = MaterialTheme.typography.labelSmall, color = colors.secondary)
                            }
                        }
                    }
                }
                if (filtered.isEmpty()) item { Text(tr(R.string.docklet_no_matching_conversations_2), Modifier.padding(vertical = 18.dp), color = colors.onSurfaceVariant) }
            }
        }
    }, confirmButton = {
        TextButton(onClick = {
            save(projects.putProject(target.copy(members = chosen)))
            dismiss()
        }) { Text(tr(R.string.docklet_save)) }
    }, dismissButton = { TextButton(dismiss) { Text(tr(R.string.docklet_cancel)) } })
}

/** 与会话共用操作行，删除需单独确认。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectActions(project: ConversationProject, projects: List<ConversationProject>,
    manageMembers: () -> Unit, save: (List<ConversationProject>) -> Unit, dismiss: () -> Unit) {
    var action by remember(project.id) { mutableStateOf("") }
    var name by remember(project.id) { mutableStateOf(project.name) }
    val duplicate = projects.any { it.id != project.id && it.name.equals(name.trim(), true) }
    when (action) {
        "appearance" -> ProjectAppearance(project, dismiss) { save(projects.putProject(it)); dismiss() }
        "rename" -> ModalBottomSheet(onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surface,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.docklet_rename_project), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(enabled = name.isNotBlank() && !duplicate, onClick = {
                        save(projects.putProject(project.copy(name = name.trim())))
                        dismiss()
                    }) { Text(tr(R.string.docklet_save)) }
                }
                OutlinedTextField(name, { name = it.take(36) }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.docklet_project_name)) },
                    singleLine = true, shape = RoundedCornerShape(16.dp), isError = duplicate,
                    supportingText = { if (duplicate) Text(tr(R.string.docklet_a_project_with_this_name_already)) })
            }
        }
        "delete" -> AlertDialog(onDismissRequest = dismiss, title = { Text(tr(R.string.docklet_delete_4, project.name)) },
            text = { Text(tr(R.string.docklet_only_the_project_grouping_will_be)) },
            confirmButton = { TextButton({
                save(projects.filterNot { it.id == project.id })
                dismiss()
            }) { Text(tr(R.string.docklet_delete_project), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(dismiss) { Text(tr(R.string.docklet_cancel)) } })
        else -> ModalBottomSheet(onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surface,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(project.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(quantity(R.plurals.docklet_conversations, project.members.size), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                SheetActionRow(Icons.Rounded.Edit, tr(R.string.docklet_rename)) { action = "rename" }
                SheetActionRow(project.symbol.image, tr(R.string.docklet_icon_and_color), subtitle = "${project.symbol.label} · ${tintLabel(project.tint)}") { action = "appearance" }
                SheetActionRow(FolderIcon, tr(R.string.docklet_manage_conversations_2), onClick = manageMembers)
                SheetActionRow(Icons.Rounded.DeleteOutline, tr(R.string.docklet_delete_project), destructive = true) { action = "delete" }
            }
        }
    }
}

/** 只保存颜色名称，用于工程图标和拖动高亮。 */
private val palette = linkedMapOf(
    "默认" to (Color.Unspecified to Color.Unspecified),
    "海蓝" to (Color(0xFF4779C8) to Color(0xFF88B3FF)),
    "青绿" to (Color(0xFF168477) to Color(0xFF60CBB8)),
    "薄荷" to (Color(0xFF40894E) to Color(0xFF84D697)),
    "琥珀" to (Color(0xFFB67212) to Color(0xFFFFC26A)),
    "珊瑚" to (Color(0xFFCC5849) to Color(0xFFFF9989)),
    "玫瑰" to (Color(0xFFBF5087) to Color(0xFFF394C4)),
    "紫藤" to (Color(0xFF835BC5) to Color(0xFFBEA0F9)),
)

@Composable
internal fun projectColor(name: String?): Color {
    val pair = palette[name]
    return when {
        pair == null || name == "默认" -> MaterialTheme.colorScheme.secondary
        SidekickThemeExtras.colors.isDark -> pair.second
        else -> pair.first
    }
}

/** 先预览再保存，取消不更改归属或配色。 */
@Composable
private fun ProjectAppearance(project: ConversationProject, dismiss: () -> Unit, save: (ConversationProject) -> Unit) {
    var chosen by remember(project.id) { mutableStateOf(project.tint) }
    var symbol by remember(project.id) { mutableStateOf(project.symbol) }
    val preview = project.copy(icon = symbol.key, tint = chosen)
    val ink = projectColor(chosen)
    AlertDialog(onDismissRequest = dismiss, title = { Text(tr(R.string.docklet_icon_and_color)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ProjectSymbol(preview)
                Spacer(Modifier.width(10.dp))
                Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(tr(R.string.docklet_icon, symbol.label), style = MaterialTheme.typography.labelLarge)
                Column(Modifier.selectableGroup()) {
                    for (line in ProjectIcon.entries.chunked(5)) Row(Modifier.fillMaxWidth()) {
                        for (option in line) {
                            val active = option == symbol
                            Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (active) ink.copy(alpha = .12f) else Color.Transparent)
                                .selectable(active, role = Role.RadioButton, onClick = { symbol = option }),
                                contentAlignment = Alignment.Center) {
                                Icon(option.image, option.label, Modifier.size(24.dp),
                                    tint = if (active) ink else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Text(tr(R.string.docklet_color), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                Column(Modifier.selectableGroup()) {
                    for (line in palette.keys.chunked(4)) Row(Modifier.fillMaxWidth()) {
                        for (name in line) {
                            val selected = chosen == name
                            val swatch = projectColor(name)
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .selectable(selected, role = Role.RadioButton, onClick = { chosen = name }).padding(vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(36.dp).border(2.dp, if (selected) swatch else Color.Transparent, CircleShape)
                                    .padding(4.dp).background(swatch, CircleShape), contentAlignment = Alignment.Center) {
                                    if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(17.dp),
                                        tint = if (SidekickThemeExtras.colors.isDark) Color.Black else Color.White)
                                }
                                Text(tintLabel(name), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                TextButton(onClick = { symbol = ProjectIcon.Folder; chosen = "默认" }) { Text(tr(R.string.docklet_restore_default)) }
            }
        }
    }, confirmButton = { TextButton({ save(preview) }) { Text(tr(R.string.docklet_save)) } },
        dismissButton = { TextButton(dismiss) { Text(tr(R.string.docklet_cancel)) } })
}

/** 打开和关闭可中途反转，退出前保留列表中的成员。 */
@Stable
internal class FolderMotion(open: Boolean) {
    val progress = androidx.compose.animation.core.Animatable(if (open) 1f else 0f)

    /** 使用同一条曲线驱动箭头和列表的实际高度。 */
    suspend fun move(open: Boolean) {
        val end = if (open) 1f else 0f
        val duration = if (open) 385 else 330
        val distance = kotlin.math.abs(end - progress.value)
        progress.animateTo(end, androidx.compose.animation.core.tween(
            (duration * distance).toInt().coerceAtLeast(90), easing = ProjectEasing))
    }
}

/** 逐行显露内容，下方会话跟随实际占位移动，收起时反向回到封面。 */
internal fun Modifier.revealMember(motion: FolderMotion?, index: Int): Modifier {
    if (motion == null) return this
    val delay = index.coerceAtMost(4) * .045f
    return clipToBounds().layout { measurable, constraints ->
        val item = measurable.measure(constraints)
        val fraction = ((motion.progress.value - delay) / (1f - delay)).coerceIn(0f, 1f)
        val height = (item.height * fraction).roundToInt().coerceAtLeast(1)
        layout(item.width, height) {
            item.placeWithLayer(0, (height - item.height) / 2) {
                alpha = motionPart(fraction, .03f, .85f)
                translationY = -8.dp.toPx() * (1f - fraction)
            }
        }
    }
}

private fun tintLabel(name: String): String = when (name) {
    "默认" -> tr(R.string.docklet_default)
    "海蓝" -> tr(R.string.docklet_ocean_blue)
    "青绿" -> tr(R.string.docklet_teal)
    "薄荷" -> tr(R.string.docklet_mint)
    "琥珀" -> tr(R.string.docklet_amber)
    "珊瑚" -> tr(R.string.docklet_coral)
    "玫瑰" -> tr(R.string.docklet_rose)
    "紫藤" -> tr(R.string.docklet_wisteria)
    else -> name
}
