package dev.ddgrcf.sidekick.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest

@Composable
internal fun ColumnScope.GroupChat(
    room: AgentGroup,
    busy: Boolean,
    icon: @Composable (String) -> Unit,
    prose: @Composable (String) -> Unit,
    action: GroupAction,
    send: (AgentGroupRequest, () -> Unit) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(room.posts.lastOrNull()?.seq) {
        if (room.posts.isNotEmpty()) list.scrollToItem(room.posts.lastIndex)
    }
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        if (room.posts.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    room.members.forEach { name ->
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant)) {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { icon(name) }
                        }
                    }
                }
                Text(room.members.joinToString(" · ", transform = ::agentName), style = MaterialTheme.typography.titleMedium)
                Text(tr(R.string.group_start), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(room.posts, key = { it.seq }) { post -> GroupMessage(post, icon, prose) }
    }
    GroupComposer(room, busy, action, send)
}

@Composable
private fun GroupMessage(post: AgentGroupPost, icon: @Composable (String) -> Unit, prose: @Composable (String) -> Unit) {
    val palette = MaterialTheme.colorScheme
    if (post.kind == "question") {
        Row(Modifier.fillMaxWidth().padding(start = 40.dp), horizontalArrangement = Arrangement.End) {
            Surface(Modifier.widthIn(max = 400.dp), shape = RoundedCornerShape(20.dp),
                color = palette.surfaceVariant, border = BorderStroke(.5.dp, palette.outlineVariant)) {
                Column(Modifier.padding(horizontal = 15.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (post.mentions.isNotEmpty()) {
                        Text(post.mentions.joinToString("  ") { "@" + agentName(it) },
                            color = palette.primary, style = MaterialTheme.typography.labelMedium)
                    }
                    SelectionContainer { Text(post.text, style = MaterialTheme.typography.bodyLarge, color = palette.onSurface) }
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            icon(post.author)
            Text(agentName(post.author), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (post.kind != "error") {
                val summary = post.kind == "summary"
                Surface(shape = RoundedCornerShape(50), color = if (summary) palette.primaryContainer else palette.surfaceContainerLow) {
                    Text(groupLabel(post.kind), Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (summary) palette.onPrimaryContainer else palette.onSurfaceVariant)
                }
            }
            Spacer(Modifier.weight(1f))
            Text("#" + post.seq, style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant)
        }
        if (post.kind == "error") Text(tr(if (post.text == "timeout") R.string.group_timeout else R.string.group_error),
            color = palette.error)
        else prose(post.text)
    }
}
