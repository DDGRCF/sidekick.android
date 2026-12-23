// 2026-12-23 长按拖放整理会话，目标停留后松手提交。
package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.core.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.Crossfade
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.core.store.SessionEntity
import kotlinx.coroutines.delay
import kotlin.math.abs

/** 邻行和拖动层采用相同的减速曲线。 */
internal val ProjectEasing = CubicBezierEasing(.22f, .08f, .22f, 1f)

/** 名称按先拿起的会话生成，编号也计算在输入上限内。 */
internal fun projectTitle(title: String, projects: List<ConversationProject>): String {
    val base = title.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: "新工程"

    var number = 1
    while (true) {
        val suffix = if (number == 1) "" else " ($number)"
        val name = base.take(36 - suffix.length).dropLastWhile { it.isHighSurrogate() }.trimEnd() + suffix
        if (projects.none { it.name.equals(name, true) }) return name
        number++
    }
}

/** 同一行改了归属时，旧的松手确认作废。 */
internal data class ProjectDrop(val row: String, val folder: String?, val other: String?, val name: String, val remove: Boolean = false, val insert: InsertAt? = null)

/** 以拖起之前的轮廓判定进出，收拢后的尺寸不会改变命中区。 */
internal data class DragGroup(val id: String, val top: Float, val bottom: Float,
    val members: Set<String>, val dissolve: Boolean) {
    /** 横向以行被拉出的距离为准，纵向以指尖离开原区域为准。 */
    fun outside(y: Float, dx: Float, threshold: Float, margin: Float, leaving: Boolean): Boolean {
        val pad = if (leaving) -margin else margin
        return y < top - pad || y > bottom + pad || abs(dx) >= threshold + pad
    }
}

