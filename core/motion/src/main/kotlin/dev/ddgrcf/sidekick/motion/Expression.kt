package dev.ddgrcf.sidekick.motion

import kotlin.math.sin

/** 相同的注意力、兴奋和困倦信号通过不同角色的耳朵、羽翼、尾巴和屏眼表达。 */
internal fun StackPose.resting(awake: Float, asleep: Float) = awake + (asleep - awake) * rest

internal fun SculptCanvas.Canvas.displayEye(
    pose: StackPose, x: Float, y: Float, z: Float, size: Float, ink: Int, side: Int,
) {
    when (pose.mood) {
        "done", "laugh", "celebrate" -> {
            faceRect(x, y - size * 0.45f, z, size * 0.67f, size * 0.27f, ink)
            faceRect(x - size * 0.75f, y, z, size * 0.25f, size * 0.48f, ink)
            faceRect(x + size * 0.75f, y, z, size * 0.25f, size * 0.48f, ink)
        }
        "failed", "angry", "scared" -> {
            faceRect(x, y + 1f, z, size * 0.76f, size * 0.55f, ink)
            faceRect(x + side * size * 0.45f, y - size * 0.72f, z, size * 0.65f, 1.5f, ink)
        }
        else -> {
            val height = size * (1.08f - pose.focus * 0.30f)
            faceRect(x, y, z, size, height, ink)
            // 反光条收在眼框内，随专注时的眼高一起缩短。
            val reflection = SculptCanvas.mix(ink, SculptCanvas.SKY_ARGB, 0.36f)
            faceRect(x, y + height * 0.72f, z + 0.18f, size, height * 0.28f, reflection)
            faceRect(x - size * 0.36f, y - height * 0.38f, z + 0.35f, size * 0.33f, height * 0.32f, SculptCanvas.WHITE_ARGB)
            faceRect(x + size * 0.52f, y + height * 0.42f, z + 0.35f, size * 0.15f, height * 0.15f, SculptCanvas.WHITE_ARGB)
            if (pose.focus > 0.35f) {
                val scan = sin(pose.animSec * 4f)
                faceRect(x + size * scan, y + size * 1.35f, z, size * 0.52f, 1.3f, ink)
            }
        }
    }
}
