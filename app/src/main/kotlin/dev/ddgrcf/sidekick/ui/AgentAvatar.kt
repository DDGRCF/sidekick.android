package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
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
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** 轻量交互控制器：把输入框光标位置、按键节奏、发送事件、流式速率与点击连击传递给像素头像。 */
@Stable
internal class AgentAvatarController(mind: CompanionMind = CompanionMind()) {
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
    private var burstKind = "heart"
    private var isDizzy = false

    private var lastStreamMs = 0L
    private var streamRate = 0f
    private var earLag = 0f
    private var prevLookX = 0f
    private val enterMs = SystemClock.uptimeMillis()
    val birthMs: Long = enterMs

    /** 持久化挂在控制器上的会话事件游标，防止每次重进会话重新触发入场/重连/消息反应。 */
    val work = AvatarWork()
    var prevRunningState: Boolean = false
    var turnStartMs: Long = 0L
    var prevConnState: dev.ddgrcf.sidekick.core.relay.ConnectionState? = null

    /** 渲染过渡与弹簧状态挂在控制器上，保证列表 <-> 详情页切换时 1 帧不跳。 */
    internal val renderState = MotionTrack()
    val director = AvatarDirector(mind)
    val physics = AvatarPhysics()

    var wakeTick by mutableIntStateOf(0)
        private set

    init {
        director.onEnter(enterMs)
    }

    fun globalElapsedMs(nowMs: Long = SystemClock.uptimeMillis()): Long =
        (nowMs - birthMs).coerceAtLeast(0L)

    private fun isLateNight(): Boolean {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return hour in 0..4
    }

    fun onType(delta: Int, text: String, cursor: Int, lineCount: Int = 1, currentLine: Int = 0) {
        val now = SystemClock.uptimeMillis()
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
                    Cue.CHALLENGE -> "pounce"
                    else -> "salute"
                }, 900L),
            ),
            priority = AvatarPriority.USER,
            nowMs = now,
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

    fun tap(): Boolean {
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
            val sigBurst = PixelStack.signatureBurst(director.speciesId)
            val kinds = arrayOf(sigBurst, "heart", "star", sigBurst)
            burstKind = kinds[((now / 13L) % kinds.size).toInt()]
            director.emitBurst(burstKind, 7, now)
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

    fun onDemoScript() {
        director.onPlayDemoScript(SystemClock.uptimeMillis())
        wakeTick++
    }

    fun touchWake() {
        wakeTick++
    }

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
            (abs(targetLookX - smoothLookX) > 0.02f) ||
            (abs(targetLookY - smoothLookY) > 0.02f)
    }

    fun sample(nowMs: Long = SystemClock.uptimeMillis()): StackInteraction {
        val idleLook = (nowMs - lastTypeMs) > 1700L
        val goalX = if (idleLook) 0f else targetLookX
        val goalY = if (idleLook) 0f else targetLookY
        smoothLookX += (goalX - smoothLookX) * 0.24f
        smoothLookY += (goalY - smoothLookY) * 0.24f

        val velX = smoothLookX - prevLookX
        prevLookX = smoothLookX
        earLag = ((earLag - velX * 4.5f) * 0.78f).coerceIn(-1f, 1f)

        val enterAge = nowMs - enterMs
        val enterProgress = if (enterAge in 0 until 540L) enterAge.toFloat() / 540L else 1f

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
            tapProgress = tapProgress,
            burstKind = burstKind,
            dizzy = isDizzy && tapProgress > 0f,
            sendProgress = sendProgress,
            streamRate = streamRate,
            earLag = earLag,
            enterProgress = enterProgress,
            sleepy = isLateNight() && idleLook && (nowMs % 14_000L) in 9_500L..13_999L,
        )
    }
}

/**
 * 全局单会话玩偶控制器中心：
 * - 按 (bridgeId, convId/sid) 复用同一个 `AgentAvatarController`，避免每次进出会话都重建重播入场
 * - 自动把早期用 `sid` 创建的控制器无缝升级关联到 `convId`
 * - 让外面会话管理列表和里面会话详情页真正共享同一套动作、时钟、过渡和粒子状态
 */
