package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PINK_PAD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB

/** 视线偏移受窗口大小限制，避免手指跟踪与自主扫视叠加时眼睛穿出边框。 */
internal fun Canvas.blockEyes(
    p: StackPose, ey: Float, z: Float, ink: Int, spread: Float, sz: Float,
    cx: Float = 0f, blush: Boolean = false, gazeLimit: Float = sz,
    vertical: Float = sz * 0.62f, cheek: Float = spread + sz * 1.55f,
    cheekY: Float = ey + sz * 1.65f, cheekZ: Float = z,
) {
    val gx = (p.gazeX * sz * 0.55f).coerceIn(-gazeLimit, gazeLimit)
    val y = ey - (p.gazeZ * sz * 0.40f).coerceIn(-vertical, vertical)
    anchors.face(this, cx + gx, y, z, spread, cx, ey + sz * 2.1f)
    for (side in -1..1 step 2) {
        val x = cx + side * spread + gx
        blockEye(p, x, y, z, sz, ink, side)
        if (blush || p.blushBoost) {
            faceRect(cx + side * cheek, cheekY, cheekZ, sz * (if (p.blushBoost) 0.82f else 0.65f),
                sz * 0.4f, if (p.blushBoost) HEART_ARGB else PINK_PAD_ARGB)
        }
    }
}

internal fun Canvas.blockEye(p: StackPose, x: Float, y: Float, z: Float, s: Float, ink: Int, side: Int) {
    when {
        p.blink || p.mood == "stopped" ->
            faceRect(x, y, z, s * 1.06f, s * 0.36f, ink)
        p.loveEyes -> {
            faceRect(x, y, z, s, s * 0.38f, HEART_ARGB)
            for (d in -1..1 step 2) {
                faceRect(x + d * s * 0.54f, y - s * 0.54f, z, s * 0.39f, s * 0.39f, HEART_ARGB)
            }
            faceRect(x, y + s * 0.46f, z, s * 0.64f, s * 0.26f, HEART_ARGB)
            faceRect(x, y + s * 0.78f, z, s * 0.28f, s * 0.22f, HEART_ARGB)
        }
        p.dizzy -> {
            for (d in -1..1 step 2) {
                faceRect(x + d * s * 0.68f, y - s * 0.68f, z, s * 0.34f, s * 0.34f, WHITE_ARGB)
                faceRect(x - d * s * 0.68f, y + s * 0.68f, z, s * 0.34f, s * 0.34f, WHITE_ARGB)
            }
            faceRect(x, y, z, s * 0.43f, s * 0.43f, WHITE_ARGB)
        }
        p.cryEyes -> {
            faceRect(x, y, z, s, s * 0.65f, SKY_ARGB)
            faceRect(x, y + s * 1.38f, z, s * 0.42f, s * 0.9f, SKY_ARGB)
        }
        else -> displayEye(p, x, y, z, s, ink, side)
    }
}

/** 显示屏上的嘴保留至少一格厚度，惊讶时张口，开心时嘴角上扬。 */
internal fun Canvas.screenMouth(
    p: StackPose, x: Float, y: Float, z: Float, width: Float, color: Int, background: Int = SCREEN_BG_ARGB,
) {
    anchors.place(this, "mouth", x, y, z)
    val line = width * 0.29f
    when {
        p.surprisedMouth -> {
            faceRect(x, y, z, width * 0.72f, width * 0.67f, color)
            faceRect(x, y, z + 0.4f, width * 0.32f, width * 0.30f, background)
        }
        p.mood == "done" || p.loveEyes || p.angryEyes || p.cryEyes -> {
            val rise = if (p.angryEyes || p.cryEyes) -line else line
            faceRect(x, y + rise * 0.55f, z, width * 0.73f, line, color)
            for (d in -1..1 step 2) {
                faceRect(x + d * width * 0.88f, y - rise, z, line, line, color)
            }
        }
        else -> faceRect(x, y, z, width * p.resting(1f, 0.58f), line, color)
    }
}