/** 分段缓动保持首尾速度为零。 */
internal fun motionPart(t: Float, start: Float, end: Float): Float {
    val x = ((t - start) / (end - start)).coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/** 收回成员占位后再淡出工程，拉回时同一条曲线反向播放。 */
internal fun Modifier.departure(drag: ProjectDrag, key: String): Modifier {
    val group = drag.group ?: return this

    val header = key == "folder:${group.id}" && group.dissolve
    val member = key == drag.source?.sid
    if (!header && !member) return this
    val progress = drag.departure
    return layout { measurable, constraints ->
        val item = measurable.measure(constraints)
        val shrink = if (header) motionPart(progress.value, .42f, 1f) else motionPart(progress.value, 0f, .48f)
        val height = (item.height * (1f - shrink)).roundToInt()
        layout(item.width, height) {
            item.placeWithLayer(0, (height - item.height) / 2) {
                if (header) {
                    val pull = motionPart(progress.value, .08f, .62f)
                    transformOrigin = TransformOrigin(ProjectCenter.toPx() / size.width.coerceAtLeast(1f), .5f)
                    scaleX = 1f - .22f * pull
                    scaleY = scaleX
                    alpha = 1f - motionPart(progress.value, .44f, .98f)
                } else alpha = 1f - motionPart(progress.value, 0f, .2f)
            }
        }
    }
}

/** 长按由行识别，列表追踪手指，源行滚出屏幕后拖动仍可继续。 */
@Stable
internal class ProjectDrag {
    var source by mutableStateOf<DraggedRow?>(null)
    var finger by mutableStateOf(Offset.Zero)
    var moving by mutableStateOf(false)
    var target by mutableStateOf<ProjectDrop?>(null)
    var ready by mutableStateOf<ProjectDrop?>(null)
    var group by mutableStateOf<DragGroup?>(null)
    var previousBlocks = emptyList<ProjectBlock>()
    var holdLayout by mutableStateOf(false)
    var departure by mutableStateOf(Animatable(0f))
    var settle by mutableStateOf(Animatable(0f))
    var coverStart: Float? = null
    var coverEnd by mutableStateOf<Float?>(null)
    var touch = Offset.Zero
    var tracking = false
    var down = Offset.Zero
    var origin = 0f
    var landing by mutableStateOf<String?>(null)
    var merging = false
    var generation by mutableIntStateOf(0)
    var edgeSpeed by mutableFloatStateOf(0f)

    /** 按下位置保留在原行内，拖起时不居中、不切换布局。 */
    fun lift(row: DraggedRow, list: LazyListState, blocks: List<ProjectBlock>, expanded: String) {
        val item = list.layoutInfo.visibleItemsInfo.find { it.key == row.sid } ?: return
        down = touch
        finger = touch
        previousBlocks = blocks
        holdLayout = false
        departure = Animatable(0f)
        settle = Animatable(0f)
        coverStart = null
        coverEnd = null
        group = blocks.find { it.folder?.id == expanded && row.session != null && row.session in it.rows }?.let { block ->
            val folder = requireNotNull(block.folder)
            val ids = block.rows.mapTo(mutableSetOf()) { it.sid }
            val visible = list.layoutInfo.visibleItemsInfo
            val top = visible.find { it.key == "folder:${folder.id}" }?.offset?.toFloat() ?: 0f
            val bottom = visible.find { it.key == block.rows.last().sid }?.let { (it.offset + it.size).toFloat() }
                ?: list.layoutInfo.viewportSize.height.toFloat()
            DragGroup(folder.id, top, bottom, ids, folder.automatic && folder.members.size <= 2)
        }
        origin = item.offset.toFloat()
        landing = null
        generation++
        source = row
    }

    /** 切换目标立即撤销确认，即使一帧之内离开再返回也重新计时。 */
    fun hover(next: ProjectDrop?) {
        if (target != next) {
            target = next
            ready = null
        }
    }

    /** 取消和正常松手都不留下悬浮层。 */
    fun finish(destination: String?, list: LazyListState) {
        tracking = false
        edgeSpeed = 0f
        if (source != null && landing == null) {
            holdLayout = destination != null && group != null && target?.remove == true
            val visible = list.layoutInfo.visibleItemsInfo
            if (destination != null && visible.none { it.key == destination }) {
                coverStart = visible.find { it.key == target?.row }?.offset?.toFloat()
            }
            merging = destination != null && destination != source?.sid
            landing = destination ?: source?.sid
        }
        moving = false
        hover(null)
    }
}

/** 用列表本地坐标命中，避免状态栏、搜索栏和错误横幅改变偏移。 */
@Composable
internal fun projectGestures(
    drag: ProjectDrag, list: LazyListState, resolve: (DraggedRow, String) -> ProjectDrop?,
    insert: (DraggedRow, String, Boolean, Boolean) -> ProjectDrop?,
    menu: (DraggedRow) -> Unit, drop: (DraggedRow, ProjectDrop) -> String,
): Modifier {
    val resolveNow by rememberUpdatedState(resolve)
    val insertion by rememberUpdatedState(insert)
    val openMenu by rememberUpdatedState(menu)
    val commit by rememberUpdatedState(drop)
    val view = LocalView.current
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    val detach = with(LocalDensity.current) { 66.dp.toPx() }
    val margin = with(LocalDensity.current) { 6.dp.toPx() }
    val leaving = drag.target?.remove == true || drag.holdLayout
    LaunchedEffect(leaving, drag.generation, drag.holdLayout) {
        val anim = drag.departure
        val to = if (leaving) 1f else 0f
        if (anim.value != to) {
            val duration = if (drag.group?.dissolve == true) 470 else 320
            anim.animateTo(to, tween((duration * abs(anim.value - to)).roundToInt().coerceAtLeast(1), easing = LinearEasing))
        }
        if (drag.departure === anim && drag.holdLayout) {
            drag.group = null
            drag.holdLayout = false
        }
    }
    fun hit(): ProjectDrop? {
        val s = drag.source ?: return null
        val p = drag.finger
        val layout = list.layoutInfo
        if (p.x !in 0f..layout.viewportSize.width.toFloat() || p.y !in 0f..layout.viewportSize.height.toFloat()) return null
        val group = drag.group
        val dx = p.x - drag.down.x
        val dy = p.y - drag.down.y
        val outside = group?.outside(p.y, dx, detach, margin, drag.target?.remove == true) == true
        val items = layout.visibleItemsInfo.filter { it.key is String && it.size > 0 }
        val item = items.firstOrNull { p.y >= it.offset && p.y < it.offset + it.size }
        val key = item?.key as? String
        if (outside) {
            // 拖出后只参考仍然可见的外层行，收起后的源行不能再作为参照。
            val other = key?.let { resolveNow(s, it) }
            if (other?.folder != null && other.folder != group?.id && abs(dx) < detach &&
                item != null && abs(p.y - item.offset - item.size / 2f) < item.size * .22f) return other
            val nearest = items.filter { it.key != s.sid }.minByOrNull { abs(p.y - it.offset - it.size / 2f) }
            if (nearest != null) {
                insertion(s, nearest.key as String, p.y >= nearest.offset + nearest.size / 2f, true)?.let { return it }
            }
            return resolveNow(s, "")
        }
        if (item == null || key == null) {
            val nearest = items.minByOrNull { abs(p.y - it.offset - it.size / 2f) } ?: return null
            return insertion(s, nearest.key as String, p.y >= nearest.offset + nearest.size / 2f, false)
        }
        if (key == s.sid) return null
        val fraction = (p.y - item.offset) / item.size
        // 会话中央保留合并区；工程本身和同组成员可在整行换位。
        if (fraction < .28f || fraction > .72f || group != null || s.block != null) {
            val after = if (fraction in 0.28f..0.72f) dy > 0 else fraction > .5f
            insertion(s, key, after, false)?.let { return it }
        }
        return if (group == null && s.session != null) resolveNow(s, key) else null
    }
    fun update() {
        val p = drag.finger
        val bounds = list.layoutInfo.viewportSize
        val next = hit()
        drag.edgeSpeed = when {
            (drag.group != null && next?.insert == null) || p.y !in 0f..bounds.height.toFloat() || p.x !in 0f..bounds.width.toFloat() -> 0f
            p.y < edge && list.canScrollBackward -> p.y - edge
            p.y > bounds.height - edge && list.canScrollForward -> p.y - bounds.height + edge
            else -> 0f
        }
        drag.hover(if (drag.edgeSpeed == 0f || next?.insert != null) next else null)
    }
    // 仅在边缘逐帧滚动，速度取决于停留深度，不随屏幕刷新率改变。
    val scrolling by remember(drag) { derivedStateOf { drag.edgeSpeed != 0f } }
    LaunchedEffect(scrolling) {
        if (!scrolling) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (drag.moving && drag.edgeSpeed != 0f) {
            val now = withFrameNanos { it }
            val seconds = (now - last).coerceAtMost(32_000_000L) / 1e9f
            last = now
            list.scrollBy(drag.edgeSpeed * 8f * seconds)
            if (drag.moving) update()
        }
    }
    LaunchedEffect(drag.target) {
        val target = drag.target ?: return@LaunchedEffect
        if (!target.remove && target.insert == null) delay(175)
        if (target == drag.target && hit() == target) {
            drag.ready = target
            SidekickHaptics.tick(view)
        }
    }
    return Modifier.pointerInput(drag, list) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            drag.touch = down.position
            drag.tracking = true
            var destination: String? = null
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    val source = drag.source?.takeIf { drag.landing == null }
                    if (source != null) {
                        // 收拢动画会改变行坐标。手指没有再移动时，沿用用户看到的插入线。
                        val shown = drag.target?.takeIf {
                            it.insert != null && !change.pressed && change.position == drag.finger
                        }
                        drag.finger = change.position
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) drag.moving = true
                        if (drag.moving && shown == null) update()
                        if (!change.pressed) {
                            if (!drag.moving) openMenu(source)
                            else {
                                val candidate = shown ?: hit()
                                if (candidate != null && (candidate.remove || candidate.insert != null || candidate == drag.ready)) {
                                    destination = commit(source, candidate)
                                }
                            }
                        }
                        change.consume()
                    }
                    if (!change.pressed) break
                }
            } finally {
                if (drag.landing == null) drag.finish(destination, list) else drag.tracking = false
            }
        }
    }
}