internal object AgentAvatarHub {
    private const val MAX_ENTRIES = 64
    private val map = object : LinkedHashMap<String, AgentAvatarController>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AgentAvatarController>?): Boolean =
            size > MAX_ENTRIES
    }
    val processEpochMs: Long = SystemClock.uptimeMillis()

    private fun key(bridgeId: String, sessionKey: String): String =
        "${bridgeId.length}:$bridgeId:conv:${sessionKey.length}:$sessionKey"

    @Synchronized
    fun peek(bridgeId: String, convId: String, sid: String = ""): AgentAvatarController? {
        if (bridgeId.isBlank()) return null
        if (convId.isNotBlank()) map[key(bridgeId, convId)]?.let { return it }
        if (sid.isNotBlank() && sid != convId) map[key(bridgeId, sid)]?.let { return it }
        return null
    }

    @Synchronized
    fun controller(bridgeId: String, convId: String, sid: String = ""): AgentAvatarController {
        val normConv = convId.trim()
        val normSid = sid.trim()
        val primary = normConv.ifBlank { normSid }
        if (bridgeId.isBlank() || primary.isBlank()) return AgentAvatarController()

        val pk = key(bridgeId, primary)
        map[pk]?.let { return it }

        if (normSid.isNotBlank() && normSid != primary) {
            val sk = key(bridgeId, normSid)
            val existing = map.remove(sk)
            if (existing != null) {
                map[pk] = existing
                return existing
            }
        }
        return AgentAvatarController().also { map[pk] = it }
    }

    @Synchronized
    fun clearForTest() {
        map.clear()
    }
}

internal val LocalAgentIdentities = compositionLocalOf<AgentIdentities?> { null }
internal val LocalAvatarBridgeId = compositionLocalOf { "" }
internal val LocalSessionAvatarKey = compositionLocalOf { "" }
internal val LocalSessionAvatarFallbackKey = compositionLocalOf { "" }
internal val LocalAgentAvatarController = compositionLocalOf<AgentAvatarController?> { null }

