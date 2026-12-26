package dev.ddgrcf.sidekick.stack

/**
 * Small indexed volumes. Rows run from back to front (+Z), layers from bottom to top.
 * Model space follows the screen (+X right, +Y down). Material 0 is empty.
 */
class Slices(val width: Int, val height: Int, val depth: Int) {
    init {
        require(width in 1..32 && height in 1..32 && depth in 1..32)
    }

    private val cells = ByteArray(width * height * depth)

    fun layer(level: Int, vararg rows: String) {
        require(level in 0 until height && rows.size == depth && rows.all { it.length == width })
        for ((z, row) in rows.withIndex()) for ((x, symbol) in row.withIndex()) {
            set(x, level, z, if (symbol == '.') 0 else symbol.digitToInt(16))
        }
    }

    fun set(x: Int, level: Int, z: Int, material: Int) {
        require(x in 0 until width && level in 0 until height && z in 0 until depth)
        require(material in 0..255)
        cells[((height - 1 - level) * depth + z) * width + x] = material.toByte()
    }

    /** Compile once per part. No mutable source data is retained in the mesh. */
    fun compile(): StackMesh = SurfaceCompiler(width, height, depth, cells).compile()
}
