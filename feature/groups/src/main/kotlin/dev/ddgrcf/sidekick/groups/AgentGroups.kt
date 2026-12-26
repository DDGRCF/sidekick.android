package dev.ddgrcf.sidekick.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.res.stringResource as tr
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
internal fun groupLabel(value: String) = when (value) {
    "answer", "review", "summary" -> tr(R.string.group_replying)
    "stopped" -> tr(R.string.group_stopped)
    "interrupted" -> tr(R.string.group_interrupted)
    else -> ""
}

internal fun agentName(name: String) = name.replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentGroups(
    bridge: String,
    request: suspend (AgentGroupRequest) -> AgentGroupResponse,
    avatars: GroupAvatars,
    prose: @Composable (String) -> Unit,
    action: GroupAction,
    close: () -> Unit,
) {
    var id by rememberSaveable(bridge) { mutableStateOf("") }
    var snapshot by remember(bridge, id) { mutableStateOf<AgentGroupResponse?>(null) }
    var editing by remember(bridge, id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val room = snapshot?.group
    val scope = rememberCoroutineScope()
    val channel by rememberUpdatedState(request)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun back() {
        if (busy) return
        failed = false
        when {
            editing -> editing = false
            id.isNotEmpty() -> id = ""
            else -> close()
        }
    }
    // 写入与读取互斥，重连仅重新读取。旧页面的响应不能覆盖新群。
    LaunchedEffect(bridge, id, editing, busy, lifecycle) {
        if (busy || editing) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    val query = if (id.isEmpty()) AgentGroupRequest(action = "list") else
                        AgentGroupRequest(action = "get", group_id = id, revision = snapshot?.group?.revision ?: 0L)
                    val result = channel(query)
                    val current = snapshot?.group
                    val next = result.group
                    if (!busy) {
                        when {
                            id.isEmpty() -> snapshot = result
                            next == null && current != null -> snapshot = result.copy(group = current)
                            next != null && next.id == id && next.revision >= (current?.revision ?: 0L) -> snapshot = result
                            else -> error("unexpected agent group snapshot")
                        }
                        offline = false
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { offline = true }
                delay(if (snapshot?.group?.run_id.isNullOrEmpty() || offline) 3500L else 1000L)
            }
        }
    }
    fun mutate(command: AgentGroupRequest, success: () -> Unit = {}) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try {
                val response = channel(command)
                if (command.action == "delete") {
                    room?.let { avatars.forget(it.id, it.members) }
                    id = ""
                } else {
                    val next = checkNotNull(response.group)
                    if (command.action == "edit" && room != null) {
                        avatars.forget(room.id, room.members - next.members.toSet())
                    }
                    if (id == next.id) snapshot = response else id = next.id
                }
                editing = false
                offline = false
                success()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    Dialog(::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().imePadding()) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(when {
                        editing -> tr(if (room == null) R.string.group_new else R.string.group_edit)
                        else -> room?.name ?: tr(R.string.group_title)
                    }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(::back, enabled = !busy) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.group_back))
                        }
                    },
                    actions = {
                        if (!editing && room != null) key(room.id) { avatars.Header(room) }
                        if (!editing && snapshot != null && room?.run_id.isNullOrEmpty()) {
                            IconButton({ editing = true; failed = false }, enabled = !busy) {
                                if (room == null) Icon(Icons.Rounded.Add, tr(R.string.group_new))
                                else Icon(Icons.Rounded.Tune, tr(R.string.group_edit))
                            }
                        }
                    },
                )
                if (busy && (editing || room == null)) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (offline || failed) Text(
                    tr(if (failed) R.string.group_failed else R.string.group_offline),
                    Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error,
                )
                when {
                    editing -> GroupEditor(room, snapshot?.available.orEmpty(), busy, avatars) { mutate(it) }
                    snapshot == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    room == null -> LazyColumn {
                        if (snapshot?.groups.isNullOrEmpty()) item {
                            Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(tr(R.string.group_empty), style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(12.dp))
                                Button({ editing = true }) { Text(tr(R.string.group_new)) }
                            }
                        }
                        items(snapshot?.groups.orEmpty(), key = { it.id }) { g ->
                            ListItem(
                                supportingContent = { Text(g.members.joinToString(" · ") { avatars.name(g.id, it) }) },
                                leadingContent = {
                                    Row(horizontalArrangement = Arrangement.spacedBy((-9).dp)) {
                                        g.members.forEach { avatars.Portrait(g.id, it, 32.dp) }
                                    }
                                },
                                trailingContent = { Text(groupLabel(g.stage), color = MaterialTheme.colorScheme.primary) },
                                modifier = Modifier.clickable { failed = false; id = g.id },
                            ) { Text(g.name) }
                        }
                    }
                    else -> key(room.id) { GroupChat(room, busy, avatars, prose, action, ::mutate) }
                }
            }
        }
    }
}

@Composable
private fun GroupEditor(
    room: AgentGroup?,
    available: List<String>,
    busy: Boolean,
    avatars: GroupAvatars,
    commit: (AgentGroupRequest) -> Unit,
) {
    var name by remember { mutableStateOf(room?.name.orEmpty()) }
    var members by remember { mutableStateOf(room?.members.orEmpty()) }
    var deleting by remember { mutableStateOf(false) }
    val createId = remember { UUID.randomUUID().toString() }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutlinedTextField(name, { name = it }, enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(tr(R.string.group_name)) })
        Text(tr(R.string.group_pick), style = MaterialTheme.typography.titleMedium)
        available.forEach { tool ->
            val addOrRemove = { members = if (tool in members) members - tool else members + tool }
            Row(Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = addOrRemove).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                avatars.Portrait(room?.id.orEmpty(), tool, 36.dp)
                Text(agentName(tool), Modifier.weight(1f))
                Checkbox(tool in members, { addOrRemove() }, enabled = !busy)
            }
        }
        if (available.size < 2) Text(tr(R.string.group_few))
        Text(tr(R.string.group_hint), style = MaterialTheme.typography.bodyMedium)
        if (room != null) Text(tr(R.string.group_blank))
        Button({
            commit(AgentGroupRequest(action = if (room == null) "create" else "edit",
                name = name.trim(), members = members.filter { it in available },
                group_id = room?.id.orEmpty(), revision = room?.revision ?: 0L, request_id = createId))
        }, Modifier.fillMaxWidth(), enabled = !busy && name.isNotBlank() && name.trim().toByteArray().size <= 120 &&
            members.count { it in available } in 2..3) { Text(tr(R.string.group_save)) }
        if (room != null) TextButton({ deleting = true }, enabled = !busy) {
            Text(tr(R.string.group_delete), color = MaterialTheme.colorScheme.error)
        }
    }
    if (deleting && room != null) AlertDialog(
        onDismissRequest = { deleting = false }, title = { Text(tr(R.string.group_delete)) },
        text = { Text(tr(R.string.group_remove)) },
        dismissButton = { TextButton({ deleting = false }) { Text(tr(R.string.group_dismiss)) } },
        confirmButton = { TextButton({
            deleting = false
            commit(AgentGroupRequest(action = "delete", group_id = room.id, revision = room.revision))
        }) { Text(tr(R.string.group_delete)) } },
    )
}
