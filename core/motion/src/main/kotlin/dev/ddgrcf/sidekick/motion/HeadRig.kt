package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import kotlin.math.*
import dev.ddgrcf.sidekick.motion.growth.Evolution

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

    fun bend(sd: Int, pose: StackPose): Float =
        (if (sd == side) pullX * 0.60f - sd * pullUp * 0.34f else 0f) +
            (if (sd < 0) pose.earLeft else pose.earRight) * 10f

    fun antenna(c: Canvas, pose: StackPose, sd: Int, bob: Float, shaft: Int, light: Int, tv: Boolean, form: Evolution) {
        val baseX = sd * if (tv) 9f else 19f
        val baseY = bob - if (tv) 29f else 32f
        val length = (if (tv) 37f else 25.5f) + form.reach * 9f
        val radius = if (tv) 2.8f else 3.6f
        val lamp = (if (tv) 5.2f else 7.8f) + form.strength * 2.4f
        val listen = if (sd < 0) pose.earLeft else pose.earRight
        val sway = sin(pose.animSec * 3.2f + sd * 0.45f) * 0.042f + pose.earLag * 0.22f
        // 听声时单侧竖起，伸手时向外张开，电视天线的间距始终大于灯球直径。
        val spread = (if (tv) 0.44f else 0.08f) + pose.rest * 0.52f + pose.reach * 0.18f +
            pose.handLift(sd) * 0.038f - listen * (if (tv) 0.36f else -0.34f)
        val tilt = sd * spread + sway + pose.gazeX * 0.06f
        val reach = length * (0.995f - pose.rest * 0.10f)
        link.solve(length, sin(tilt) * reach + if (side == sd) pullX else 0f,
            cos(tilt) * reach + if (side == sd) pullUp else 0f, sd)
        val x = baseX + link.elbowX
        val y = baseY - link.elbowY
        val tipX = baseX + link.tipX
        val tipY = baseY - link.tipY
        c.part = sd.toByte()
        c.anchors.place(c, if (sd < 0) "earL" else "earR", tipX, tipY, 0f)
        c.box(baseX, baseY, 0f, radius + 1.7f, 3.5f, radius + 1.7f, shaft)
        c.box((baseX + x) * 0.5f, (baseY + y) * 0.5f, 0f, radius, length * 0.25f + 1f,
            radius, shaft, rotZ = atan2(link.elbowX, link.elbowY))
        c.box((x + tipX) * 0.5f, (y + tipY) * 0.5f, 0f, radius, length * 0.25f + 1f,
            radius, shaft, rotZ = atan2(tipX - x, y - tipY))
        c.bevel.draw(c, tipX, tipY, 0f, lamp, lamp, lamp, light, bevel = 1.4f)
        c.faceRect(tipX - lamp * 0.28f, tipY - lamp * 0.28f, lamp + 0.25f,
            lamp * 0.25f, lamp * 0.25f, SculptCanvas.WHITE_ARGB)
        c.rivet(x, y, radius, radius * 1.15f, shaft)
        if (form.crest > 0f) {
            val k = form.crest
            c.box(tipX, tipY, 0f, lamp + 4f * k, 1.8f * k, lamp + 4f * k, shaft, rotZ = tilt)
            c.jewel(tipX, tipY, lamp + 0.6f, 3.8f * k, 4.8f * k, SculptCanvas.WHITE_ARGB)
        }
        if (!tv) c.glowSph(tipX, tipY, 4f, 14f, light, 0.36f)
        c.part = 0
    }

    fun ear(c: Canvas, pose: StackPose, sd: Int, bob: Float, body: Int, inner: Int, cat: Boolean, form: Evolution) {
        val root = sd * if (cat) 27f else 29f
        val listen = if (sd < 0) pose.earLeft else pose.earRight
        val twitch = sd * (pose.reach * 0.27f - listen * 0.45f + pose.compress * 0.20f) +
            sin(pose.animSec * 4.8f + sd) * 0.055f + pose.earLag * 0.24f
        val drag = if (side == sd) atan2(pullX, maxOf(6f, 21f + pullUp)) - sd * pullUp * 0.014f else 0f
        val tilt = (twitch + sd * pose.rest * 0.66f + drag).coerceIn(-0.85f, 0.85f)
        val sn = sin(tilt)
        val cs = cos(tilt)
        val base = bob - 28f
        val half = 10f + form.reach * if (cat) 5f else 3f
        val x = root + half * sn
        val y = base - half * cs
        c.part = sd.toByte()
        val tipX = root + (half * 2f + 2f) * sn + sd * 2f * cs
        val tipY = base - (half * 2f + 2f) * cs + sd * 2f * sn
        c.anchors.place(c, if (sd < 0) "earL" else "earR", tipX, tipY, 0f)
        c.bevel.draw(c, x, y, 0f, if (cat) 13.5f else 13f, half, if (cat) 13f else 12f,
            body, bevel = 1.8f, rotZ = tilt)
        c.bevel.draw(c, tipX, tipY, 0f, 8f, 7.2f, 9.5f, body, bevel = 1.4f, rotZ = tilt)
        c.box(x + sn, y - cs, if (cat) 12.2f else 11.4f, 7.3f, half * 0.6f, 2.4f, inner, rotZ = tilt)
        if (form.crest > 0f) {
            val k = form.crest
            c.jewel(tipX, tipY, 10f, 4.2f * k, 5.4f * k, if (cat) inner else SculptCanvas.GOLD_ARGB)
        }
        c.part = 0
    }
}
