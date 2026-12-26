package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.sidekick.motion.TouchZone
import dev.ddgrcf.sidekick.motion.AvatarAnchors
import dev.ddgrcf.sidekick.motion.PixelCharacter
import dev.ddgrcf.sidekick.motion.Cue
import dev.ddgrcf.sidekick.motion.behavior.CompanionMind
import dev.ddgrcf.sidekick.motion.behavior.Experience
import dev.ddgrcf.sidekick.motion.MotionTrack
import dev.ddgrcf.sidekick.motion.ModelPreview
import dev.ddgrcf.sidekick.motion.ModelView
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.StackInteraction
import dev.ddgrcf.sidekick.motion.StackPose
import dev.ddgrcf.sidekick.motion.MotionContext
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** 轻量交互控制器：把输入框光标位置、按键节奏、发送事件、流式速率与点击连击传递给像素头像。 */
@Stable
internal class AgentAvatarController(
    mind: CompanionMind = CompanionMind(),
    private val preview: Boolean = false,
    private val greet: Boolean = true,
) {
    private var targetLookX = 0f
    private var targetLookY = 0f
    private var smoothLookX = 0f
    private var smoothLookY = 0f

    private var lastTypeMs = 0L
    private var lastDeleteMs = 0L
    private var lastIdeaMs = 0L
    private var lastSendMs = 0L
    private var lastTapMs = 0L
    private var comboCount = 0
    private val touch = AvatarTouch()
    private var isDizzy = false

    private var lastStreamMs = 0L
    private var streamRate = 0f
    private var earLag = 0f
    private var prevLookX = 0f
    private val enterMs = SystemClock.uptimeMillis()
    val birthMs: Long = enterMs

    /** 持久化挂在控制器上的会话事件游标，防止每次重进会话重新触发入场/重连/消息反应。 */
    val work = AvatarWork()
    val turn = AvatarTurn()
    var prevRunningState: Boolean = false
    var turnStartMs: Long = 0L
    var prevConnState: dev.ddgrcf.sidekick.core.relay.ConnectionState? = null

    /** 渲染过渡与弹簧状态挂在控制器上，保证列表 <-> 详情页切换时 1 帧不跳。 */
    val timeline = AvatarTimeline(this)
    val director = AvatarDirector(mind)
    val physics = AvatarPhysics()

    var wakeTick by mutableIntStateOf(0)
        private set

    init {
        if (preview) director.startPreview(enterMs) else if (greet) director.onEnter(enterMs)
    }

    fun globalElapsedMs(nowMs: Long = SystemClock.uptimeMillis()): Long =
        (nowMs - birthMs).coerceAtLeast(0L)

    fun onType(delta: Int, text: String, cursor: Int, lineCount: Int = 1, currentLine: Int = 0) {
        val now = SystemClock.uptimeMillis()
        director.touch(now)
        val safeCursor = cursor.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (safeCursor - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', safeCursor).let { if (it < 0) text.length else it }
        val colLen = (lineEnd - lineStart).coerceAtLeast(1)
        val colPos = (safeCursor - lineStart).coerceIn(0, colLen)
        val normX = if (lineEnd - lineStart <= 2) -0.45f else ((colPos.toFloat() / colLen) * 2f - 1f).coerceIn(-1f, 1f)
        val lines = text.count { it == '\n' } + 1
        val curLine = text.substring(0, safeCursor).count { it == '\n' }
        val normY = if (lines <= 1 && lineCount <= 1) {
            -0.15f
        } else {
            val total = maxOf(lines, lineCount)
            val idx = if (lineCount > 1) currentLine else curLine
            (0.45f - (idx.toFloat() / (total - 1).coerceAtLeast(1)) * 0.9f).coerceIn(-0.6f, 0.6f)
        }
        targetLookX = normX
        targetLookY = normY

        if (delta > 0) {
            lastTypeMs = now
            val ch = text.getOrNull(safeCursor - 1)
            if (ch == '@' || ch == '＠' || (ch == '/' && safeCursor == 1)) {
                lastIdeaMs = now
            }
        } else if (delta <= -3) {
            lastDeleteMs = now
            lastTypeMs = now
        } else if (delta < 0) {
            lastTypeMs = now
        }
        wakeTick++
    }

    fun onSend(prompt: String = "") {
        work.prompt(prompt)
        val now = SystemClock.uptimeMillis()
        when (work.cue) {
            Cue.DISCOVERY -> director.mind.record(Experience.DISCOVER, now)
            Cue.SUCCESS -> director.mind.record(Experience.COMPANY, now)
            Cue.REST -> director.mind.record(Experience.BREAK, now)
            else -> Unit
        }
        lastSendMs = now
        targetLookX = 0f
        targetLookY = 0.25f
        director.touch(now)
        director.enqueue(
            listOf(
                AvatarReactionStep("dispatch", 750L, burst = "plane", burstCount = 1),
                AvatarReactionStep(when (work.cue) {
                    Cue.REST -> "sleep_yawn"
                    Cue.SUCCESS -> "love"
                    Cue.SETBACK -> "thinking"
                    Cue.DISCOVERY -> "search"
                    Cue.CHALLENGE -> "nod"
                    else -> "salute"
                }, 900L),
            ),
            priority = AvatarPriority.USER,
            nowMs = now,
            window = AvatarWindow.IDLE,
        )
        wakeTick++
    }

    fun onStreamChunk(deltaChars: Int) {
        if (deltaChars <= 0) return
        val now = SystemClock.uptimeMillis()
        val dt = (now - lastStreamMs).coerceIn(20L, 1200L)
        lastStreamMs = now
        val instant = ((deltaChars.toFloat() / dt) * 18f).coerceIn(0f, 1f)
        streamRate = (streamRate * 0.65f + instant * 0.35f).coerceIn(0f, 1f)
    }

    fun followTouch(x: Float, y: Float) {
        touch.follow(x, y, SystemClock.uptimeMillis())
        touchWake()
    }

    fun tap(zone: TouchZone = touch.headerZone(SystemClock.uptimeMillis())): Boolean {
        val now = SystemClock.uptimeMillis()
        director.touch(now)
        if (lastTapMs == 0L || now - lastTapMs > 3000L) director.mind.record(Experience.COMPANY, now)
        comboCount = if (now - lastTapMs <= 650L) comboCount + 1 else 1
        lastTapMs = now
        isDizzy = comboCount >= 3
        if (isDizzy) {
            comboCount = 0
            director.emitBurst("dizzy", 6, now)
        } else {
            val step = touch.reaction(zone, director.speciesId, director.traits, director.mind.feeling(now))
            director.enqueue(listOf(step), AvatarPriority.USER, now)
        }
        wakeTick++
        return isDizzy
    }

    fun doubleTap() {
        val now = SystemClock.uptimeMillis()
        comboCount = 0
        isDizzy = false
        director.onDoubleTap(now)
        wakeTick++
    }

    fun touchWake() {
        wakeTick++
    }

    private fun gazeX(now: Long) = touch.lookX(now, if (now - lastTypeMs > 1700L) 0f else targetLookX)
    private fun gazeY(now: Long) = touch.lookY(now, if (now - lastTypeMs > 1700L) 0f else targetLookY)

    fun isActiveNow(nowMs: Long = SystemClock.uptimeMillis()): Boolean {
        val tapDur = if (isDizzy) 1350L else 680L
        return director.hasParticles() ||
            director.hasRunningSequence() ||
            (nowMs - enterMs < 560L) ||
            (nowMs - lastTapMs < tapDur) ||
            (nowMs - lastSendMs < 700L) ||
            (nowMs - lastTypeMs < 1700L) ||
            (nowMs - lastDeleteMs < 650L) ||
            (nowMs - lastIdeaMs < 1100L) ||
            (abs(earLag) > 0.03f) ||
            (abs(gazeX(nowMs) - smoothLookX) > 0.02f) ||
            (abs(gazeY(nowMs) - smoothLookY) > 0.02f)
    }

    fun sample(nowMs: Long = SystemClock.uptimeMillis()): StackInteraction {
        smoothLookX += (gazeX(nowMs) - smoothLookX) * 0.24f
        smoothLookY += (gazeY(nowMs) - smoothLookY) * 0.24f

        val velX = smoothLookX - prevLookX
        prevLookX = smoothLookX
        earLag = ((earLag - velX * 4.5f) * 0.78f).coerceIn(-1f, 1f)

        val enterAge = nowMs - enterMs
        val enterProgress = if (greet && !preview && enterAge in 0 until 540L) enterAge.toFloat() / 540L else 1f

        val typingAge = nowMs - lastTypeMs
        val energy = if (lastTypeMs > 0L && typingAge < 1400L) (1f - typingAge / 1400f).coerceIn(0f, 1f) else 0f
        val surprised = lastDeleteMs > 0L && (nowMs - lastDeleteMs) < 550L
        val idea = lastIdeaMs > 0L && (nowMs - lastIdeaMs) < 1000L

        val tapDur = if (isDizzy) 1350L else 680L
        val tapAge = nowMs - lastTapMs
        val tapProgress = if (lastTapMs > 0L && tapAge in 0 until tapDur) {
            (tapAge.toFloat() / tapDur).coerceAtLeast(0.01f)
        } else 0f

        val sendAge = nowMs - lastSendMs
        val sendProgress = if (lastSendMs > 0L && sendAge in 0 until 650L) {
            (sendAge.toFloat() / 650L).coerceAtLeast(0.01f)
        } else 0f

        if (nowMs - lastStreamMs > 900L) streamRate *= 0.85f

        return StackInteraction(
            lookX = smoothLookX,
            lookY = smoothLookY,
            typingEnergy = energy,
            surprised = surprised,
            triggerIdea = idea,
            // 普通触摸的表情和形变由实际动作驱动，不再覆盖成同一套弹跳。
            tapProgress = if (isDizzy) tapProgress else 0f,
            dizzy = isDizzy && tapProgress > 0f,
            sendProgress = sendProgress,
            streamRate = streamRate,
            earLag = earLag,
            enterProgress = enterProgress,
        )
    }
}

/** 列表和详情共享同一对话的动作。只允许在确认转正时移动控制器。 */
internal object AgentAvatarHub {
    private const val MAX_ENTRIES = 64
    private val map = LinkedHashMap<String, AgentAvatarController>(16, 0.75f, true)
    val processEpochMs: Long = SystemClock.uptimeMillis()

    private fun key(bridgeId: String, sessionKey: String): String =
        "${bridgeId.length}:$bridgeId:conv:${sessionKey.length}:$sessionKey"

    @Synchronized
    fun peek(bridgeId: String, session: String): AgentAvatarController? =
        if (bridgeId.isBlank() || session.isBlank()) null else map[key(bridgeId, session)]

    @Synchronized
    fun controller(bridgeId: String, session: String, greet: Boolean = true): AgentAvatarController {
        if (bridgeId.isBlank() || session.isBlank()) return AgentAvatarController(greet = greet)
        val id = key(bridgeId, session)
        map[id]?.let { return it }
        // 快速滚动历史不能把仍显示在另一个窗口或页面的伙伴挤出缓存。
        while (map.size >= MAX_ENTRIES) {
            val oldest = map.entries.firstOrNull { !it.value.timeline.observed } ?: break
            map.remove(oldest.key)
        }
        return AgentAvatarController(greet = greet).also { map[id] = it }
    }

    @Synchronized
    fun promote(bridgeId: String, pending: String, target: String) {
        val controller = map.remove(key(bridgeId, pending)) ?: return
        map.getOrPut(key(bridgeId, target)) { controller }
    }

    @Synchronized
    fun forget(bridgeId: String, session: String) {
        map.remove(key(bridgeId, session))
    }

    @Synchronized
    fun clearForTest() {
        map.clear()
    }
}

internal val LocalAgentIdentities = compositionLocalOf<AgentIdentities?> { null }
internal val LocalAvatarBridgeId = compositionLocalOf { "" }
internal val LocalSessionAvatarKey = compositionLocalOf { "" }
internal val LocalAgentAvatarController = compositionLocalOf<AgentAvatarController?> { null }

@Composable
internal fun rememberAgentIdentities(bridge: String): AgentIdentities {
    val app = LocalContext.current.applicationContext
    var day by remember { mutableLongStateOf(java.time.LocalDate.now().toEpochDay()) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(lifecycle) {
        if (!lifecycle.isAtLeast(Lifecycle.State.STARTED)) return@LaunchedEffect
        while (true) {
            val now = java.time.ZonedDateTime.now()
            day = now.toLocalDate().toEpochDay()
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            delay(java.time.Duration.between(now, midnight).toMillis().coerceAtLeast(1000L))
        }
    }
    return remember(app, bridge, day) { AgentIdentities(app, bridge) }
}

/** 仅当该会话显式设置了像素头像时才显示像素头像，否则保持原来的矢量工具图标和尺寸。 */
@Composable
internal fun AgentIconOrAvatar(
    tool: String,
    defaultSize: Dp,
    avatarSize: Dp = defaultSize + 2.dp,
    phase: String = "still",
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val identities = LocalAgentIdentities.current
    val sessionKey = LocalSessionAvatarKey.current
    val custom = if (identities != null && sessionKey.isNotBlank()) {
        identities.getOrNull(sessionKey, tool)
    } else null
    if (custom != null) {
        AgentAvatar(
            identity = custom,
            size = avatarSize,
            phase = phase,
            modifier = modifier.let { base ->
                if (contentDescription != null) base.semantics { this.contentDescription = contentDescription } else base
            },
        )
    } else {
        ToolIcon(tool = tool, size = defaultSize, contentDescription = contentDescription, modifier = modifier)
    }
}

private object PixelStackCache {
    private val stills = LruCache<Pair<PixelCharacter, String>, ImageBitmap>(16)

    @Synchronized
    fun still(character: PixelCharacter, phase: String = "still"): ImageBitmap {
        val key = character to phase
        stills.get(key)?.let { return it }
        val n = PixelStack.RESOLUTION
        val pixels = PixelStack.renderFrame(character, PixelStack.pose(phase, 0L, reduced = true))
        val bitmap = Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
        stills.put(key, bitmap)
        return bitmap
    }
}

private class PixelFrameBuffer(private val inspector: ModelPreview?) {
    private val n = PixelStack.RESOLUTION
    val anchors = inspector?.anchors ?: AvatarAnchors()
    val bitmap: Bitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)

    fun render(character: PixelCharacter, pose: StackPose, camera: ModelView): ImageBitmap {
        val pixels = inspector?.render(character, pose, camera)
            ?: PixelStack.renderFrame(character, pose, anchors)
        bitmap.setPixels(pixels, 0, n, 0, 0, n, n)
        // 复用像素缓冲，用新的轻量引用通知 Canvas 更新这一帧。
        return bitmap.asImageBitmap()
    }
}

internal fun GravitySample.applyTo(input: StackInteraction, grip: AvatarPhysicsOutput? = null) = input.copy(
    tiltX = if (grip == null) tiltX else tiltX * 0.78f + grip.rollRad * 0.9f,
    tiltY = tiltY, driftX = driftX, driftY = driftY, depth = depth, catchReach = catchReach,
    clingPaws = grip?.clingPaws ?: 0,
    physicsSquash = grip?.squashMod ?: 1f,
    physicsScared = grip?.scared ?: false,
    physicsYawBoost = (grip?.yawRad ?: 0f) * 0.30f,
    physicsEarLag = grip?.earLagBoost ?: 0f,
)

private fun StackPose.withoutDuplicateBurst(controller: AgentAvatarController?) =
    if (controller?.director?.hasParticles() == true) copy(burstProgress = 0f) else this

// 限制在一条后台线程，复用 384 像素绘制器的线程缓冲。列表离开后线程和缓冲自动释放。
private val rowRenderer = ThreadPoolExecutor(
    0, 1, 10L, TimeUnit.SECONDS, LinkedBlockingQueue(),
    { task -> Thread(task, "AvatarRow").apply { isDaemon = true } },
).asCoroutineDispatcher()

private data class RowFrame(
    val frame: AvatarTimeline.Frame,
    val sensor: GravitySample,
    val time: Long,
    val image: ImageBitmap,
    val anchors: AvatarAnchors,
)

/** 可见行各自最多有一帧待绘。绘制期间的新输入合并到下一帧，不为离屏行保存位图。 */
@Composable
private fun rememberRowFrame(
    controller: AgentAvatarController, actor: PixelCharacter, phase: String, offset: Long, sensorEnabled: Boolean,
): RowFrame? {
    var current by remember(controller, actor) { mutableStateOf<RowFrame?>(null) }
    val latestPhase by rememberUpdatedState(phase)
    LaunchedEffect(controller, actor, sensorEnabled) {
        var back = PixelFrameBuffer(null)
        var front: PixelFrameBuffer? = null
        while (true) {
            val now = SystemClock.uptimeMillis()
            val base = latestPhase
            val motion = AvatarSensorHub.listSample
            val tick = controller.wakeTick
            val sensor = if (sensorEnabled) AvatarSensorHub.sample else AvatarSensorHub.neutral
            val frame = controller.timeline.frame(actor, base, now, offset, MotionContext.LIST, sensor, sensorEnabled)
            val pose = frame.pose.withoutDuplicateBurst(controller)
            val image = withContext(rowRenderer) { back.render(actor, pose, ModelView.DEFAULT) }
            if (base != latestPhase) continue
            current = RowFrame(frame, sensor, now, image, back.anchors)
            val old = front
            front = back
            back = old ?: PixelFrameBuffer(null)
            val interval = when {
                sensor.moving || controller.isActiveNow(now) -> 48L
                controller.director.activeAction == "stopped" -> 250L
                base == "idle" -> 112L
                else -> 72L
            }
            val remaining = now + interval - SystemClock.uptimeMillis()
            if (remaining > 0) withTimeoutOrNull(remaining) {
                snapshotFlow {
                    latestPhase != base || controller.wakeTick != tick ||
                        (sensorEnabled && AvatarSensorHub.listSample != motion)
                }.first { it }
            }
        }
    }
    return current
}

@Composable
internal fun AgentAvatar(
    identity: AgentIdentity,
    size: Dp,
    phase: String = "still",
    modifier: Modifier = Modifier,
    inspector: ModelPreview? = null,
    editingPose: Boolean = false,
    motionContext: MotionContext = if (inspector == null) MotionContext.CHAT else MotionContext.INSPECTOR,
    camera: ModelView = ModelView.DEFAULT,
    controller: AgentAvatarController? = null,
    badgeTool: String? = null,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reduced = lifecycle != Lifecycle.State.RESUMED || !ValueAnimator.areAnimatorsEnabled()
    val character = remember(identity.portrait, identity.motionGrowth) { PixelStack.character(identity.portrait, identity.motionGrowth) }
    val baseAction = remember(phase, character.id) {
        val raw = PixelStack.resolveAction(phase)
        if (raw == "signature") PixelStack.signatureAction(character.id) else raw
    }
    if (controller != null) {
        controller.director.speciesId = character.id
        controller.director.traits = character.temperament
        controller.director.speciesBodyColor = androidx.compose.ui.graphics.Color(character.bodyHiArgb)
        controller.director.speciesAccentColor = androidx.compose.ui.graphics.Color(character.paletteArgb.getOrElse(7) { 0xFFFFE56B.toInt() })
    }
    val wake = controller?.wakeTick ?: 0
    val inList = motionContext == MotionContext.LIST
    var visible by remember { mutableStateOf(false) }
    val visibility = if (inList) Modifier.onVisibilityChanged(minFractionVisible = 0.1f) { visible = it } else Modifier
    val visibleRow = inList && visible && LocalWindowInfo.current.isWindowFocused
    val still = !inList && inspector == null && baseAction == "still" && controller?.isActiveNow() != true
    val listening = rememberAvatarSensorEnabled(
        active = !still && (!inList || visibleRow) && camera == ModelView.DEFAULT,
    )
    val sensorActive = listening && !editingPose
    val staticOnly = inspector == null && (reduced || still || (inList && !visibleRow))
    DisposableEffect(controller, staticOnly) {
        val timeline = controller?.timeline?.takeUnless { staticOnly }
        timeline?.attach()
        onDispose { timeline?.detach() }
    }
    // 所有伙伴都感受重力和惯性。单独对一个伙伴做的摇晃手势不广播给整排会话。
    val interactive = sensorActive && !inList && controller?.director?.permitsEffects(baseAction) == true
    val shakeTick = if (interactive) AvatarSensorHub.shakeTick else 0
    val upsideDownTick = if (interactive) AvatarSensorHub.upsideDownTick else 0
    var lastHandledShake by remember(controller, interactive) { mutableIntStateOf(shakeTick) }
    var lastHandledUpside by remember(controller, interactive) { mutableIntStateOf(upsideDownTick) }
    LaunchedEffect(shakeTick, controller) {
        if (interactive && shakeTick != lastHandledShake) {
            lastHandledShake = shakeTick
            controller.director.onShake()
            controller.touchWake()
        }
    }
    LaunchedEffect(upsideDownTick, controller) {
        if (interactive && upsideDownTick != lastHandledUpside) {
            lastHandledUpside = upsideDownTick
            controller.director.onUpsideDown()
            controller.touchWake()
        }
    }
    val phaseOffset = remember(identity.tool) { PixelStack.phaseOffsetMs(identity.tool) }
    val row = if (inList && !staticOnly && controller != null) {
        rememberRowFrame(controller, character, baseAction, phaseOffset, sensorActive)
    } else null
    val sensor = row?.sensor ?: if (sensorActive) AvatarSensorHub.sample else AvatarSensorHub.neutral
    var nowUptimeMs by remember(controller, character, baseAction, staticOnly, wake) {
        mutableLongStateOf(SystemClock.uptimeMillis())
    }
    val trackingMotion by rememberUpdatedState(sensorActive)
    LaunchedEffect(controller, character, baseAction, staticOnly, reduced, inList, wake) {
        if (staticOnly || reduced || inList) return@LaunchedEffect
        while (true) {
            val intervalMs = when {
                controller?.isActiveNow() == true || PixelStack.isPureCreature(character.id) ||
                    inspector != null || (trackingMotion && AvatarSensorHub.sample.moving) -> 33L
                baseAction == "idle" || baseAction == "stopped" -> 64L
                else -> 40L
            }
            delay(intervalMs)
            nowUptimeMs = SystemClock.uptimeMillis()
        }
    }
    val buffer = if (staticOnly || inList) null else remember(inspector) { PixelFrameBuffer(inspector) }
    val frame = when {
        row != null -> row.frame
        staticOnly || inList || reduced -> AvatarTimeline.Frame(PixelStack.pose(baseAction, 0L, reduced = true))
        controller != null -> controller.timeline.frame(
            character, baseAction, nowUptimeMs, phaseOffset, motionContext, sensor, sensorActive,
        )
        else -> {
            val track = remember(character) { MotionTrack() }
            AvatarTimeline.Frame(track.sample(
                character, baseAction, (nowUptimeMs - AgentAvatarHub.processEpochMs).coerceAtLeast(0L),
                sensor.applyTo(StackInteraction()), phaseOffset, context = motionContext,
            ))
        }
    }
    val renderPose = frame.pose
    val physicsOut = frame.physics
    val liveImage = row?.image ?: buffer?.render(character, renderPose.withoutDuplicateBurst(controller), camera)
        ?: PixelStackCache.still(character, baseAction)

    val shadowTint = if (MaterialTheme.colorScheme.background.red < 0.5f) {
        Color.Black.copy(alpha = 0.42f)
    } else {
        Color(0xFF21234E).copy(alpha = 0.20f)
    }
    val liftRatio = ((-renderPose.bobY) / 7f).coerceIn(0f, 0.65f)
    val shadowWidthScale = (1f - liftRatio * 0.42f).coerceIn(0.45f, 1.15f)
    val shadowAlphaScale = (1f - liftRatio * 0.55f).coerceIn(0.28f, 1f)

    // 姿态、跳跃和转身都由模型完成。外层只保留重力产生的整体平移。
    Box(
        modifier = modifier.size(size).then(visibility).zIndex(if (controller?.hasActiveFxSafe() == true) 30f else 4f),
        contentAlignment = Alignment.Center,
    ) {
        if (camera == ModelView.DEFAULT) Canvas(Modifier.fillMaxSize()) {
            val sw = this.size.width * 0.56f * shadowWidthScale * (1f + renderPose.depth * 0.24f)
            val sh = this.size.height * 0.11f * shadowWidthScale
            // 抓边悬空时阴影自然变淡；站立/打滑时随真实重心与重力偏移
            val clingFade = if (physicsOut.state == AvatarPhysicsState.CLINGING) 0.22f else 1f
            val shiftX = physicsOut.offsetXdp.dp.toPx() * 0.72f +
                (sensor.tiltX * 0.02f + sensor.driftX * 0.035f) * this.size.width
            val shiftY = sensor.tiltY * 1.5.dp.toPx()
            val footY = this.size.height * 0.875f + shiftY
            drawOval(
                color = shadowTint.copy(alpha = shadowTint.alpha * shadowAlphaScale * clingFade),
                topLeft = androidx.compose.ui.geometry.Offset((this.size.width - sw) / 2f + shiftX, footY - sh * 0.5f),
                size = androidx.compose.ui.geometry.Size(sw, sh),
            )
        }
        val shift = Modifier.fillMaxSize().graphicsLayer {
            translationX = physicsOut.offsetXdp.dp.toPx()
            translationY = physicsOut.offsetYdp.dp.toPx()
        }
        Canvas(shift) {
            drawImage(
                image = liveImage,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                filterQuality = FilterQuality.None,
            )
        }
        val anchors = row?.anchors ?: buffer?.anchors
        if (controller != null && anchors != null && !reduced && controller.director.hasParticles()) {
            OverflowParticlesOverlay(controller.director, row?.time ?: nowUptimeMs, anchors, shift)
        }
        // 固定在头像框上，独立于模型的旋转、平移和粒子。
        if (!badgeTool.isNullOrBlank()) {
            AgentBadge(badgeTool, Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp))
        }
    }
}

@Composable
private fun AgentBadge(tool: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.size(14.dp).background(colors.surface, CircleShape)
            .border(0.5.dp, colors.outlineVariant, CircleShape)
            .semantics { contentDescription = ToolVisuals.label(tool) },
        contentAlignment = Alignment.Center,
    ) {
        ToolIcon(tool, size = 10.dp, contentDescription = null)
    }
}

private fun AgentAvatarController.hasActiveFxSafe(): Boolean =
    director.hasParticles() || director.hasRunningSequence()
