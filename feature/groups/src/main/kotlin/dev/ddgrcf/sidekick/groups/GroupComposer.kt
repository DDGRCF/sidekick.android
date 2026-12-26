package dev.ddgrcf.sidekick.groups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import java.util.UUID

/** 主应用提供同一套圆形发送和停止控件，群聊只决定当前动作。 */
typealias GroupAction = @Composable (running: Boolean, ready: Boolean, onClick: () -> Unit) -> Unit

/** 和附件一样按工作站与群保留在内存中，进出管理页不改变发送对象。 */
internal class GroupDraft {
    val input = mutableStateOf(TextFieldValue())
    val speakers = mutableStateOf(emptySet<String>())
    val discussion = mutableStateOf(true)
    private var uploadJob by mutableStateOf<Job?>(null)
    val uploading get() = uploadJob != null

    // 取消只作用于上传子任务。提交前撤下入口，迟到的点击不能中断提交或停止讨论。
    suspend fun upload(media: GroupAttachments): List<String> = coroutineScope {
        uploadJob = coroutineContext.job
        try {
            val ids = media.upload()
            ensureActive()
            ids
        } finally { uploadJob = null }
    }

    fun cancelUpload() { uploadJob?.cancel() }

    private data class Submission(val text: String, val speakers: Set<String>, val discuss: Boolean, val files: List<String>)
    private var previous: Submission? = null
    private var request = ""

    private fun current(files: List<String>) = Submission(input.value.text, speakers.value, discussion.value, files.toList())

    fun requestId(files: List<String>): String {
        val submission = current(files)
        if (previous != submission) {
            previous = submission
            request = UUID.randomUUID().toString()
        }
        return request
    }

    /** 发送回执丢失后，读回同一请求即可确认。保留等待期间新编辑的草稿。 */
    fun acknowledge(room: AgentGroup, media: GroupAttachments?): Boolean {
        val submitted = previous ?: return false
        if (room.posts.none { it.kind == "question" && it.request_id == request }) return false
        if (submitted == current(media?.draftKeys.orEmpty())) {
            media?.clear()
            sent()
        } else {
            media?.invalidateReceipts()
            previous = null
        }
        return true
    }

    fun sent() {
        previous = null
        input.value = TextFieldValue()
        speakers.value = emptySet()
    }
}

