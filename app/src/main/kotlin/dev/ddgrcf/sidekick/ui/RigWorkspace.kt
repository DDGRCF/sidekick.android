package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.proto.v1.RigCall
import dev.ddgrcf.sidekick.proto.v1.RigLine
import dev.ddgrcf.sidekick.proto.v1.RigRequest
import dev.ddgrcf.sidekick.proto.v1.RigResponse
import dev.ddgrcf.sidekick.proto.v1.RigSkill
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class RigDraft {
    val field = mutableStateOf(TextFieldValue())
    val solo = mutableStateOf(false)
    val policy = mutableStateOf("review")
    val skill = mutableStateOf("")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RigWorkspace(
    bridge: String,
    workspaces: List<String>,
    request: suspend (String, RigRequest) -> RigResponse,
    onBack: () -> Unit,
    onOpen: (RigCall) -> Unit,
) {
    var selected by rememberSaveable(bridge) { mutableStateOf(workspaces.first()) }
    val entry = LocalRigTarget.current
    var locating by rememberSaveable(bridge, entry) { mutableStateOf(entry.isNotEmpty()) }
    var target by rememberSaveable(bridge, entry) { mutableStateOf("") }
    var expired by remember(bridge, entry) { mutableStateOf(false) }
    LaunchedEffect(bridge, entry) {
        if (locating) {
            try {
                val folder = request(bridge, RigRequest(action = "locate", task_key = entry)).task_cwd
                if (folder in workspaces) {
                    selected = folder
                    target = entry
                } else expired = true
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { expired = true }
            finally { locating = false }
        }
    }
    if (locating) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (expired) AlertDialog(onDismissRequest = { expired = false },
        text = { Text(tr(R.string.rig_task_expired)) },
        confirmButton = { TextButton(onClick = { expired = false }) { Text(tr(R.string.rig_close)) } })
    val cwd = workspaces.firstOrNull { it == selected } ?: workspaces.first()
    val drafts = remember(bridge) { mutableMapOf<String, RigDraft>() }
    val people = rememberRigIdentities(bridge)
    val host = people["Rig"]
    var editing by rememberSaveable(bridge) { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)
    editing?.let { tool ->
        RigIdentityEditor(people[tool], { editing = null }) { people.save(it); editing = null }
    }
    key(bridge, cwd) {
        val scope = rememberCoroutineScope()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var data by remember { mutableStateOf(RigResponse()) }
        var busy by remember { mutableStateOf(false) }
        var revision by remember { mutableIntStateOf(0) }
        var actionFailed by remember { mutableStateOf(false) }
        var stateFailed by remember { mutableStateOf(false) }
        val error = actionFailed || stateFailed
        var menu by remember { mutableStateOf(false) }
        var dialog by remember { mutableStateOf("") }
        var taskTarget by remember { mutableStateOf("") }
        var preview by remember { mutableStateOf<dev.ddgrcf.sidekick.proto.v1.RigPlan?>(null) }
        var taskRefresh by remember { mutableIntStateOf(0) }
        LaunchedEffect(bridge) {
            dev.ddgrcf.sidekick.service.RigSignals.refresh.collect { station ->
                if (station == bridge) taskRefresh++
            }
        }
        var promote by remember { mutableStateOf<RigCall?>(null) }
        val dismissedCandidates = remember { mutableStateListOf<String>() }
        var folderMenu by remember { mutableStateOf(false) }
        val input = drafts.getOrPut(cwd) { RigDraft() }
        var solo by input.solo
        var policy by input.policy
        var skill by input.skill
        // 只有空闲 state 提供目录。审批、记忆和运行中快照不覆盖上次拿到的列表。
        var skills by remember { mutableStateOf<List<RigSkill>?>(null) }
        var draft by input.field
        var sending by remember { mutableStateOf(false) }
        var interrupt by remember { mutableStateOf<RigCall?>(null) }
        var follow by remember { mutableStateOf(true) }
        var scrollRequest by remember { mutableIntStateOf(0) }
        var show by remember { mutableStateOf(false) }
        var suggestions by remember { mutableStateOf<List<String>?>(null) }
        var suggestFailed by remember { mutableStateOf(false) }
        val idle = data.phase == "idle"
        val list = rememberLazyListState()
        val focus = LocalFocusManager.current
        val clipboard = LocalClipboard.current
        val language = LocalConfiguration.current.locales[0].language
        val canSend = idle && !busy
        val missingSkill = idle && skill.isNotEmpty() && skills?.none { it.name == skill } == true
        val catalog = data.model_catalog
        val modelMissing = idle && catalog != null && catalog.models.none { it.id == data.model_id }
        val canSubmit = canSend && !modelMissing && !missingSkill && (skill.isEmpty() || skills != null)
        val running = data.tool_policy.isNotEmpty() && data.phase !in listOf("", "idle", "stopping")
        val canSteer = running && !busy && data.approval_id.isEmpty() && draft.text.toByteArray().size <= 4096
        var reviewing by remember(data.approval_id) { mutableStateOf(false) }
        var settled by remember(idle, data.turn_id) { mutableStateOf(false) }
        LaunchedEffect(idle, data.turn_id) {
            if (idle) {
                delay(1250)
                settled = true
            }
        }
        val hostPhase = when {
            error || data.notice.isNotEmpty() -> "still"
            data.phase == "working" && data.calls.none { it.turn_id == data.turn_id && it.status != "starting" } -> "dispatch"
            !idle -> data.phase
            data.lines.lastOrNull()?.role == "assistant" && (host.portrait != RIVE_BUNNY || !settled) -> "done"
            else -> "idle"
        }

        // 写入不重放。切换目录时整个作用域取消，旧轮次的快照不能覆盖写入结果。
        fun act(action: String, text: String = "", call: RigCall? = null, approval: String = "", inspect: Boolean = false, selectedModel: String = "") {
            if (busy) return
            revision++
            busy = true
            sending = action == "send" || action == "steer"
            show = false
            actionFailed = false
            stateFailed = false
            val req = RigRequest(cwd = cwd, action = action, text = text,
                turn_id = if (action == "send") UUID.randomUUID().toString() else call?.turn_id ?: data.turn_id,
                session_id = call?.session_id.orEmpty(), conversation_id = call?.conversation_id.orEmpty(),
                approval_id = approval,
                model_id = if (action == "send") data.model_id else selectedModel,
                skill = if (action == "send" && !solo && !inspect) skill else "",
                tool_policy = if (inspect) "read" else if (action == "send" && data.tool_policy.isNotEmpty()) policy else "",
                mode = if (solo && !inspect) "solo" else "auto")
            if (action == "send" && policy == "edit") policy = "review"
            scope.launch {
                try {
                    data = request(bridge, req)
                    if (action == "send" && skill == req.skill) skill = ""
                    if (action == "send" || action == "steer") {
                        scrollRequest++
                        if (!inspect && draft.text == text) { draft = TextFieldValue(); focus.clearFocus() }
                    }
                    if (action == "promote" && call != null) {
                        val independent = data.calls.single { it.turn_id == call.turn_id &&
                            it.session_id == call.session_id && it.conversation_id == call.conversation_id &&
                            it.status == "independent" }
                        onOpen(independent)
                    }
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) {
                    if (action == "state") stateFailed = true else actionFailed = true
                }
                finally { busy = false; sending = false }
            }
        }
        // 同一帧完成的发送也要重新获取技能列表，且不能被较早的 state 回包覆盖。
        LaunchedEffect(lifecycle, busy, revision, taskRefresh) {
            if (busy) return@LaunchedEffect
            val stamp = revision
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                do {
                    try {
                        val current = request(bridge, RigRequest(cwd = cwd, action = "state"))
                        if (busy || stamp != revision) break
                        // 成功读回快照只能确认连接恢复，不能确认上次发送或审批是否成功。
                        stateFailed = false
                        data = current
                        if (current.phase == "idle") skills = current.skills
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { if (stamp == revision) stateFailed = true; break }
                    if (data.phase == "idle") break
                    delay(1100)
                } while (!busy)
            }
        }
        LaunchedEffect(data, target) {
            if (target.isNotEmpty() && data.phase.isNotEmpty()) {
                if (data.current_key == target && data.approval_id.isNotEmpty()) {
                    reviewing = true
                } else {
                    taskTarget = target
                    dialog = "tasks"
                }
                target = ""
            }
        }
        LaunchedEffect(show, data.turn_id, data.phase, data.model_id, language) {
            suggestions = null
            suggestFailed = false
            if (!show || !idle || modelMissing) return@LaunchedEffect
            val turn = data.turn_id
            try {
                val response = request(bridge, RigRequest(cwd = cwd, action = "suggest", turn_id = turn, text = language, model_id = data.model_id))
                if (response.turn_id == turn && show && data.turn_id == turn) suggestions = response.suggestions
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { suggestFailed = true }
        }
        val rows = remember(data.lines, data.calls) { rigTranscript(data) }
        val displayItems = remember(rows) { groupRigTranscript(rows) }
        // 只有读者滚动才解除跟随。键盘、长回复和调用预览改变高度时，末尾标记仍对齐视口。
        LaunchedEffect(list) {
            snapshotFlow { Triple(list.isScrollInProgress, list.canScrollForward, list.layoutInfo.totalItemsCount) }
                .collect { (moving, more, count) ->
                    if (!more) follow = true
                    else if (moving) follow = false
                    else if (follow && count > 1) list.scrollToItem(count - 1)
                }
        }
        LaunchedEffect(scrollRequest) {
            if (scrollRequest > 0) {
                follow = true
                list.scrollToItem(displayItems.size)
            }
        }
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                        title = {
                            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.clickable(onClickLabel = tr(R.string.rig_edit)) { editing = "Rig" }) {
                                    RigPortrait(host, 36.dp, hostPhase)
                                }
                                Column(Modifier.padding(start = 9.dp)) {
                                    Row(
                                        Modifier.clickable(onClickLabel = tr(R.string.rig_edit)) { editing = "Rig" },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Text(host.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if ((!idle || busy) && !error && !sending) {
                                            RigPulseDot(MaterialTheme.colorScheme.primary, size = 6.dp)
                                            if (!busy && data.phase.isNotEmpty()) {
                                                AnimatedContent(
                                                    targetState = rigStatus(data.phase),
                                                    transitionSpec = {
                                                        fadeIn(tween(SidekickMotion.Control)) togetherWith fadeOut(tween(120))
                                                    },
                                                    label = "rigPhase",
                                                ) { label ->
                                                    Text(label, color = MaterialTheme.colorScheme.primary,
                                                        style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                    Box {
                                        val dirLabel = cwd.trimEnd('/').substringAfterLast('/').ifBlank { cwd }
                                        Row(
                                            Modifier.then(
                                                if (workspaces.size > 1) Modifier.clickable(enabled = !busy) { folderMenu = true }
                                                else Modifier
                                            ),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(dirLabel, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.labelSmall)
                                            if (workspaces.size > 1) {
                                                Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(15.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = folderMenu,
                                            onDismissRequest = { folderMenu = false },
                                            shape = RoundedCornerShape(16.dp),
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
                                            modifier = Modifier.widthIn(min = 216.dp, max = 280.dp),
                                        ) {
                                            RigWorkspaceMenuItems(
                                                workspaces = workspaces,
                                                current = cwd,
                                                enabled = !busy,
                                                onSelect = { path ->
                                                    folderMenu = false
                                                    if (path != cwd) selected = path
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        navigationIcon = { IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.rig_back))
                        } },
                        actions = {
                            if (data.tasks_supported) {
                                IconButton(onClick = { taskTarget = ""; dialog = "tasks" }) {
                                    Icon(Icons.AutoMirrored.Rounded.EventNote, tr(R.string.rig_tasks))
                                }
                            }
                            IconButton(onClick = { dialog = "memory" }) { Icon(Icons.Rounded.Psychology, tr(R.string.rig_memory)) }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, tr(R.string.rig_actions)) }
                                DropdownMenu(
                                    expanded = menu,
                                    onDismissRequest = { menu = false },
                                    shape = RoundedCornerShape(16.dp),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
                                    modifier = Modifier.widthIn(min = 216.dp, max = 280.dp),
                                ) {
                                    val menuColors = MenuDefaults.itemColors(
                                        leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (catalog != null) DropdownMenuItem(
                                        colors = menuColors,
                                        leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(20.dp)) },
                                        text = {
                                            Column {
                                                Text(tr(R.string.rig_models), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                catalog.models.firstOrNull { it.id == data.model_id }?.let { selected ->
                                                    Text(selected.name, style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        },
                                        enabled = canSend,
                                        onClick = { menu = false; dialog = "models"; taskRefresh++ },
                                    )
                                    DropdownMenuItem(
                                        colors = menuColors,
                                        leadingIcon = { Icon(Icons.Rounded.Face, null, Modifier.size(20.dp)) },
                                        text = { Text(tr(R.string.rig_edit)) },
                                        onClick = { menu = false; editing = "Rig" },
                                    )
                                    DropdownMenuItem(
                                        colors = menuColors,
                                        leadingIcon = { Icon(Icons.Rounded.AddComment, null, Modifier.size(20.dp)) },
                                        text = { Text(tr(R.string.rig_new)) },
                                        enabled = canSend,
                                        onClick = { menu = false; dialog = "clear" },
                                    )
                                    if (workspaces.isNotEmpty()) {
                                        HorizontalDivider(
                                            Modifier.padding(vertical = 4.dp),
                                            thickness = 0.5.dp,
                                            color = SidekickThemeExtras.colors.hairline,
                                        )
                                        Text(
                                            tr(R.string.docklet_workspace),
                                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        RigWorkspaceMenuItems(
                                            workspaces = workspaces,
                                            current = cwd,
                                            enabled = !busy,
                                            onSelect = { path ->
                                                menu = false
                                                if (path != cwd) selected = path
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                    HairlineDivider()
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 12.dp)) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(Modifier.fillMaxSize().testTag("rig_transcript"), state = list,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (rows.isEmpty() && data.phase.isEmpty() && !error) item("loading") {
                            Box(Modifier.fillParentMaxHeight(0.75f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            }
                        } else if (rows.isEmpty() && data.phase.isNotEmpty()) item("welcome") {
                            RigWelcome(
                                host = host,
                                tools = data.tools,
                                people = people,
                                showSuggestButton = canSend && !show && !running,
                                onSuggest = { show = true },
                            ) { editing = it }
                        }
                        items(displayItems, key = { it.key }) { item ->
                            if (item is RigDisplayItem.ToolGroup) {
                                RigToolGroup(item)
                                return@items
                            }
                            val entry = item as RigDisplayItem.Entry
                            val row = entry.row
                            val line = row.line
                            if (line.role == "memory_candidate") {
                                if (line.text in dismissedCandidates) return@items
                                Surface(
                                    Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.Psychology, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                            Text(tr(R.string.rig_candidate), style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary)
                                            Text(line.text, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        FilledTonalButton(
                                            enabled = canSend,
                                            onClick = { act("remember", line.text) },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.heightIn(min = 34.dp),
                                        ) {
                                            Text(tr(R.string.rig_save), style = MaterialTheme.typography.labelMedium)
                                        }
                                        IconButton(
                                            onClick = { dismissedCandidates.add(line.text) },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(Icons.Rounded.Close, tr(R.string.rig_dismiss),
                                                Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                                return@items
                            }
                            when (line.role) {
                                "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    val colors = SidekickThemeExtras.colors
                                    Surface(Modifier.padding(start = 40.dp).widthIn(max = 310.dp), shape = RoundedCornerShape(20.dp),
                                        color = colors.userBubble, border = BorderStroke(.5.dp, colors.userBubbleBorder)) {
                                        SelectionContainer {
                                            Text(line.text, Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                                                color = colors.onUserBubble, style = MaterialTheme.typography.bodyLarge)
                                        }
                                    }
                                }
                                "assistant" -> {
                                    if (!entry.hideAssistantHeader) {
                                        Row(Modifier.clickable { editing = "Rig" }.padding(bottom = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            RigPortrait(host, 24.dp)
                                            Text(host.name, Modifier.padding(start = 7.dp), style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                    MarkdownContent(
                                        md = line.text, textColor = MaterialTheme.colorScheme.onSurface,
                                        onCopyCode = { code ->
                                            scope.launch {
                                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(tr(R.string.docklet_code), code)))
                                            }
                                        },
                                        cacheDocument = false,
                                    )
                                }
                                "tool", "tool_error" -> RigToolTrace(line.text, line.role == "tool_error")
                                "transfer" -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(Icons.Rounded.NorthEast, null, Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(line.text.substringBefore(" · ") + " · " + tr(R.string.rig_independent),
                                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (row.calls.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                RigCalls(row.calls, people, { editing = it }, !busy, onOpen, { promote = it }, { interrupt = it })
                            }
                        }
                        if (displayItems.isNotEmpty()) item("tail") { Spacer(Modifier.height(1.dp)) }
                    }
                    androidx.compose.animation.AnimatedVisibility(visible = !follow && displayItems.isNotEmpty(),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)) {
                        ScrollToBottomButton(onClick = {
                            scope.launch { list.animateScrollToItem(displayItems.size) }
                        }, hasLiveActivity = !idle)
                    }
                }
                val extras = SidekickThemeExtras.colors
                if (modelMissing && catalog != null && !error) {
                    Surface(
                        onClick = { dialog = "models"; taskRefresh++ },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.5.dp, extras.hairline),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Tune, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                tr(if (catalog.models.isEmpty() && catalog.unavailable_model_ids.isEmpty()) R.string.rig_models_import else R.string.rig_models),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                } else if (missingSkill) {
                    Surface(
                        Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.error)
                            Text(tr(R.string.rig_skill_missing), color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else if (!error && data.notice == "stopped") {
                    Surface(
                        Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.5.dp, extras.hairline),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Info, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(tr(R.string.rig_turn_stopped), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else if (error || data.notice.isNotEmpty()) Surface(
                    Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.error)
                        Text(tr(when {
                            error -> R.string.rig_error
                            data.notice == "task_save_failed" -> R.string.rig_task_storage_error
                            data.notice == "skill_unavailable" -> R.string.rig_task_skill_error
                            data.notice == "model_config" -> R.string.rig_model_config
                            data.notice == "model_auth" -> R.string.rig_model_auth
                            data.notice == "model_timeout" -> R.string.rig_model_timeout
                            data.notice == "model_rate_limit" -> R.string.rig_model_rate_limit
                            data.notice == "model_request" -> R.string.rig_model_request
                            data.notice == "model_unavailable" -> R.string.rig_model_unavailable
                            data.notice == "model_network" -> R.string.rig_model_network
                            data.notice == "model_refused" -> R.string.rig_model_refused
                            data.notice == "inference_failed" -> R.string.rig_model_invalid
                            else -> R.string.rig_model
                        }), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { act("state") }) { Text(tr(R.string.rig_retry)) }
                    }
                }
                if (running) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RigPulseDot(MaterialTheme.colorScheme.primary, size = 7.dp)
                        AnimatedContent(
                            targetState = data.active_tool,
                            transitionSpec = {
                                fadeIn(tween(SidekickMotion.Control)) togetherWith fadeOut(tween(120))
                            },
                            label = "rigActiveTool",
                            modifier = Modifier.weight(1f),
                        ) { tool ->
                            if (tool.isNotEmpty()) {
                                RigToolTrace(tool, false)
                            } else {
                                Text(rigStatus(data.phase), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                        if (data.approval_id.isNotEmpty()) {
                            FilledTonalButton(
                                enabled = !busy,
                                onClick = { reviewing = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 34.dp),
                            ) { Text(tr(R.string.rig_review_step), style = MaterialTheme.typography.labelMedium) }
                        }
                        Surface(
                            onClick = { act("stop") },
                            enabled = !busy,
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
                        ) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.Stop, null, Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.error)
                                Text(tr(R.string.rig_stop_turn), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                RigComposer(draft, canSubmit || canSteer, sending, solo, show, suggestions, suggestFailed, data.tools, people,
                    policy = if (data.tool_policy.isNotEmpty()) policy else "", onPolicy = { policy = it }, running = running,
                    skills = skills.orEmpty(), skill = skill, onSkill = { skill = it; if (missingSkill) actionFailed = false },
                    onEdit = { if (it.text != draft.text) show = false; draft = it }, onToggle = { show = !show }, onMode = { solo = !solo; skill = ""; if (missingSkill) actionFailed = false },
                    onSend = { message ->
                        if ((canSubmit || canSteer) && message.isNotBlank()) {
                            val plan = if (idle && !solo && data.tasks_supported && draft.text == message) {
                                rigPlanDraft(message, skill, java.time.ZonedDateTime.now()).takeIf { it.goal != message }
                            } else null
                            if (plan != null) {
                                preview = plan
                                taskTarget = ""
                                dialog = "tasks"
                                focus.clearFocus()
                            } else act(if (idle) "send" else "steer", message)
                        }
                    })
            }
        }
        if (reviewing && data.approval_id.isNotEmpty()) {
            val proposal = data
            val extras = SidekickThemeExtras.colors
            AlertDialog(onDismissRequest = { reviewing = false },
                title = { RigToolTrace(proposal.active_tool, false) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(tr(R.string.rig_approval_hint), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = extras.codeBg,
                            border = BorderStroke(0.5.dp, extras.codeBorder),
                        ) {
                            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)) {
                                SelectionContainer {
                                    Text(
                                        proposal.approval_preview,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                            lineHeight = 18.sp,
                                        ),
                                        color = extras.codeText,
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    FilledTonalButton(enabled = !busy, onClick = {
                        reviewing = false
                        act("approve", approval = proposal.approval_id)
                    }) { Text(tr(R.string.rig_accept_once)) }
                },
                dismissButton = {
                    TextButton(enabled = !busy, onClick = {
                        reviewing = false
                        act("reject", approval = proposal.approval_id)
                    }) { Text(tr(R.string.rig_reject_once), color = MaterialTheme.colorScheme.error) }
                })
        }
        if (dialog == "models" && canSend && catalog != null) {
            RigModels(catalog, data.model_id, onRefresh = { taskRefresh++ }, onDismiss = { dialog = "" }) { action, model ->
                dialog = ""
                act(action, selectedModel = model)
            }
        }
        if (dialog == "tasks") {
            RigTasks(cwd, draft.text, skill, taskTarget, data.phase, taskRefresh,
                preview = preview, request = { req -> request(bridge, req) },
                dismiss = { dialog = ""; preview = null },
                onSendNow = {
                    dialog = ""
                    preview = null
                    if (canSubmit) act("send", draft.text)
                },
                onInspect = { task ->
                    if (canSend && data.tool_policy.isNotEmpty()) {
                        dialog = ""
                        preview = null
                        val message = tr(R.string.rig_inspect_prompt) + "\n" + task.goal.take(720) +
                            "\n" + task.steps.joinToString("\n").take(960)
                        act("send", message, inspect = true)
                    }
                },
                onCreated = { original ->
                    preview = null
                    if (draft.text == original) { draft = TextFieldValue(); skill = ""; focus.clearFocus() }
                    policy = "review"
                })
        }
        if (dialog == "memory") RigMemory(data.memories, canSend, { dialog = "" }) { action, fact -> act(action, fact) }
        interrupt?.let { target ->
            AlertDialog(onDismissRequest = { interrupt = null },
                text = { Text(tr(R.string.rig_interrupt_confirm)) },
                dismissButton = { TextButton(onClick = { interrupt = null }) { Text(tr(R.string.rig_cancel)) } },
                confirmButton = { TextButton(enabled = !busy, onClick = {
                    interrupt = null
                    act("interrupt", call = target)
                }) { Text(tr(R.string.rig_interrupt), color = MaterialTheme.colorScheme.error) } })
        }
        if (dialog == "clear" || promote != null) {
            val call = promote
            AlertDialog(onDismissRequest = { promote = null; dialog = "" },
                text = { Text(tr(if (call == null) R.string.rig_clear else R.string.rig_confirm)) },
                dismissButton = { TextButton(onClick = { promote = null; dialog = "" }) { Text(tr(R.string.rig_cancel)) } },
                confirmButton = { TextButton(enabled = !busy, onClick = {
                    dialog = ""; promote = null
                    if (call == null) act("clear") else act("promote", call = call)
                }) { Text(tr(if (call == null) R.string.rig_new else R.string.rig_promote)) } })
        }
    }
}

internal data class RigTranscriptRow(val key: String, val line: RigLine, val calls: List<RigCall>)

private sealed interface RigDisplayItem {
    val key: String
    data class Entry(val row: RigTranscriptRow, val hideAssistantHeader: Boolean) : RigDisplayItem {
        override val key: String get() = row.key
    }
    data class ToolGroup(override val key: String, val steps: List<RigLine>) : RigDisplayItem
}

private fun groupRigTranscript(rows: List<RigTranscriptRow>): List<RigDisplayItem> {
    val out = mutableListOf<RigDisplayItem>()
    var i = 0
    while (i < rows.size) {
        val current = rows[i]
        val isTool = current.line.role == "tool" || current.line.role == "tool_error"
        if (isTool) {
            var end = i + 1
            while (end < rows.size && (rows[end].line.role == "tool" || rows[end].line.role == "tool_error")) {
                end++
            }
            if (end - i >= 2) {
                out.add(RigDisplayItem.ToolGroup("${current.key}:group", rows.subList(i, end).map { it.line }))
                i = end
                continue
            }
        }
        val prevRole = rows.getOrNull(i - 1)?.line?.role
        out.add(RigDisplayItem.Entry(current, hideAssistantHeader = current.line.role == "assistant" && prevRole == "assistant"))
        i++
    }
    return out
}

internal fun rigTranscript(snapshot: RigResponse): List<RigTranscriptRow> {
    val calls = snapshot.calls.groupBy { it.turn_id }.toMutableMap()
    val counts = mutableMapOf<String, Int>()
    return snapshot.lines.map { line ->
        val prefix = "${line.turn_id}:${line.role}"
        val index = counts.getOrDefault(prefix, 0)
        counts[prefix] = index + 1
        val attached = if (line.role == "assistant") calls.remove(line.turn_id).orEmpty() else emptyList()
        RigTranscriptRow("$prefix:$index", line, attached)
    }
}

internal fun rigStatus(value: String) = tr(when (value) {
    "approval" -> R.string.rig_approval
    "question" -> R.string.rig_question
    "working" -> R.string.rig_working
    "starting" -> R.string.rig_starting
    "independent" -> R.string.rig_independent
    "done" -> R.string.rig_done
    "failed" -> R.string.rig_failed
    "closed" -> R.string.rig_closed
    "timeout" -> R.string.rig_timeout
    "stopped" -> R.string.rig_stopped
    "finished" -> R.string.rig_finished
    "summarizing" -> R.string.rig_summarizing
    else -> R.string.rig_thinking
})

@Composable
private fun RigWorkspaceMenuItems(
    workspaces: List<String>,
    current: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    workspaces.forEach { path ->
        val active = path == current
        val trimmed = path.trimEnd('/')
        val leaf = trimmed.substringAfterLast('/').ifBlank { path }
        val showSub = trimmed.indexOf('/', startIndex = if (trimmed.startsWith("/")) 1 else 0) >= 0 && leaf != path
        DropdownMenuItem(
            enabled = enabled,
            leadingIcon = {
                Icon(
                    if (active) Icons.Rounded.Folder else Icons.Rounded.FolderOpen,
                    null,
                    Modifier.size(19.dp),
                    tint = if (active) palette.primary else palette.onSurfaceVariant,
                )
            },
            text = {
                if (showSub) {
                    Column {
                        Text(
                            leaf,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (active) palette.primary else palette.onSurface,
                        )
                        Text(
                            path,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        path,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (active) palette.primary else palette.onSurface,
                    )
                }
            },
            trailingIcon = if (active) {
                { Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), tint = palette.primary) }
            } else null,
            onClick = { onSelect(path) },
        )
    }
}

@Composable
private fun RigPulseDot(color: Color, size: androidx.compose.ui.unit.Dp = 6.dp) {
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    val alpha = if (animated) {
        val transition = rememberInfiniteTransition(label = "rigPulse")
        val value by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
            label = "rigPulseAlpha",
        )
        value
    } else 1f
    Box(Modifier.size(size).alpha(alpha).background(color, CircleShape))
}

private fun rigToolMeta(tool: String) = when (tool) {
    "list_agents" -> R.string.rig_tool_list_agents to Icons.Rounded.Groups
    "recall_memory" -> R.string.rig_tool_recall_memory to Icons.Rounded.Psychology
    "reflect_memory" -> R.string.rig_tool_reflect_memory to Icons.Rounded.AutoAwesome
    "read_conversation" -> R.string.rig_tool_read_conversation to Icons.Rounded.Forum
    "read_message" -> R.string.rig_tool_read_message to Icons.Rounded.Description
    "list_artifacts" -> R.string.rig_tool_list_artifacts to Icons.Rounded.FolderOpen
    "read_artifact" -> R.string.rig_tool_read_artifact to Icons.Rounded.Description
    "list_dir" -> R.string.rig_tool_list_dir to Icons.Rounded.FolderOpen
    "find" -> R.string.rig_tool_find to Icons.Rounded.Search
    "grep" -> R.string.rig_tool_grep to Icons.Rounded.Search
    "read" -> R.string.rig_tool_read to Icons.Rounded.Description
    "write" -> R.string.rig_tool_write to Icons.Rounded.EditNote
    "edit" -> R.string.rig_tool_edit to Icons.Rounded.EditNote
    "git_diff" -> R.string.rig_tool_git_diff to Icons.AutoMirrored.Rounded.CompareArrows
    "git_status" -> R.string.rig_tool_git_status to Icons.AutoMirrored.Rounded.CompareArrows
    "shell" -> R.string.rig_tool_shell to Icons.Rounded.Terminal
    "list_skills" -> R.string.rig_tool_list_skills to Icons.Rounded.Extension
    "read_skill" -> R.string.rig_tool_read_skill to Icons.Rounded.Extension
    "parallel" -> R.string.rig_tool_parallel to Icons.Rounded.Layers
    "send_agent" -> R.string.rig_tool_send_agent to Icons.Rounded.Forum
    "mcp_list" -> R.string.rig_tool_mcp_list to Icons.Rounded.Extension
    "mcp_call" -> R.string.rig_tool_mcp_call to Icons.Rounded.Extension
    else -> R.string.rig_tool_other to Icons.Rounded.Build
}

@Composable
private fun RigToolGroup(group: RigDisplayItem.ToolGroup) {
    val collapsible = group.steps.size >= 3
    var expanded by rememberSaveable(group.key) { mutableStateOf(true) }
    val palette = MaterialTheme.colorScheme
    val colors = SidekickThemeExtras.colors
    val summary = remember(group.steps) {
        group.steps.map { rigToolMeta(it.text).first }.distinct()
    }.joinToString(", ") { tr(it) }
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceContainerLow.copy(alpha = 0.65f),
        border = BorderStroke(0.5.dp, colors.hairline),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth()
                    .then(if (collapsible) Modifier.clickable { expanded = !expanded } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(Icons.Rounded.Layers, null, Modifier.size(15.dp), tint = palette.primary)
                Text(
                    quantity(R.plurals.rig_tool_steps, group.steps.size),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = palette.onSurfaceVariant,
                )
                if (!expanded) {
                    Text(
                        "· $summary",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (collapsible) {
                    if (expanded) {
                        Text(tr(R.string.docklet_collapse), style = MaterialTheme.typography.labelSmall,
                            color = palette.onSurfaceVariant)
                    }
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        null,
                        Modifier.size(16.dp),
                        tint = palette.onSurfaceVariant,
                    )
                }
            }
            AnimatedVisibility(expanded) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 12.dp, bottom = 10.dp)
                        .drawBehind {
                            val x = 0.5.dp.toPx()
                            drawLine(
                                color = colors.hairline,
                                start = Offset(x, 2.dp.toPx()),
                                end = Offset(x, size.height - 2.dp.toPx()),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                        .padding(start = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    group.steps.forEach { step ->
                        RigToolTrace(step.text, step.role == "tool_error")
                    }
                }
            }
        }
    }
}

@Composable
private fun RigToolTrace(tool: String, unavailable: Boolean) {
    val (label, symbol) = rigToolMeta(tool)
    val tint = if (unavailable) SidekickThemeExtras.colors.warning else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(if (unavailable) Icons.Rounded.ErrorOutline else symbol,
            null, Modifier.size(16.dp), tint = tint)
        Text(tr(label), style = MaterialTheme.typography.bodySmall, color = tint,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (unavailable) Text(tr(R.string.rig_tool_unavailable), style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
private fun RigCalls(calls: List<RigCall>, people: RigIdentities, edit: (String) -> Unit,
                     enabled: Boolean, open: (RigCall) -> Unit,
                     promote: (RigCall) -> Unit, interrupt: (RigCall) -> Unit) {
    var expanded by rememberSaveable(calls.first().turn_id) { mutableStateOf(true) }
    val palette = MaterialTheme.colorScheme
    val colors = SidekickThemeExtras.colors
    val doneCount = calls.count { it.status == "done" }
    val progress by animateFloatAsState(
        targetValue = doneCount.toFloat() / calls.size.coerceAtLeast(1),
        animationSpec = tween(SidekickMotion.Control),
        label = "rigCallProgress",
    )
    val members = remember(calls) { calls.map { it.tool }.distinct().take(3) }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = palette.surface, border = BorderStroke(1.dp, colors.hairline)) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 50.dp)
                .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width((20 + (members.size - 1).coerceAtLeast(0) * 13).dp).height(22.dp),
                    contentAlignment = Alignment.CenterStart) {
                    members.forEachIndexed { idx, tool ->
                        Surface(
                            Modifier.offset(x = (idx * 13).dp).size(22.dp),
                            shape = CircleShape,
                            color = palette.surface,
                            border = BorderStroke(1.5.dp, palette.surface),
                        ) {
                            RigPortrait(people[tool], 19.dp)
                        }
                    }
                }
                Text(tr(R.string.rig_agent), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text(tr(R.string.rig_progress, doneCount, calls.size),
                    color = palette.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null,
                    Modifier.size(18.dp), tint = palette.onSurfaceVariant)
            }
            if (calls.size > 1 || doneCount > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = if (doneCount == calls.size) colors.runningDot else palette.primary,
                    trackColor = colors.hairline.copy(alpha = 0.6f),
                    drawStopIndicator = {},
                )
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(horizontal = 14.dp)) {
                    calls.forEachIndexed { idx, call ->
                        if (idx > 0 || (calls.size == 1 && doneCount == 0)) {
                            HorizontalDivider(color = colors.hairline, thickness = .5.dp)
                        }
                        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Top) {
                            val person = people[call.tool]
                            Box(Modifier.size(44.dp).clickable(onClickLabel = tr(R.string.rig_edit)) { edit(call.tool) }) {
                                RigPortrait(person, 34.dp, call.status)
                            }
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(person.label, Modifier.weight(1f).clickable { edit(call.tool) },
                                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    RigCallStatus(call.status)
                                }
                                Text(call.instruction, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
                                if (call.preview.isNotBlank()) Surface(
                                    Modifier.fillMaxWidth().padding(top = 6.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.surfaceContainerLow,
                                ) {
                                    Text(call.preview, Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant,
                                        maxLines = 5, overflow = TextOverflow.Ellipsis)
                                }
                                if (call.session_id.isNotBlank() && call.conversation_id.isNotBlank() && call.status != "closed") {
                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { open(call) }, contentPadding = PaddingValues(end = 12.dp)) {
                                            Text(tr(R.string.rig_open), style = MaterialTheme.typography.labelLarge)
                                            Icon(Icons.Rounded.NorthEast, null, Modifier.padding(start = 3.dp).size(14.dp))
                                        }
                                        if (call.status != "independent") {
                                            TextButton(enabled = enabled, onClick = { promote(call) }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                                                Text(tr(R.string.rig_promote), style = MaterialTheme.typography.labelLarge)
                                            }
                                            if (call.status in listOf("starting", "working", "approval", "question")) {
                                                IconButton(enabled = enabled, onClick = { interrupt(call) }) {
                                                    Icon(Icons.Rounded.StopCircle, tr(R.string.rig_interrupt),
                                                        Modifier.size(19.dp), tint = palette.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                } else Spacer(Modifier.height(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigCallStatus(status: String) {
    val palette = MaterialTheme.colorScheme
    val colors = SidekickThemeExtras.colors
    val tint = when (status) {
        "done" -> colors.runningDot
        "approval", "question" -> colors.warning
        "failed", "timeout" -> palette.error
        "starting", "working", "independent" -> palette.primary
        else -> palette.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(50), color = tint.copy(alpha = .10f), contentColor = tint) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(5.dp).background(tint, CircleShape))
            Text(rigStatus(status), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RigMemory(memories: List<String>, enabled: Boolean, dismiss: () -> Unit, edit: (String, String) -> Unit) {
    var fact by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val trimmed = fact.trim()
    val query = search.trim()
    val visible = if (query.isEmpty()) memories else memories.filter { it.contains(query, ignoreCase = true) }
    val palette = MaterialTheme.colorScheme
    val extras = SidekickThemeExtras.colors
    val capacity = 64
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.rig_memory), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Text(
                    "${memories.size} / $capacity",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = palette.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                progress = { (memories.size.toFloat() / capacity).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(50)),
                color = palette.primary,
                trackColor = extras.hairline,
                drawStopIndicator = {},
            )
            Text(tr(R.string.rig_memory_note), style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant)
            Surface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(0.5.dp, extras.hairline),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextField(
                        value = fact,
                        onValueChange = { if (it.toByteArray().size <= 768) fact = it },
                        modifier = Modifier.weight(1f),
                        maxLines = 3,
                        placeholder = { Text(tr(R.string.rig_fact)) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    FilledTonalButton(
                        enabled = enabled && trimmed.isNotEmpty(),
                        onClick = { edit("remember", trimmed); fact = "" },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 38.dp),
                    ) { Text(tr(R.string.rig_save)) }
                }
            }
            if (memories.size > 4 || query.isNotEmpty()) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (search.isNotEmpty()) IconButton(onClick = { search = "" }) {
                            Icon(Icons.Rounded.Close, tr(R.string.rig_skill_reset))
                        }
                    },
                    placeholder = { Text(tr(R.string.rig_memory_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (visible.isEmpty()) {
                Text(
                    tr(if (memories.isEmpty()) R.string.rig_memory_empty else R.string.rig_memory_no_match),
                    Modifier.padding(vertical = 20.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant,
                )
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    itemsIndexed(visible) { idx, value ->
                        if (idx > 0) HorizontalDivider(color = extras.hairline, thickness = 0.5.dp)
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(enabled = enabled, onClick = { edit("forget", value) }) {
                                Icon(Icons.Rounded.DeleteOutline, tr(R.string.rig_forget),
                                    Modifier.size(20.dp), tint = palette.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun RigComposer(
    draft: TextFieldValue, enabled: Boolean, sending: Boolean, solo: Boolean, show: Boolean, suggestions: List<String>?,
    failed: Boolean, tools: List<String>, people: RigIdentities, onEdit: (TextFieldValue) -> Unit, onToggle: () -> Unit,
    policy: String, onPolicy: (String) -> Unit, running: Boolean,
    skills: List<RigSkill>, skill: String, onSkill: (String) -> Unit,
    onMode: () -> Unit, onSend: (String) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val expanded = focused || draft.text.isNotEmpty() || skill.isNotEmpty()
    var picking by remember(running, solo) { mutableStateOf(false) }
    if (picking && !running && !solo && skills.isNotEmpty()) {
        RigSkillPicker(skills, skill, onDismiss = { picking = false }) {
            onSkill(it)
            picking = false
        }
    }
    val palette = MaterialTheme.colorScheme
    val border by animateColorAsState(
        if (focused) palette.secondary.copy(alpha = .55f) else SidekickThemeExtras.colors.hairline,
        tween(SidekickMotion.Control), label = "rigFocus",
    )
    val send: @Composable () -> Unit = {
        if (sending) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(19.dp).semantics { contentDescription = tr(R.string.rig_sending) }, strokeWidth = 2.dp)
            }
        } else ComposerTrailingControls(isRunning = false, hasPayload = enabled && draft.text.isNotBlank(),
            onSend = { onSend(draft.text) }, onInterrupt = {})
    }
    val toggle: @Composable () -> Unit = {
        IconButton(enabled = !running && (enabled || show), onClick = onToggle) {
            Icon(if (show) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.Bolt,
                tr(if (show) R.string.docklet_hide_quick_questions else R.string.rig_suggest),
                Modifier.size(23.dp), tint = palette.secondary)
        }
    }
    val mention = if (solo || show || draft.composition != null) null else rigMention(draft.text, draft.selection.end, tools) { people[it].name }
    if (mention != null) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            mention.tools.forEach { tool ->
                SuggestionChip(onClick = {
                    val text = draft.text.replaceRange(mention.start, draft.selection.end, "@$tool ")
                    onEdit(TextFieldValue(text, TextRange(mention.start + tool.length + 2)))
                }, icon = { RigPortrait(people[tool], 22.dp) }, label = { Text(people[tool].label) })
            }
        }
    } else if (show) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                failed -> Text(tr(R.string.rig_error), style = MaterialTheme.typography.bodyMedium, color = palette.error)
                suggestions == null -> CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                suggestions.isEmpty() -> Text(tr(R.string.rig_empty), color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                else -> suggestions.forEach { question ->
                    Box(Modifier.clickable(enabled = enabled) { onSend(question) }.heightIn(min = 48.dp),
                        contentAlignment = Alignment.Center) {
                        Row(Modifier.border(1.dp, SidekickThemeExtras.colors.hairline, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Lightbulb, null, Modifier.size(17.dp), tint = palette.onSurfaceVariant)
                            Text(question.replace('\n', ' '), style = MaterialTheme.typography.bodyMedium,
                                color = palette.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    Surface(Modifier.fillMaxWidth().padding(vertical = 8.dp), shape = RoundedCornerShape(24.dp),
        color = palette.surfaceContainerLow,
        border = BorderStroke(1.dp, border)) {
        val inset by animateDpAsState(if (expanded) 4.dp else 48.dp, tween(SidekickMotion.Control), label = "rigInset")
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Column(Modifier.fillMaxWidth()) {
                TextField(
                    value = draft, onValueChange = { if (it.text.toByteArray().size <= 8192) onEdit(it) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 112.dp)
                        .padding(horizontal = inset).onFocusChanged { focused = it.isFocused },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
                    maxLines = if (expanded) 4 else 1,
                    placeholder = { Text(tr(if (running) R.string.rig_steer_hint else if (solo) R.string.docklet_enter_a_prompt else R.string.rig_hint),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp), maxLines = if (expanded) 2 else 1, overflow = TextOverflow.Ellipsis) },
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                )
                if (!running && !solo && skill.isNotEmpty()) {
                    InputChip(selected = true, enabled = !sending, onClick = { onSkill("") },
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp),
                        label = { Text(skill, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = { Icon(Icons.Rounded.Close, tr(R.string.rig_skill_clear), Modifier.size(16.dp)) })
                }
                AnimatedVisibility(visible = expanded && !running) {
                    BoxWithConstraints(Modifier.padding(start = 48.dp, end = 48.dp, bottom = 6.dp)) {
                        val compact = maxWidth < 232.dp && !solo && skills.isNotEmpty()
                        val extras = SidekickThemeExtras.colors
                        Row(Modifier.horizontalScroll(rememberScrollState()).heightIn(min = 44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = onMode,
                                shape = RoundedCornerShape(50),
                                color = if (solo) palette.primaryContainer else palette.surface,
                                border = BorderStroke(0.5.dp, if (solo) palette.primary.copy(alpha = 0.35f) else extras.hairline),
                            ) {
                                Row(
                                    Modifier.heightIn(min = 34.dp).padding(horizontal = if (compact) 9.dp else 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.CallSplit, if (compact) tr(R.string.rig_auto) else null,
                                        Modifier.size(15.dp), tint = if (solo) palette.primary else palette.onSurfaceVariant)
                                    if (!compact) Text(tr(if (solo) R.string.rig_solo else R.string.rig_auto),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (solo) palette.primary else palette.onSurface)
                                }
                            }
                            if (!solo && policy.isNotEmpty()) {
                                if (skills.isNotEmpty()) {
                                    val hasSkill = skill.isNotEmpty()
                                    Surface(
                                        onClick = { picking = true },
                                        enabled = !sending,
                                        shape = RoundedCornerShape(50),
                                        color = if (hasSkill) palette.primaryContainer else palette.surface,
                                        border = BorderStroke(0.5.dp, if (hasSkill) palette.primary.copy(alpha = 0.35f) else extras.hairline),
                                    ) {
                                        Box(
                                            Modifier.size(34.dp).semantics { contentDescription = tr(R.string.rig_skill) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Rounded.Extension, null, Modifier.size(16.dp),
                                                tint = if (hasSkill) palette.primary else palette.onSurfaceVariant)
                                        }
                                    }
                                }
                                val options = mapOf("read" to R.string.rig_policy_read, "review" to R.string.rig_policy_review, "edit" to R.string.rig_policy_edit)
                                val policyIcon = when (policy) {
                                    "read" -> Icons.Rounded.Visibility
                                    "edit" -> Icons.Rounded.EditNote
                                    else -> Icons.Rounded.Shield
                                }
                                val policyActive = policy != "review"
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    Surface(
                                        onClick = { menu = true },
                                        shape = RoundedCornerShape(50),
                                        color = if (policyActive) palette.primaryContainer else palette.surface,
                                        border = BorderStroke(0.5.dp, if (policyActive) palette.primary.copy(alpha = 0.35f) else extras.hairline),
                                    ) {
                                        Row(
                                            Modifier.heightIn(min = 34.dp).padding(start = 10.dp, end = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(policyIcon, null, Modifier.size(15.dp),
                                                tint = if (policyActive) palette.primary else palette.onSurfaceVariant)
                                            Text(tr(options.getValue(policy)), style = MaterialTheme.typography.labelMedium,
                                                color = if (policyActive) palette.primary else palette.onSurface)
                                            Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(16.dp),
                                                tint = if (policyActive) palette.primary else palette.onSurfaceVariant)
                                        }
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        options.forEach { (value, label) ->
                                            DropdownMenuItem(text = { Text(tr(label)) }, onClick = { onPolicy(value); menu = false })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomStart).padding(bottom = 4.dp)) { toggle() }
            Box(Modifier.align(Alignment.BottomEnd).padding(bottom = 4.dp)) { send() }
        }
    }
}

internal data class RigMention(val start: Int, val tools: List<String>)

internal fun rigMention(text: String, cursor: Int, tools: List<String>, alias: (String) -> String = { it }): RigMention? {
    if (cursor !in 1..text.length) return null
    val at = text.lastIndexOfAny(charArrayOf('@', '＠'), cursor - 1)
    if (at < 0 || (at > 0 && text[at - 1].let { it.code < 128 && (it.isLetterOrDigit() || it in "._+-") })) return null
    val key = text.substring(at + 1, cursor)
    if (key.any { it.isWhitespace() }) return null
    val choices = tools.filter { it.contains(key, ignoreCase = true) || alias(it).contains(key, ignoreCase = true) }
    return if (choices.isEmpty()) null else RigMention(at, choices)
}
