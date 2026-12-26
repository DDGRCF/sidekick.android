package dev.ddgrcf.sidekick.stack

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SurfaceCoverageTest {
    private data class Tile(val x: Int, val y: Int, val z: Int, val material: Int)

    @Test fun mergedPlanesExactlyCoverExposedCellsFromAllSixDirections() {
        val random = Random(71)
        repeat(12) {
            val w = random.nextInt(1, 9)
            val h = random.nextInt(1, 8)
            val d = random.nextInt(1, 10)
            val model = Slices(w, h, d)
            val grid = Array(w) { Array(h) { IntArray(d) { random.nextInt(4) } } }
            for (x in grid.indices) for (y in 0 until h) for (z in 0 until d) {
                model.set(x, h - 1 - y, z, grid[x][y][z])
            }
            val mesh = model.compile()
            for (axis in 0..2) for (sign in -1..1 step 2) {
                val dx = if (axis == 0) sign else 0
                val dy = if (axis == 1) sign else 0
                val dz = if (axis == 2) sign else 0
                val expected = mutableSetOf<Tile>()
                for (x in grid.indices) for (y in 0 until h) for (z in 0 until d) {
                    val color = grid[x][y][z]
                    val neighbor = grid.getOrNull(x + dx)?.getOrNull(y + dy)?.getOrNull(z + dz) ?: 0
                    if (color != 0 && neighbor == 0) {
                        expected += Tile(x + maxOf(0, dx), y + maxOf(0, dy), z + maxOf(0, dz), color)
                    }
                }
                val actual = mutableSetOf<Tile>()
                val sink = QuadTarget { ax, ay, az, _, _, _, cx, cy, cz, _, _, _, color ->
                    for (x in ax.toInt() until cx.toInt() + kotlin.math.abs(dx))
                        for (y in ay.toInt() until cy.toInt() + kotlin.math.abs(dy))
                            for (z in az.toInt() until cz.toInt() + kotlin.math.abs(dz))
                                assertTrue(actual.add(Tile(x, y, z, color)), "overlap")
                }
                mesh.draw(sink, intArrayOf(0, 1, 2, 3), dx.toFloat(), dy.toFloat(), dz.toFloat(),
                    w / 2f, h / 2f, d / 2f, 1f)
                assertEquals(expected, actual)
            }
        }
    }
}
