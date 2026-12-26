package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import dev.ddgrcf.sidekick.motion.behavior.*
import dev.ddgrcf.sidekick.data.ToolActivityKind
import dev.ddgrcf.sidekick.data.classifyToolKind
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import dev.ddgrcf.sidekick.motion.AvatarAnchors
import dev.ddgrcf.sidekick.motion.PixelStack
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** 单步动作剧本：持续 `durationMs` 毫秒，进入该步时可发射一次破界像素特效。 */
internal data class AvatarReactionStep(
    val action: String,
    val durationMs: Long,
    val burst: String? = null,
    val burstCount: Int = 6,
)

/**
 * 同源像素破界粒子：
 * - 所有图案均直接复用 `PixelStack.fxSpriteRows` 与同色系深靛蓝描边（`#21234E`）
 * - 发射位置绑定玩偶真实器官锚点（嘴/双瞳/头顶/爪子/脚底），坐标按像素格吸附
 * - 消散时做像素碎裂/抖动，而非矢量平滑淡出
 */
internal class OverflowParticle(
    val kind: String,
    var x: Float,          // 逻辑格（相对发射点）
    var y: Float,          // 逻辑格（相对发射点）
    var vx: Float,         // 格/s
    var vy: Float,         // 格/s
    val gravity: Float,    // 格/s^2
    val bornMs: Long,
    val lifeMs: Long,
    val sizeDp: Float,     // 逻辑尺寸（用于测试与像素倍率计算）
    val color: Color,      // 仅用于 pixel / confetti / dust / 染色变体
    val anchor: String = "head", // "head"|"mouth"|"eyeL"|"eyeR"|"pawL"|"pawR"|"feet"|"body"
    val pixelScale: Float = 2f,  // 相对玩偶 1px 的整数像素倍率
    val tintOverride: Boolean = false,
    val spawnShiftX: Float = 0f, // 相对锚点的初始偏移（格）
    val spawnShiftY: Float = 0f,
) {
    var window = AvatarWindow.DIRECT
}

/** 同名动作有不同用途，例如闲暇翻书、查看工具结果和手动触发的阅读。 */
internal enum class AvatarWindow {
    IDLE, WORK, DIRECT;

    fun allows(phase: String) = when (this) {
        IDLE -> phase == "idle"
        WORK -> phase == "working" || phase == "thinking" || phase == "summarizing"
        DIRECT -> true
    }
}

/** 动作剧本编排器优先级：数值越大越优先。 */
internal object AvatarPriority {
    const val IDLE = 0
    const val TIME = 10
    const val CODE = 20
    const val EVENT = 30
    const val USER = 40
}

/**
 * 桌面小玩偶动作导演：
 * - 管理带优先级的连续动作剧本（Reaction Sequence）
 * - 按物种选择招牌动作与像素特效
 * - 响应时间节律、久置时长、代码进展（读/搜/改/跑/报错/修复/完成）、前后台与用户手势
 */
@Stable
internal class AvatarDirector(val mind: CompanionMind = CompanionMind()) {
    var traits = Temperament(0)
    private val queue = ArrayDeque<AvatarReactionStep>()
    private var currentStep: AvatarReactionStep? = null
    private var stepStartMs = 0L
    private var activePriority = AvatarPriority.IDLE
    private var activeWindow = AvatarWindow.DIRECT

    private var hadRecentError = false
    private var lastToolKey = ""
    private var lastToolRunMs = 0L
    private var toolCallIndex = 0
    private var lastWorkVarietyMs = 0L
    private var lastFocus = ""
    private var workDelay = 6000L
    private var preview = false
    private var lastBasePhase: String? = null

    /** 当前玩偶物种 ID，用于驱动专属招牌动作、发射锚点与专属像素粒子。 */
    var speciesId: String = "cat"

    /** 当前玩偶的主色/高光色，用于发射从玩偶身体溅出的同色像素碎屑。 */
    var speciesBodyColor: Color = Color(0xFF9EA6C8)
    var speciesAccentColor: Color = Color(0xFFFFD84D)

    val particles = ArrayList<OverflowParticle>(80)
    private var lastTickMs = 0L
    private var lastTrick = ""
    private var lastShakeAction = ""
    private val rng = Random(Random.nextInt())
    private val rest = AvatarRest(rng)

    var activeAction: String = "idle"
        private set

    var transitionProgress: Float = 1f
        private set

    /** 每次实际切换动作时递增，供渲染层冻结起始姿态 `blendFromPose` 做真正的 smoothstep 过渡。 */
    var transitionSeq: Long = 0L
        private set

    private var transitionStartMs: Long = 0L

    var prevAction: String = "idle"
        private set

    fun stepElapsedMs(nowMs: Long): Long = if (currentStep != null) (nowMs - stepStartMs).coerceAtLeast(0L) else 0L

    fun blendProgress(nowMs: Long, blendDurationMs: Long = 240L): Float =
        ((nowMs - transitionStartMs).toFloat() / blendDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)

    fun touch(nowMs: Long = SystemClock.uptimeMillis()) {
        rest.reset()
        if (lastBasePhase == "idle" && activePriority == AvatarPriority.IDLE) {
            cancelSequence()
            switchActiveAction("idle", nowMs)
        }
    }

    /** 这些状态保留体感、呼吸和视线，不能被其他片段或粒子盖住。 */
    internal fun permitsEffects(phase: String): Boolean = when (phase) {
        "approval", "question", "failed", "monitoring", "disconnected", "interrupting", "connecting" -> false
        else -> true
    }

