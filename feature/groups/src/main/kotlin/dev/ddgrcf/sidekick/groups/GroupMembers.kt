package dev.ddgrcf.sidekick.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupMember
import dev.ddgrcf.sidekick.proto.v1.AgentGroupSession

internal fun AgentGroup.memberName(avatars: GroupAvatars, tool: String) =
    profiles.firstOrNull { it.tool == tool }?.name?.takeIf(String::isNotBlank) ?: avatars.name(id, tool)

internal fun AgentGroupMember.sessionIn(sessions: List<AgentGroupSession>) = sessions.firstOrNull {
    it.tool == tool && it.session_id == session_id && it.conversation_id == conversation_id
}

@Composable
internal fun sessionState(state: String) = tr(when (state) {
    "approval" -> R.string.group_member_permission
    "input" -> R.string.group_member_question
    "working" -> R.string.group_member_running
    else -> R.string.group_member_idle
})

@Composable
internal fun memberError(error: String) = tr(when (error) {
    "session_missing" -> R.string.group_member_missing
    "session_busy" -> R.string.group_member_busy
    "session_changed" -> R.string.group_member_changed
    "session_timeout" -> R.string.group_member_timeout
    "session_input", "session_incomplete" -> R.string.group_member_failed
    "input_limit" -> R.string.group_member_input_limit
    "timeout" -> R.string.group_timeout
    else -> R.string.group_error
})

private val modelId = Regex("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}")
private val alias = Regex("""[\p{L}\p{N}_-]*""")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MemberSettings(
    group: String,
    original: AgentGroupMember,
    profiles: List<AgentGroupMember>,
    sessions: List<AgentGroupSession>,
    avatars: GroupAvatars,
    openSession: (AgentGroupSession) -> Unit,
    dismiss: () -> Unit,
    apply: (AgentGroupMember) -> Unit,
) {
    val tool = original.tool
    var profile by remember(original) { mutableStateOf(original) }
    val linked = profile.session_id.isNotEmpty()
    val candidates = sessions.filter { it.tool == tool }
    val session = profile.sessionIn(candidates)
    val models = candidates.flatMap { it.models + it.model }.filter { modelId.matches(it) }.distinct()
    val name = profile.name.trim()
    val validName = alias.matches(name) && name.toByteArray().size <= 48 &&
        (name.isBlank() || (profiles.none { it.tool != tool && it.name.equals(name, true) } &&
            (name.equals(tool, true) || name.lowercase() !in listOf("human", "pi", "codex", "claude"))))
    val validRole = profile.role.trim().toByteArray().size <= 512 && profile.role.none { it.isISOControl() }
    val validModel = linked || profile.model.isBlank() || modelId.matches(profile.model.trim())
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    avatars.Portrait(group, tool, 48.dp)
                    Column {
                        Text(agentName(tool), style = MaterialTheme.typography.titleLarge)
                        Text(tr(R.string.group_member_title), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                OutlinedTextField(profile.name, { profile = profile.copy(name = it) }, Modifier.fillMaxWidth(),
                    singleLine = true, shape = shape, label = { Text(tr(R.string.group_member_name)) },
                    placeholder = { Text(avatars.name(group, tool)) }, isError = !validName)
                if (!validName) Text(tr(R.string.group_member_alias_error), color = colors.error, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(profile.role, { profile = profile.copy(role = it) }, Modifier.fillMaxWidth(),
                    singleLine = true, shape = shape, label = { Text(tr(R.string.group_member_role)) }, isError = !validRole)
                Text(if (validRole) tr(R.string.group_member_assign_hint, agentName(tool)) else tr(R.string.group_member_role_error),
                    style = MaterialTheme.typography.bodySmall, color = if (validRole) colors.onSurfaceVariant else colors.error)
                if (!linked) {
                    OutlinedTextField(profile.model, { profile = profile.copy(model = it) }, Modifier.fillMaxWidth(),
                        singleLine = true, shape = shape, label = { Text(tr(R.string.group_member_model)) },
                        placeholder = { Text(tr(R.string.group_member_model_default)) }, isError = !validModel)
                    if (models.isNotEmpty() || profile.model.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (listOf("") + models).forEach { id ->
                                FilterChip(selected = profile.model == id, onClick = { profile = profile.copy(model = id) },
                                    label = { Text(id.ifEmpty { tr(R.string.group_member_id_default) }) })
                            }
                        }
                    }
                    Text(tr(if (validModel) R.string.group_member_model_hint else R.string.group_member_model_error),
                        style = MaterialTheme.typography.bodySmall, color = if (validModel) colors.onSurfaceVariant else colors.error)
                }
                HorizontalDivider(thickness = 0.5.dp)
                Text(tr(if (linked) R.string.group_member_linked else R.string.group_member_link),
                    style = MaterialTheme.typography.titleSmall)
                if (linked) {
                    if (session == null) Text(tr(R.string.group_member_missing), color = colors.error)
                    else {
                        SessionChoice(session, tr(R.string.group_member_enter)) { openSession(session) }
                        Text(tr(R.string.group_member_bound_hint), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton({ profile = profile.copy(session_id = "", conversation_id = "") }) {
                        Text(tr(R.string.group_member_unlink))
                    }
                } else if (candidates.isEmpty()) {
                    Text(tr(R.string.group_member_no_session), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                } else {
                    Text(tr(R.string.group_member_link_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    candidates.forEach { item ->
                        SessionChoice(item, tr(R.string.group_member_link_to, item.title.ifEmpty { agentName(tool) })) {
                            profile = profile.copy(session_id = item.session_id, conversation_id = item.conversation_id)
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(dismiss, shape = shape, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr(R.string.group_dismiss)) }
                Button({ apply(profile.copy(name = name, role = profile.role.trim(), model = if (linked) "" else profile.model.trim())) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = shape, enabled = validName && validRole && validModel) {
                    Text(tr(R.string.group_member_apply))
                }
            }
        }
    }
}

@Composable
private fun SessionChoice(session: AgentGroupSession, action: String, select: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = action, onClick = select).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Forum, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(session.title.ifBlank { agentName(session.tool) }, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(sessionState(session.state), session.model).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ChevronRight, action, Modifier.size(20.dp))
        }
    }
}