@Composable
internal fun rememberAgentIdentities(bridge: String): AgentIdentities {
    val app = LocalContext.current.applicationContext
    return remember(app, bridge) { AgentIdentities(app, bridge) }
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
    val fallbackKey = LocalSessionAvatarFallbackKey.current
    val custom = if (identities != null && (sessionKey.isNotBlank() || fallbackKey.isNotBlank())) {
        identities.getOrNull(sessionKey, tool, fallbackKey)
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
    private val stills = LruCache<PixelCharacter, ImageBitmap>(16)

    @Synchronized
    fun still(character: PixelCharacter): ImageBitmap {
        stills.get(character)?.let { return it }
        val n = PixelStack.RESOLUTION
        val pixels = IntArray(n * n)
        PixelStack.render(character, StackPose(), pixels)
        val bitmap = Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
        stills.put(character, bitmap)
        return bitmap
    }
}

private class PixelFrameBuffer(private val inspector: ModelPreview?) {
    private val n = if (inspector == null) PixelStack.RESOLUTION else ModelPreview.SIZE
    private val scratch = if (inspector == null) IntArray(n * n) else null
    val bitmap: Bitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
    val image: ImageBitmap = bitmap.asImageBitmap()

    fun render(character: PixelCharacter, pose: StackPose, camera: ModelView) {
        val pixels = inspector?.render(character, pose, camera)
            ?: checkNotNull(scratch).also { PixelStack.render(character, pose, it) }
        bitmap.setPixels(pixels, 0, n, 0, 0, n, n)
    }
}

@Composable
internal fun AgentAvatar(
    identity: AgentIdentity,
    size: Dp,
    phase: String = "still",
    modifier: Modifier = Modifier,
    inspector: ModelPreview? = null,
    camera: ModelView = ModelView.DEFAULT,
    controller: AgentAvatarController? = null,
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
        controller.director.habit = identity.growth?.preference
        controller.director.traits = character.temperament
        controller.director.speciesBodyColor = androidx.compose.ui.graphics.Color(character.bodyHiArgb)
        controller.director.speciesAccentColor = androidx.compose.ui.graphics.Color(character.paletteArgb.getOrElse(7) { 0xFFFFE56B.toInt() })
    }
    val wake = controller?.wakeTick ?: 0
    val staticOnly = inspector == null && (reduced || (baseAction == "still" && controller?.isActiveNow() != true))
    val sensorActive = rememberAvatarSensorEnabled(active = !staticOnly && inspector == null)
    val sensorTiltX = if (sensorActive) AvatarSensorHub.tiltX else 0f
    val sensorTiltY = if (sensorActive) AvatarSensorHub.tiltY else 0f
    val sensorGravX = if (sensorActive) AvatarSensorHub.gravityX else 0f
    val sensorGravY = if (sensorActive) AvatarSensorHub.gravityY else 1f
    val sensorJerkX = if (sensorActive) AvatarSensorHub.jerkX else 0f
    val sensorJerkY = if (sensorActive) AvatarSensorHub.jerkY else 0f
    val shakeTick = if (sensorActive && controller != null) AvatarSensorHub.shakeTick else 0
    val upsideDownTick = if (sensorActive && controller != null) AvatarSensorHub.upsideDownTick else 0
    var lastHandledShake by remember(controller) { mutableIntStateOf(shakeTick) }
    var lastHandledUpside by remember(controller) { mutableIntStateOf(upsideDownTick) }
    LaunchedEffect(shakeTick, controller) {
        if (controller != null && shakeTick != lastHandledShake) {
            lastHandledShake = shakeTick
            controller.director.onShake()
            controller.touchWake()
        }
    }
    LaunchedEffect(upsideDownTick, controller) {
        if (controller != null && upsideDownTick != lastHandledUpside) {
            lastHandledUpside = upsideDownTick
            controller.director.onUpsideDown()
            controller.touchWake()
        }
    }
    val phaseOffset = remember(identity.tool) { PixelStack.phaseOffsetMs(identity.tool) }
    val latestBaseAction by rememberUpdatedState(baseAction)
    val latestController by rememberUpdatedState(controller)

    var frameTick by remember(identity.portrait, staticOnly) { mutableIntStateOf(0) }
    var nowUptimeMs by remember(identity.portrait, staticOnly) { mutableLongStateOf(SystemClock.uptimeMillis()) }

    // 全局单调连续时钟：共享控制器使用 birthMs（进程级连续），永不因进出会话或切状态归零重播！
    LaunchedEffect(identity.portrait, staticOnly, reduced) {
        if (staticOnly || reduced) return@LaunchedEffect
        while (true) {
            val activeFx = latestController?.isActiveNow() == true
            val curBase = latestBaseAction
            val isCreature = PixelStack.isPureCreature(character.id)
            val intervalMs = when {
                activeFx || isCreature -> 33L
                curBase == "idle" || curBase == "stopped" -> 64L
                else -> 40L
            }
            delay(intervalMs)
            nowUptimeMs = SystemClock.uptimeMillis()
            frameTick++
        }
    }

    val elapsedMs = controller?.globalElapsedMs(nowUptimeMs)
        ?: (nowUptimeMs - AgentAvatarHub.processEpochMs).coerceAtLeast(0L)

    val renderPose: StackPose
    var currentAction = baseAction
    var physicsOut = AvatarPhysicsOutput()
    val liveImage = if (staticOnly) {
        renderPose = StackPose(yaw = 0f, mood = "idle")
        PixelStackCache.still(character)
    } else {
        val buffer = remember(inspector) { PixelFrameBuffer(inspector) }
        val animState = controller?.renderState ?: remember(identity.portrait) { MotionTrack() }
        val _tick = frameTick + wake
        if (controller != null && sensorActive) {
            physicsOut = controller.physics.step(
                gravityX = sensorGravX,
                gravityY = sensorGravY,
                tiltX = sensorTiltX,
                jerkX = sensorJerkX,
                jerkY = sensorJerkY,
                nowMs = nowUptimeMs,
                onSlideDust = { controller.director.emitBurst("dust", 3, nowUptimeMs) },
                onClingStart = {
                    controller.director.emitBurst("exclaim", 1, nowUptimeMs)
                    controller.director.emitBurst("sweat", 1, nowUptimeMs)
                },
                onStruggle = { controller.director.emitBurst("sweat", 1, nowUptimeMs) },
                onLand = {
                    controller.director.emitBurst("dust", 5, nowUptimeMs)
                    controller.director.enqueue(
                        listOf(AvatarReactionStep("bow", PixelStack.clipDurationMs("bow"))),
                        priority = AvatarPriority.EVENT - 1,
                        nowMs = nowUptimeMs,
                    )
                },
            )
        } else if (controller != null) {
            physicsOut = controller.physics.lastOutput
        }

        val interaction = (controller?.sample(nowUptimeMs) ?: StackInteraction()).copy(
            tiltX = sensorTiltX,
            tiltY = sensorTiltY,
            clingPaws = physicsOut.clingPaws,
            physicsSquash = physicsOut.squashMod,
            physicsScared = physicsOut.scared,
            physicsYawBoost = physicsOut.yawRad,
            physicsEarLag = physicsOut.earLagBoost,
        )
        val rawEffective = if (controller != null) {
            controller.director.resolveAndStep(
                baseAction,
                nowUptimeMs,
                gravityX = sensorGravX,
                gravityY = sensorGravY,
            )
        } else {
            baseAction
        }
        val effectiveAction = if (rawEffective == "signature") PixelStack.signatureAction(character.id) else rawEffective
        currentAction = effectiveAction
        if (controller != null) animState.feeling = controller.director.mind.feeling(nowUptimeMs)
        val finalPose = animState.sample(
            character, effectiveAction, elapsedMs + (_tick and 0), interaction, phaseOffset,
            controller?.director?.takeIf { it.hasRunningSequence() }?.stepElapsedMs(nowUptimeMs),
            reduced,
        )
        // 有外部破界粒子层时隐藏内部小爆发粒子，避免重复绘制
        val framePose = if (controller != null && controller.director.hasParticles()) {
            finalPose.copy(burstProgress = 0f)
        } else finalPose
        renderPose = finalPose
        buffer.render(character, framePose, camera)
        buffer.image
    }

    val shadowTint = if (MaterialTheme.colorScheme.background.red < 0.5f) {
        Color.Black.copy(alpha = 0.42f)
    } else {
        Color(0xFF21234E).copy(alpha = 0.20f)
    }
    val liftRatio = ((-renderPose.bobY) / 7f).coerceIn(0f, 0.65f)
    val shadowWidthScale = (1f - liftRatio * 0.42f).coerceIn(0.45f, 1.15f)
    val shadowAlphaScale = (1f - liftRatio * 0.55f).coerceIn(0.28f, 1f)
    val rollDeg = Math.toDegrees(renderPose.roll.toDouble()).toFloat()

    // 透明底悬浮玩偶：无圆形背景底盘、无边界裁剪，脚底带动态接触投影（贴合脚底），特效可突破边界自由飞散。
    Box(
        modifier = modifier.size(size).zIndex(if (controller?.hasActiveFxSafe() == true) 30f else 4f),
        contentAlignment = Alignment.Center,
    ) {
        if (camera == ModelView.DEFAULT) Canvas(Modifier.fillMaxSize()) {
            val sw = this.size.width * 0.56f * shadowWidthScale
            val sh = this.size.height * 0.11f * shadowWidthScale
            // 抓边悬空时阴影自然变淡；站立/打滑时随真实重心与重力偏移
            val clingFade = if (physicsOut.state == AvatarPhysicsState.CLINGING) 0.22f else 1f
            val shiftX = (if (controller != null) physicsOut.offsetXdp * 0.72f else sensorTiltX * 4f).dp.toPx()
            val shiftY = sensorTiltY * 1.5.dp.toPx()
            val footY = this.size.height * 0.875f + shiftY
            drawOval(
                color = shadowTint.copy(alpha = shadowTint.alpha * shadowAlphaScale * clingFade),
                topLeft = androidx.compose.ui.geometry.Offset((this.size.width - sw) / 2f + shiftX, footY - sh * 0.5f),
                size = androidx.compose.ui.geometry.Size(sw, sh),
            )
        }
        val hopOffsetPx = if (renderPose.bobY < -2.2f) (renderPose.bobY + 2.2f) * 2.2f else 0f
        val physActive = controller != null && physicsOut.state != AvatarPhysicsState.GROUNDED
        val physRollDeg = Math.toDegrees(physicsOut.rollRad.toDouble()).toFloat()
        val combinedRollDeg = if (currentAction == "cartwheel") rollDeg else rollDeg + physRollDeg
        val fullSpin = currentAction == "cartwheel"
        val pivotOrigin = when {
            fullSpin -> TransformOrigin(0.5f, 0.5f)
            physicsOut.clingMode != AvatarClingMode.NONE -> TransformOrigin(physicsOut.pivotX, physicsOut.pivotY)
            else -> TransformOrigin(0.5f, 0.88f)
        }
        val activeZ = if (controller?.hasActiveFxSafe() == true || physActive) 30f else 4f
        val drawShiftX = if (controller != null) physicsOut.offsetXdp else 0f
        val drawShiftY = if (controller != null) physicsOut.offsetYdp else 0f
        Canvas(
            Modifier
                .fillMaxSize()
                .zIndex(activeZ)
                .graphicsLayer {
                    translationX = drawShiftX.dp.toPx()
                    translationY = if (inspector == null) hopOffsetPx + drawShiftY.dp.toPx() else 0f
                    rotationZ = if (inspector == null) combinedRollDeg else 0f
                    transformOrigin = pivotOrigin
                },
        ) {
            drawImage(
                image = liveImage,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                filterQuality = FilterQuality.None,
            )
        }
        // 抓紧无形“围栏”时在支点处轻闪两颗同源像素小爪扣，强化真的扒住了界面边的真实感！
        if (controller != null && (physicsOut.clingMode == AvatarClingMode.TOP || physicsOut.clingMode == AvatarClingMode.LEFT || physicsOut.clingMode == AvatarClingMode.RIGHT)) {
            val gripColor = Color(PixelStack.OUTLINE_COLOR)
            val pawColor = Color(character.pawArgb)
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = drawShiftX.dp.toPx()
                        translationY = drawShiftY.dp.toPx()
                    },
            ) {
                val u = (this.size.width / 24f).coerceAtLeast(2f)
                val gx = this.size.width * physicsOut.pivotX
                val gy = this.size.height * physicsOut.pivotY
                for (side in intArrayOf(-1, 1)) {
                    val ox = if (physicsOut.clingMode == AvatarClingMode.TOP) side * u * 3.2f else 0f
                    val oy = if (physicsOut.clingMode == AvatarClingMode.TOP) 0f else side * u * 2.6f
                    drawRect(gripColor, topLeft = androidx.compose.ui.geometry.Offset(gx + ox - u * 0.9f, gy + oy - u * 0.9f), size = androidx.compose.ui.geometry.Size(u * 1.8f, u * 1.8f))
                    drawRect(pawColor, topLeft = androidx.compose.ui.geometry.Offset(gx + ox - u * 0.5f, gy + oy - u * 0.5f), size = androidx.compose.ui.geometry.Size(u, u))
                }
            }
        }
        if (controller != null && !staticOnly && camera == ModelView.DEFAULT) {
            OverflowParticlesOverlay(
                director = controller.director,
                nowMs = nowUptimeMs,
                avatarSize = size,
                character = character,
                yaw = renderPose.yaw,
                bobYPx = renderPose.bobY,
                modifier = Modifier.graphicsLayer {
                    translationX = drawShiftX.dp.toPx()
                    translationY = drawShiftY.dp.toPx()
                },
            )
        }
    }
}

private fun AgentAvatarController.hasActiveFxSafe(): Boolean =
    director.hasParticles() || director.hasRunningSequence()