    private fun cancelSequence() {
        queue.clear()
        currentStep = null
        activePriority = AvatarPriority.IDLE
    }

    private fun alignStepDuration(step: AvatarReactionStep): AvatarReactionStep {
        if (PixelStack.isLoopingAction(step.action)) return step
        // 一次性闭环动作强制对齐完整标准时长，保证起势 -> 完整圈数/弧线 -> 落地回正。
        val clipMs = PixelStack.clipDurationMs(step.action)
        return step.copy(durationMs = clipMs)
    }

    private fun switchActiveAction(nextAction: String, nowMs: Long) {
        if (nextAction == activeAction) return
        prevAction = activeAction
        activeAction = nextAction
        transitionStartMs = nowMs
        transitionProgress = 0f
        transitionSeq++
    }

    /** 入队一段动作剧本；高优先级紧急事件可立即抢占，普通/同级动作则尊重当前闭环动作自然收尾。 */
    fun enqueue(
        steps: List<AvatarReactionStep>,
        priority: Int = AvatarPriority.EVENT,
        nowMs: Long = SystemClock.uptimeMillis(),
        clearExisting: Boolean = true,
        window: AvatarWindow = when (priority) {
            AvatarPriority.CODE -> AvatarWindow.WORK
            AvatarPriority.IDLE, AvatarPriority.TIME -> AvatarWindow.IDLE
            else -> AvatarWindow.DIRECT
        },
    ) {
        if (steps.isEmpty() || lastBasePhase?.let { !permitsEffects(it) } == true) return
        if (priority < activePriority && currentStep != null) return
        val aligned = steps.map { step ->
            val action = bodyAction(speciesId, step.action)
            alignStepDuration(if (action == step.action) step else step.copy(action = action))
        }

        val waitForSafeExit = currentStep != null &&
            !PixelStack.isLoopingAction(currentStep!!.action) &&
            priority <= AvatarPriority.CODE &&
            priority == activePriority && window == activeWindow
        if (waitForSafeExit) {
            // 密集的工具调用仅保留最新意图，避免工作已结束却还在回放过期片段。
            if (priority == AvatarPriority.CODE && clearExisting) queue.clear()
            if (queue.size < 3) queue.addAll(aligned)
            return
        }

        if (clearExisting || window != activeWindow) {
            queue.clear()
            currentStep = null
        }
        queue.addAll(aligned)
        activePriority = priority
        activeWindow = window
        if (currentStep == null) {
            advance(nowMs)
        }
    }

    /** 队列按原定时间推进。离开页面后不补放过期的动作和粒子。 */
    private fun advance(startMs: Long, nowMs: Long = startMs) {
        stepStartMs = startMs
        while (queue.isNotEmpty()) {
            val step = queue.removeFirst()
            val age = nowMs - stepStartMs
            if (age < step.durationMs) {
                currentStep = step
                switchActiveAction(step.action, stepStartMs)
                if (age < 150L) step.burst?.let { emitBurst(it, step.burstCount, stepStartMs, activeWindow) }
                return
            }
            stepStartMs += step.durationMs
        }
        currentStep = null
        activePriority = AvatarPriority.IDLE
    }

    /** 在某处追加少量从玩偶身体/特效溅出的同色 1×1 / 2×2 像素碎屑，强化「从像素里崩出来」的质感。 */
    private fun spawnPixelCrumbs(
        anchor: String,
        count: Int,
        nowMs: Long,
        baseAngle: Float,
        spread: Float,
        speedMin: Float,
        speedMax: Float,
        colors: List<Color>,
        gravity: Float = 110f,
    ) {
        repeat(count) { i ->
            val ang = baseAngle + (rng.nextFloat() - 0.5f) * spread
            val spd = speedMin + rng.nextFloat() * (speedMax - speedMin)
            particles += OverflowParticle(
                kind = "pixel",
                x = 0f,
                y = 0f,
                vx = cos(ang) * spd,
                vy = sin(ang) * spd,
                gravity = gravity,
                bornMs = nowMs + i * 22L,
                lifeMs = 460L + rng.nextLong(380L),
                sizeDp = 6f,
                color = colors[i % colors.size],
                anchor = anchor,
                pixelScale = if (i % 3 == 0) 3.0f else 2.0f,
                tintOverride = true,
                spawnShiftX = (rng.nextFloat() - 0.5f) * 6f,
                spawnShiftY = (rng.nextFloat() - 0.5f) * 4f,
            )
        }
    }

