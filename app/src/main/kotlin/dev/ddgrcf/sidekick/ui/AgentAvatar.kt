package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.BotMotion
import dev.ddgrcf.sidekick.motion.PixelCharacter
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.StackInteraction
import dev.ddgrcf.sidekick.motion.StackPose
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** 单个会话的本机像素头像设置。未设置时该会话保持原来的工具图标与名称。 */
internal data class AgentIdentity(
    val tool: String,
    val portrait: Int,
    val name: String,
    val bio: String = "",
)

internal fun defaultAgentIdentity(tool: String): AgentIdentity =
    AgentIdentity(tool, PixelStack.defaultSlot(tool), ToolVisuals.label(tool))

@Stable
internal class AgentIdentities(context: Context, private val bridge: String) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var revision by mutableIntStateOf(0)

    private fun key(sessionKey: String): String =
        "${bridge.length}:$bridge:conv:${sessionKey.length}:$sessionKey"

    /**
     * 仅在用户显式为该会话设置过头像时返回对象；否则返回 null，界面保持原来的 ToolIcon。
     * 同时读取 `globalRevision`，保证会话详情页修改/清除后，会话管理列表实例立即同步刷新。
     * 优先匹配 `sessionKey`（convId），未命中时可选回退匹配 `fallbackKey`（sid）。
     */
    fun getOrNull(sessionKey: String, tool: String = "", fallbackKey: String = ""): AgentIdentity? {
        revision
        globalRevision
        if (sessionKey.isNotBlank()) {
            readFromPrefs(prefs, bridge, sessionKey, tool)?.let { return it }
        }
        if (fallbackKey.isNotBlank() && fallbackKey != sessionKey) {
            readFromPrefs(prefs, bridge, fallbackKey, tool)?.let { return it }
        }
        return null
    }

    fun save(sessionKey: String, item: AgentIdentity, aliasKey: String = "") {
        val target = sessionKey.ifBlank { aliasKey }
        if (target.isBlank()) return
        val k = key(target)
        val editor = prefs.edit()
            .putInt("$k/avatar", item.portrait.coerceIn(0, PixelStack.characters.lastIndex))
            .putString("$k/name", item.name.trim())
            .putString("$k/bio", item.bio.trim())
        // 若主键已从 sid 升级为 convId，顺手清理旧 sid 别名，防止后续清除 convId 后被旧数据复活。
        if (aliasKey.isNotBlank() && aliasKey != target) {
            val ak = key(aliasKey)
            editor.remove("$ak/avatar").remove("$ak/name").remove("$ak/bio")
        }
        editor.apply()
        revision++
        globalRevision++
    }

    /** 恢复默认：清除该会话的自定义头像（含可选别名键），回到原来的 ToolIcon 与通知图标。 */
    fun clear(sessionKey: String, aliasKey: String = "") {
        if (sessionKey.isBlank() && aliasKey.isBlank()) return
        val editor = prefs.edit()
        if (sessionKey.isNotBlank()) {
            val k = key(sessionKey)
            editor.remove("$k/avatar").remove("$k/name").remove("$k/bio")
        }
        if (aliasKey.isNotBlank() && aliasKey != sessionKey) {
            val ak = key(aliasKey)
            editor.remove("$ak/avatar").remove("$ak/name").remove("$ak/bio")
        }
        editor.apply()
        revision++
        globalRevision++
    }

    companion object {
        const val PREFS_NAME = "conversation-avatars"

        /** 跨页面共享的版本号：任何页面 save/clear 都会触发所有组合中的列表与详情页实时重组。 */
        private var globalRevision by mutableIntStateOf(0)

        private fun key(bridge: String, sessionKey: String): String =
            "${bridge.length}:$bridge:conv:${sessionKey.length}:$sessionKey"

        private fun readFromPrefs(
            prefs: android.content.SharedPreferences,
            bridge: String,
            sessionKey: String,
            tool: String,
        ): AgentIdentity? {
            if (bridge.isBlank() || sessionKey.isBlank()) return null
            val k = key(bridge, sessionKey)
            if (!prefs.contains("$k/avatar")) return null
            val slot = prefs.getInt("$k/avatar", -1)
            if (slot !in PixelStack.characters.indices) return null
            val normTool = tool.trim().lowercase().ifBlank { "agent" }
            val fallbackName = ToolVisuals.label(normTool)
            return AgentIdentity(
                tool = normTool,
                portrait = slot,
                name = prefs.getString("$k/name", null)?.takeIf { it.isNotBlank() } ?: fallbackName,
                bio = prefs.getString("$k/bio", null).orEmpty(),
            )
        }

        /** 供通知栏/后台服务直接读取单会话头像设置（优先 convId，其次 sid）。 */
        fun lookup(
            context: Context,
            bridgeId: String,
            convId: String,
            sid: String,
            tool: String = "",
        ): AgentIdentity? {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (convId.isNotBlank()) {
                readFromPrefs(prefs, bridgeId, convId, tool)?.let { return it }
            }
            if (sid.isNotBlank() && sid != convId) {
                readFromPrefs(prefs, bridgeId, sid, tool)?.let { return it }
            }
            return null
        }
    }
}

