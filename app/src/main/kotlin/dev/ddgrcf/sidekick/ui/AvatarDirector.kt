package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.motion.PixelCharacter
import dev.ddgrcf.sidekick.motion.PixelStack
import java.util.Calendar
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
    var x: Float,          // dp（相对玩偶中心）
    var y: Float,          // dp（相对玩偶中心）
    var vx: Float,         // dp/s
    var vy: Float,         // dp/s
    val gravity: Float,    // dp/s^2
    val bornMs: Long,
    val lifeMs: Long,
    val sizeDp: Float,     // 逻辑尺寸（用于测试与像素倍率计算）
    val color: Color,      // 仅用于 pixel / confetti / dust / 染色变体
    val anchor: String = "head", // "head"|"mouth"|"eyeL"|"eyeR"|"pawL"|"pawR"|"feet"|"body"
    val pixelScale: Float = 2f,  // 相对玩偶 1px 的整数像素倍率
    val tintOverride: Boolean = false,
    val spawnShiftX: Float = 0f, // 相对锚点的初始偏移（dp）
    val spawnShiftY: Float = 0f,
    var anchored: Boolean = false,
)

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
 * - 支持 9 个物种各自的专属招牌动作与同源像素破界特效
 * - 响应时间节律、久置时长、代码进展（读/搜/改/跑/报错/修复/完成）、前后台与用户手势
 */
@Stable
internal class AvatarDirector {
    private val queue = ArrayDeque<AvatarReactionStep>()
    private var currentStep: AvatarReactionStep? = null
    private var stepStartMs = 0L
    private var activePriority = AvatarPriority.IDLE

    private var consecutiveErrors = 0
    private var hadRecentError = false
    private var lastToolKey = ""
    private var lastToolRunMs = 0L
    private var toolCallIndex = 0
    private var lastWorkVarietyMs = 0L
    private var lastUserTouchMs = SystemClock.uptimeMillis()
    private var lastAmbientMs = 0L
    private var lastHourPlayed = -1
    private var lastZzzMs = 0L

    /** 当前玩偶物种 ID，用于驱动专属招牌动作、发射锚点与专属像素粒子。 */
    var speciesId: String = "cat"

    /** 当前玩偶的主色/高光色，用于发射从玩偶身体溅出的同色像素碎屑。 */
    var speciesBodyColor: Color = Color(0xFF9EA6C8)
    var speciesAccentColor: Color = Color(0xFFFFD84D)