    fun emitBurst(
        kind: String, count: Int = 7, nowMs: Long = SystemClock.uptimeMillis(),
        window: AvatarWindow = AvatarWindow.DIRECT,
    ) {
        if (lastBasePhase?.let { !permitsEffects(it) } == true) return
        val first = particles.size
        val floating = floats(speciesId)
        val hand = if (supportsGrip(speciesId) || speciesId == "cube_knight") "pawR" else "body"
        val outlineCol = Color(PixelStack.OUTLINE_COLOR)
        val palette = listOf(
            Color(0xFFFF6B9D),
            Color(0xFFFFE56B),
            Color(0xFF69F6DA),
            Color(0xFF7CEBFF),
            speciesBodyColor,
            speciesAccentColor,
        )
        when (kind) {
            "plane" -> {
                // 从右爪甩出像素纸飞机 + 沿轨迹留像素尾迹碎屑
                particles += OverflowParticle(
                    kind = "plane", x = 0f, y = 0f, vx = 108f, vy = -58f,
                    gravity = 14f, bornMs = nowMs, lifeMs = 980L,
                    sizeDp = 14f, color = Color(0xFFFEFEFA),
                    anchor = hand, pixelScale = 3.0f,
                )
                for (i in 0 until 5) {
                    particles += OverflowParticle(
                        kind = if (i == 0) "mini_star" else "pixel",
                        x = 0f, y = 0f,
                        vx = 14f + i * 16f, vy = -8f - i * 8f,
                        gravity = 12f, bornMs = nowMs + i * 60L, lifeMs = 460L,
                        sizeDp = 6f, color = if (i % 2 == 0) Color(0xFF7CEBFF) else Color(0xFFFEFEFA),
                        anchor = hand, pixelScale = 2.0f, tintOverride = true,
                    )
                }
            }
            "sweat" -> {
                particles += OverflowParticle(
                    kind = "sweat", x = 0f, y = 0f,
                    vx = 24f + rng.nextFloat() * 14f, vy = -22f - rng.nextFloat() * 10f,
                    gravity = 92f, bornMs = nowMs, lifeMs = 760L,
                    sizeDp = 10f, color = Color(0xFF7CEBFF),
                    anchor = "head", pixelScale = 2.5f, spawnShiftX = 12f,
                )
            }
            "zzz" -> {
                particles += OverflowParticle(
                    kind = "zzz", x = 0f, y = 0f, vx = 20f, vy = -30f,
                    gravity = -4f, bornMs = nowMs, lifeMs = 1500L,
                    sizeDp = 13f, color = Color(0xFF7D85D6),
                    anchor = "head", pixelScale = 2.6f, spawnShiftX = 8f, spawnShiftY = -4f,
                )
            }
            "exclaim" -> {
                particles += OverflowParticle(
                    kind = "exclaim", x = 0f, y = 0f, vx = 16f, vy = -50f,
                    gravity = 72f, bornMs = nowMs, lifeMs = 920L,
                    sizeDp = 14f, color = Color(0xFFFF5E6C),
                    anchor = "head", pixelScale = 2.8f, spawnShiftX = 8f,
                )
                spawnPixelCrumbs("head", 4, nowMs, (-PI * 0.5).toFloat(), 1.4f, 28f, 54f, listOf(Color(0xFFFF5E6C), Color(0xFFFFE56B)))
            }
            "qmark" -> {
                particles += OverflowParticle(
                    kind = "qmark", x = 0f, y = 0f, vx = 14f, vy = -40f,
                    gravity = 42f, bornMs = nowMs, lifeMs = 980L,
                    sizeDp = 14f, color = Color(0xFF7CEBFF),
                    anchor = "head", pixelScale = 2.8f, spawnShiftX = 8f,
                )
            }
            "tear" -> {
                // 对称从左右眼角甩出像素泪珠
                for (side in intArrayOf(-1, 1)) {
                    val anc = if (side < 0) "eyeL" else "eyeR"
                    particles += OverflowParticle(
                        kind = "tear", x = 0f, y = 0f,
                        vx = side * (36f + rng.nextFloat() * 16f), vy = -32f - rng.nextFloat() * 12f,
                        gravity = 155f, bornMs = nowMs, lifeMs = 820L,
                        sizeDp = 9f, color = Color(0xFF7CEBFF),
                        anchor = anc, pixelScale = 2.4f,
                    )
                    spawnPixelCrumbs(anc, 2, nowMs, if (side < 0) -2.4f else -0.7f, 0.7f, 22f, 40f, listOf(Color(0xFF7CEBFF), Color(0xFFFEFEFA)))
                }
            }
            "dizzy" -> {
                for (i in 0 until 6) {
                    val ang = i * (2f * PI.toFloat() / 6f)
                    particles += OverflowParticle(
                        kind = if (i % 2 == 0) "star" else "mini_star",
                        x = 0f, y = 0f,
                        vx = cos(ang) * 44f, vy = sin(ang) * 18f - 28f,
                        gravity = 56f, bornMs = nowMs, lifeMs = 1120L,
                        sizeDp = if (i % 2 == 0) 11f else 8f, color = Color(0xFFFFE56B),
                        anchor = "head", pixelScale = if (i % 2 == 0) 2.5f else 2.2f,
                        spawnShiftX = cos(ang) * 10f, spawnShiftY = sin(ang) * 3f,
                    )
                }
            }
            "dust" -> {
                if (floating) {
                    spawnPixelCrumbs("body", 4, nowMs, -1.57f, 2.8f, 22f, 42f, palette, gravity = -6f)
                } else for (side in intArrayOf(-1, 1)) {
                    repeat(2) { i ->
                        particles += OverflowParticle(
                            kind = "dust", x = 0f, y = 0f,
                            vx = side * (28f + rng.nextFloat() * 34f),
                            vy = -12f - rng.nextFloat() * 18f,
                            gravity = 64f, bornMs = nowMs + i * 50L, lifeMs = 620L,
                            sizeDp = 9f, color = Color(0xFFDCD8CE),
                            anchor = "feet", pixelScale = 2.6f, spawnShiftX = side * 6f,
                        )
                    }
                }
            }
            "fire" -> {
                // 龙息由模型沿下颌方向绘制。这里只保留少量余烬，凤凰的火星来自躯干。
                val phoenix = speciesId == "phoenix"
                val cool = speciesId == "azure_dragon"
                repeat(if (phoenix) 6 else 2) { i ->
                    particles += OverflowParticle(
                        kind = if (cool) "spark" else "fire",
                        x = 0f, y = 0f,
                        vx = (rng.nextFloat() - 0.5f) * if (phoenix) 90f else 20f,
                        vy = if (phoenix) -42f else -16f,
                        gravity = -8f, bornMs = nowMs + 180L + i * 130L,
                        lifeMs = if (phoenix) 760L else 280L, sizeDp = 8f,
                        color = if (cool) Color(0xFF52ECFF) else Color(0xFFFF9100),
                        anchor = if (phoenix) "body" else "mouth",
                        pixelScale = if (phoenix) 1.8f else 0.85f, tintOverride = cool,
                    )
                }
                if (speciesId == "dino") {
                    for (side in intArrayOf(-1, 1)) {
                        particles += OverflowParticle(
                            kind = "dust", x = 0f, y = 0f,
                            vx = side * (36f + rng.nextFloat() * 24f), vy = -12f - rng.nextFloat() * 14f,
                            gravity = 56f, bornMs = nowMs, lifeMs = 680L,
                            sizeDp = 9f, color = Color(0xFFD5D2C8),
                            anchor = "feet", pixelScale = 2.6f, spawnShiftX = side * 8f,
                        )
                    }
                }
            }
            "claw" -> {
                // 从右爪挥出三道像素爪痕 + 橙黄火星碎屑
                val clawCols = listOf(Color(0xFFFF6D00), Color(0xFFFFE56B), Color(0xFFFEFEFA))
                for (i in 0 until 2) {
                    particles += OverflowParticle(
                        kind = "claw", x = 0f, y = 0f,
                        vx = 54f + i * 18f, vy = -10f + i * 12f,
                        gravity = 24f, bornMs = nowMs + i * 65L, lifeMs = 640L,
                        sizeDp = 14f, color = clawCols[i % clawCols.size],
                        anchor = hand, pixelScale = 3.0f,
                    )
                }
                spawnPixelCrumbs(hand, 6, nowMs, -0.25f, 1.3f, 52f, 96f, clawCols, gravity = 65f)
            }
            "bolt" -> {
                // 机器人从双眼发射像素闪电，机器兔从脚底弹跳放电
                val boltCols = listOf(Color(0xFF7CEBFF), Color(0xFFFFE56B), Color(0xFFFEFEFA))
                val isEye = PixelStack.signatureAction(speciesId) == "laser_scan"
                val origin = if (floating) "body" else "feet"
                repeat(count.coerceIn(4, 12)) { i ->
                    val anc = if (isEye) (if (i % 2 == 0) "eyeL" else "eyeR") else origin
                    val ang = if (isEye) {
                        (if (i % 2 == 0) -2.4f else -0.7f) + (rng.nextFloat() - 0.5f) * 0.6f
                    } else {
                        (-PI * 0.85 + PI * 0.70 * rng.nextFloat()).toFloat()
                    }
                    val spd = 48f + rng.nextFloat() * 62f
                    particles += OverflowParticle(
                        kind = if (i % 3 == 2) "spark" else "bolt",
                        x = 0f, y = 0f,
                        vx = cos(ang) * spd, vy = sin(ang) * spd - (if (isEye) 6f else 18f),
                        gravity = if (isEye) 26f else 72f,
                        bornMs = nowMs + i * 28L,
                        lifeMs = 580L + rng.nextLong(320L),
                        sizeDp = 11f, color = boltCols[i % boltCols.size],
                        anchor = anc, pixelScale = if (i % 2 == 0) 2.8f else 2.2f,
                    )
                }
                spawnPixelCrumbs(if (isEye) "eyeR" else origin, 5, nowMs, -1.5f, 2.0f, 38f, 84f, boltCols, gravity = 60f)
            }
            "bone" -> {
                val boneCols = listOf(Color(0xFFFEFEFA), Color(0xFFF2B66D), Color(0xFFFF6B9D))
                repeat(count.coerceIn(4, 12)) { i ->
                    val ang = (-PI * 0.88 + PI * 0.76 * (i.toFloat() / maxOf(1, count - 1))).toFloat() +
                        (rng.nextFloat() - 0.5f) * 0.3f
                    val speed = 46f + rng.nextFloat() * 54f
                    particles += OverflowParticle(
                        kind = if (i % 3 == 2) "heart" else "bone",
                        x = 0f, y = 0f,
                        vx = cos(ang) * speed, vy = sin(ang) * speed - 18f,
                        gravity = 104f, bornMs = nowMs + i * 24L,
                        lifeMs = 760L + rng.nextLong(380L),
                        sizeDp = 12f, color = boneCols[i % boneCols.size],
                        anchor = if (i % 2 == 0) "mouth" else "head",
                        pixelScale = 2.6f,
                    )
                }
                spawnPixelCrumbs("head", 4, nowMs, -1.57f, 2.2f, 30f, 68f, listOf(speciesBodyColor, Color(0xFFFFE56B)))
            }
            "foxfire" -> {
                // 从嘴与身周螺旋飘起同源像素狐火 + 青蓝光粒
                val foxCols = listOf(Color(0xFF69F6DA), Color(0xFF7CEBFF), Color(0xFFFEFEFA), speciesBodyColor)
                repeat(count.coerceIn(4, 14)) { i ->
                    val ang = i * (2f * PI.toFloat() / count.coerceIn(4, 14))
                    val speed = 34f + rng.nextFloat() * 48f
                    particles += OverflowParticle(
                        kind = if (i % 4 == 3) "mini_star" else "foxfire",
                        x = 0f, y = 0f,
                        vx = cos(ang) * speed, vy = sin(ang) * speed * 0.6f - 28f,
                        gravity = -22f,
                        bornMs = nowMs + i * 32L,
                        lifeMs = 860L + rng.nextLong(380L),
                        sizeDp = 11f, color = foxCols[i % foxCols.size],
                        anchor = if (i % 2 == 0) "mouth" else "body",
                        pixelScale = 2.6f,
                        spawnShiftX = cos(ang) * 8f,
                    )
                }
                spawnPixelCrumbs("body", 5, nowMs, -1.57f, 3.0f, 26f, 60f, foxCols, gravity = -10f)
            }
            else -> {
                val anc = when (kind) {
                    "note" -> "mouth"
                    "confetti" -> "head"
                    "heart" -> if (speciesId == "cat") "mouth" else "head"
                    else -> "head"
                }
                repeat(count.coerceIn(1, 16)) { i ->
                    val ang = (-PI * 0.92 + (PI * 0.84) * (i.toFloat() / maxOf(1, count - 1))).toFloat() +
                        (rng.nextFloat() - 0.5f) * 0.35f
                    val speed = 46f + rng.nextFloat() * 72f
                    val pKind = when {
                        kind == "confetti" && i % 3 == 0 -> "pixel"
                        kind == "confetti" && i % 3 == 1 -> "mini_star"
                        kind == "confetti" -> "pixel"
                        i % 4 == 3 -> "mini_star"
                        else -> kind
                    }
                    particles += OverflowParticle(
                        kind = pKind,
                        x = 0f, y = 0f,
                        vx = cos(ang) * speed,
                        vy = sin(ang) * speed - 22f,
                        gravity = if (kind == "confetti") 96f else if (pKind == "note") 10f else 66f,
                        bornMs = nowMs + i * 18L,
                        lifeMs = 700L + rng.nextLong(460L),
                        sizeDp = if (pKind == "pixel") 7f else 11f,
                        color = if (pKind == "pixel") palette[i % palette.size] else outlineCol,
                        anchor = anc,
                        pixelScale = when (pKind) {
                            "pixel" -> if (i % 2 == 0) 3.2f else 2.2f
                            "mini_star" -> 2.4f
                            else -> 2.6f
                        },
                        tintOverride = (pKind == "pixel"),
                    )
                }
                // 额外带几颗从玩偶身体色蹦出来的同源像素碎屑
                spawnPixelCrumbs(anc, 3, nowMs, -1.57f, 2.2f, 26f, 58f, listOf(speciesBodyColor, speciesAccentColor, Color(0xFFFEFEFA)))
            }
        }
        // 粒子寿命可长于片段本身，后续动作不可改变已发射粒子的适用范围。
        for (index in first until particles.size) particles[index].window = window
        if (particles.size > 80) {
            particles.subList(0, particles.size - 80).clear()
        }
    }