/** 轻量交互控制器：把输入框光标位置、按键节奏、发送事件、流式速率与点击连击传递给像素头像。 */
@Stable
internal class AgentAvatarController {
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
    var lastSeenMsgKey: String = ""
    var prevRunningState: Boolean = false
    var turnStartMs: Long = 0L
    var prevConnState: dev.ddgrcf.sidekick.core.relay.ConnectionState? = null

    /** 渲染过渡与弹簧状态挂在控制器上，保证列表 <-> 详情页切换时 1 帧不跳。 */
    internal class RenderState {
        var lastPose: StackPose? = null
        var blendFrom: StackPose? = null
        var lastSeq: Long = -1L
        var lastActionNoDir: String = ""
        var blendStartMs: Long = 0L
        var lastFrameMs: Long = 0L
        val spring = PixelStack.StackPoseSpring()
    }
    internal val renderState = RenderState()

    val director = AvatarDirector()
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

    fun onSend() {
        val now = SystemClock.uptimeMillis()
        lastSendMs = now
        targetLookX = 0f
        targetLookY = 0.25f
        director.touch(now)
        director.enqueue(
            listOf(
                AvatarReactionStep("dispatch", 750L, burst = "plane", burstCount = 1),
                AvatarReactionStep("salute", 650L, burst = "spark", burstCount = 3),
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
    private val stills = LruCache<Int, ImageBitmap>(40)

    @Synchronized
    fun still(slot: Int): ImageBitmap {
        stills.get(slot)?.let { return it }
        val n = PixelStack.RESOLUTION
        val pixels = IntArray(n * n)
        val mask = BooleanArray(n * n)
        PixelStack.render(PixelStack.character(slot), StackPose(yaw = 0f, mood = "idle"), pixels, mask)
        val bitmap = Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
        stills.put(slot, bitmap)
        return bitmap
    }
}

private class PixelFrameBuffer {
    private val n = PixelStack.RESOLUTION
    val pixels = IntArray(n * n)
    val mask = BooleanArray(n * n)
    val bitmap: Bitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
    val image: ImageBitmap = bitmap.asImageBitmap()

    fun render(character: PixelCharacter, pose: StackPose) {
        PixelStack.render(character, pose, pixels, mask)
        bitmap.setPixels(pixels, 0, n, 0, 0, n, n)
    }
}

@Composable
internal fun AgentAvatar(
    identity: AgentIdentity,
    size: Dp,
    phase: String = "still",
    modifier: Modifier = Modifier,
    yawOverride: Float? = null,
    controller: AgentAvatarController? = null,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reduced = lifecycle != Lifecycle.State.RESUMED || !ValueAnimator.areAnimatorsEnabled()
    val character = remember(identity.portrait) { PixelStack.character(identity.portrait) }
    val baseAction = remember(phase, character.id) {
        val raw = PixelStack.resolveAction(phase)
        if (raw == "signature") PixelStack.signatureAction(character.id) else raw
    }
    LaunchedEffect(controller, character) {
        if (controller != null) {
            controller.director.speciesId = character.id
            controller.director.speciesBodyColor = androidx.compose.ui.graphics.Color(character.bodyHiArgb)
            controller.director.speciesAccentColor = androidx.compose.ui.graphics.Color(character.paletteArgb.getOrElse(7) { 0xFFFFE56B.toInt() })
        }
    }
    if (controller != null) {
        controller.director.speciesId = character.id
        controller.director.speciesBodyColor = androidx.compose.ui.graphics.Color(character.bodyHiArgb)
        controller.director.speciesAccentColor = androidx.compose.ui.graphics.Color(character.paletteArgb.getOrElse(7) { 0xFFFFE56B.toInt() })
    }
    val wake = controller?.wakeTick ?: 0
    val staticOnly = (reduced && yawOverride == null) ||
        (baseAction == "still" && yawOverride == null && controller?.isActiveNow() != true)
    val sensorActive = rememberAvatarSensorEnabled(active = !staticOnly)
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
    val buffer = remember(identity.portrait) { PixelFrameBuffer() }
    val fallbackRenderState = remember(identity.portrait) { AgentAvatarController.RenderState() }
    val animState = controller?.renderState ?: fallbackRenderState

    // 全局单调连续时钟：共享控制器使用 birthMs（进程级连续），永不因进出会话或切状态归零重播！
    LaunchedEffect(identity.portrait, staticOnly) {
        if (staticOnly) return@LaunchedEffect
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
        PixelStackCache.still(identity.portrait)
    } else {
        val _tick = frameTick + wake
        val dtSec = if (animState.lastFrameMs == 0L) 0.032f else ((nowUptimeMs - animState.lastFrameMs).coerceIn(1L, 100L) / 1000f)
        animState.lastFrameMs = nowUptimeMs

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
        val localMs = controller?.director?.stepElapsedMs(nowUptimeMs) ?: elapsedMs
        val rawPose = PixelStack.pose(
            effectiveAction,
            elapsedMs + (_tick and 0),
            reduced = reduced,
            phaseOffsetMs = phaseOffset,
            interaction = interaction,
            localElapsedMs = localMs,
        )

        // 切换瞬间冻结上一帧真实姿态为 blendFrom，避免“自己混自己”造成的假平滑与跳帧
        val seq = controller?.director?.transitionSeq ?: -1L
        val switched = if (controller != null) {
            seq != animState.lastSeq
        } else {
            effectiveAction != animState.lastActionNoDir
        }
        if (switched) {
            animState.blendFrom = animState.lastPose
            animState.blendStartMs = nowUptimeMs
            animState.lastSeq = seq
            animState.lastActionNoDir = effectiveAction
        }
        val blendT = ((nowUptimeMs - animState.blendStartMs).toFloat() / 240f).coerceIn(0f, 1f)
        val crossFaded = if (animState.blendFrom != null && blendT < 0.99f) {
            PixelStack.lerpPose(animState.blendFrom!!, rawPose, blendT)
        } else {
            rawPose
        }
        val isFullTurn = effectiveAction in setOf("spin", "flip", "cartwheel", "foxfire")
        val sprung = animState.spring.step(crossFaded, dtSec, stiffness = 18f)
        val smoothed = if (isFullTurn) {
            // 整圈旋转保留精确整数圈进度，同时同步弹簧角度避免退出时出现角度跳变
            animState.spring.syncAngles(crossFaded.yaw, crossFaded.roll)
            sprung.copy(yaw = crossFaded.yaw, roll = crossFaded.roll)
        } else {
            sprung
        }
        val finalPose = if (yawOverride != null) smoothed.copy(yaw = yawOverride) else smoothed
        // 有外部破界粒子层时隐藏内部小爆发粒子，避免重复绘制
        val framePose = if (controller != null && controller.director.hasParticles()) {
            finalPose.copy(burstProgress = 0f)
        } else finalPose
        animState.lastPose = finalPose
        renderPose = finalPose
        buffer.render(character, framePose)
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
        Canvas(Modifier.fillMaxSize()) {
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
                    translationY = hopOffsetPx + drawShiftY.dp.toPx()
                    rotationZ = combinedRollDeg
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
        if (controller != null && !staticOnly) {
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

private fun avatarCharacterLabel(id: String): String = when (id) {
    "dino" -> tr(R.string.agent_avatar_dino)
    "dragon" -> tr(R.string.agent_avatar_dragon)
    "tiger" -> tr(R.string.agent_avatar_tiger)
    "lion" -> tr(R.string.agent_avatar_lion)
    "robot" -> tr(R.string.agent_avatar_robot)
    "cat" -> tr(R.string.agent_avatar_cat)
    "dog" -> tr(R.string.agent_avatar_dog)
    "bunny" -> tr(R.string.agent_avatar_bunny)
    "fox" -> tr(R.string.agent_avatar_fox)
    "azure_dragon" -> tr(R.string.agent_avatar_azure_dragon)
    "ember_dragon" -> tr(R.string.agent_avatar_ember_dragon)
    "frost_dragon" -> tr(R.string.agent_avatar_frost_dragon)
    "storm_dragon" -> tr(R.string.agent_avatar_storm_dragon)
    "koi_fish" -> tr(R.string.agent_avatar_koi_fish)
    "phoenix" -> tr(R.string.agent_avatar_phoenix)
    "spirit_deer" -> tr(R.string.agent_avatar_spirit_deer)
    "nine_tail_fox" -> tr(R.string.agent_avatar_nine_tail_fox)
    "star_jellyfish" -> tr(R.string.agent_avatar_star_jellyfish)
    "cube_bot" -> tr(R.string.agent_avatar_cube_bot)
    "cube_tv" -> tr(R.string.agent_avatar_cube_tv)
    "cube_knight" -> tr(R.string.agent_avatar_cube_knight)
    "cube_astro" -> tr(R.string.agent_avatar_cube_astro)
    "cube_arcade" -> tr(R.string.agent_avatar_cube_arcade)
    "cube_cat" -> tr(R.string.agent_avatar_cube_cat)
    "cube_dino" -> tr(R.string.agent_avatar_cube_dino)
    "cube_owl" -> tr(R.string.agent_avatar_cube_owl)
    "cube_core" -> tr(R.string.agent_avatar_cube_core)
    "head_bot" -> tr(R.string.agent_avatar_head_bot)
    "head_kitty" -> tr(R.string.agent_avatar_head_kitty)
    "head_tv" -> tr(R.string.agent_avatar_head_tv)
    "head_shiba" -> tr(R.string.agent_avatar_head_shiba)
    "head_frog" -> tr(R.string.agent_avatar_head_frog)
    "head_panda" -> tr(R.string.agent_avatar_head_panda)
    "head_dev" -> tr(R.string.agent_avatar_head_dev)
    "head_slime" -> tr(R.string.agent_avatar_head_slime)
    "head_king" -> tr(R.string.agent_avatar_head_king)
    else -> id
}

private fun avatarMotionLabel(action: String): String = when (action) {
    "signature" -> tr(R.string.agent_avatar_signature)
    "roar" -> tr(R.string.agent_avatar_sig_roar)
    "fire_breath" -> tr(R.string.agent_avatar_sig_fire_breath)
    "pounce" -> tr(R.string.agent_avatar_sig_pounce)
    "king_roar" -> tr(R.string.agent_avatar_sig_king_roar)
    "laser_scan" -> tr(R.string.agent_avatar_sig_laser_scan)
    "purr_knead" -> tr(R.string.agent_avatar_sig_purr_knead)
    "tail_wag" -> tr(R.string.agent_avatar_sig_tail_wag)
    "hyper_hop" -> tr(R.string.agent_avatar_sig_hyper_hop)
    "foxfire" -> tr(R.string.agent_avatar_sig_foxfire)
    "idle" -> tr(R.string.agent_avatar_idle)
    "wave" -> tr(R.string.agent_avatar_wave)
    "thinking" -> tr(R.string.agent_avatar_thinking)
    "dispatch" -> tr(R.string.agent_avatar_dispatch)
    "working" -> tr(R.string.agent_avatar_working)
    "summarizing" -> tr(R.string.agent_avatar_summarizing)
    "approval" -> tr(R.string.agent_avatar_approval)
    "question" -> tr(R.string.agent_avatar_question)
    "done" -> tr(R.string.agent_avatar_done)
    "failed" -> tr(R.string.agent_avatar_failed)
    "stopped" -> tr(R.string.agent_avatar_stopped)
    "independent" -> tr(R.string.agent_avatar_independent)
    "dance" -> tr(R.string.agent_avatar_dance)
    "spin" -> tr(R.string.agent_avatar_spin)
    "jump" -> tr(R.string.agent_avatar_jump)
    "run" -> tr(R.string.agent_avatar_run)
    "squat" -> tr(R.string.agent_avatar_squat)
    "cartwheel" -> tr(R.string.agent_avatar_cartwheel)
    "bounce" -> tr(R.string.agent_avatar_bounce)
    "peek" -> tr(R.string.agent_avatar_peek)
    "shy" -> tr(R.string.agent_avatar_shy)
    "laugh" -> tr(R.string.agent_avatar_laugh)
    "angry" -> tr(R.string.agent_avatar_angry)
    "eat" -> tr(R.string.agent_avatar_eat)
    "sleep_yawn" -> tr(R.string.agent_avatar_sleep_yawn)
    "bow" -> tr(R.string.agent_avatar_bow)
    "nod" -> tr(R.string.agent_avatar_nod)
    "stretch" -> tr(R.string.agent_avatar_stretch)
    "cry" -> tr(R.string.agent_avatar_cry)
    "love" -> tr(R.string.agent_avatar_love)
    "surprised" -> tr(R.string.agent_avatar_surprised)
    "proud" -> tr(R.string.agent_avatar_proud)
    "confused" -> tr(R.string.agent_avatar_confused)
    "scared" -> tr(R.string.agent_avatar_scared)
    "clap" -> tr(R.string.agent_avatar_clap)
    "salute" -> tr(R.string.agent_avatar_salute)
    "peek_right" -> tr(R.string.agent_avatar_peek_right)
    "sing" -> tr(R.string.agent_avatar_sing)
    "flip" -> tr(R.string.agent_avatar_flip)
    "party" -> tr(R.string.agent_avatar_party)
    "coffee" -> tr(R.string.agent_avatar_coffee)
    "read" -> tr(R.string.agent_avatar_read)
    "search" -> tr(R.string.agent_avatar_search)
    "celebrate" -> tr(R.string.agent_avatar_celebrate)
    else -> action
}

/** 当前会话的像素头像编辑器：仅对本会话生效；点击「恢复默认」会清除并退回原工具图标。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentAvatarEditor(
    original: AgentIdentity,
    hasCustom: Boolean,
    dismiss: () -> Unit,
    save: (AgentIdentity) -> Unit,
    clear: () -> Unit,
) {
    var slot by rememberSaveable { mutableIntStateOf(original.portrait.coerceIn(0, PixelStack.characters.lastIndex)) }
    var name by rememberSaveable { mutableStateOf(original.name) }
    var bio by rememberSaveable { mutableStateOf(original.bio) }
    var preview by rememberSaveable { mutableStateOf("idle") }
    var dragYaw by remember { mutableStateOf<Float?>(null) }
    var play by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val previewFx = remember { AgentAvatarController() }
    val view = LocalView.current
    val palette = MaterialTheme.colorScheme
    val extras = SidekickThemeExtras.colors
    val haloAlpha = if (extras.isDark) 0.16f else 0.10f
    val choices = remember { PixelStack.characters.indices.toList() }
    var activeGroup by rememberSaveable { mutableIntStateOf(when {
        slot >= 27 -> 3
        slot >= 18 -> 2
        slot >= 9 -> 1
        else -> 0
    }) }
    val groupItems = when (activeGroup) {
        0 -> choices.filter { it in 0..8 }
        1 -> choices.filter { it in 9..17 }
        2 -> choices.filter { it in 18..26 }
        else -> choices.filter { it >= 27 }
    }

    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr(R.string.agent_avatar_edit) + " · " + ToolVisuals.label(original.tool),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (hasCustom) {
                    TextButton(onClick = clear) { Text(tr(R.string.agent_avatar_reset)) }
                }
            }
            Box(
                Modifier
                    .size(160.dp)
                    .background(
                        Brush.radialGradient(listOf(palette.primary.copy(alpha = haloAlpha), Color.Transparent)),
                        CircleShape,
                    )
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            dragYaw = (dragYaw ?: 0f) + dragAmount * 0.022f
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        previewFx.director.speciesId = PixelStack.character(slot).id
                        val dizzy = previewFx.tap()
                        if (dizzy) SidekickHaptics.tick(view) else SidekickHaptics.click(view)
                    },
                contentAlignment = Alignment.Center,
            ) {
                key(play, slot) {
                    AgentAvatar(
                        identity = original.copy(portrait = slot),
                        size = 128.dp,
                        phase = preview,
                        yawOverride = dragYaw,
                        controller = previewFx,
                    )
                }
            }
            Text(
                tr(R.string.agent_avatar_drag_hint),
                style = MaterialTheme.typography.labelSmall,
                color = palette.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton(onClick = { menu = true }) {
                        Text(tr(R.string.agent_avatar_motion) + " · " + avatarMotionLabel(preview))
                        Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.padding(start = 2.dp).size(18.dp))
                    }
                    DropdownMenu(menu, { menu = false }) {
                        PixelStack.actions.forEach { action ->
                            DropdownMenuItem(
                                text = { Text(avatarMotionLabel(action)) },
                                onClick = {
                                    preview = action; dragYaw = null; play++; menu = false
                                },
                            )
                        }
                    }
                }
                TextButton(onClick = {
                    dragYaw = null
                    previewFx.director.speciesId = PixelStack.character(slot).id
                    previewFx.onDemoScript()
                    SidekickHaptics.click(view)
                }) {
                    Text(tr(R.string.agent_avatar_demo_script))
                }
            }
            Row(
                Modifier.padding(top = 6.dp, bottom = 6.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = activeGroup == 0,
                    onClick = { activeGroup = 0 },
                    label = { Text(tr(R.string.agent_avatar_group_figurines)) },
                )
                FilterChip(
                    selected = activeGroup == 1,
                    onClick = { activeGroup = 1 },
                    label = { Text(tr(R.string.agent_avatar_group_creatures)) },
                )
                FilterChip(
                    selected = activeGroup == 2,
                    onClick = { activeGroup = 2 },
                    label = { Text(tr(R.string.agent_avatar_group_blocks)) },
                )
                FilterChip(
                    selected = activeGroup == 3,
                    onClick = { activeGroup = 3 },
                    label = { Text(tr(R.string.agent_avatar_group_heads)) },
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                groupItems.chunked(5).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        rowItems.forEach { index ->
                            val label = avatarCharacterLabel(PixelStack.character(index).id)
                            val selectedAvatar = slot == index
                            Box(
                                Modifier
                                    .size(58.dp)
                                    .semantics { contentDescription = label; selected = selectedAvatar }
                                    .clip(CircleShape)
                                    .then(if (selectedAvatar) Modifier.border(2.dp, palette.primary, CircleShape) else Modifier)
                                    .clickable {
                                        slot = index; dragYaw = null; play++
                                        previewFx.director.speciesId = PixelStack.character(index).id
                                        previewFx.tap()
                                        SidekickHaptics.tick(view)
                                    }
                                    .padding(3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                AgentAvatar(original.copy(portrait = index), 52.dp)
                                if (selectedAvatar) Surface(
                                    Modifier.align(Alignment.BottomEnd),
                                    shape = CircleShape,
                                    color = palette.primary,
                                    border = BorderStroke(1.5.dp, palette.surfaceContainerLow),
                                ) {
                                    Icon(Icons.Rounded.Check, null, Modifier.padding(2.dp).size(13.dp), tint = palette.onPrimary)
                                }
                            }
                        }
                    }
                }
            }
            Surface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(0.5.dp, extras.hairline),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    TextField(
                        value = name,
                        onValueChange = { if (it.length <= 24) name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(tr(R.string.agent_avatar_nickname)) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = extras.hairline)
                    TextField(
                        value = bio,
                        onValueChange = { if (it.length <= 80) bio = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 2,
                        label = { Text(tr(R.string.agent_avatar_bio)) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
            Text(
                tr(R.string.agent_avatar_local),
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
            )
            Button(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = name.isNotBlank(),
                onClick = { save(original.copy(portrait = slot, name = name.trim(), bio = bio.trim())) },
            ) { Text(tr(R.string.agent_avatar_apply)) }
        }
    }
}
