package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.motion.behavior.CompanionMind

/** 每个实例只保存一个角色的姿态和一张可复用的 ARGB 帧，时间由宿主提供。 */
class AvatarPlayer(slot: Int, seed: Int, record: String?) {
    private val character = PixelStack.character(slot, Growth.decode(record, seed))
    private val track = MotionTrack()
    val mind = CompanionMind()
    val pixels = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)

    fun frame(action: String, timeMs: Long, reduced: Boolean): IntArray {
        track.feeling = mind.feeling(timeMs)
        PixelStack.render(character, track.sample(character, action, timeMs, reduced = reduced), pixels)
        return pixels
    }
}
