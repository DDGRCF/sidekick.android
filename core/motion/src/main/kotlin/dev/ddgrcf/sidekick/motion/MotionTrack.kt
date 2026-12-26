package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Feeling
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** 每个可见角色一条时间线。身体节律只从帧间隔累加，表演片段另用局部时钟。 */
class MotionTrack(variationSeed: Int = Random.nextInt()) {
    private val variation = GestureVariation(Random(variationSeed))
    var feeling = Feeling.CALM
    private var lastMs = -1L
    private var startMs = 0L
    private var action = ""
    private var phaseMs = 0.0
    private var orbitMs = 0.0
    private var pace = 1f
    private var targetPace = 1f
    private var orbitRate = 1f
    private val spring = PixelStack.StackPoseSpring()

    fun sample(
        actor: PixelCharacter, request: String, nowMs: Long,
        interaction: StackInteraction = StackInteraction(), offsetMs: Long = 0L,
        localMs: Long? = null, reduced: Boolean = false, context: MotionContext = MotionContext.CHAT,
    ): StackPose {
        val mode = Locomotion.of(actor.id)
        val next = mode.action(if (request == "signature") PixelStack.signatureAction(actor.id) else request)
        if (reduced) return PixelStack.pose(next, 0, reduced = true)
        val now = maxOf(nowMs, lastMs)
        val resumed = lastMs >= 0 && now - lastMs > 600L
        val dt = if (lastMs < 0) 0f else (now - lastMs) * 0.001f
        val traits = actor.temperament
        val style = actor.style
        if (lastMs < 0) {
            phaseMs = (offsetMs + traits.offsetMs + PixelStack.phaseOffsetMs(actor.id)).toDouble()
            orbitMs = phaseMs
        }
        lastMs = now
        if (next != action) {
            action = next
            startMs = now
            variation.begin(next, now)
        }
        val target = when (action) {
            "stopped", "sleep_yawn" -> 0.45f
            "read", "thinking" -> 0.76f
            "working" -> 1.05f + interaction.streamRate.coerceIn(0f, 1f) * 0.44f
            "done", "celebrate", "soar", "swim", "run", "pounce", "jump", "salute", "hyper_hop" -> 1.45f
            else -> 0.94f + interaction.typingEnergy.coerceIn(0f, 1f) * 0.26f
        }
        val attitude = when (action) {
            "idle", "working", "read", "thinking" -> feeling
            else -> Feeling.CALM
        }
        val energy = when (attitude) {
            Feeling.TIRED -> 0.68f
            Feeling.WORRIED -> 0.86f
            Feeling.CURIOUS -> 1.09f
            Feeling.HAPPY -> 1.16f
            Feeling.CALM -> 1f
        }
        // 对指数变速曲线积分，低帧率打盹也按真实秒数推进，长时间离开后不补播中间帧。
        // 先走完上一状态的时间。刚醒时不能按工作速度走完整段打盹间隔。
        val change = (targetPace - pace) * (1f - exp(-dt * 5f))
        val elapsed = (targetPace * dt - change / 5f) * 1000.0 * (0.84f + traits.energy * 0.32f)
        pace += change
        phaseMs += elapsed
        orbitMs += elapsed * orbitRate
        targetPace = target * energy
        val raw = PixelStack.pose(action, phaseMs.toLong(), interaction = style.respond(interaction),
            localElapsedMs = variation.timing(localMs ?: (now - startMs), traits))
        orbitRate = if (context == MotionContext.CHAT || context == MotionContext.LIST)
            raw.sessionAmplitude else 1f
        val base = if (action == "idle" || action == "thinking" || action == "working" || action == "read") {
            // 眼睛先看向目标，头部稍后跟随。慢呼吸和短暂探头不同步。
            val t = raw.animSec
            val curiosity = if (attitude == Feeling.CURIOUS) 1f else 0f
            val low = when (attitude) {
                Feeling.TIRED -> 1f
                Feeling.WORRIED -> 0.55f
                else -> 0f
            }
            val attention = 1f - kotlin.math.abs(interaction.lookX).coerceAtMost(1f)
            val floaty = mode != Locomotion.GROUND
            val idle = action == "idle"
            val breathing = if (floaty) 0.82f else 0f
            val head = actor.id.startsWith("head_")
            raw.copy(
                gazeX = raw.gazeX + sin(t * 1.71f) * 0.18f * attention,
                pitch = raw.pitch + 0.13f * low - 0.07f * curiosity,
                rest = maxOf(raw.rest, low * 0.38f),
                focus = maxOf(raw.focus, 0.75f * curiosity),
                excitement = if (attitude == Feeling.HAPPY) maxOf(raw.excitement, 0.55f) else raw.excitement,
                roll = raw.roll + sin(t * 1.29f) * if (head) 0.046f else 0.027f,
                bobY = raw.bobY + low * 2f + sin(t * 2.02f) * energy * breathing,
                idleWeight = if (idle) context.attention * (1f - low) else 0f,
                earLag = raw.earLag + sin(t * 1.71f - 0.8f) * 0.13f,
            )
        } else raw
        val intensity = when {
            interaction.sleepy || interaction.dizzy || interaction.physicsScared ||
                interaction.tapProgress > 0f || interaction.sendProgress > 0f -> 0f
            action == "idle" -> if (attitude == Feeling.TIRED) 0.28f else 1f
            action == "working" || action == "thinking" || action == "read" -> 0.32f
            else -> 0f
        }
        // 正在跟手或找平衡时，减弱自主探头，避免随机动作抵消输入。
        val directed = maxOf(kotlin.math.abs(interaction.lookX), kotlin.math.abs(interaction.lookY),
            kotlin.math.abs(raw.balanceX), kotlin.math.abs(raw.balanceY),
            kotlin.math.abs(interaction.driftX), kotlin.math.abs(interaction.driftY),
            kotlin.math.abs(raw.depth), interaction.catchReach).coerceAtMost(1f)
        val targetPose = variation.pose(base, now, style, context, intensity * (1f - directed) * context.attention)
        val pose = HiResSculpt.orient(actor.id, targetPose).copy(orbitClock = (orbitMs * 0.001).toFloat())
        // 思考与工作切换时，性格动作可能和新目标同向叠加。按时间限制转头速度。
        val maxYawRate = when (action) {
            "thinking", "working", "read" -> kotlin.math.PI.toFloat()
            else -> Float.POSITIVE_INFINITY
        }
        if (resumed) spring.reset(pose)
        return spring.step(pose, dt, style.stiffness, maxYawRate)
    }
}
