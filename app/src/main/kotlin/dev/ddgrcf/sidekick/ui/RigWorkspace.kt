package dev.ddgrcf.sidekick.ui

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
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
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.proto.v1.RigCall
import dev.ddgrcf.sidekick.proto.v1.RigRequest
import dev.ddgrcf.sidekick.proto.v1.RigResponse
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    val cwd = workspaces.firstOrNull { it == selected } ?: workspaces.first()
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
        var error by remember { mutableStateOf(false) }
        var menu by remember { mutableStateOf(false) }
        var dialog by remember { mutableStateOf("") }
        var promote by remember { mutableStateOf<RigCall?>(null) }
        var solo by rememberSaveable { mutableStateOf(false) }
        var draft by remember { mutableStateOf(TextFieldValue()) }
        var show by remember { mutableStateOf(false) }
        var suggestions by remember { mutableStateOf<List<String>?>(null) }
        var suggestFailed by remember { mutableStateOf(false) }
        val idle = data.phase == "idle"
        val list = rememberLazyListState()
        val focus = LocalFocusManager.current
        val clipboard = LocalClipboard.current
        val language = LocalConfiguration.current.locales[0].language
        val canSend = idle && !busy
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
        fun act(action: String, text: String = "", call: RigCall? = null) {
            if (busy) return
            busy = true
            show = false
            error = false
            val req = RigRequest(cwd = cwd, action = action, text = text,
                turn_id = if (action == "send") UUID.randomUUID().toString() else call?.turn_id ?: data.turn_id,
                session_id = call?.session_id.orEmpty(), conversation_id = call?.conversation_id.orEmpty(),
                mode = if (solo) "solo" else "auto")
            scope.launch {
                try {
                    data = request(bridge, req)
                    if (action == "send" && draft.text == text) { draft = TextFieldValue(); focus.clearFocus() }
                    if (action == "promote" && call != null) {
                        val independent = data.calls.single { it.turn_id == call.turn_id &&
                            it.session_id == call.session_id && it.conversation_id == call.conversation_id &&
                            it.status == "independent" }
                        onOpen(independent)
                    }
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { error = true }
                finally { busy = false }
            }
        }
        LaunchedEffect(lifecycle, busy) {
            if (busy) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                do {
                    try {
                        val current = request(bridge, RigRequest(cwd = cwd, action = "state"))
                        if (busy) break
                        data = current
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { error = true; break }
                    if (data.phase == "idle") break
                    delay(1100)
                } while (!busy)
            }
        }
        LaunchedEffect(show, data.turn_id, data.phase, language) {
            suggestions = null
            suggestFailed = false
            if (!show || !idle) return@LaunchedEffect
            val turn = data.turn_id
            try {
                val response = request(bridge, RigRequest(cwd = cwd, action = "suggest", turn_id = turn, text = language))
                if (response.turn_id == turn && show && data.turn_id == turn) suggestions = response.suggestions
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { suggestFailed = true }
        }
        LaunchedEffect(data.lines.size, data.calls.size, data.phase) {
            if (data.lines.isNotEmpty()) list.scrollToItem(data.lines.lastIndex)
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(Modifier.heightIn(min = 48.dp).clickable(onClickLabel = tr(R.string.rig_edit)) {
                            editing = "Rig"
                        }, verticalAlignment = Alignment.CenterVertically) {
                            RigPortrait(host, 36.dp, hostPhase)
                            Column(Modifier.padding(start = 9.dp)) {
                                Text(host.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(cwd, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    },
                    navigationIcon = { IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.rig_back))
                    } },
                    actions = {
                        IconButton(onClick = { dialog = "memory" }) { Icon(Icons.Rounded.Psychology, tr(R.string.rig_memory)) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, tr(R.string.rig_actions)) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text(tr(R.string.rig_edit)) },
                                    onClick = { menu = false; editing = "Rig" })
                                DropdownMenuItem(text = { Text(tr(R.string.rig_new)) }, enabled = canSend,
                                    onClick = { menu = false; dialog = "clear" })
                                workspaces.forEach { path ->
                                    DropdownMenuItem(text = { Text(path) }, enabled = !busy && path != cwd,
                                        onClick = { menu = false; selected = path })
                                }
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 12.dp)) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (data.lines.isEmpty()) item {
                        RigWelcome(host, data.tools, people) { editing = it }
                    }
                    itemsIndexed(data.lines) { index, line ->
                        if (line.role == "memory_candidate") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Psychology, null, tint = MaterialTheme.colorScheme.primary)
                                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                    Text(tr(R.string.rig_candidate), style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary)
                                    Text(line.text, style = MaterialTheme.typography.bodyMedium)
                                }
                                TextButton(enabled = canSend, onClick = { act("remember", line.text) }) {
                                    Text(tr(R.string.rig_save))
                                }
                            }
                            return@itemsIndexed
                        }
                        when (line.role) {
                            "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                    Text(line.text, Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                                }
                            }
                            "assistant" -> {
                                Row(Modifier.clickable { editing = "Rig" }.padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    RigPortrait(host, 26.dp)
                                    Text(host.name, Modifier.padding(start = 7.dp), style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary)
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
                            "transfer" -> Text(line.text.substringBefore(" · ") + " · " + tr(R.string.rig_independent),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (line.role == "assistant" && data.lines.take(index).none { it.turn_id == line.turn_id && it.role == "assistant" }) {
                            val calls = data.calls.filter { it.turn_id == line.turn_id }
                            if (calls.isNotEmpty()) RigCalls(calls, people, { editing = it }, !busy, onOpen, { promote = it }, { act("interrupt", call = it) })
                        }
                    }
                }
                if (error || data.notice.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(if (error) R.string.rig_error else R.string.rig_model), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { act("state") }) { Text(tr(R.string.rig_retry)) }
                }
                if ((!idle || busy) && !error) Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                    Text(rigStatus(data.phase), Modifier.padding(start = 9.dp), style = MaterialTheme.typography.labelMedium)
                }
                RigComposer(draft, canSend, solo, show, suggestions, suggestFailed, data.tools, people,
                    onEdit = { draft = it; show = false }, onToggle = { show = !show }, onMode = { solo = !solo },
                    onSend = { if (canSend && it.isNotBlank()) act("send", it) })
            }
        }
        if (dialog == "memory") RigMemory(data.memories, canSend, { dialog = "" }) { action, fact -> act(action, fact) }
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
private fun RigCalls(calls: List<RigCall>, people: RigIdentities, edit: (String) -> Unit,
                     enabled: Boolean, open: (RigCall) -> Unit,
                     promote: (RigCall) -> Unit, interrupt: (RigCall) -> Unit) {
    var folded by remember(calls.first().turn_id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { folded = !folded }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.CallSplit, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(tr(R.string.rig_agent) + " · " + calls.count { it.status == "done" } + "/" + calls.size, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
        Icon(if (folded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess, null)
    }
    if (!folded) calls.forEach { call ->
        val linked = call.session_id.isNotBlank() && call.conversation_id.isNotBlank() && call.status != "closed"
        val independent = call.status == "independent"
        Surface(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 6.dp), shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val person = people[call.tool]
                    Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable { edit(call.tool) },
                        verticalAlignment = Alignment.CenterVertically) {
                        RigPortrait(person, 36.dp, call.status)
                        Column(Modifier.padding(horizontal = 8.dp)) {
                            Text(person.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (person.bio.isNotBlank()) Text(person.bio, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(rigStatus(call.status), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(call.instruction, style = MaterialTheme.typography.bodyMedium)
                if (call.preview.isNotBlank()) Text(call.preview, style = MaterialTheme.typography.bodySmall, maxLines = 5, overflow = TextOverflow.Ellipsis)
                if (linked) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { open(call) }) { Text(tr(R.string.rig_open)) }
                    if (!independent) {
                        TextButton(enabled = enabled, onClick = { promote(call) }) { Text(tr(R.string.rig_promote)) }
                        if (call.status in listOf("starting", "working", "approval", "question"))
                            TextButton(enabled = enabled, onClick = { interrupt(call) }) { Text(tr(R.string.rig_interrupt)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigMemory(memories: List<String>, enabled: Boolean, dismiss: () -> Unit, edit: (String, String) -> Unit) {
    var fact by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, title = { Text(tr(R.string.rig_memory)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr(R.string.rig_memory_note), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(value = fact, onValueChange = { if (it.toByteArray().size <= 768) fact = it },
                placeholder = { Text(tr(R.string.rig_fact)) })
            memories.forEach { value ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(value, Modifier.weight(1f))
                    IconButton(enabled = enabled, onClick = { edit("forget", value) }) {
                        Icon(Icons.Rounded.DeleteOutline, tr(R.string.rig_forget))
                    }
                }
            }
        }
    }, dismissButton = { TextButton(onClick = dismiss) { Text(tr(R.string.rig_close)) } },
        confirmButton = { TextButton(enabled = enabled && fact.isNotBlank(), onClick = { edit("remember", fact); fact = "" }) { Text(tr(R.string.rig_save)) } })
}

@Composable
private fun RigComposer(
    draft: TextFieldValue, enabled: Boolean, solo: Boolean, show: Boolean, suggestions: List<String>?,
    failed: Boolean, tools: List<String>, people: RigIdentities, onEdit: (TextFieldValue) -> Unit, onToggle: () -> Unit,
    onMode: () -> Unit, onSend: (String) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val expanded = focused || draft.text.isNotEmpty()
    val palette = MaterialTheme.colorScheme
    val border by animateColorAsState(
        if (focused) palette.secondary.copy(alpha = .55f) else SidekickThemeExtras.colors.hairline,
        tween(SidekickMotion.Control), label = "rigFocus",
    )
    val send: @Composable () -> Unit = {
        ComposerTrailingControls(isRunning = false, hasPayload = enabled && draft.text.isNotBlank(),
            onSend = { onSend(draft.text) }, onInterrupt = {})
    }
    val toggle: @Composable () -> Unit = {
        IconButton(enabled = enabled || show, onClick = onToggle) {
            Icon(if (show) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.Bolt,
                tr(if (show) R.string.docklet_hide_quick_questions else R.string.rig_suggest),
                Modifier.size(23.dp), tint = palette.secondary)
        }
    }
    val mention = if (solo || draft.composition != null) null else rigMention(draft.text, draft.selection.end, tools) { people[it].name }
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
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!expanded) toggle()
                TextField(
                    value = draft, onValueChange = { if (it.text.toByteArray().size <= 8192) onEdit(it) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 112.dp)
                        .padding(horizontal = if (expanded) 4.dp else 0.dp).onFocusChanged { focused = it.isFocused },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
                    maxLines = if (expanded) 4 else 1,
                    placeholder = { Text(tr(if (solo) R.string.docklet_enter_a_prompt else R.string.rig_hint),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp), maxLines = if (expanded) 2 else 1, overflow = TextOverflow.Ellipsis) },
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                )
                if (!expanded) send()
            }
            AnimatedVisibility(visible = expanded) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    toggle()
                    TextButton(onClick = onMode) {
                        Icon(Icons.AutoMirrored.Rounded.CallSplit, null, Modifier.size(16.dp))
                        Text(tr(if (solo) R.string.rig_solo else R.string.rig_auto))
                    }
                    Spacer(Modifier.weight(1f))
                    send()
                }
            }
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
