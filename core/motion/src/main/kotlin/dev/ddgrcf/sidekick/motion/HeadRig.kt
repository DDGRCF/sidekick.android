package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import kotlin.math.*

/** 两段等长连杆的平面逆运动学。限制末端距离，防止折回头壳或拉长连杆。 */
internal class TwoLink {
    var elbowX = 0f
        private set
    var elbowY = 0f
        private set
    var tipX = 0f
        private set
    var tipY = 0f
        private set

    fun solve(length: Float, x: Float, up: Float, side: Int) {
        val angle = atan2(x, up).coerceIn(-0.98f, 0.98f)
        val reach = sqrt(x*x + up*up).coerceIn(length * 0.68f, length)
        val bend = sqrt(maxOf(0f, length * length - reach * reach)) * 0.5f * side
        val sn = sin(angle)
        val cs = cos(angle)
        tipX = reach * sn
        tipY = reach * cs
        elbowX = tipX * 0.5f - bend * cs
        elbowY = tipY * 0.5f + bend * sn
    }
}

/** 局部坐标原点在部件根部，向上为正。左、右部件共用解算缓冲。 */
internal class HeadRig {
    private val link = TwoLink()
    var side = 0
    var pullX = 0f
    var pullUp = 0f

    fun antenna(c: Canvas, pose: StackPose, sd: Int, bob: Float, shaft: Int, light: Int, tv: Boolean) {
        val baseX = sd * if (tv) 9f else 19f
        val baseY = bob - if (tv) 29f else 32f
        val length = if (tv) 37f else 25.5f
        val radius = if (tv) 2.8f else 3.6f
        val lamp = if (tv) 5.2f else 7.8f
        val sway = sin(pose.animSec * 3.2f + sd * 0.45f) * 0.055f + pose.earLag * 0.22f
        val tilt = sd * ((if (tv) 0.44f else 0.05f) + pose.rest * 0.57f) + sway + pose.gazeX * 0.06f
        val reach = length * (0.995f - pose.rest * 0.10f)
        link.solve(length, sin(tilt) * reach + if (side == sd) pullX else 0f,
            cos(tilt) * reach + if (side == sd) pullUp else 0f, sd)
        val x = baseX + link.elbowX
        val y = baseY - link.elbowY
        val tipX = baseX + link.tipX
        val tipY = baseY - link.tipY
        c.part = sd.toByte()
        c.box(baseX, baseY, 0f, radius + 1.7f, 3.5f, radius + 1.7f, shaft)
        c.box((baseX + x) * 0.5f, (baseY + y) * 0.5f, 0f, radius, length * 0.25f + 1f,
            radius, shaft, rotZ = atan2(link.elbowX, link.elbowY))
        c.box((x + tipX) * 0.5f, (y + tipY) * 0.5f, 0f, radius, length * 0.25f + 1f,
            radius, shaft, rotZ = atan2(tipX - x, y - tipY))
        c.bevel.draw(c, tipX, tipY, 0f, lamp, lamp, lamp, light, bevel = 1.4f)
        if (!tv) c.glowSph(tipX, tipY, 4f, 14f, light, 0.36f)
        c.part = 0
    }

    fun ear(c: Canvas, pose: StackPose, sd: Int, bob: Float, body: Int, inner: Int, cat: Boolean) {
        val root = sd * if (cat) 27f else 29f
        val twitch = sin(pose.animSec * 4.8f + sd) * 0.075f + pose.earLag * 0.24f
        val drag = if (side == sd) atan2(pullX, maxOf(6f, 21f + pullUp)) - sd * pullUp * 0.014f else 0f
        val tilt = (twitch + sd * pose.rest * 0.66f + drag).coerceIn(-0.85f, 0.85f)
        val sn = sin(tilt)
        val cs = cos(tilt)
        val base = bob - 28f
        val x = root + 10f * sn
        val y = base - 10f * cs
        c.part = sd.toByte()
        c.bevel.draw(c, x, y, 0f, if (cat) 13.5f else 13f, 10f, if (cat) 13f else 12f,
            body, bevel = 1.8f, rotZ = tilt)
        c.bevel.draw(c, root + 22f * sn + sd * 2f * cs, base - 22f * cs + sd * 2f * sn,
            0f, 8f, 7.2f, 9.5f, body, bevel = 1.4f, rotZ = tilt)
        c.box(x + sn, y - cs, if (cat) 12.2f else 11.4f, 7.3f, 6f, 2.4f, inner, rotZ = tilt)
        c.part = 0
    }
}