    val particles = ArrayList<OverflowParticle>(80)
    private var lastTickMs = 0L
    private var showIndex = 0
    private val rng = Random(SystemClock.uptimeMillis())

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
        lastUserTouchMs = nowMs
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
    ) {
        if (steps.isEmpty()) return
        val aligned = steps.map(::alignStepDuration)
        if (priority < activePriority && currentStep != null) return

        val waitForSafeExit = currentStep != null &&
            !PixelStack.isLoopingAction(currentStep!!.action) &&
            priority <= AvatarPriority.CODE &&
            priority == activePriority
        if (waitForSafeExit) {
            if (queue.size < 3) {
                queue.addAll(aligned)
            }
            return
        }

        if (clearExisting) {
            queue.clear()
            currentStep = null
        }
        queue.addAll(aligned)
        activePriority = priority
        if (currentStep == null) {
            advance(nowMs)
        }
    }

    private fun advance(nowMs: Long) {
        val next = queue.removeFirstOrNull()
        currentStep = next
        stepStartMs = nowMs
        if (next != null) {
            switchActiveAction(next.action, nowMs)
            next.burst?.let { emitBurst(it, next.burstCount, nowMs) }
        } else {
            activePriority = AvatarPriority.IDLE
        }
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

    fun emitBurst(kind: String, count: Int = 7, nowMs: Long = SystemClock.uptimeMillis()) {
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
                    anchor = "pawR", pixelScale = 3.0f,
                )
                for (i in 0 until 5) {
                    particles += OverflowParticle(
                        kind = if (i == 0) "mini_star" else "pixel",
                        x = 0f, y = 0f,
                        vx = 14f + i * 16f, vy = -8f - i * 8f,
                        gravity = 12f, bornMs = nowMs + i * 60L, lifeMs = 460L,
                        sizeDp = 6f, color = if (i % 2 == 0) Color(0xFF7CEBFF) else Color(0xFFFEFEFA),
                        anchor = "pawR", pixelScale = 2.0f, tintOverride = true,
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
                for (side in intArrayOf(-1, 1)) {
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
                // 从嘴巴连续喷出像素火焰 + 火星像素碎屑 + 若是恐龙顺便震出脚底尘土！
                val fireCols = listOf(Color(0xFFFF5E6C), Color(0xFFFF9100), Color(0xFFFFE56B), Color(0xFFFEFEFA))
                repeat(count.coerceIn(4, 14)) { i ->
                    val ang = (-PI * 0.62 + rng.nextFloat() * PI * 0.56).toFloat()
                    val speed = 44f + rng.nextFloat() * 58f
                    particles += OverflowParticle(
                        kind = if (i % 4 == 3) "spark" else "fire",
                        x = 0f, y = 0f,
                        vx = cos(ang) * speed,
                        vy = sin(ang) * speed - 10f,
                        gravity = -18f,
                        bornMs = nowMs + i * 38L,
                        lifeMs = 640L + rng.nextLong(380L),
                        sizeDp = 11f,
                        color = fireCols[i % fireCols.size],
                        anchor = "mouth",
                        pixelScale = if (i % 3 == 0) 3.0f else 2.4f,
                        spawnShiftX = (rng.nextFloat() - 0.5f) * 4f,
                    )
                }
                spawnPixelCrumbs("mouth", 6, nowMs, (-PI * 0.45).toFloat(), 1.3f, 48f, 92f, fireCols, gravity = -8f)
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
                        anchor = "pawR", pixelScale = 3.0f,
                    )
                }
                spawnPixelCrumbs("pawR", 6, nowMs, -0.25f, 1.3f, 52f, 96f, clawCols, gravity = 65f)
            }
            "bolt" -> {
                // 机器人从双眼发射像素闪电，机器兔从脚底弹跳放电
                val boltCols = listOf(Color(0xFF7CEBFF), Color(0xFFFFE56B), Color(0xFFFEFEFA))
                val isEye = speciesId == "robot"
                repeat(count.coerceIn(4, 12)) { i ->
                    val anc = if (isEye) (if (i % 2 == 0) "eyeL" else "eyeR") else "feet"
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
                spawnPixelCrumbs(if (isEye) "eyeR" else "feet", 5, nowMs, -1.5f, 2.0f, 38f, 84f, boltCols, gravity = 60f)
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
        if (particles.size > 80) {
            particles.subList(0, particles.size - 80).clear()
        }
    }

    /** 根据真实工具调用名映射到更丰富的运动/工作动作组合（不只敲键盘）。 */
    fun onToolCall(toolName: String, nowMs: Long = SystemClock.uptimeMillis()) {
        val k = toolName.trim().lowercase()
        if (k.isBlank()) return
        lastUserTouchMs = nowMs
        if (k == lastToolKey && nowMs - lastToolRunMs < 1500L) return
        lastToolKey = k
        lastToolRunMs = nowMs
        val pickIdx = toolCallIndex++
        val steps = when {
            k.contains("read") || k.contains("view") || k.contains("cat") || k.contains("list_dir") || k.contains("glob") -> {
                val pool = listOf("read", "peek", "peek_right", "read")
                listOf(AvatarReactionStep(pool[pickIdx % pool.size], 2000L))
            }
            k.contains("grep") || k.contains("search") || k.contains("find") || k.contains("web") -> {
                val act = if (pickIdx % 2 == 0) "search" else "spin"
                listOf(AvatarReactionStep(act, 1900L, burst = "qmark", burstCount = 1))
            }
            k.contains("compact") || k.contains("summar") -> {
                listOf(
                    AvatarReactionStep("summarizing", 1600L),
                    AvatarReactionStep("stretch", 1000L, burst = "spark", burstCount = 4),
                )
            }
            k.contains("test") || k.contains("build") || k.contains("compile") -> {
                val act = if (pickIdx % 2 == 0) "bounce" else "squat"
                listOf(AvatarReactionStep(act, 1800L, burst = "dust", burstCount = 4))
            }
            k.contains("bash") || k.contains("shell") || k.contains("exec") || k.contains("run") -> {
                val act = when (pickIdx % 3) { 0 -> "run"; 1 -> "spin"; else -> "cartwheel" }
                listOf(AvatarReactionStep(act, 1700L, burst = if (act == "run") "dust" else "star", burstCount = 5))
            }
            k.contains("edit") || k.contains("write") || k.contains("patch") || k.contains("replace") || k.contains("apply") -> {
                if (pickIdx % 3 == 2) {
                    listOf(
                        AvatarReactionStep("working", 1500L),
                        AvatarReactionStep("jump", 750L, burst = "dust", burstCount = 4),
                    )
                } else {
                    listOf(AvatarReactionStep("working", 2000L))
                }
            }
            else -> {
                val mix = listOf("working", "run", "spin", "bounce")
                listOf(AvatarReactionStep(mix[pickIdx % mix.size], 1900L))
            }
        }
        enqueue(steps, priority = AvatarPriority.CODE, nowMs = nowMs)
    }

    /** 监听工具返回结果：单次报错生气、连续报错哭哭发抖、报错后修好欢呼戴冠。 */
    fun onToolResult(isError: Boolean, nowMs: Long = SystemClock.uptimeMillis()) {
        lastUserTouchMs = nowMs
        if (isError) {
            consecutiveErrors++
            hadRecentError = true
            val steps = if (consecutiveErrors >= 2) {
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
            enqueue(steps, priority = AvatarPriority.EVENT, nowMs = nowMs)
        } else if (hadRecentError) {
            consecutiveErrors = 0
            hadRecentError = false
            enqueue(
                listOf(
                    AvatarReactionStep("jump", 600L, burst = "star", burstCount = 6),
                    AvatarReactionStep("clap", 1050L, burst = "confetti", burstCount = 10),
                    AvatarReactionStep("proud", 1250L),
                ),
                priority = AvatarPriority.EVENT,
                nowMs = nowMs,
            )
        } else {
            consecutiveErrors = 0
        }
    }

    /** 本轮回复完成：长轮触发专属招牌动作 + 撒花庆祝，短轮开心鞠躬。 */
    fun onTurnFinished(turnDurationMs: Long, nowMs: Long = SystemClock.uptimeMillis()) {
        lastUserTouchMs = nowMs
        val sig = PixelStack.signatureAction(speciesId)
        val sigBurst = PixelStack.signatureBurst(speciesId)
        val steps = if (turnDurationMs >= 12_000L) {
            listOf(
                AvatarReactionStep(sig, 1200L, burst = sigBurst, burstCount = 9),
                AvatarReactionStep("celebrate", 1500L, burst = "confetti", burstCount = 12),
                AvatarReactionStep("proud", 1100L),
            )
        } else {
            listOf(
                AvatarReactionStep("done", 1150L, burst = sigBurst, burstCount = 8),
                AvatarReactionStep("bow", 850L),
            )
        }
        enqueue(steps, priority = AvatarPriority.EVENT, nowMs = nowMs)
    }

    fun onInterrupted(nowMs: Long = SystemClock.uptimeMillis()) {
        lastUserTouchMs = nowMs
        enqueue(
            listOf(
                AvatarReactionStep("stopped", 550L),
                AvatarReactionStep("bow", 800L),
            ),
            priority = AvatarPriority.EVENT,
            nowMs = nowMs,
        )
    }

    fun onEnter(nowMs: Long = SystemClock.uptimeMillis(), hourOfDay: Int = currentHour()) {
        lastUserTouchMs = nowMs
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
        lastUserTouchMs = nowMs
        enqueue(
            listOf(
                AvatarReactionStep("jump", 520L, burst = "heart", burstCount = 6),
                AvatarReactionStep("love", 1000L),
            ),
            priority = AvatarPriority.EVENT,
            nowMs = nowMs,
        )
    }

    fun onReconnected(nowMs: Long = SystemClock.uptimeMillis()) {
        lastUserTouchMs = nowMs
        enqueue(
            listOf(AvatarReactionStep("wave", 1050L, burst = "spark", burstCount = 6)),
            priority = AvatarPriority.EVENT,
            nowMs = nowMs,
        )
    }

    /** 双击优先播放该物种独一无二的专属招牌动作与破界粒子，再接一段趣味才艺演出。 */
    fun onDoubleTap(nowMs: Long = SystemClock.uptimeMillis()) {
        lastUserTouchMs = nowMs
        val sig = PixelStack.signatureAction(speciesId)
        val sigBurst = PixelStack.signatureBurst(speciesId)
        val sigStep = AvatarReactionStep(sig, 1500L, burst = sigBurst, burstCount = 9)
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
        val second = followUps[showIndex++ % followUps.size]
        enqueue(listOf(sigStep, second), priority = AvatarPriority.USER, nowMs = nowMs)
    }

    /** 编辑面板一键演练完整反应剧本（含该物种专属招牌动作）。 */
    fun onPlayDemoScript(nowMs: Long = SystemClock.uptimeMillis()) {
        val sig = PixelStack.signatureAction(speciesId)
        val sigBurst = PixelStack.signatureBurst(speciesId)
        enqueue(
            listOf(
                AvatarReactionStep("wave", 900L, burst = "star", burstCount = 6),
                AvatarReactionStep(sig, 1400L, burst = sigBurst, burstCount = 10),
                AvatarReactionStep("search", 1000L, burst = "qmark", burstCount = 1),
                AvatarReactionStep("working", 1100L),
                AvatarReactionStep("surprised", 550L, burst = "exclaim", burstCount = 1),
                AvatarReactionStep("angry", 900L),
                AvatarReactionStep("clap", 900L, burst = "star", burstCount = 6),
                AvatarReactionStep("celebrate", 1300L, burst = "confetti", burstCount = 12),
                AvatarReactionStep("proud", 1000L),
            ),
            priority = AvatarPriority.USER,
            nowMs = nowMs,
        )
    }

    /** 摇晃手机 / 甩腕触发的彩蛋（不抢占紧急审批/报错）。 */
    fun onShake(nowMs: Long = SystemClock.uptimeMillis()) {
        lastUserTouchMs = nowMs
        if (activePriority >= AvatarPriority.EVENT && currentStep != null) return
        enqueue(
            listOf(
                AvatarReactionStep("surprised", PixelStack.clipDurationMs("surprised"), burst = "exclaim", burstCount = 1),
                AvatarReactionStep("spin", PixelStack.clipDurationMs("spin"), burst = "dizzy", burstCount = 6),
            ),
            priority = AvatarPriority.EVENT - 1,
            nowMs = nowMs,
        )
    }

    /** 倒拿手机触发的小反应。 */
    fun onUpsideDown(nowMs: Long = SystemClock.uptimeMillis()) {
        lastUserTouchMs = nowMs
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
        minuteOfHour: Int = currentMinute(),
        gravityX: Float = 0f,
        gravityY: Float = 1f,
    ): String {
        // 导航转场期间若列表页和详情页同帧并存，12ms 内跳过二次推进，避免双倍步进抖动
        if (lastTickMs != 0L && nowMs - lastTickMs in 0L until 12L) {
            return activeAction
        }
        val dt = if (lastTickMs == 0L) 0.04f else ((nowMs - lastTickMs).coerceIn(1L, 120L) / 1000f)
        lastTickMs = nowMs

        val iter = particles.iterator()
        while (iter.hasNext()) {
            val pt = iter.next()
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

        val cur = currentStep
        if (cur != null && nowMs - stepStartMs >= cur.durationMs) {
            advance(nowMs)
        }

        val urgent = basePhase == "approval" || basePhase == "question"
        if (urgent && activePriority < AvatarPriority.EVENT) {
            queue.clear()
            currentStep = null
            activePriority = AvatarPriority.IDLE
        }

        val resolved = if (currentStep != null) {
            activeAction
        } else {
            if (basePhase == "working" || basePhase == "thinking") {
                // 持续执行时不再一直傻坐着敲键盘，每 ~4.0s 安全穿插一段完整闭环运动动作！
                val sig = PixelStack.signatureAction(speciesId)
                if (lastWorkVarietyMs == 0L) lastWorkVarietyMs = nowMs
                if (nowMs - lastWorkVarietyMs > 4_000L) {
                    lastWorkVarietyMs = nowMs
                    val sportPool = listOf("spin", "jump", "run", "bounce", "squat", "cartwheel", "flip", "stretch", "dance", sig)
                    val pick = sportPool[rng.nextInt(sportPool.size)]
                    val burst = when (pick) {
                        "run", "jump", "bounce", "squat" -> "dust"
                        "cartwheel", "flip", "spin" -> "star"
                        sig -> PixelStack.signatureBurst(speciesId)
                        else -> null
                    }
                    enqueue(
                        listOf(AvatarReactionStep(pick, PixelStack.clipDurationMs(pick), burst = burst, burstCount = 5)),
                        priority = AvatarPriority.CODE,
                        nowMs = nowMs,
                        clearExisting = false,
                    )
                } else {
                    switchActiveAction(basePhase, nowMs)
                }
                activeAction
            } else if (basePhase == "idle") {
                lastWorkVarietyMs = 0L
                val idleMs = nowMs - lastUserTouchMs
                val lateNight = hourOfDay in 0..5 || hourOfDay == 23
                val sig = PixelStack.signatureAction(speciesId)
                when {
                    minuteOfHour == 59 && lastHourPlayed != hourOfDay -> {
                        lastHourPlayed = hourOfDay
                        enqueue(
                            listOf(
                                AvatarReactionStep("stretch", PixelStack.clipDurationMs("stretch"), burst = "spark", burstCount = 5),
                                AvatarReactionStep(sig, PixelStack.clipDurationMs(sig), burst = PixelStack.signatureBurst(speciesId), burstCount = 6),
                            ),
                            priority = AvatarPriority.TIME,
                            nowMs = nowMs,
                        )
                    }
                    lateNight && idleMs > 28_000L -> {
                        if (nowMs - lastZzzMs > 2200L) {
                            lastZzzMs = nowMs
                            emitBurst("zzz", 1, nowMs)
                        }
                        switchActiveAction("stopped", nowMs)
                    }
                    idleMs > 180_000L && nowMs - lastAmbientMs > 9_000L -> {
                        lastAmbientMs = nowMs
                        val ambientPool = when (speciesPersonality(speciesId)) {
                            "quiet" -> listOf("sleep_yawn", "stopped", "sleep_yawn", "stretch", "read", "coffee", sig)
                            "bouncy" -> listOf("bounce", "jump", "hyper_hop", "run", "squat", sig)
                            "swordsman" -> listOf("salute", "proud", "roar", "stretch", sig)
                            else -> listOf("peek", "peek_right", "eat", "dance", "spin", sig)
                        }
                        val pick = ambientPool[((nowMs / 9_000L) % ambientPool.size).toInt()]
                        enqueue(
                            listOf(
                                AvatarReactionStep(
                                    pick,
                                    if (pick == "stopped") 3800L else PixelStack.clipDurationMs(pick),
                                    burst = if (pick == "sleep_yawn" || pick == "stopped") "zzz" else if (pick == sig) PixelStack.signatureBurst(speciesId) else null,
                                    burstCount = if (pick == sig) 6 else 1,
                                ),
                            ),
                            priority = AvatarPriority.TIME,
                            nowMs = nowMs,
                        )
                    }
                    nowMs - lastAmbientMs > personalityIntervalMs(speciesId) -> {
                        lastAmbientMs = nowMs
                        val pKind = speciesPersonality(speciesId)
                        val moodPool = when {
                            hourOfDay in 0..5 || hourOfDay == 23 -> listOf("sleep_yawn", "stopped", "coffee", "stretch")
                            pKind == "quiet" -> listOf("sleep_yawn", "stopped", "read", "coffee", "stretch", "nod", sig)
                            pKind == "bouncy" -> listOf("bounce", "jump", "cartwheel", "run", "squat", "flip", sig)
                            pKind == "swordsman" -> listOf("salute", "proud", "spin", "roar", "stretch", sig)
                            hourOfDay in 6..9 -> listOf("stretch", "run", "jump", "squat", "bounce", "wave", sig)
                            hourOfDay in 12..13 -> listOf("eat", "coffee", "spin", "jump", "dance", sig)
                            else -> listOf("dance", "spin", "wave", "peek", "peek_right", "sing", sig)
                        }
                        val pick = moodPool[rng.nextInt(moodPool.size)]
                        val burst = when (pick) {
                            "run", "jump", "bounce" -> "dust"
                            "cartwheel", "flip", "spin" -> "star"
                            "sleep_yawn", "stopped" -> "zzz"
                            sig -> PixelStack.signatureBurst(speciesId)
                            else -> null
                        }
                        val dur = if (pick == "stopped") 3400L else PixelStack.clipDurationMs(pick)
                        enqueue(
                            listOf(AvatarReactionStep(pick, dur, burst = burst, burstCount = if (burst == "zzz") 1 else 5)),
                            priority = AvatarPriority.TIME,
                            nowMs = nowMs,
                        )
                    }
                    else -> {
                        switchActiveAction("idle", nowMs)
                    }
                }
                activeAction
            } else {
                lastWorkVarietyMs = 0L
                switchActiveAction(basePhase, nowMs)
                basePhase
            }
        }
        return resolved
    }

    fun hasParticles(): Boolean = particles.isNotEmpty()
    fun hasRunningSequence(): Boolean = currentStep != null || queue.isNotEmpty()

    private fun speciesPersonality(id: String): String = when (id) {
        "cube_knight", "dragon", "lion", "dino", "cube_dino", "head_king",
        "azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon",
        -> "swordsman"
        "bunny", "dog", "cube_arcade", "head_frog", "head_slime" -> "bouncy"
        "cat", "cube_cat", "cube_owl", "head_panda", "head_dev",
        "star_jellyfish", "spirit_deer", "koi_fish", "nine_tail_fox",
        -> "quiet"
        else -> "hyper"
    }

    private fun personalityIntervalMs(id: String): Long = when (speciesPersonality(id)) {
        "quiet" -> 10_500L
        "bouncy" -> 4_800L
        "swordsman" -> 6_200L
        else -> 5_600L
    }

    private fun currentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    private fun currentMinute(): Int = Calendar.getInstance().get(Calendar.MINUTE)
}

/**
 * 同源像素破界特效层：
 * 直接按玩偶 `128×128` 像素网格尺寸绘制 `PixelStack.fxSpriteRows` 无抗锯齿方块，
 * 从玩偶真实器官（嘴/瞳/头/爪/脚）发射，消散时像素碎裂退场。
 */
@Composable
internal fun OverflowParticlesOverlay(
    director: AvatarDirector,
    nowMs: Long,
    avatarSize: Dp = 44.dp,
    character: PixelCharacter? = null,
    yaw: Float = 0f,
    bobYPx: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val pad = 96.dp
    Canvas(
        modifier = modifier.layout { measurable, constraints ->
            val padPx = pad.roundToPx()
            val w = (constraints.maxWidth.takeIf { it != Constraints.Infinity } ?: 0) + padPx * 2
            val h = (constraints.maxHeight.takeIf { it != Constraints.Infinity } ?: 0) + padPx * 2
            val p = measurable.measure(Constraints.fixed(w, h))
            layout(0, 0) {
                p.place(-padPx, -padPx)
            }
        },
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val avatarPx = avatarSize.toPx()
        // 与玩偶视觉像素比例保持一致（逻辑基准 128 格，避免升至 256px 后粒子缩细一半）
        val unitPx = (avatarPx / 128f).coerceAtLeast(1f)
        val species = character?.id ?: director.speciesId
        val outlineCol = Color(PixelStack.OUTLINE_COLOR)

        for (pt in director.particles) {
            if (nowMs < pt.bornMs) continue
            // 首次绘制时将发射点锁定到玩偶对应器官的真实画布坐标（dp）
            if (!pt.anchored) {
                val (ax, ay) = PixelStack.emitAnchorPx(species, pt.anchor, yaw)
                val ancDpX = (ax * unitPx) / density
                val ancDpY = ((ay + bobYPx * 2f) * unitPx) / density
                pt.x += ancDpX + pt.spawnShiftX
                pt.y += ancDpY + pt.spawnShiftY
                pt.anchored = true
            }
            val t = ((nowMs - pt.bornMs).toFloat() / pt.lifeMs).coerceIn(0f, 1f)
            // 像素风格退场：不做平滑模糊半透明，改为后段缩小 + 闪烁碎裂成小方块
            if (t > 0.84f && ((nowMs / 45L) and 1L) == 1L) continue
            val stageScale = when {
                t < 0.14f -> 0.65f
                t < 0.72f -> 1.0f
                else -> 0.68f
            }
            // 每颗特效像素块的实际边长与玩偶像素格同源缩放（确保无混用矢量和像素）
            val cell = (unitPx * pt.pixelScale * stageScale).coerceAtLeast(2.2f)
            // 坐标严格吸附到像素格，保留锐利像素动画手感
            val pxCenter = cx + (pt.x.dp.toPx() * 0.92f / cell).roundToInt() * cell
            val pyCenter = cy + (pt.y.dp.toPx() * 0.88f / cell).roundToInt() * cell

            val rows = PixelStack.fxSpriteRows(pt.kind)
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

            val h = rows.size
            val w = rows.maxOf { it.length }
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
