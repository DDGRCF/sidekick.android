package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.*
import dev.ddgrcf.sidekick.motion.behavior.Visit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private data class RoomTouch(val point: Offset = Offset.Zero, val index: Int? = null)

/** 唯一的动画循环串行读输入和绘制，主线程只提交完成的画面。 */
@Composable
internal fun CompanionStage(
    members: List<AgentIdentity>, mode: Scene, cue: Cue, cast: List<RoomMember>, visit: Visit,
) {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = state == Lifecycle.State.RESUMED
    val reduced = !ValueAnimator.areAnimatorsEnabled()
    val field = remember(cast, visit, reduced) { Playroom(cast, visit, reduced) }
    val painter = remember(members) { RoomRenderer(members.map { PixelStack.character(it.portrait, it.motionGrowth) }) }
    val touches = remember(field) { Channel<RoomTouch>(Channel.CONFLATED) }
    val bitmap = remember { Bitmap.createBitmap(Playroom.WIDTH, Playroom.HEIGHT, Bitmap.Config.ARGB_8888) }
    val image = remember { bitmap.asImageBitmap() }
    var frame by remember(field) { mutableIntStateOf(0) }
    var label by remember(field) { mutableStateOf("") }
    val view = LocalView.current
    val hint = tr(R.string.avatar_play_hint)
    val currentCue by rememberUpdatedState(cue)
    // 旧循环取消时，后台的同步绘制可能还未返回。共用的画布和关节必须等它交还。
    val frameOwner = remember { Mutex() }
    LaunchedEffect(field, painter, mode, resumed, reduced) {
        if (!resumed) return@LaunchedEffect
        frameOwner.withLock {
            var previous = SystemClock.uptimeMillis()
            var hideLabel = 0L
            var wait = false
            label = ""
            while (true) {
                val touch = if (wait) {
                    val beat = previous + field.untilBeatMs
                    val deadline = if (label.isEmpty()) beat else minOf(beat, hideLabel)
                    withTimeoutOrNull((deadline - SystemClock.uptimeMillis()).coerceAtLeast(1L)) {
                        touches.receive()
                    }
                } else touches.tryReceive().getOrNull()
                val now = SystemClock.uptimeMillis()
                field.advance(now - previous, mode, currentCue, now)
                if (touch != null) {
                    val p = touch.point
                    val i = touch.index?.also { field.poke(it) } ?: painter.touch(field, p.x, p.y)
                    if (i == null) {
                        field.toss(p.x, p.y)
                        label = ""
                    } else {
                        val feeling = cast[i].mind.feeling(now).label()
                        val bond = if (i == 0) "" else " · " + visit.bond(cast.first().id, cast[i].id).level.label()
                        label = members[i].name + " · " + feeling + bond
                        hideLabel = now + 1700
                    }
                    SidekickHaptics.tick(view)
                }
                if (now >= hideLabel) label = ""
                previous = now
                // 静态模式仅更新计时和关系，不重复绘制未改变的位图。
                if (wait && touch == null) continue
                val pixels = withContext(Dispatchers.Default) { painter.render(field, now, reduced = reduced) }
                bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                frame++
                wait = reduced
                if (!reduced) delay(maxOf(8L, 40L - (SystemClock.uptimeMillis() - now)))
            }
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(Playroom.WIDTH.toFloat() / Playroom.HEIGHT)) {
        Canvas(
            Modifier.matchParentSize().testTag(if (frame == 0) "room_loading" else "room_playfield")
                .pointerInput(field) {
                    detectTapGestures { p ->
                        val point = Offset(p.x * Playroom.WIDTH / size.width, p.y * Playroom.HEIGHT / size.height)
                        touches.trySend(RoomTouch(point))
                    }
                }.semantics {
                    contentDescription = hint
                    customActions = members.mapIndexed { index, member ->
                        CustomAccessibilityAction(member.name) { touches.trySend(RoomTouch(index = index)).isSuccess }
                    }
                    onClick { touches.trySend(RoomTouch(Offset(180f, 193f))).isSuccess }
                },
        ) {
            if (frame > 0) drawImage(image, dstSize = IntSize(size.width.toInt(),size.height.toInt()),
                filterQuality = FilterQuality.None)
        }
        if (label.isNotEmpty()) Surface(
            Modifier.align(Alignment.BottomCenter).padding(6.dp), color = Color(0xDF261D31),
            shape = RoundedCornerShape(20.dp),
        ) {
            Text(label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = Color(0xFFFFEDBC),
                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
