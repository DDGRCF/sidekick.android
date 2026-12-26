package dev.ddgrcf.sidekick.motion

/** 和当前帧一起保存的投影坐标，单位为画幅边长。不同尺寸的视图不共享粒子坐标。 */
class AvatarAnchors {
    private val points = FloatArray(32)

    private fun index(part: String) = when (part) {
        "head" -> 0
        "mouth" -> 2
        "eyeL" -> 4
        "eyeR" -> 6
        "pawL" -> 8
        "pawR" -> 10
        "feet" -> 12
        "elbowL" -> 16
        "elbowR" -> 18
        "kneeL" -> 20
        "kneeR" -> 22
        "footL" -> 24
        "footR" -> 26
        "earL" -> 28
        "earR" -> 30
        else -> 14
    }

    fun x(part: String) = points[index(part)]
    fun y(part: String) = points[index(part) + 1]
    internal fun copyFrom(other: AvatarAnchors) { other.points.copyInto(points) }

    internal fun place(c: SculptCanvas.Canvas, part: String, x: Float, y: Float, z: Float) {
        val i = index(part)
        points[i] = c.pxOf(x, y, z) / c.buf.side
        points[i + 1] = c.pyOf(x, y, z) / c.buf.side
    }

    internal fun reset(c: SculptCanvas.Canvas) {
        points.fill(0f, 16)
        place(c, "body", 0f, 0f, 0f)
        place(c, "feet", 0f, 56f, 0f)
        place(c, "pawL", -32f, 24f, 12f)
        place(c, "pawR", 32f, 24f, 12f)
        face(c, 0f, -10f, 30f, 14f)
    }

    internal fun face(
        c: SculptCanvas.Canvas, x: Float, y: Float, z: Float, spread: Float,
        mouthX: Float = x, mouthY: Float = y + 14f, mouthZ: Float = z,
    ) {
        place(c, "eyeL", x - spread, y, z)
        place(c, "eyeR", x + spread, y, z)
        place(c, "mouth", mouthX, mouthY, mouthZ)
        place(c, "head", x, y - 29f, z * 0.5f)
    }
}
