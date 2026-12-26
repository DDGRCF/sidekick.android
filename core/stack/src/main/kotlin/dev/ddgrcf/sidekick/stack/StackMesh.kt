package dev.ddgrcf.sidekick.stack

/** Opaque double-sided quads. The target owns projection, lighting and the shared depth buffer. */
fun interface QuadTarget {
    fun face(
        ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float, color: Int,
    )
}

/** Immutable geometry, centered at the origin. Each surface consumes six bytes. */
class StackMesh internal constructor(
    private val size: IntArray,
    private val faces: ByteArray,
    private val offsets: IntArray,
    private val maxMaterial: Int,
) {
    internal companion object { const val STRIDE = 6 }
    val faceCount get() = faces.size / STRIDE
    val geometryBytes get() = faces.size + (size.size + offsets.size) * Int.SIZE_BYTES

    /** The vector points from the model toward the camera in local coordinates. */
    fun draw(
        target: QuadTarget, palette: IntArray,
        viewX: Float, viewY: Float, viewZ: Float,
        x: Float, y: Float, z: Float,
        scaleX: Float, scaleY: Float = scaleX, scaleZ: Float = scaleX,
    ) {
        require(palette.size > maxMaterial)
        require(scaleX > 0f && scaleY > 0f && scaleZ > 0f)
        val ox = x - size[0] * scaleX * 0.5f
        val oy = y - size[1] * scaleY * 0.5f
        val oz = z - size[2] * scaleZ * 0.5f
        for (axis in 0..2) {
            val view = when (axis) { 0 -> viewX; 1 -> viewY; else -> viewZ }
            if (view == 0f) continue
            val side = 2 * axis + if (view > 0f) 1 else 0
            var pos = offsets[side]
            while (pos < offsets[side + 1]) {
                val plane = faces[pos++].toInt()
                val u = faces[pos++].toInt()
                val v = faces[pos++].toInt()
                val endU = faces[pos++].toInt()
                val endV = faces[pos++].toInt()
                val color = palette[faces[pos++].toInt() and 255]
                when (axis) {
                    0 -> {
                        val a = ox + plane * scaleX
                        val b = oy + u * scaleY
                        val c = oz + v * scaleZ
                        val d = oy + endU * scaleY
                        val e = oz + endV * scaleZ
                        target.face(a,b,c, a,d,c, a,d,e, a,b,e, color)
                    }
                    1 -> {
                        val a = oy + plane * scaleY
                        val b = oz + u * scaleZ
                        val c = ox + v * scaleX
                        val d = oz + endU * scaleZ
                        val e = ox + endV * scaleX
                        target.face(c,a,b, c,a,d, e,a,d, e,a,b, color)
                    }
                    else -> {
                        val a = oz + plane * scaleZ
                        val b = ox + u * scaleX
                        val c = oy + v * scaleY
                        val d = ox + endU * scaleX
                        val e = oy + endV * scaleY
                        target.face(b,c,a, d,c,a, d,e,a, b,e,a, color)
                    }
                }
            }
        }
    }
}
