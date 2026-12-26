package dev.ddgrcf.sidekick.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.res.stringResource as tr
import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.proto.v1.AgentGroupSession
import dev.ddgrcf.sidekick.proto.v1.ErrorCode
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    attachments: (@Composable (String) -> GroupAttachments)? = null,
    openSession: (AgentGroupSession) -> Unit = {},
    close: () -> Unit,
) {
    var id by rememberSaveable(bridge) { mutableStateOf("") }
    var snapshot by remember(bridge, id) { mutableStateOf<AgentGroupResponse?>(null) }
    var initialTool by remember(bridge, id) { mutableStateOf<String?>(null) }
    var editing by remember(bridge, id) { mutableStateOf(false) }
    var busy by remember(bridge, id) { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val room = snapshot?.group
    val draft = remember(bridge, id) { GroupDraft() }
    val media = if (room != null && snapshot?.attachments_supported == true) attachments?.invoke(room.id) else null
    val currentMedia by rememberUpdatedState(media)
    val scope = key(bridge, id) { rememberCoroutineScope() }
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
                val requested = id
                try {
                    val query = if (id.isEmpty()) AgentGroupRequest(action = "list") else
                        AgentGroupRequest(action = "get", group_id = id, revision = snapshot?.group?.revision ?: 0L)
                    val result = channel(query)
                    ensureActive()
                    if (id != requested) return@repeatOnLifecycle
                    val current = snapshot?.group
                    val next = result.group
                    if (!busy) {
                        when {
                            id.isEmpty() -> snapshot = result
                            next == null && current != null -> snapshot = result.copy(group = current)
                            next != null && next.id == id && next.revision >= (current?.revision ?: 0L) -> snapshot = result
                            else -> error("unexpected agent group snapshot")
                        }
                        if (next != null && draft.acknowledge(next, currentMedia)) failed = false
                        offline = false
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: RpcRemoteException) {
                    ensureActive()
                    if (requested.isNotEmpty() && requested == id && !busy && !editing &&
                        e.codeName == ErrorCode.ERROR_CODE_NOT_FOUND.name) {
                        snapshot?.group?.takeIf { it.id == requested }?.let { avatars.forget(it.id, it.members) }
                        failed = false
                        offline = false
                        id = ""
                        return@repeatOnLifecycle
                    }
                    offline = true
                }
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
                val sending = command.action == "send"
                val prepared = if (sending && media != null && media.draftKeys.isNotEmpty()) {
                    command.copy(attachment_ids = draft.upload(media))
                } else command
                ensureActive()
                val response = try {
                    channel(prepared)
                } catch (e: RpcRemoteException) {
                    // Bridge 重启后暂存可能提前失效。版本冲突和断线时仍保留已上传的回执。
                    if (prepared.attachment_ids.isNotEmpty() && e.codeName == ErrorCode.ERROR_CODE_INVALID_ARGUMENT.name) {
                        media?.invalidateReceipts()
                    }
                    throw e
                }
                ensureActive()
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
                if (sending) media?.clear()
                success()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    Dialog(::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val focus = LocalFocusManager.current
        fun openEditor(tool: String? = null) {
            initialTool = tool
            focus.clearFocus()
            failed = false
            editing = true
        }
        // 保留群聊的滚动位置、输入草稿和头像编辑器。弹层打开时只暴露弹层的操作。
        val backdrop = if (editing) Modifier.clearAndSetSemantics {} else Modifier
        Surface(modifier = backdrop.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().imePadding()) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Column {
                            Text(room?.name ?: tr(R.string.group_title), style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (room != null) {
                                val links = room.profiles.count { it.session_id.isNotEmpty() }
                                val mode = if (links > 0) tr(R.string.group_member_link_count, links) else tr(R.string.group_member_only_chat)
                                Text(tr(R.string.group_member_group_count, room.members.size) + " · " + mode,
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(::back, enabled = !busy) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.group_back))
                        }
                    },
                    actions = {
                        if (!editing && snapshot != null && room?.run_id.isNullOrEmpty()) {
                            IconButton({ openEditor() }, enabled = !busy) {
                                if (room == null) Icon(Icons.Rounded.Add, tr(R.string.group_new))
                                else Icon(Icons.Rounded.Tune, tr(R.string.group_edit))
                            }
                        }
                    },
                )
                if (!editing && (offline || failed)) Text(
                    tr(if (failed) R.string.group_failed else R.string.group_offline),
                    Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error,
                )
                when {
                    snapshot == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    room == null -> LazyColumn {
                        if (snapshot?.groups.isNullOrEmpty()) item {
                            Column(
                                Modifier.fillParentMaxSize().padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(Icons.Rounded.Forum, null, Modifier.size(32.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(12.dp))
                                Text(tr(R.string.group_empty), style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(16.dp))
                                FilledTonalButton({ openEditor() }) { Text(tr(R.string.group_new)) }
                            }
                        }
                        items(snapshot?.groups.orEmpty(), key = { it.id }) { g ->
                            ListItem(
                                supportingContent = { Text(g.members.joinToString(" · ") { g.memberName(avatars, it) }) },
                                leadingContent = {
                                    GroupPortraits(avatars, g.id, g.members)
                                },
                                trailingContent = { Text(groupLabel(g.stage), color = MaterialTheme.colorScheme.primary) },
                                modifier = Modifier.clickable { failed = false; id = g.id },
                            ) { Text(g.name) }
                        }
                    }
                    else -> key(room.id) {
                        GroupChat(room, busy, avatars, prose, action, media, draft, checkNotNull(snapshot),
                            openSession, configure = { openEditor(it) }, send = ::mutate)
                    }
                }
            }
        }

        if (editing) GroupEditor(
            room, checkNotNull(snapshot), initialTool, openSession, avatars, busy, failed, offline,
            dismiss = ::back, commit = { mutate(it) },
        )
    }
}

@Composable
internal fun GroupPortraits(avatars: GroupAvatars, groupId: String, members: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
        members.forEach { member ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.background),
            ) {
                Box(Modifier.padding(2.dp), contentAlignment = Alignment.Center) {
                    avatars.Portrait(groupId, member, 30.dp)
                }
            }
        }
    }
}
