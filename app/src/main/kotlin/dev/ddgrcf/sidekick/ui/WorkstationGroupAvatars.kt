package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.groups.GroupAvatars
import dev.ddgrcf.sidekick.groups.activeMembers
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.AgentGroup

/** 一个群内每位伙伴有自己的控制器。只有顶栏实时渲染，历史消息复用静态头像。 */
internal class WorkstationGroupAvatars(
    private val bridge: String,
    private val store: AgentIdentities,
) : GroupAvatars {
    private data class Edit(val tool: String, val room: Boolean = false)
    private var editing by mutableStateOf<Edit?>(null)

    private fun defaultMember(tool: String) =
        defaultAgentIdentity(tool).copy(name = tool.replaceFirstChar { it.uppercase() })

    private fun identity(group: String, tool: String) =
        store.getOrNull(AvatarSession.member(group, tool), tool) ?: defaultMember(tool)

    private fun controller(group: String, tool: String) =
        AgentAvatarHub.controller(bridge, AvatarSession.member(group, tool))

    override fun name(group: String, tool: String) = identity(group, tool).name

    override fun typing(group: String, tools: List<String>, delta: Int, text: String, cursor: Int) {
        tools.forEach { controller(group, it).onType(delta, text, cursor) }
    }

    override fun sent(group: String, tools: List<String>, text: String) {
        tools.forEach { controller(group, it).onSend(text) }
    }

    override fun forget(group: String, tools: List<String>) {
        tools.forEach {
            val key = AvatarSession.member(group, it)
            store.clear(key)
            AgentAvatarHub.forget(bridge, key)
        }
    }

    @Composable
    override fun Portrait(group: String, tool: String, size: Dp, edit: Boolean) {
        val who = identity(group, tool)
        val enabled = edit && group.isNotEmpty()
        val modifier = if (enabled) Modifier
            .testTag("group_profile_$tool")
            .semantics { contentDescription = who.name }
            .clickable(onClickLabel = tr(R.string.agent_avatar_edit)) { editing = Edit(tool) }
        else Modifier
        AgentAvatar(who, size, modifier = modifier, badgeTool = tool.takeIf { size >= 36.dp })
    }

    @Composable
    override fun Header(room: AgentGroup) {
        val active = remember(room.id, room.revision) { room.activeMembers() }
        DisposableEffect(room.id) {
            onDispose { editing = null }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            room.members.forEach { tool ->
                key(tool) { LiveMember(room, tool, tool in active) }
            }
            IconButton({ room.members.firstOrNull()?.let { editing = Edit(it, room = true) } }) {
                Icon(Icons.Rounded.Home, tr(R.string.avatar_room))
            }
        }
        val target = editing ?: return
        if (target.tool !in room.members) {
            LaunchedEffect(target) { editing = null }
            return
        }
        key(room.id, target.tool, room.members) { Editor(room, target) }
    }

    @Composable
    private fun LiveMember(room: AgentGroup, tool: String, working: Boolean) {
        val who = identity(room.id, tool)
        val live = remember(room.id, tool) { controller(room.id, tool) }
        val view = LocalView.current
        val replied = room.posts.lastOrNull { it.author == tool }
        LaunchedEffect(working, room.run_id, replied?.seq) {
            val now = SystemClock.uptimeMillis()
            if (working && !live.prevRunningState) live.turnStartMs = now
            live.director.mind.work(working, now)
            if (live.prevRunningState && !working) {
                if (room.stage in listOf("stopped", "interrupted") || replied?.kind == "error") {
                    live.director.onInterrupted(now)
                } else {
                    live.director.onTurnFinished(now - live.turnStartMs, now)
                }
                live.touchWake()
            }
            live.prevRunningState = working
        }
        DisposableEffect(live) {
            onDispose {
                live.director.mind.work(false, SystemClock.uptimeMillis())
                live.prevRunningState = false
            }
        }
        Box(
            Modifier.size(width = 42.dp, height = 48.dp).testTag("group_member_$tool")
                .pointerInput(live) {
                    awaitEachGesture {
                        val point = awaitFirstDown(requireUnconsumed = false).position
                        live.followTouch(point.x / size.width, point.y / size.height)
                    }
                }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                    onClickLabel = tr(R.string.agent_avatar_poke),
                    onLongClickLabel = tr(R.string.agent_avatar_edit),
                    onClick = { if (live.tap()) SidekickHaptics.tick(view) else SidekickHaptics.click(view) },
                    onDoubleClick = { live.doubleTap(); SidekickHaptics.click(view) },
                    onLongClick = { SidekickHaptics.tick(view); editing = Edit(tool) },
                )
                .semantics { contentDescription = who.name + " · " + tr(R.string.agent_avatar_gesture_hint) },
            contentAlignment = Alignment.Center,
        ) {
            AgentAvatar(who, 36.dp, phase = if (working) "thinking" else "still",
                controller = live, badgeTool = tool)
        }
    }

    @Composable
    private fun Editor(room: AgentGroup, target: Edit) {
        val session = AvatarSession.member(room.id, target.tool)
        val live = controller(room.id, target.tool)
        val custom = store.getOrNull(session, target.tool)
        val peers = room.members.filterNot { it == target.tool }.map {
            AvatarSession.member(room.id, it) to identity(room.id, it)
        }
        CompositionLocalProvider(
            LocalAgentIdentities provides store,
            LocalAvatarBridgeId provides bridge,
            LocalSessionAvatarKey provides session,
            LocalAgentAvatarController provides live,
        ) {
            AgentAvatarEditor(
                original = custom ?: defaultMember(target.tool), hasCustom = custom != null,
                groupPeers = peers, openRoom = target.room, dismiss = { editing = null },
                save = { updated, visit ->
                    store.save(session, updated, visit)
                    editing = null
                },
                clear = {
                    live.director.mind.reset()
                    live.work.prompt("")
                    store.clear(session)
                    editing = null
                },
            )
        }
    }
}