    /** 根据真实工具调用名映射到更丰富的运动/工作动作组合（不只敲键盘）。 */
    fun onToolCall(toolName: String, nowMs: Long = SystemClock.uptimeMillis()) {
        val k = toolName.trim().lowercase()
        if (k.isBlank()) return
        touch(nowMs)
        if (k == lastToolKey && nowMs - lastToolRunMs < 1500L) return
        lastToolKey = k
        lastToolRunMs = nowMs
        val pickIdx = toolCallIndex++
        val step = when {
            k.contains("compact") || k.contains("summar") -> "summarizing"
            isVerification(k) -> "thinking"
            else -> when (classifyToolKind(k)) {
                ToolActivityKind.READ -> "read"
                ToolActivityKind.SEARCH, ToolActivityKind.WEB -> "search"
                ToolActivityKind.AGENT -> "dispatch"
                ToolActivityKind.EDIT -> "working"
                else -> if (pickIdx % 3 == 0) "thinking" else "working"
            }
        }
        enqueue(listOf(AvatarReactionStep(step, 1700L)), priority = AvatarPriority.CODE, nowMs = nowMs)
    }

    /** 监听工具返回结果：单次报错生气、连续报错哭哭发抖、报错后修好欢呼戴冠。 */
    fun onToolResult(isError: Boolean, nowMs: Long = SystemClock.uptimeMillis(), verified: Boolean = false) {
        touch(nowMs)
        if (isError) {
            mind.record(Experience.FAIL, nowMs)
            hadRecentError = true
            val steps = if (mind.recent(Experience.FAIL, nowMs) >= 2) {
                listOf(
                    AvatarReactionStep("surprised", 500L, burst = "exclaim", burstCount = 1),
                    AvatarReactionStep("scared", 1100L),
                    AvatarReactionStep("cry", 1500L, burst = "tear", burstCount = 2),
                )
            } else {
                listOf(
                    AvatarReactionStep("surprised", 550L, burst = "exclaim", burstCount = 1),
                    AvatarReactionStep("angry", 1300L),
                )
            }
            enqueue(steps, priority = AvatarPriority.EVENT, nowMs = nowMs, window = AvatarWindow.WORK)
        } else if (hadRecentError && verified) {
            mind.record(Experience.RECOVER, nowMs)
            hadRecentError = false
            enqueue(
                listOf(
                    AvatarReactionStep("jump", 600L, burst = "star", burstCount = 6),
                    AvatarReactionStep("clap", 1050L, burst = "confetti", burstCount = 10),
                    AvatarReactionStep("proud", 1250L),
                ),
                priority = AvatarPriority.EVENT,
                nowMs = nowMs,
                window = AvatarWindow.WORK,
            )
        } else if (verified) {
            mind.record(Experience.PASS, nowMs)
        }
    }

