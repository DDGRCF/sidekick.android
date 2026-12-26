package dev.ddgrcf.sidekick.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.style.TextOverflow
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
    avatars: GroupAvatars,
    prose: @Composable (String) -> Unit,
    action: GroupAction,
    send: (AgentGroupRequest, () -> Unit) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(room.posts.lastOrNull()?.seq) {
        if (room.posts.isNotEmpty()) list.scrollToItem(room.posts.lastIndex)
    }
    // 键盘和 @ 选人会缩小视口。仅在原来贴着底部时跟随，保留翻阅历史的位置。
    LaunchedEffect(list) {
        var height = 0
        var atEnd = true
        snapshotFlow { list.layoutInfo.viewportSize.height to list.canScrollForward }.collect { (next, _) ->
            if (atEnd && next in 1 until height && !list.isScrollInProgress) {
                list.scrollBy((height - next).toFloat())
            }
            height = next
            atEnd = !list.canScrollForward
        }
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
                        avatars.Portrait(room.id, name, 64.dp, edit = true)
                    }
                }
                Text(room.members.joinToString(" · ") { avatars.name(room.id, it) }, style = MaterialTheme.typography.titleMedium)
                Text(tr(R.string.group_start), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(room.posts, key = { it.seq }) { post -> GroupMessage(room, post, avatars, prose) }
    }
    GroupComposer(room, busy, avatars, action, send)
}

@Composable
private fun GroupMessage(room: AgentGroup, post: AgentGroupPost, avatars: GroupAvatars, prose: @Composable (String) -> Unit) {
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        avatars.Portrait(room.id, post.author, 40.dp, edit = post.author in room.members)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(avatars.name(room.id, post.author), modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold)
            }
            if (post.kind == "error") Text(tr(if (post.text == "timeout") R.string.group_timeout else R.string.group_error),
                color = palette.error)
            else prose(post.text)
        }
    }
}
