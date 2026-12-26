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
        val stem = 11f + 9f * study + g.form.reach * 4f + (g.seed and 3)
        val tip = -23f + sway - stem

        fun StackMesh.part(x: Float, y: Float, z: Float, sx: Float, sy: Float = sx, sz: Float = sx) =
            draw(c, p, c.m20, c.m21, c.m22, x, y, z, sx, sy, sz)

        val detailed = c.buf.side > SculptCanvas.DESIGN_SIZE
        with(SproutParts) {
            if (detailed) SproutDetail.shell.part(0f, 5f + sway, 0f, 3.1f, 3f, 3f)
            else shell.part(0f, 5f + sway, 0f, 6.2f, 6f, 6f)
            this.stem.part(0f, tip + stem / 2f, 0f, 5f, stem, 5f)
            for (i in 0..1) {
                val side = i * 2 - 1
                val lift = if (i == 0) pose.pawL else pose.pawR
                val half = if (detailed) 0.5f else 1f
                val shoe = if (detailed) SproutDetail.boot else foot
                val glove = if (detailed) SproutDetail.glove else hand
                shoe.part(side * 16f, 40f - maxOf(0f, side * pose.stride) * 6f, 1f + side * pose.stride * 8f, (5f + train) * half, 5f * half, 5f * half)
                val x = side * (46f - pose.pawIn * 4f)
                val y = 15f + sway - lift * 4f
                val z = 10f + pose.pawIn * 9f
                c.anchors.place(c, if (i == 0) "pawL" else "pawR", x, y, z)
                glove.part(x, y, z, (5f + train * 1.8f) * half)
                val span = 4.2f + 1.8f * study + g.form.softness * 2f + ((g.seed ushr (i * 3)) and 7) * 0.15f
                c.part = side.toByte()
                val height = (4f + study + sin(t * 3f + side) * 0.55f + pose.earLag * side -
                    c.headRig.bend(side, pose) * side * 0.15f).coerceIn(2.4f, 7f)
                c.anchors.place(c, if (side < 0) "earL" else "earR", side * span * 3f, tip - height * 1.6f, 0f)
                if (detailed) SproutDetail.leaves[i].part(side * (span * 3f - 1f), tip - height * 1.6f,
                    0f, span * half, height * half, 2.6f)
                else leaves[i].part(side * (span * 3f - 1f), tip - height * 1.6f, 0f, span, height, 5f)
                c.part = 0
            }
            if (g.bond > 0) flower.part(0f, tip - 3f, 6f, 1.6f + bond * 3.3f)
        }

        c.anchors.place(c, "feet", 0f, 46f, 1f)
        val front = if (detailed) 27.2f else 30.2f
        c.anchors.face(c, pose.gazeX * 2f, 5f + sway - pose.gazeZ * 2f, front, 15f, 0f, 12f + sway)
        for (side in -1..1 step 2) {
            val x = side * 15f + pose.gazeX * 2f
            val y = 5f + sway - pose.gazeZ * 2f
            val closed = pose.blink || pose.mood == "stopped"
            val color = if (pose.loveEyes) p[5] else ch.eyeArgb
            c.faceRect(x, y, front, 4.6f, if (closed) 1.6f else 7.4f, color)
            if (!closed) c.faceRect(x - 1f, y - 3f, front + 0.4f, 2f, 2f, SculptCanvas.WHITE_ARGB)
            c.faceRect(side * 21f, 15f + sway, front, 3.4f, 1.6f, p[5])
        }
        c.faceRect(0f, 12f + sway, front, 4f, if (pose.surprisedMouth) 4f else 1.5f, ch.eyeArgb)
    }
}