    /** 本轮回复完成：长轮触发专属招牌动作 + 撒花庆祝，短轮开心鞠躬。 */
    fun onTurnFinished(turnDurationMs: Long, nowMs: Long = SystemClock.uptimeMillis()) {
        touch(nowMs)
        mind.work(false, nowMs)
        val sig = PixelStack.signatureAction(speciesId)
        val sigBurst = PixelStack.signatureBurst(speciesId)
        if (hadRecentError) {
            hadRecentError = false
            enqueue(listOf(AvatarReactionStep("confused", 1100L)), nowMs = nowMs, window = AvatarWindow.IDLE)
            return
        }
        val steps = if (mind.feeling(nowMs) == Feeling.TIRED) {
            listOf(AvatarReactionStep("nod", 900L), AvatarReactionStep("stretch", 1300L))
        } else if (turnDurationMs >= 12_000L) {
            listOf(
                AvatarReactionStep(sig, 1200L, burst = sigBurst, burstCount = 9),
                AvatarReactionStep(if (bodyAction(speciesId, "celebrate") == sig) "dance" else "celebrate",
                    1500L, burst = "confetti", burstCount = 12),
                AvatarReactionStep("proud", 1100L),
            )
        } else {
            listOf(
                AvatarReactionStep("done", 1150L, burst = "star", burstCount = 5),
                AvatarReactionStep("bow", 850L),
            )
        }
        enqueue(steps, priority = AvatarPriority.EVENT, nowMs = nowMs, window = AvatarWindow.IDLE)
    }

