package dev.ddgrcf.sidekick.groups

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.proto.v1.AgentGroupSession
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.GroupChat(
    room: AgentGroup,
    busy: Boolean,
    avatars: GroupAvatars,
    prose: @Composable (String) -> Unit,
    action: GroupAction,
    media: GroupAttachments?,
    draft: GroupDraft,
    snapshot: AgentGroupResponse,
    openSession: (AgentGroupSession) -> Unit,
    configure: (String) -> Unit,
    send: (AgentGroupRequest, () -> Unit) -> Unit,
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val active = remember(room) {
        room.activeMembers()
    }
    val typingList = remember(room.members, active) { room.members.filter { it in active } }
    var followBottom by remember { mutableStateOf(true) }
    var unseen by remember { mutableStateOf(false) }
    var seeded by remember { mutableStateOf(false) }
    var mentionTarget by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var mentionSeq by remember { mutableLongStateOf(0L) }
    val totalItems = maxOf(1, room.posts.size) + if (typingList.isEmpty()) 0 else 1
    val tailKey = (room.posts.lastOrNull()?.seq ?: 0L) to typingList.size

    LaunchedEffect(tailKey) {
        if (totalItems == 0) return@LaunchedEffect
        if (!seeded || followBottom) {
            seeded = true
            unseen = false
            list.scrollToItem(totalItems - 1)
        } else {
            unseen = true
        }
    }
    // 键盘和 @ 选人会缩小视口。仅在原来贴着底部时跟随，保留翻阅历史的位置。
    LaunchedEffect(list) {
        var height = 0
        snapshotFlow { list.layoutInfo.viewportSize.height to list.canScrollForward }.collect { (next, canForward) ->
            if (followBottom && next in 1 until height && !list.isScrollInProgress) {
                list.scrollBy((height - next).toFloat())
            }
            height = next
            followBottom = !canForward
            if (!canForward) unseen = false
        }
    }

    val settings = configure.takeIf { snapshot.profiles_supported && room.run_id.isBlank() && !busy }
    val links = room.profiles.mapNotNull { profile ->
        profile.sessionIn(snapshot.sessions)?.let { profile.tool to it }
    }.toMap()
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (room.posts.isEmpty()) item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        room.members.forEach { name ->
                            avatars.Portrait(room.id, name, 64.dp, edit = true)
                        }
                    }
                    Text(room.members.joinToString(" · ") { room.memberName(avatars, it) }, style = MaterialTheme.typography.titleMedium)
                    Text(tr(R.string.group_start), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            itemsIndexed(room.posts, key = { _, post -> post.seq }) { index, post ->
                val prev = room.posts.getOrNull(index - 1)
                val newTopic = index > 0 && (post.kind == "question" || (prev != null && post.topic_seq > 0L && prev.topic_seq != post.topic_seq))
                Column(Modifier.fillMaxWidth()) {
                    if (newTopic) {
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.5.dp)
                        Spacer(Modifier.height(14.dp))
                    } else if (index > 0) {
                        Spacer(Modifier.height(if (post.kind == "review" || post.kind == "summary") 12.dp else 14.dp))
                    }
                    GroupMessage(
                        room = room,
                        post = post,
                        media = media,
                        avatars = avatars,
                        prose = prose,
                        session = links[post.author],
                        configure = settings,
                        openSession = openSession,
                        onMention = { tool ->
                            mentionSeq += 1L
                            mentionTarget = mentionSeq to tool
                        },
                    )
                }
            }
            if (typingList.isNotEmpty()) {
                item(key = "typing_rows") {
                    if (room.posts.isNotEmpty()) Spacer(Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        typingList.forEach { tool ->
                            TypingRow(room, tool, avatars, links[tool], openSession)
                        }
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = unseen,
            enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.9f),
            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.9f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
        ) {
            Surface(
                onClick = {
                    scope.launch {
                        unseen = false
                        followBottom = true
                        if (totalItems > 0) list.animateScrollToItem(totalItems - 1)
                    }
                },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 3.dp,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp))
                    Text(tr(R.string.group_new_messages), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    if (room.profiles.any { it.session_id.isNotBlank() }) {
        val hint = when {
            room.stage == "stopped" -> R.string.group_member_linked_stop
            !media?.draftKeys.isNullOrEmpty() -> R.string.group_member_image_hint
            else -> null
        }
        if (hint != null) Text(tr(hint), Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GroupComposer(room, busy, avatars, action, media, draft, snapshot.profiles_supported, mentionTarget, send)
    avatars.MemberEditor(room, active)
}

@Composable
private fun GroupMessage(
    room: AgentGroup,
    post: AgentGroupPost,
    media: GroupAttachments?,
    avatars: GroupAvatars,
    prose: @Composable (String) -> Unit,
    session: AgentGroupSession?,
    configure: ((String) -> Unit)?,
    openSession: (AgentGroupSession) -> Unit,
    onMention: (String) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    if (post.kind == "question") {
        Row(Modifier.fillMaxWidth().padding(start = 44.dp), horizontalArrangement = Arrangement.End) {
            Surface(Modifier.widthIn(max = 400.dp), shape = RoundedCornerShape(18.dp, 6.dp, 18.dp, 18.dp),
                color = palette.primary.copy(alpha = .12f)) {
                Column(Modifier.padding(horizontal = 15.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (post.mentions.isNotEmpty()) {
                        Text(post.mentions.joinToString("  ") { "@" + room.memberName(avatars, it) },
                            color = palette.primary, style = MaterialTheme.typography.labelMedium)
                    }
                    post.attachments.forEach { part ->
                        key(part.media_id) { if (media != null) media.Message(part) else Text(part.filename) }
                    }
                    if (post.text.isNotBlank()) SelectionContainer { Text(post.text, style = MaterialTheme.typography.bodyLarge, color = palette.onSurface) }
                }
            }
        }
        return
    }
    val followUp = post.kind == "review" || post.kind == "summary"
    val memberPresent = post.author in room.members
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        avatars.Portrait(room.id, post.author, 42.dp, edit = memberPresent)
        val profile = room.profiles.firstOrNull { it.tool == post.author }
        val name = room.memberName(avatars, post.author)
        val settingsLabel = tr(R.string.group_member_settings, agentName(post.author))
        val mode = session?.model?.takeIf { it.isNotEmpty() } ?: profile?.model.orEmpty()
        val detail = listOfNotNull(profile?.role?.takeIf { it.isNotBlank() }, mode.takeIf { it.isNotEmpty() })
            .joinToString(" · ")
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val label = if (!memberPresent || configure == null) Modifier else Modifier
                        .clickable(onClickLabel = settingsLabel) { configure(post.author) }
                    Text(name, modifier = label.weight(1f, fill = false),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold, color = palette.primary)
                    if (session != null) IconButton({ openSession(session) }, Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.OpenInNew, tr(R.string.group_member_enter), Modifier.size(17.dp), tint = palette.primary)
                    }
                    if (followUp) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = palette.primaryContainer.copy(alpha = 0.72f),
                            contentColor = palette.onPrimaryContainer,
                        ) {
                            Text(
                                tr(R.string.group_followup),
                                Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
                if (post.kind != "error" && post.text.isNotBlank()) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape)
                            .clickable(onClickLabel = tr(R.string.group_copy)) {
                                scope.launch {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("group", post.text)))
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.ContentCopy, tr(R.string.group_copy), Modifier.size(13.dp),
                            tint = palette.onSurfaceVariant.copy(alpha = 0.65f))
                    }
                }
                if (memberPresent) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape)
                            .clickable(onClickLabel = tr(R.string.group_reply_member, name)) {
                                onMention(post.author)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.AlternateEmail, tr(R.string.group_reply_member, name),
                            Modifier.size(14.dp), tint = palette.onSurfaceVariant.copy(alpha = 0.65f))
                    }
                }
            }
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = palette.onSurfaceVariant)
            Surface(
                shape = RoundedCornerShape(5.dp, 16.dp, 16.dp, 16.dp),
                color = if (post.kind == "error") palette.errorContainer else palette.surface,
                border = BorderStroke(0.5.dp, if (followUp) palette.primary.copy(alpha = .28f) else palette.outlineVariant),
            ) {
                Box(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                    if (post.kind == "error") Text(memberError(post.text), color = palette.onErrorContainer)
                    else prose(post.text)
                }
            }
        }
    }
}

@Composable
private fun TypingRow(room: AgentGroup, tool: String, avatars: GroupAvatars, session: AgentGroupSession?,
    openSession: (AgentGroupSession) -> Unit) {
    val groupId = room.id
    val stage = room.stage
    val label = tr(R.string.group_member_enter)
    val action = if (session == null) Modifier else Modifier.clickable(onClickLabel = label) { openSession(session) }
    val palette = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().then(action).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatars.Portrait(groupId, tool, 34.dp, edit = false)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.surfaceContainerLow,
            border = BorderStroke(0.5.dp, palette.outlineVariant),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    room.memberName(avatars, tool) + " · " + when {
                        session != null && session.state != "idle" -> sessionState(session.state)
                        stage == "review" -> tr(R.string.group_reviewing)
                        else -> tr(R.string.group_thinking)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (session != null) Icon(Icons.Rounded.OpenInNew, label, Modifier.size(16.dp))
                TypingDots(palette.primary)
            }
        }
    }
}

@Composable
private fun TypingDots(color: androidx.compose.ui.graphics.Color) {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { idx ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 520, delayMillis = idx * 140, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$idx",
            )
            Box(Modifier.size(4.5.dp).alpha(alpha).background(color, CircleShape))
        }
    }
}