/** 复用原行，指针移动只更新图层。释放后沿当前位置收进工程或回到列表。 */
@Composable
internal fun BoxScope.ProjectDragPreview(drag: ProjectDrag, list: LazyListState, grouped: Boolean,
    content: @Composable () -> Unit) {
    val generation = drag.generation
    val landing = drag.landing
    val lift = remember(generation) { Animatable(0f) }
    val settle = drag.settle
    var end by remember(generation) { mutableStateOf(Offset.Zero) }
    val target = drag.target
    val ready = drag.ready
    val focus by animateFloatAsState(if ((target != null && target.insert == null && !target.remove) || (landing != null && drag.merging)) 1f else 0f, spring(.9f, 350f))
    LaunchedEffect(generation) { lift.animateTo(1f, spring(.84f, 450f)) }
    LaunchedEffect(landing, generation, drag.holdLayout) {
        if (landing == null || drag.holdLayout) return@LaunchedEffect
        withFrameNanos { }
        val bounds = list.layoutInfo
        val item = bounds.visibleItemsInfo.find { it.key == landing }
        val top = item?.offset?.toFloat() ?: drag.coverStart ?: drag.origin.coerceIn(0f, bounds.viewportSize.height.toFloat())
        end = Offset(0f, top)
        drag.coverEnd = top
        settle.animateTo(1f, tween(if (drag.merging) 395 else 350, easing = ProjectEasing))
        if (drag.generation == generation) {
            drag.source = null
            drag.landing = null
            drag.group = null
            drag.previousBlocks = emptyList()
        }
    }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().clearAndSetSemantics { }.graphicsLayer {
        val t = settle.value
        val raised = lift.value * (1f - t)
        val delta = drag.finger - drag.down
        val merge = if (drag.merging && landing != null) t else 0f
        val start = Offset(delta.x, drag.origin + delta.y)
        val coverY = drag.coverStart?.let { it + (end.y - it) * t } ?: end.y
        val destination = if (drag.merging) Offset(0f, coverY) else end
        val position = start + (destination - start) * t
        translationX = position.x - (size.width * .5f - ProjectCenter.toPx()) * merge
        translationY = position.y - 12.dp.toPx() * 4f * merge * (1f - merge)
        scaleX = 1f - raised * (.035f + .10f * focus) - merge * .86f
        scaleY = scaleX
        transformOrigin = TransformOrigin.Center
        val handoff = if (drag.merging) motionPart(t, .58f, 1f) else motionPart(t, .89f, 1f)
        alpha = (1f - .25f * focus * raised) * (1f - handoff)
        shadowElevation = 10.dp.toPx() * raised
        shape = RoundedCornerShape((18f * raised + 24f * merge).dp)
        clip = true
    }) {
        Surface(color = lerp(colors.background, colors.surfaceContainerHigh, .48f)) { content() }
    }
    if (drag.moving) {
        val insert = target?.insert
        if (insert != null) {
            val ink = colors.primary
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val row = list.layoutInfo.visibleItemsInfo.find { it.key == target.row } ?: return@Canvas
                val edge = row.offset + if (insert.after) row.size else 0
                val y = edge.toFloat().coerceIn(0f, size.height)
                val pad = 14.dp.toPx()
                drawLine(ink, Offset(pad, y), Offset(size.width - pad, y), 2.5.dp.toPx())
                drawCircle(ink, 4.dp.toPx(), Offset(pad, y))
                drawCircle(ink, 4.dp.toPx(), Offset(size.width - pad, y))
            }
        }
        val hint = when {
            target?.insert != null -> if (target.remove) "松手移出工程并放在此处" else "松手放在此处"
            ready?.remove == true -> "松手移出工程"
            ready?.folder != null -> "松手加入 · ${ready.name}"
            ready != null -> "松手新建工程 · ${ready.name}"
            target?.remove == true -> "移出工程"
            target != null -> "停留片刻确认"
            drag.source?.block != null -> "拖到目标位置调整工程顺序"
            grouped -> "横向拖出工程，或拖到其他工程"
            else -> "拖到其他会话或工程上"
        }
        Surface(Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp, vertical = 20.dp),
            shape = RoundedCornerShape(28.dp), color = colors.inverseSurface.copy(alpha = .94f)) {
            Crossfade(hint, animationSpec = tween(110)) {
                Text(it, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge,
                    color = colors.inverseOnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** 从左侧图标的圆环扩成整行胶囊，离开反向收回。展开时连续绘制上下两端圆角。 */
@Composable
internal fun Modifier.projectFrame(drag: ProjectDrag, key: String, grouped: Boolean = false,
    first: Boolean = false, last: Boolean = false, tint: String? = null): Modifier {
    val color by androidx.compose.animation.animateColorAsState(projectColor(tint))
    val focus = drag.target?.row == key && drag.target?.insert == null
    val lift = drag.source?.sid == key
    val bloom by animateFloatAsState(if (focus) 1f else 0f,
        tween(if (focus) 215 else 175, easing = FastOutSlowInEasing))
    val confirm by animateFloatAsState(if (drag.ready?.row == key) 1f else 0f, spring(stiffness = 420f))
    val group by animateFloatAsState(if (grouped) 1f else 0f, tween(240))
    val raised by animateFloatAsState(if (lift) 1f else 0f, tween(if (lift) 90 else 0))
    val room by animateFloatAsState(if (focus) 1f else 0f, spring(.9f, 380f))
    return graphicsLayer {
        val t = drag.settle.value
        val hide = if (lift) raised * (1f - motionPart(t, .89f, 1f)) else 0f
        alpha = 1f - hide
        val old = drag.coverStart
        val final = drag.coverEnd
        val follow = if (key == drag.landing && old != null && final != null) (old - final) * (1f - t) else 0f
        translationY = 8.dp.toPx() * room + follow
        scaleX = 1f - hide * .035f
        scaleY = scaleX
    }.drawWithContent {
        drawContent()
        val closing = drag.group
        val outline = if (closing?.dissolve == true && (key in closing.members || key == "folder:${closing.id}"))
            group * (1f - motionPart(drag.departure.value, .1f, .57f)) else group
        if (outline > 0f) {
            val r = 22.dp.toPx()
            val top = if (first) 2.dp.toPx() else -r
            val bottom = size.height + if (last) -2.dp.toPx() else r
            val pos = Offset(7.dp.toPx(), top)
            val width = if (first) ProjectIconSlot.toPx() + (size.width - 14.dp.toPx() - ProjectIconSlot.toPx()) * outline else size.width - 14.dp.toPx()
            val area = Size(width, bottom - top)
            clipRect {
                drawRoundRect(color.copy(alpha = .055f * outline), pos, area, CornerRadius(r))
                drawRoundRect(color.copy(alpha = .22f * outline), pos, area, CornerRadius(r), style = Stroke(1.dp.toPx()))
            }
        }
        if (bloom > 0f) {
            val h = (40.dp.toPx() + (size.height - 46.dp.toPx()) * bloom).coerceAtLeast(1f)
            val w = h + (size.width - 16.dp.toPx() - h) * bloom
            val pos = Offset((12.dp.toPx() - 4.dp.toPx() * bloom), (size.height - h) / 2)
            val radius = CornerRadius(h / 2 + (21.dp.toPx() - h / 2) * bloom)
            drawRoundRect(color.copy(alpha = (.10f + .09f * confirm) * bloom), pos, Size(w, h), radius)
            drawRoundRect(color.copy(alpha = (.42f + .38f * confirm) * bloom), pos, Size(w, h), radius,
                style = Stroke((1.3f + confirm).dp.toPx()))
        }
    }
}

/** 目标图标原位变成双图标预览，退出期间保留最后的图标。 */
@Composable
internal fun BoxScope.MergeMark(drag: ProjectDrag, row: SessionEntity) {
    val incoming = drag.source?.session?.tool?.takeIf { drag.target?.row == row.sid && drag.target?.insert == null }
    var previous by remember(row.sid) { mutableStateOf<String?>(null) }
    SideEffect { if (incoming != null) previous = incoming }
    val progress by animateFloatAsState(if (incoming == null) 0f else 1f,
        tween(if (incoming == null) 170 else 210, easing = FastOutSlowInEasing))
    if (progress <= 0f) return
    val other = incoming ?: previous ?: return
    Box(Modifier.align(Alignment.CenterStart).padding(start = ProjectInset).graphicsLayer {
        alpha = progress
        scaleX = .55f + .45f * progress
        scaleY = scaleX
    }) {
        Surface(shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.background) {
            ProjectCover(listOf(row.tool, other), null)
        }
    }
}
