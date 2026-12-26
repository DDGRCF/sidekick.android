package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.*
import dev.ddgrcf.sidekick.motion.behavior.*
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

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
    RoomStage(members, mode, cue, cast, visit)
    Text(tr(if (peers.isEmpty()) R.string.avatar_room_empty else R.string.avatar_room_invite),
        style = MaterialTheme.typography.bodySmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        peers.forEach { (id, guest) ->
            val picked = id in selected
            FilterChip(
                selected = picked,
                onClick = { selected = if (picked) selected - id else selected + id },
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

private class RoomActor(actor: AgentIdentity) {
    val character = PixelStack.character(actor.portrait, actor.motionGrowth)
    val track = MotionTrack()
    val bitmap = Bitmap.createBitmap(PixelStack.RESOLUTION, PixelStack.RESOLUTION, Bitmap.Config.ARGB_8888)
    val image = bitmap.asImageBitmap()
    var frame by mutableIntStateOf(0)
    var shift by mutableFloatStateOf(0f)
}

@Composable
private fun RoomStage(
    members: List<AgentIdentity>, mode: Scene, cue: Cue, cast: List<RoomMember>, visit: Visit,
) {
    val actors = remember(members) { members.map(::RoomActor) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycle == Lifecycle.State.RESUMED && ValueAnimator.areAnimatorsEnabled()
    var moves by remember(cast, mode) {
        mutableStateOf(List(cast.size) { Performance("idle") }, neverEqualPolicy())
    }
    var status by remember(cast) { mutableStateOf(emptyList<String>()) }
    // 每轮共用一个时钟和像素数组，错开重绘以免同时阻塞界面。
    LaunchedEffect(actors, mode, cue, active, cast, visit) {
        val room = RoomSession(cast, visit)
        val n = PixelStack.RESOLUTION
        val pixels = IntArray(n * n)
        val start = SystemClock.uptimeMillis()
        var index = 0
        var turn = -1
        do {
            val now = SystemClock.uptimeMillis()
            val elapsed = now - start
            val current = (elapsed / SharedRoom.BEAT_MS).toInt()
            if (current != turn) {
                turn = current
                moves = room.step(mode, cue, turn, now)
                status = cast.mapIndexed { i, member ->
                    val feeling = member.mind.feeling(now)
                    actors[i].track.feeling = feeling
                    if (i == 0) feeling.label()
                    else feeling.label() + " · " + visit.bond(cast[0].id, member.id).level.label()
                }
            }
            val actor = actors[index]
            val move = moves[index]
            val local = elapsed % SharedRoom.BEAT_MS
            val u = (local / 1200f).coerceIn(0f, 1f)
            val reach = sin(PI.toFloat() * u)
            actor.shift = if (active) move.approach * reach * reach else 0f
            val pose = actor.track.sample(actor.character, move.action, now,
                StackInteraction(lookX = move.approach * 2f), index * 431L, local, reduced = !active)
            PixelStack.render(actor.character, pose, pixels)
            actor.bitmap.setPixels(pixels, 0, n, 0, 0, n, n)
            actor.frame++
            index = (index + 1) % actors.size
            if (active) delay(72L / actors.size)
        } while (active || index != 0)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        actors.forEachIndexed { i, actor ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(moves[i].line?.let { tr(it.resource()) }.orEmpty(),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Canvas(Modifier.size(96.dp).graphicsLayer { translationX = size.width * actor.shift }) {
                    if (actor.frame > 0) drawImage(actor.image, dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                        filterQuality = FilterQuality.None)
                }
                Text(members[i].name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge)
                Text(status.getOrNull(i).orEmpty(), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun Line.resource() = when (this) {
    Line.HELLO -> R.string.avatar_hello
    Line.DISCOVER -> R.string.avatar_discover
    Line.FINISHED -> R.string.avatar_finished
    Line.STUCK -> R.string.avatar_stuck
    Line.BREAK -> R.string.avatar_break
    Line.READY -> R.string.avatar_ready
    Line.LISTEN -> R.string.avatar_listen
    Line.CHEER -> R.string.avatar_cheer
    Line.HELP -> R.string.avatar_help
    Line.TEA -> R.string.avatar_tea
    Line.GO -> R.string.avatar_go
    Line.AGAIN -> R.string.avatar_again
    Line.TOGETHER -> R.string.avatar_together
    Line.WELCOME -> R.string.avatar_welcome
    Line.COMFORT -> R.string.avatar_comfort
    Line.REMATCH -> R.string.avatar_rematch
    Line.SNACK -> R.string.avatar_snack
    Line.SHARE -> R.string.avatar_share
}
