package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.groups.GroupAvatars
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.motion.growth.Activity

/** 聊天中只渲染消息头像。编辑器在列表外管理，滚动回收消息时不会关闭。 */
internal class WorkstationGroupAvatars(
    private val bridge: String,
    private val store: AgentIdentities,
) : GroupAvatars {
    private var editing by mutableStateOf<String?>(null)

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
            .clickable(onClickLabel = tr(R.string.agent_avatar_edit)) { editing = tool }
        else Modifier
        AgentAvatar(who, size, modifier = modifier, badgeTool = tool.takeIf { size >= 36.dp })
    }

    @Composable
    override fun MemberEditor(room: AgentGroup, active: Set<String>) {
        DisposableEffect(room.id) { onDispose { editing = null } }
        for (tool in room.members) key(tool) {
            BindMemberWork(room, tool, controller(room.id, tool), tool in active)
        }
        val target = editing ?: return
        if (target !in room.members) {
            LaunchedEffect(target) { editing = null }
            return
        }
        key(room.id, target, room.members) { Editor(room, target) }
    }

    @Composable
    private fun BindMemberWork(room: AgentGroup, tool: String, live: AgentAvatarController, working: Boolean) {
        val replied = room.posts.lastOrNull { it.author == tool }
        var before by remember(live) { mutableLongStateOf(replied?.seq ?: -1L) }
        LaunchedEffect(working, room.run_id, replied?.seq) {
            val now = SystemClock.uptimeMillis()
            if (working && !live.prevRunningState) {
                before = replied?.seq ?: -1L
                live.turnStartMs = now
            }
            live.director.mind.work(working, now)
            if (live.prevRunningState && !working) {
                if (room.stage in listOf("stopped", "interrupted") || replied?.kind == "error") {
                    live.director.onInterrupted(now)
                } else {
                    live.director.onTurnFinished(now - live.turnStartMs, now)
                    if (replied != null && replied.seq > before && replied.text.isNotBlank()) {
                        store.learn(AvatarSession.member(room.id, tool), tool, Activity.BOND)
                    }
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
    }

    @Composable
    private fun Editor(room: AgentGroup, target: String) {
        val session = AvatarSession.member(room.id, target)
        val live = controller(room.id, target)
        val custom = store.getOrNull(session, target)
        val peers = room.members.filterNot { it == target }.map {
            AvatarSession.member(room.id, it) to identity(room.id, it)
        }
        CompositionLocalProvider(
            LocalAgentIdentities provides store,
            LocalAvatarBridgeId provides bridge,
            LocalSessionAvatarKey provides session,
            LocalAgentAvatarController provides live,
        ) {
            AgentAvatarEditor(
                original = custom ?: defaultMember(target), hasCustom = custom != null,
                groupPeers = peers, dismiss = { editing = null },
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
