package dev.ddgrcf.sidekick.motion

import kotlin.math.exp
import kotlin.math.sin

/** 每个可见角色一条时间线。身体节律只从帧间隔累加，表演片段另用局部时钟。 */
class MotionTrack {
    private var previous: StackPose? = null
    private var from: StackPose? = null
    private var lastMs = -1L
    private var startMs = 0L
    private var action = ""
    private var phaseMs = 0.0
    private var pace = 1f
    private val spring = PixelStack.StackPoseSpring()

    fun sample(
        actor: PixelCharacter, request: String, nowMs: Long,
        interaction: StackInteraction = StackInteraction(), offsetMs: Long = 0L,
        localMs: Long? = null, reduced: Boolean = false,
    ): StackPose {
        val next = if (request == "signature") PixelStack.signatureAction(actor.id) else request
        if (reduced) return PixelStack.pose(next, 0, reduced = true)
        val now = maxOf(nowMs, lastMs)
        val dt = if (lastMs < 0) 0f else (now - lastMs).coerceAtMost(120) * 0.001f
        if (lastMs < 0) phaseMs = (offsetMs + PixelStack.phaseOffsetMs(actor.id)).toDouble()
        lastMs = now
        if (next != action) {
            action = next
            from = previous
            startMs = now
        }
        val target = when (action) {
            "stopped", "sleep_yawn" -> 0.45f
            "read", "thinking" -> 0.76f
            "working" -> 1.05f + interaction.streamRate.coerceIn(0f, 1f) * 0.44f
            "done", "celebrate", "run", "pounce", "jump", "salute", "hyper_hop" -> 1.45f
            else -> 0.94f + interaction.typingEnergy.coerceIn(0f, 1f) * 0.26f
        }
        pace += (target - pace) * (1f - exp(-dt * 5f))
        val variation = (actor.id.hashCode() and 31) / 160f - 0.09f
        phaseMs += dt * 1000.0 * pace * (1f + variation)
        val raw = PixelStack.pose(action, phaseMs.toLong(), interaction = interaction,
            localElapsedMs = localMs ?: (now - startMs))
        val targetPose = if (action == "idle" || action == "thinking" || action == "working" || action == "read") {
            // 眼睛先看向目标，头部稍后跟随。慢呼吸和短暂探头不同步。
            val t = raw.animSec
            val look = sin(t * 1.71f) * (0.5f + 0.5f * sin(t * 0.63f))
            val follow = sin(t * 1.71f - 0.42f)
            val floaty = PixelStack.isPureCreature(actor.id)
            val head = actor.id.startsWith("head_")
            raw.copy(
                gazeX = raw.gazeX + look * if (head) 0.78f else 0.44f,
                yaw = raw.yaw + follow * if (floaty) 0.22f else 0.09f,
                roll = raw.roll + sin(t * 1.29f) * if (head) 0.095f else 0.042f,
                bobY = raw.bobY + sin(t * 2.02f) * if (floaty) 2.6f else 0.58f,
                earLag = raw.earLag + sin(t * 1.71f - 0.8f) * 0.13f,
            )
        } else raw
        val blend = (now - startMs) / 230f
        val source = from
        val pose = if (source != null && blend < 1f) PixelStack.lerpPose(source, targetPose, blend) else targetPose
        val smoothed = spring.step(pose, dt, 18f)
        val result = when (action) {
            "spin", "flip", "cartwheel", "foxfire" -> {
                spring.syncAngles(pose.yaw, pose.roll)
                smoothed.copy(yaw = pose.yaw, roll = pose.roll)
            }
            else -> smoothed
        }
        previous = result
        return result
    }
}