    fun onInterrupted(nowMs: Long = SystemClock.uptimeMillis()) {
        hadRecentError = false
        mind.work(false, nowMs)
        touch(nowMs)
        enqueue(
            listOf(AvatarReactionStep("nod", 820L)),
            priority = AvatarPriority.EVENT,
            nowMs = nowMs,
            window = AvatarWindow.IDLE,
        )
    }

    fun startPreview(nowMs: Long) {
        preview = true
        touch(nowMs)
    }

    fun onEnter(nowMs: Long = SystemClock.uptimeMillis(), hourOfDay: Int = currentHour()) {
        touch(nowMs)
        val steps = when (hourOfDay) {
            in 6..9 -> listOf(
                AvatarReactionStep("stretch", 1050L),
                AvatarReactionStep("wave", 1200L, burst = "star", burstCount = 5),
            )
            in 23..23, in 0..5 -> listOf(
                AvatarReactionStep("sleep_yawn", 1200L, burst = "zzz", burstCount = 1),
                AvatarReactionStep("coffee", 1300L),
            )
            else -> listOf(AvatarReactionStep("wave", 1150L, burst = "star", burstCount = 5))
        }
        enqueue(steps, priority = AvatarPriority.TIME, nowMs = nowMs)
    }

    fun onForegroundReturn(nowMs: Long = SystemClock.uptimeMillis()) {
        if (lastBasePhase == "idle" && (activeAction == "stopped" || activeAction == "sleep_yawn")) return
        touch(nowMs)
        if (hasRunningSequence() || mind.feeling(nowMs) == Feeling.TIRED) return
        val greeting = when {
            traits.curiosity > 0.72f -> "peek"
            traits.sociability > 0.6f -> "wave"
            else -> "nod"
        }
        enqueue(listOf(AvatarReactionStep(greeting, PixelStack.clipDurationMs(greeting))),
            priority = AvatarPriority.TIME, nowMs = nowMs)
    }

    fun onReconnected(nowMs: Long = SystemClock.uptimeMillis()) {
        touch(nowMs)
        enqueue(
            listOf(AvatarReactionStep("nod", 820L)),
            priority = AvatarPriority.TIME,
            nowMs = nowMs,
        )
    }

    /** 双击触发招牌动作，精力充足时可能追加一段不同的动作。 */
    fun onDoubleTap(nowMs: Long = SystemClock.uptimeMillis()) {
        touch(nowMs)
        val sig = PixelStack.signatureAction(speciesId)
        val sigBurst = PixelStack.signatureBurst(speciesId)
        val sigStep = AvatarReactionStep(sig, PixelStack.clipDurationMs(sig), burst = sigBurst, burstCount = 9)
        val followUps = listOf(
            AvatarReactionStep("cartwheel", 1250L, burst = "star", burstCount = 7),
            AvatarReactionStep("bounce", 1300L, burst = "dust", burstCount = 5),
            AvatarReactionStep("run", 1300L, burst = "dust", burstCount = 6),
            AvatarReactionStep("squat", 1350L, burst = "spark", burstCount = 5),
            AvatarReactionStep("flip", 1100L, burst = "star", burstCount = 7),
            AvatarReactionStep("dance", 1300L, burst = "note", burstCount = 7),
            AvatarReactionStep("celebrate", 1150L, burst = "confetti", burstCount = 11),
            AvatarReactionStep("party", 1450L, burst = "confetti", burstCount = 12),
        )
        val rested = mind.feeling(nowMs) != Feeling.TIRED
        val steps = if (rested && rng.nextFloat() < 0.24f + traits.energy * 0.5f) {
            val second = followUps.distinctBy { bodyAction(speciesId, it.action) }.filter {
                val action = bodyAction(speciesId, it.action)
                action != sig && action != lastTrick
            }.random(rng)
            lastTrick = bodyAction(speciesId, second.action)
            listOf(sigStep, second)
        } else listOf(sigStep)
        enqueue(steps, priority = AvatarPriority.USER, nowMs = nowMs)
    }

