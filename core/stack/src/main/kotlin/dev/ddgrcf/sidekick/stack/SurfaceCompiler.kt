package dev.ddgrcf.sidekick.stack

/** Sweep each axis in both directions, discard interior faces and merge same-material rectangles. */
internal class SurfaceCompiler(width: Int, height: Int, depth: Int, private val cells: ByteArray) {
    private val size = intArrayOf(width, height, depth)
    private val stride = intArrayOf(1, width * depth, width)
    private val plane = ByteArray(size.max() * size.max())
    private var output = ByteArray(128)
    private var used = 0
    private var maxMaterial = 0

    fun compile(): StackMesh {
        val offsets = IntArray(7)
        for (side in 0..5) {
            val axis = side / 2
            val u = (axis + 1) % 3
            val v = (axis + 2) % 3
            val step = if (side % 2 == 0) -1 else 1
            for (layer in 0 until size[axis]) {
                val edge = layer + step !in 0 until size[axis]
                var index = 0
                for (j in 0 until size[v]) {
                    var cell = layer * stride[axis] + j * stride[v]
                    for (i in 0 until size[u]) {
                        plane[index++] = if (edge || cells[cell + step * stride[axis]].toInt() == 0) cells[cell] else 0
                        cell += stride[u]
                    }
                }
                merge(layer + if (step > 0) 1 else 0, size[u], size[v])
            }
            offsets[side + 1] = used
        }
        return StackMesh(size, output.copyOf(used), offsets, maxMaterial)
    }

    private fun merge(planeAt: Int, width: Int, height: Int) {
        for (y in 0 until height) for (x in 0 until width) {
            val color = plane[y * width + x]
            if (color.toInt() == 0) continue
            var right = x + 1
            while (right < width && plane[y * width + right] == color) right++
            var bottom = y + 1
            scan@ while (bottom < height) {
                for (i in x until right) if (plane[bottom * width + i] != color) break@scan
                bottom++
            }
            for (row in y until bottom) plane.fill(0, row * width + x, row * width + right)
            if (used + StackMesh.STRIDE > output.size) output = output.copyOf(output.size * 2)
            output[used++] = planeAt.toByte()
            output[used++] = x.toByte()
            output[used++] = y.toByte()
            output[used++] = right.toByte()
            output[used++] = bottom.toByte()
            output[used++] = color
            maxMaterial = maxOf(maxMaterial, color.toInt() and 255)
        }
    }
}