@Composable
internal fun GroupComposer(
    room: AgentGroup,
    busy: Boolean,
    avatars: GroupAvatars,
    action: GroupAction,
    media: GroupAttachments?,
    state: GroupDraft,
    sequentialReviews: Boolean,
    mentionTarget: Pair<Long, String>? = null,
    send: (AgentGroupRequest, () -> Unit) -> Unit,
) {
    var draft by state.input
    val text = draft.text
    var selected by state.speakers
    var picking by remember { mutableStateOf(false) }
    var discuss by state.discussion
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(mentionTarget?.first) {
        val tool = mentionTarget?.second ?: return@LaunchedEffect
        if (!busy && tool in room.members) {
            selected = selected + tool
            picking = true
        }
    }
    val aliases = remember(room.profiles) {
        room.profiles.filter { it.name.isNotBlank() }.associate { it.name to it.tool }
    }
    val targets = groupTargets(text, selected, room.members, aliases)
    val count = targets?.takeIf { it.isNotEmpty() }?.size ?: room.members.size
    val keys = media?.draftKeys.orEmpty()
    val working = room.run_id.isNotBlank()
    val expanded = keys.isNotEmpty() || focused || text.isNotEmpty() || picking || selected.isNotEmpty()
    val palette = MaterialTheme.colorScheme
    val border by animateColorAsState(
        if (focused) palette.secondary.copy(alpha = .55f) else palette.outlineVariant,
        tween(160), label = "groupFocus",
    )
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp)
    val mention: @Composable () -> Unit = {
        IconButton({ picking = !picking }, enabled = !busy) {
            Icon(Icons.Rounded.AlternateEmail, tr(R.string.group_mention),
                tint = if (picking || selected.isNotEmpty()) palette.primary else palette.onSurfaceVariant)
        }
    }
    val trailing: @Composable () -> Unit = {
        if (state.uploading) {
            IconButton(onClick = state::cancelUpload) {
                Icon(Icons.Rounded.Close, tr(R.string.group_cancel_upload))
            }
        } else if (busy) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        } else {
            val ready = (text.isNotBlank() || keys.isNotEmpty()) && media?.selecting != true && text.trim().toByteArray().size <= 8192 && targets != null
            action(working, ready) {
                if (working) {
                    send(AgentGroupRequest(action = "stop", group_id = room.id, request_id = room.run_id)) {}
                } else if (ready) {
                    send(AgentGroupRequest(action = "send", group_id = room.id, text = text.trim(),
                        mentions = targets, request_id = state.requestId(keys), revision = room.revision, brief = !discuss)) {
                        avatars.sent(room.id, targets.ifEmpty { room.members }, text)
                        state.sent()
                        picking = false
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (room.stage != "idle" && !working) {
            Row(Modifier.padding(start = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(groupLabel(room.stage),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant)
            }
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
            color = palette.surfaceContainerLow, border = BorderStroke(1.dp, border)) {
            Column {
                media?.Draft(!busy)
                if (picking || selected.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // 失效的点名仍能手动取消，在此之前 groupTargets 会阻止发送。
                        val missing = selected - room.members.toSet()
                        (missing + room.members.filter { picking || it in selected }).forEach { name ->
                            val active = name in selected
                            val customName = room.memberName(avatars, name)
                            val toolLabel = agentName(name)
                            val chipLabel = if (customName.equals(toolLabel, ignoreCase = true)) {
                                "@$toolLabel"
                            } else {
                                "$customName · @$toolLabel"
                            }
                            FilterChip(
                                selected = active, enabled = !busy,
                                onClick = { selected = if (active) selected - name else selected + name },
                                shape = RoundedCornerShape(50),
                                label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { avatars.Portrait(room.id, name, 21.dp) },
                                trailingIcon = if (!active) null else ({
                                    Icon(if (picking && name !in missing) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(14.dp))
                                }),
                            )
                        }
                    }
                }
                // 输入框始终在同一位置组合，折叠和展开工具栏不会重建输入法会话。
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    media?.Picker(!busy)
                    if (!expanded) mention()
                    TextField(
                        value = draft, readOnly = busy,
                        onValueChange = { next ->
                            val listeners = groupTargets(next.text, selected, room.members, aliases)
                            if (listeners != null) {
                                avatars.typing(room.id, listeners.ifEmpty { room.members },
                                    next.text.length - text.length, next.text, next.selection.end)
                            }
                            draft = next
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 112.dp)
                            .padding(horizontal = if (expanded) 4.dp else 0.dp)
                            .onFocusChanged { focused = it.isFocused },
                        textStyle = style, maxLines = 4,
                        placeholder = {
                            Text(tr(if (targets.isNullOrEmpty()) R.string.group_ask else R.string.group_direct),
                                style = style, maxLines = if (expanded) 2 else 1, overflow = TextOverflow.Ellipsis)
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    if (!expanded) trailing()
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
                ) {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        mention()
                        when {
                            targets == null -> Text(tr(R.string.group_unknown), Modifier.weight(1f),
                                style = MaterialTheme.typography.labelMedium, color = palette.error)
                            count == 1 -> Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = palette.surface,
                                    contentColor = palette.onSurfaceVariant,
                                    border = BorderStroke(.5.dp, palette.outlineVariant),
                                ) {
                                    Row(
                                        Modifier.heightIn(min = 32.dp).padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(Icons.Rounded.Visibility, null, Modifier.size(14.dp))
                                        Text(tr(R.string.group_visible), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            else -> Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    onClick = { discuss = !discuss }, enabled = !busy,
                                    modifier = Modifier.semantics {
                                        role = Role.Switch
                                        toggleableState = ToggleableState(discuss)
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = if (discuss) palette.primaryContainer else palette.surface,
                                    contentColor = if (discuss) palette.onPrimaryContainer else palette.onSurfaceVariant,
                                    border = BorderStroke(.5.dp, if (discuss) palette.primary.copy(alpha = .28f) else palette.outlineVariant),
                                ) {
                                    Row(Modifier.heightIn(min = 34.dp).padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(if (discuss) Icons.Rounded.Check else Icons.Rounded.Forum, null, Modifier.size(15.dp))
                                        Text(tr(R.string.group_auto), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                Text(tr(R.string.group_budget, if (!discuss) count else if (sequentialReviews) count * 2 else count + 1),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.onSurface.copy(alpha = 0.72f))
                            }
                        }
                        trailing()
                    }
                }
            }
        }
    }
}
