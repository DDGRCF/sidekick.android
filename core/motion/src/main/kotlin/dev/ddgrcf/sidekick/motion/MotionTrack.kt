package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Feeling
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** 每个可见角色一条时间线。身体节律只从帧间隔累加，表演片段另用局部时钟。 */
class MotionTrack(variationSeed: Int = Random.nextInt()) {
    private val variation = GestureVariation(Random(variationSeed))
    var feeling = Feeling.CALM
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
        val traits = actor.temperament
        if (lastMs < 0) phaseMs = (offsetMs + traits.offsetMs + PixelStack.phaseOffsetMs(actor.id)).toDouble()
        lastMs = now
        if (next != action) {
            action = next
            from = previous
            startMs = now
            variation.begin(next, now)
        }
        val target = when (action) {
            "stopped", "sleep_yawn" -> 0.45f
            "read", "thinking" -> 0.76f
            "working" -> 1.05f + interaction.streamRate.coerceIn(0f, 1f) * 0.44f
            "done", "celebrate", "run", "pounce", "jump", "salute", "hyper_hop" -> 1.45f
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
        pace += (target * energy - pace) * (1f - exp(-dt * 5f))
        val tempo = 0.84f + traits.energy * 0.32f
        phaseMs += dt * 1000.0 * pace * tempo
        val raw = PixelStack.pose(action, phaseMs.toLong(), interaction = interaction,
            localElapsedMs = variation.timing(localMs ?: (now - startMs), traits))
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
            val floaty = PixelStack.isPureCreature(actor.id)
            val head = actor.id.startsWith("head_")
            raw.copy(
                gazeX = raw.gazeX + sin(t * 1.71f) * 0.18f * attention,
                pitch = raw.pitch + 0.13f * low - 0.07f * curiosity,
                rest = maxOf(raw.rest, low * 0.38f),
                focus = maxOf(raw.focus, 0.75f * curiosity),
                excitement = if (attitude == Feeling.HAPPY) maxOf(raw.excitement, 0.55f) else raw.excitement,
                yaw = raw.yaw * (if (action == "idle") 0.42f else 1f),
                roll = raw.roll + sin(t * 1.29f) * if (head) 0.046f else 0.027f,
                bobY = raw.bobY + low * 2f + sin(t * 2.02f) * energy * (if (floaty) 2.6f else 0.58f),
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
        val targetPose = variation.pose(base, now, traits,
            intensity * (1f - kotlin.math.abs(interaction.lookX).coerceAtMost(1f)))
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
