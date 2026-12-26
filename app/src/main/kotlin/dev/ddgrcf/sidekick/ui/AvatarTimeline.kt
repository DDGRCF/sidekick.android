package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.MotionContext
import dev.ddgrcf.sidekick.motion.MotionTrack
import dev.ddgrcf.sidekick.motion.PixelCharacter
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.StackInteraction
import dev.ddgrcf.sidekick.motion.StackPose

/** 每个会话仅在主线程推进一次动作、关节、重力和粒子。界面拿到的帧不再修改。 */
internal class AvatarTimeline(private val owner: AgentAvatarController) {
    data class Frame(val pose: StackPose, val physics: AvatarPhysicsOutput = AvatarPhysicsOutput())

    private var track = MotionTrack()
    var last: Frame? = null
        private set
    private var actorId = ""
    private var phase = ""
    private var at = -1L
    private var revision = -1
    private var readers = 0
    val observed get() = readers > 0

    fun attach() { readers++ }
    fun detach() { readers-- }

    fun frame(
        actor: PixelCharacter, base: String, now: Long, offset: Long, context: MotionContext,
        gravity: GravitySample, sensorEnabled: Boolean,
    ): Frame {
        val director = owner.director
        if (actorId != actor.id) {
            if (actorId.isNotEmpty()) track = MotionTrack()
            actorId = actor.id
            last = null
        }
        last?.let {
            if (now < at || (now - at < 12 && phase == base && revision == owner.wakeTick)) return it
        }
        val action = director.resolveAndStep(base, now, gravityX = gravity.gravityX, gravityY = gravity.gravityY)
        val effects = director.permitsEffects(base)
        val sleeping = action == "stopped" || action == "sleep_yawn"
        val grip = sensorEnabled && context != MotionContext.INSPECTOR && effects && !sleeping && supportsGrip(actor.id)
        val physics = if (grip) stepPhysics(gravity, now) else null
        val input = if (effects) owner.sample(now) else StackInteraction()
        track.feeling = director.mind.feeling(now)
        val pose = track.sample(
            actor, action, owner.globalElapsedMs(now),
            if (context == MotionContext.INSPECTOR) gravity.applyTo(input) else input, offset,
            director.takeIf { it.hasRunningSequence() }?.stepElapsedMs(now),
            context = context,
        )
        val projected = if (context == MotionContext.INSPECTOR) pose
            else PixelStack.sessionProjection(actor, pose, gravity.applyTo(input, physics))
        at = now
        phase = base
        revision = owner.wakeTick
        return Frame(projected, physics ?: AvatarPhysicsOutput()).also { last = it }
    }

    private fun stepPhysics(g: GravitySample, now: Long): AvatarPhysicsOutput {
        val director = owner.director
        return owner.physics.step(
            g.gravityX, g.gravityY, g.tiltX, g.jerkX, g.jerkY, now,
            onSlideDust = { director.emitBurst("dust", 3, now) },
            onClingStart = {
                director.emitBurst("exclaim", 1, now)
                director.emitBurst("sweat", 1, now)
            },
            onStruggle = { director.emitBurst("sweat", 1, now) },
            onLand = {
                director.emitBurst("dust", 5, now)
                director.enqueue(
                    listOf(AvatarReactionStep("bow", PixelStack.clipDurationMs("bow"))),
                    priority = AvatarPriority.EVENT - 1, nowMs = now,
                )
            },
        )
    }
}