    /** 摇晃手机 / 甩腕触发的彩蛋（不抢占紧急审批/报错）。 */
    fun onShake(nowMs: Long = SystemClock.uptimeMillis()) {
        touch(nowMs)
        if (activePriority >= AvatarPriority.EVENT && currentStep != null) return
        val choices = when {
            mind.feeling(nowMs) in setOf(Feeling.TIRED, Feeling.WORRIED) -> listOf("confused", "nod", "shy")
            floats(speciesId) -> listOf("bounce", "spin", "dance")
            traits.energy > 0.65f && supportsGrip(speciesId) -> listOf("jump", "cartwheel", "squat", "spin")
            traits.curiosity > traits.sociability -> listOf("peek", "peek_right", "confused")
            else -> listOf("wave", "stretch", "nod")
        }
        val action = choices.filter { it != lastShakeAction }.random(rng)
        lastShakeAction = action
        val burst = when (action) {
            "spin", "cartwheel" -> "dizzy"
            "squat" -> "dust"
            else -> "star"
        }
        enqueue(
            listOf(
                AvatarReactionStep("surprised", PixelStack.clipDurationMs("surprised"), burst = "exclaim", burstCount = 1),
                AvatarReactionStep(action, PixelStack.clipDurationMs(action), burst = burst, burstCount = 5),
            ),
            priority = AvatarPriority.EVENT - 1,
            nowMs = nowMs,
        )
    }

    /** 倒拿手机触发的小反应。 */
    fun onUpsideDown(nowMs: Long = SystemClock.uptimeMillis()) {
        touch(nowMs)
        if (activePriority >= AvatarPriority.EVENT && currentStep != null) return
        enqueue(
            listOf(AvatarReactionStep("scared", PixelStack.clipDurationMs("scared"), burst = "qmark", burstCount = 1)),
            priority = AvatarPriority.EVENT - 1,
            nowMs = nowMs,
        )
    }

    /** 每帧推进导演状态机和自由粒子物理（支持真实重力方向 `(gravityX, gravityY)`），并返回本帧应渲染的动作名。 */
    fun resolveAndStep(
        basePhase: String,
        nowMs: Long = SystemClock.uptimeMillis(),
        hourOfDay: Int = currentHour(),
        minuteOfHour: Int = 0,
        gravityX: Float = 0f,
        gravityY: Float = 1f,
    ): String {
        // 任务事件可能先于下一帧到达，按本帧确认的状态检查整个队列，避免重放旧动作。
        val effects = permitsEffects(basePhase)
        val canceled = currentStep != null && (!effects || !activeWindow.allows(basePhase))
        if (canceled) cancelSequence()
        if (!canceled && basePhase == lastBasePhase && nowMs - lastTickMs in 0L until 12L) return activeAction
        val dt = if (lastBasePhase == null) 0.04f else (nowMs - lastTickMs).coerceIn(0L, 120L) / 1000f
        lastTickMs = nowMs
        lastBasePhase = basePhase

        val iter = particles.iterator()
        while (iter.hasNext()) {
            val pt = iter.next()
            if (!effects || !pt.window.allows(basePhase)) {
                iter.remove()
                continue
            }
            if (nowMs < pt.bornMs) continue
            val age = nowMs - pt.bornMs
            if (age >= pt.lifeMs) {
                iter.remove()
                continue
            }
            pt.x += pt.vx * dt
            pt.y += pt.vy * dt
            pt.vx += pt.gravity * gravityX * dt
            pt.vy += pt.gravity * gravityY * dt
            pt.vx *= (1f - dt * 1.1f).coerceAtLeast(0.55f)
        }

        transitionProgress = blendProgress(nowMs)

        if (basePhase != "idle") rest.reset()

        val cur = currentStep
        if (cur != null && nowMs - stepStartMs >= cur.durationMs) {
            advance(stepStartMs + cur.durationMs, nowMs)
        }
        val working = basePhase == "working" || basePhase == "thinking"
        if (!working) lastWorkVarietyMs = 0L
        if (currentStep != null) return activeAction

        when {
            working -> resolveWork(basePhase, nowMs)
            basePhase == "idle" && !preview -> {
                val minute = hourOfDay * 60 + minuteOfHour
                val action = rest.sample(nowMs, minute < 6 * 60 || minute >= 23 * 60, mind.fatigue(nowMs), traits)
                if (action == "idle" || action == "stopped") {
                    switchActiveAction(action, nowMs)
                } else {
                    val step = AvatarReactionStep(action, PixelStack.clipDurationMs(action))
                    enqueue(listOf(step), AvatarPriority.IDLE, nowMs)
                }
            }
            else -> switchActiveAction(bodyAction(speciesId, basePhase), nowMs)
        }
        return activeAction
    }

