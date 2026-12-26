package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.*
import dev.ddgrcf.sidekick.motion.behavior.*
import dev.ddgrcf.sidekick.motion.growth.Growth

/** 房间只使用独立的预览实例，避免干扰真实会话中的工作状态和动画。 */
@Composable
internal fun AvatarRoom(
    host: AgentIdentity,
    visit: Visit = remember { Visit() },
    mind: CompanionMind = remember { CompanionMind() },
    groupPeers: List<Pair<String, AgentIdentity>>? = null,
    close: () -> Unit,
) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    val store = LocalAgentIdentities.current
    val session = LocalSessionAvatarKey.current
    val peers = remember(store, session) { groupPeers ?: store?.neighbors(session).orEmpty() }
    var selected by remember(peers) {
        mutableStateOf(if (groupPeers == null) emptyList() else peers.take(SharedRoom.CAPACITY - 1).map { it.first })
    }
    val bridge = LocalAvatarBridgeId.current
    val actors = remember(mind, session, bridge, selected) {
        val now = SystemClock.uptimeMillis()
        val guests = selected.map { id ->
            val guest = AgentAvatarHub.peek(bridge, id)?.director?.mind?.preview(now) ?: CompanionMind()
            id to guest
        }
        listOf(session.ifBlank { "preview" } to mind) + guests
    }
    val members = remember(host, selected, peers) {
        listOf(host) + selected.map { id -> peers.first { it.first == id }.second }
    }
    val cue = LocalAgentAvatarController.current?.work?.cue ?: Cue.NEUTRAL
    var mode by remember { mutableStateOf(Scene.AUTO) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.avatar_room), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = close) { Text(tr(R.string.avatar_room_back)) }
    }
    val cast = remember(members, actors) {
        members.mapIndexed { index, identity ->
            val (id, memory) = actors[index]
            RoomMember(id, identity.motionGrowth ?: Growth(id.hashCode()), memory)
        }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
        CompanionStage(members, mode, cue, cast, visit)
    }
    Text(tr(R.string.avatar_play_hint), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
    Text(
        tr(if (peers.isEmpty()) R.string.avatar_room_empty else R.string.avatar_room_invite),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        peers.forEach { (id, guest) ->
            val picked = id in selected
            FilterChip(
                selected = picked,
                onClick = {
                    selected = if (picked) selected - id else selected + id
                    if (selected.isEmpty() && (mode == Scene.CHAT || mode == Scene.SPAR)) mode = Scene.AUTO
                },
                label = { Text(guest.name) },
                enabled = picked || members.size < SharedRoom.CAPACITY,
                leadingIcon = { AgentAvatar(guest, 24.dp) },
            )
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (choice in Scene.entries) {
            val label = when (choice) {
                Scene.AUTO -> R.string.avatar_auto
                Scene.CHAT -> R.string.avatar_chat
                Scene.SPAR -> R.string.avatar_spar
                Scene.SOLO -> R.string.avatar_solo
            }
            FilterChip(mode == choice, { mode = choice }, { Text(tr(label)) },
                enabled = members.size > 1 || choice == Scene.AUTO || choice == Scene.SOLO)
        }
    }
}
