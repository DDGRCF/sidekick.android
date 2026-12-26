package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import kotlin.math.*

/** 颈部位于模型原点附近。头壳、面板和附件共用局部坐标，绘制后还原身体的拾取矩阵。 */
internal inline fun Canvas.blockHead(p: StackPose, mobility: Float, nod: Float = 0f, draw: () -> Unit) {
    val a = m00; val b = m01; val d = m02
    val e = m10; val f = m11; val g = m12
    val h = m20; val i = m21; val j = m22
    turnBlockHead(p, mobility, nod)
    draw()
    m00 = a; m01 = b; m02 = d
    m10 = e; m11 = f; m12 = g
    m20 = h; m21 = i; m22 = j
}

/** 纯方头的命中表和反投影也使用最终朝向。 */
internal fun Canvas.turnBlockHead(p: StackPose, mobility: Float, nod: Float = 0f) {
    val yaw = ((p.neck + p.gazeX * 0.055f) * mobility).coerceIn(-0.36f, 0.36f)
    val pitch = (nod + mobility * (p.gazeZ * 0.05f - p.reach * 0.11f -
        p.depth * 0.06f - p.focus * 0.045f - p.rest * 0.13f)).coerceIn(-0.25f, 0.18f)
    val b = m01; val f = m11; val i = m21
    turnHead(yaw)
    val cs = cos(pitch)
    val sn = sin(pitch)
    m01 = b * cs + m02 * sn; m02 = m02 * cs - b * sn
    m11 = f * cs + m12 * sn; m12 = m12 * cs - f * sn
    m21 = i * cs + m22 * sn; m22 = m22 * cs - i * sn
}

/** 让方形连杆沿实际骨段连接，缩小的接缝藏在肘、膝和手套里面。 */
internal fun Canvas.blockLink(
    x: Float, y: Float, z: Float, tx: Float, ty: Float, tz: Float, width: Float, color: Int,
) {
    val dx = tx - x; val dy = ty - y; val dz = tz - z
    val xy = hypot(dx, dy)
    box((x + tx) * 0.5f, (y + ty) * 0.5f, (z + tz) * 0.5f, width, hypot(xy, dz) * 0.5f + 1f,
        width, color, rotX = atan2(dz, xy), rotZ = atan2(-dx, dy), edgeHighlight = false)
}

internal fun StackPose.handLift(side: Int) = (if (side < 0) pawL else pawR).coerceIn(0f, 5.2f)

internal inline fun Canvas.blockArm(
    side: Int, sx: Float, sy: Float, sz: Float, tx: Float, ty: Float, tz: Float,
    length: Float, width: Float, upper: Int, lower: Int,
    hand: (Float, Float, Float) -> Unit,
) {
    limb.solve(length, tx - sx, ty - sy, tz - sz, side)
    val ex = sx + limb.midX; val ey = sy + limb.midY; val ez = sz + limb.midZ
    val x = sx + limb.x; val y = sy + limb.y; val z = sz + limb.z
    blockLink(sx, sy, sz, ex, ey, ez, width, upper)
    blockLink(ex, ey, ez, x, y, z, width + 0.6f, lower)
    anchors.place(this, if (side < 0) "elbowL" else "elbowR", ex, ey, ez)
    anchors.place(this, if (side < 0) "pawL" else "pawR", x, y, z)
    hand(x, y, z)
}

/** 脚向前摆时，对侧手臂前伸。支撑脚不随躯干压缩升降，腾空后双腿再收起。 */
internal inline fun Canvas.blockStep(
    p: StackPose, side: Int, hip: Float, y: Float, bob: Float, stride: Float, color: Int,
    shift: Float = 0f, floatZ: Float = 0f,
    boot: (Float, Float, Float) -> Unit,
) {
    val hx = hip * side
    val hy = y - 15f + bob
    val lift = (side * p.stepLift).coerceAtLeast(0f) * stride * 0.63f + p.airborne * 5f
    val spread = maxOf(0f, side * p.balanceX) * 3.6f + p.compress * 2f
    limb.solve(23f, shift + side * spread, 15f - lift - p.compress * 3.2f,
        3f + side * p.stride * stride + floatZ, 0)
    val kx = hx + limb.midX; val ky = hy + limb.midY; val kz = limb.midZ
    val x = hx + limb.x; val fy = hy + limb.y; val z = limb.z
    blockLink(kx, ky, kz, x, fy, z, 5.6f, color)
    anchors.place(this, if (side < 0) "kneeL" else "kneeR", kx, ky, kz)
    anchors.place(this, if (side < 0) "footL" else "footR", x, fy, z)
    boot(x, fy, z)
}