    private fun resolveWork(basePhase: String, nowMs: Long) {
        if (lastWorkVarietyMs == 0L || nowMs - lastWorkVarietyMs > workDelay + 1_000L) {
            lastWorkVarietyMs = nowMs
            workDelay = pause(6500L)
        }
        if (nowMs - lastWorkVarietyMs <= workDelay) {
            switchActiveAction(basePhase, nowMs)
            return
        }
        lastWorkVarietyMs = nowMs
        workDelay = pause(6500L)
        val choices = when (mind.feeling(nowMs)) {
            Feeling.TIRED -> listOf("stretch", "nod")
            Feeling.CURIOUS -> listOf("read", "nod")
            else -> listOf(if (basePhase == "thinking") "peek" else "stretch", "nod", "read")
        }
        val glance = choices.filter { it != lastFocus }.random(rng)
        lastFocus = glance
        enqueue(listOf(AvatarReactionStep(glance, 1250L)), AvatarPriority.CODE, nowMs)
    }

    fun hasParticles(): Boolean = particles.isNotEmpty()
    fun hasRunningSequence(): Boolean = currentStep != null || queue.isNotEmpty()

    private fun pause(base: Long): Long =
        (base * (1.20f - 0.40f * traits.energy) * (0.75f + rng.nextFloat() * 0.50f)).toLong()

    private fun currentHour(): Int = LocalTime.now().hour
}

/** 轨迹和精灵共用 128 格画幅，靠近边缘时逐渐减速。绘制不能修改共享控制器中的粒子。 */
internal fun particlePosition(origin: Float, distance: Float, margin: Float): Float {
    val room = (if (distance < 0f) origin else 1f - origin) - margin
    if (room <= 0f) return origin
    return origin + distance * room / (128f * room + kotlin.math.abs(distance))
}

@Composable
internal fun OverflowParticlesOverlay(
    director: AvatarDirector,
    nowMs: Long,
    anchors: AvatarAnchors,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val unitPx = size.minDimension / 128f
        val outlineCol = Color(PixelStack.OUTLINE_COLOR)
        for (pt in director.particles) {
            if (nowMs < pt.bornMs) continue
            val t = ((nowMs - pt.bornMs).toFloat() / pt.lifeMs).coerceIn(0f, 1f)
            // 像素风格退场：不做平滑模糊半透明，改为后段缩小 + 闪烁碎裂成小方块
            if (t > 0.84f && ((nowMs / 45L) and 1L) == 1L) continue
            val stageScale = when {
                t < 0.14f -> 0.65f
                t < 0.72f -> 1.0f
                else -> 0.68f
            }
            // 每颗特效像素块的实际边长与玩偶像素格同源缩放（确保无混用矢量和像素）
            val cell = (unitPx * pt.pixelScale * stageScale).coerceAtLeast(1f)
            val rows = PixelStack.fxSpriteRows(pt.kind)
            val h = rows?.size ?: 1
            val w = rows?.maxOf { it.length } ?: 1
            val mx = (w * cell * 0.5f + 1f) / size.width
            val my = (h * cell * 0.5f + 1f) / size.height
            val x = particlePosition(anchors.x(pt.anchor), pt.x + pt.spawnShiftX, mx)
            val y = particlePosition(anchors.y(pt.anchor), pt.y + pt.spawnShiftY, my)
            if (x < mx || x > 1f - mx || y < my || y > 1f - my) continue
            val pxCenter = (x * size.width).roundToInt().toFloat()
            val pyCenter = (y * size.height).roundToInt().toFloat()
            if (rows == null || pt.kind == "pixel") {
                val s = if (t > 0.72f) cell * 0.85f else cell
                // 带 1px 深蓝紫像素边或纯受光色块，跟玩偶体素风格融为一体
                if (s >= 4f && t < 0.7f) {
                    drawRect(
                        color = outlineCol,
                        topLeft = Offset(pxCenter - s * 0.7f, pyCenter - s * 0.7f),
                        size = Size(s * 1.4f, s * 1.4f),
                    )
                }
                drawRect(
                    color = pt.color,
                    topLeft = Offset(pxCenter - s * 0.5f, pyCenter - s * 0.5f),
                    size = Size(s, s),
                )
                continue
            }

            val startX = pxCenter - (w * cell) * 0.5f
            val startY = pyCenter - (h * cell) * 0.5f
            // 后段碎裂时每隔一格跳过，呈现地道像素消散感
            val dissolve = t > 0.76f
            val cellSize = Size(cell + 0.5f, cell + 0.5f)
            for (ry in 0 until h) {
                val line = rows[ry]
                for (rx in line.indices) {
                    val ch = line[rx]
                    if (ch == '.') continue
                    if (dissolve && ((rx + ry) and 1) == 0) continue
                    val col = if (pt.tintOverride && ch != 'k' && ch != 'w') {
                        pt.color
                    } else {
                        Color(PixelStack.fxColor(ch) ?: PixelStack.OUTLINE_COLOR)
                    }
                    drawRect(
                        color = col,
                        topLeft = Offset(startX + rx * cell, startY + ry * cell),
                        size = cellSize,
                    )
                }
            }
        }
    }
}
