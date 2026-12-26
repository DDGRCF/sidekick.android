package dev.ddgrcf.sidekick.groups

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource as tr
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import java.util.UUID

@Composable
internal fun ColumnScope.GroupChat(
    room: AgentGroup,
    busy: Boolean,
    icon: @Composable (String) -> Unit,
    send: (AgentGroupRequest, () -> Unit) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var selected by remember(room.members) { mutableStateOf(setOf<String>()) }
    var discuss by remember { mutableStateOf(true) }
    val targets = groupTargets(text, selected, room.members)
    val count = targets?.size?.takeIf { it > 0 } ?: room.members.size
    val run = remember(text, selected, discuss) { UUID.randomUUID().toString() }
    val list = rememberLazyListState()
    val working = room.run_id.isNotBlank()
    LaunchedEffect(room.posts.lastOrNull()?.seq) {
        if (room.posts.isNotEmpty()) list.scrollToItem(room.posts.lastIndex)
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (room.posts.isEmpty()) item { Text(tr(R.string.group_start), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(room.posts, key = { it.seq }) { post -> GroupMessage(post, icon) }
    }
    HorizontalDivider()
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).navigationBarsPadding()) {
        if (room.stage != "idle") Row(verticalAlignment = Alignment.CenterVertically) {
            Text(groupLabel(room.stage), Modifier.weight(1f).padding(8.dp), color = MaterialTheme.colorScheme.primary)
            if (working) TextButton({
                send(AgentGroupRequest(action = "stop", group_id = room.id, request_id = room.run_id)) {}
            }, enabled = !busy) { Text(tr(R.string.group_stop)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            room.members.forEach { name ->
                FilterChip(name in selected, { selected = if (name in selected) selected - name else selected + name },
                    enabled = !busy, label = { Text("@" + agentName(name)) })
            }
        }
        if (targets == null) Text(tr(R.string.group_unknown), color = MaterialTheme.colorScheme.error)
        if (count > 1) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(discuss, { discuss = it }, enabled = !busy)
            Text(tr(R.string.group_auto), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Text(tr(R.string.group_budget, if (discuss) count * 2 + 1 else count), style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), enabled = !busy, maxLines = 4,
                placeholder = { Text(tr(if (targets.isNullOrEmpty()) R.string.group_ask else R.string.group_direct)) })
            FilledIconButton({
                if (targets != null) send(AgentGroupRequest(action = "send", group_id = room.id, text = text.trim(),
                    mentions = targets, request_id = run, revision = room.revision, brief = !discuss)) {
                    text = ""; selected = emptySet()
                }
            }, enabled = !working && !busy && text.isNotBlank() && text.trim().toByteArray().size <= 8192 && targets != null) {
                Icon(Icons.AutoMirrored.Rounded.Send, tr(R.string.group_send))
            }
        }
    }
}

@Composable
private fun GroupMessage(post: AgentGroupPost, icon: @Composable (String) -> Unit) {
    val human = post.kind == "question"
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (human) Alignment.End else Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!human) icon(post.author)
            Text(if (human) tr(R.string.group_me) else agentName(post.author), fontWeight = FontWeight.SemiBold)
            Text(groupLabel(post.kind) + " #" + post.seq, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (post.mentions.isNotEmpty()) Text(post.mentions.joinToString(" ") { "@" + agentName(it) },
            color = MaterialTheme.colorScheme.primary)
        if (post.kind == "error") Text(tr(if (post.text == "timeout") R.string.group_timeout else R.string.group_error),
            color = MaterialTheme.colorScheme.error)
        else SelectionContainer {
            Text(post.text, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
