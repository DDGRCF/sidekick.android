package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.stack.StackMesh
import kotlin.math.sin
import kotlin.math.sqrt

/** 堆叠角色示例。形状和颜色在成长时更新，帧内仅计算部件位置和尺寸。 */
internal object Sprout {
    private val initial = Growth(0)

    fun personalize(base: PixelCharacter, growth: Growth): PixelCharacter {
        val colors = base.paletteArgb.copyOf()
        val seed = growth.seed
        val tint = when ((seed ushr 8) and 3) {
            0 -> 0xFF7F81EF.toInt()
            1 -> 0xFF19C7BA.toInt()
            2 -> 0xFFFF927A.toInt()
            else -> 0xFF4FAFF1.toInt()
        }
        colors[1] = SculptCanvas.mix(colors[1], tint, 0.35f + growth.study * 0.0004f)
        colors[2] = SculptCanvas.mix(colors[2], tint, 0.25f)
        colors[5] = SculptCanvas.mix(colors[5], 0xFFFF63D1.toInt(), sqrt(growth.bond / 1000f))
        colors[7] = SculptCanvas.mix(colors[7], tint, sqrt(growth.study / 1000f) * 0.85f)
        colors[9] = SculptCanvas.mix(colors[9], 0xFFFF724C.toInt(), sqrt(growth.train / 1000f))
        return base.copy(paletteArgb = colors, bodyHiArgb = colors[2], growth = growth)
    }

    fun draw(c: SculptCanvas.Canvas, ch: PixelCharacter, pose: StackPose) {
        val g = ch.growth ?: initial
        val p = ch.paletteArgb
        val t = pose.animSec
        val sway = sin(t * 2.4f) * 1.6f
        val study = sqrt(g.study / 1000f)
        val train = sqrt(g.train / 1000f)
        val bond = sqrt(g.bond / 1000f)
        val stem = 11f + 9f * study + (g.seed and 3)
        val tip = -23f + sway - stem

        fun StackMesh.part(x: Float, y: Float, z: Float, sx: Float, sy: Float = sx, sz: Float = sx) =
            draw(c, p, c.m20, c.m21, c.m22, x, y, z, sx, sy, sz)

        with(SproutParts) {
            shell.part(0f, 5f + sway, 0f, 6.2f, 6f, 6f)
            this.stem.part(0f, tip + stem / 2f, 0f, 5f, stem, 5f)
            for (i in 0..1) {
                val side = i * 2 - 1
                val lift = if (i == 0) pose.pawL else pose.pawR
                foot.part(side * 16f, 40f, 1f, 5f + train, 5f, 5f)
                hand.part(side * (46f - pose.pawIn * 4f), 15f + sway - lift * 4f, 10f + pose.pawIn * 9f, 5f + train * 1.8f)
                val span = 4.2f + 1.8f * study + ((g.seed ushr (i * 3)) and 7) * 0.15f
                val height = 4f + study + sin(t * 3f + side) * 0.55f + pose.earLag * side
                leaves[i].part(side * (span * 3f - 1f), tip - height * 1.6f, 0f, span, height, 5f)
            }
            if (g.bond > 0) flower.part(0f, tip - 3f, 6f, 1.6f + bond * 3.3f)
        }

        for (side in -1..1 step 2) {
            val x = side * 15f + pose.gazeX * 2f
            val y = 5f + sway - pose.gazeZ * 2f
            val closed = pose.blink || pose.mood == "stopped"
            val color = if (pose.loveEyes) p[5] else ch.eyeArgb
            c.faceRect(x, y, 30.2f, 4.6f, if (closed) 1.6f else 7.4f, color)
            if (!closed) c.faceRect(x - 1f, y - 3f, 30.6f, 2f, 2f, SculptCanvas.WHITE_ARGB)
            c.faceRect(side * 21f, 15f + sway, 30.2f, 3.4f, 1.6f, p[5])
        }
        c.faceRect(0f, 12f + sway, 30.2f, 4f, if (pose.surprisedMouth) 4f else 1.5f, ch.eyeArgb)
    }
}
