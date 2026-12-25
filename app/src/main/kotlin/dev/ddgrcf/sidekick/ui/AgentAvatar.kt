package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.graphics.asImageBitmap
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

    /** 仅在用户显式为该会话设置过头像时返回对象；否则返回 null，界面保持原来的 ToolIcon。 */
    fun getOrNull(sessionKey: String, tool: String = ""): AgentIdentity? {
        revision
        return readFromPrefs(prefs, bridge, sessionKey, tool)
    }

    fun save(sessionKey: String, item: AgentIdentity) {
        if (sessionKey.isBlank()) return
        val k = key(sessionKey)
        prefs.edit()
            .putInt("$k/avatar", item.portrait.coerceIn(0, PixelStack.characters.lastIndex))
            .putString("$k/name", item.name.trim())
            .putString("$k/bio", item.bio.trim())
            .apply()
        revision++
    }

    /** 恢复默认：清除该会话的自定义头像，回到原来的 ToolIcon 与通知图标。 */
    fun clear(sessionKey: String) {
        if (sessionKey.isBlank()) return
        val k = key(sessionKey)
        prefs.edit()
            .remove("$k/avatar")
            .remove("$k/name")
            .remove("$k/bio")
            .apply()
        revision++
    }

    companion object {
        const val PREFS_NAME = "conversation-avatars"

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

    var wakeTick by mutableIntStateOf(0)
        private set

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
        lastSendMs = SystemClock.uptimeMillis()
        targetLookX = 0f
        targetLookY = 0.25f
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
        comboCount = if (now - lastTapMs <= 650L) comboCount + 1 else 1
        lastTapMs = now
        isDizzy = comboCount >= 3
        if (isDizzy) {
            comboCount = 0
        } else {
            val kinds = arrayOf("heart", "star", "note")
            burstKind = kinds[((now / 13L) % kinds.size).toInt()]
        }
        wakeTick++
        return isDizzy
    }

    fun isActiveNow(nowMs: Long = SystemClock.uptimeMillis()): Boolean {
        val tapDur = if (isDizzy) 1350L else 680L
        return (nowMs - enterMs < 560L) ||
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

internal val LocalAgentIdentities = compositionLocalOf<AgentIdentities?> { null }
internal val LocalSessionAvatarKey = compositionLocalOf { "" }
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
    val custom = if (identities != null && sessionKey.isNotBlank()) identities.getOrNull(sessionKey, tool) else null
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
    private val stills = LruCache<Int, ImageBitmap>(16)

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
    val bgColor = remember(character) { Color(character.bgArgb) }
    val action = remember(phase) { PixelStack.resolveAction(phase) }
    val wake = controller?.wakeTick ?: 0
    val staticOnly = (reduced && yawOverride == null) ||
        (action == "still" && yawOverride == null && controller?.isActiveNow() != true)
    val phaseOffset = remember(identity.tool) { PixelStack.phaseOffsetMs(identity.tool) }

    var frameTick by remember(identity.portrait, action, staticOnly) { mutableIntStateOf(0) }
    var elapsedMs by remember(identity.portrait, action, staticOnly) { mutableLongStateOf(0L) }
    val buffer = remember(identity.portrait) { PixelFrameBuffer() }

    LaunchedEffect(identity.portrait, action, staticOnly, wake) {
        if (staticOnly) return@LaunchedEffect
        val start = SystemClock.uptimeMillis()
        while (true) {
            val activeFx = controller?.isActiveNow() == true
            val intervalMs = when {
                activeFx -> 36L
                action == "idle" || action == "stopped" -> 66L
                else -> 42L
            }
            delay(intervalMs)
            elapsedMs = SystemClock.uptimeMillis() - start
            frameTick++
        }
    }

    val liveImage = if (staticOnly) {
        PixelStackCache.still(identity.portrait)
    } else {
        val _tick = frameTick + wake
        val interaction = controller?.sample() ?: StackInteraction()
        val basePose = PixelStack.pose(action, elapsedMs + (_tick and 0), reduced = reduced, phaseOffsetMs = phaseOffset, interaction = interaction)
        val pose = if (yawOverride != null) basePose.copy(yaw = yawOverride) else basePose
        buffer.render(character, pose)
        buffer.image
    }

    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), CircleShape),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawImage(
                image = liveImage,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                filterQuality = FilterQuality.None,
            )
        }
    }
}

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
    else -> id
}

private fun avatarMotionLabel(action: String): String = when (action) {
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
                    .size(136.dp)
                    .background(
                        Brush.radialGradient(listOf(palette.primary.copy(alpha = haloAlpha), Color.Transparent)),
                        CircleShape,
                    )
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            dragYaw = (dragYaw ?: 0f) + dragAmount * 0.022f
                        }
                    }
                    .clip(CircleShape)
                    .clickable {
                        val dizzy = previewFx.tap()
                        if (dizzy) SidekickHaptics.tick(view) else SidekickHaptics.click(view)
                    },
                contentAlignment = Alignment.Center,
            ) {
                key(play, slot) {
                    AgentAvatar(
                        identity = original.copy(portrait = slot),
                        size = 100.dp,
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
            Column(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                choices.chunked(5).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        rowItems.forEach { index ->
                            val label = avatarCharacterLabel(PixelStack.character(index).id)
                            val selectedAvatar = slot == index
                            Box(
                                Modifier
                                    .size(54.dp)
                                    .semantics { contentDescription = label; selected = selectedAvatar }
                                    .clip(CircleShape)
                                    .then(if (selectedAvatar) Modifier.border(2.dp, palette.primary, CircleShape) else Modifier)
                                    .clickable {
                                        slot = index; dragYaw = null; play++
                                        previewFx.tap()
                                        SidekickHaptics.tick(view)
                                    }
                                    .padding(3.dp),
                            ) {
                                AgentAvatar(original.copy(portrait = index), 48.dp)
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
