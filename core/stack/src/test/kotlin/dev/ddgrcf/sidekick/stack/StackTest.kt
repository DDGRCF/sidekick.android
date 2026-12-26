package dev.ddgrcf.sidekick.stack

import kotlin.test.*

class StackTest {
    private class Recorder : QuadTarget {
        val colors = mutableListOf<Int>()
        val corners = mutableListOf<List<Float>>()
        override fun face(
            ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float, color: Int,
        ) {
            colors += color
            corners += listOf(ax, ay, az, cx, cy, cz)
        }
    }

    @Test fun solidVolumeCompactsAndCulls() {
        val model = Slices(4, 3, 2)
        repeat(3) { model.layer(it, "1111", "1111") }
        val mesh = model.compile()
        assertEquals(6, mesh.faceCount)
        assertEquals(76, mesh.geometryBytes)
        val recorder = Recorder()
        mesh.draw(recorder, intArrayOf(0, 7), 1f, -1f, 1f, 4f, 3f, 2f, 2f)
        assertEquals(listOf(7, 7, 7), recorder.colors)
        assertEquals(listOf(8f, 0f, 0f, 8f, 6f, 4f), recorder.corners[0])
        assertEquals(listOf(0f, 0f, 0f, 8f, 0f, 4f), recorder.corners[1])
        assertEquals(listOf(0f, 0f, 4f, 8f, 6f, 4f), recorder.corners[2])
    }

    @Test fun independentSnapshotsAndPalette() {
        val source = Slices(1, 2, 1)
        source.set(0, 0, 0, 255)
        source.layer(1, "a")
        val mesh = source.compile()
        assertEquals(10, mesh.faceCount)
        source.layer(0, ".")
        assertEquals(6, source.compile().faceCount)
        val output = Recorder()
        val palette = IntArray(256) { it + 1 }
        mesh.draw(output, palette, 0f, 0f, -1f, 0f, 0f, 0f, 1f)
        assertEquals(listOf(11, 256), output.colors)
        assertEquals(-1f, output.corners[0][1])
        assertEquals(0f, output.corners[1][1])
        assertFailsWith<IllegalArgumentException> {
            mesh.draw(output, IntArray(10), 1f, 1f, 1f, 0f, 0f, 0f, 1f)
        }
    }

    @Test fun rejectInvalidDimensionsAndPreserveHoles() {
        assertFailsWith<IllegalArgumentException> { Slices(33, 1, 1) }
        val model = Slices(3, 1, 3)
        assertEquals(0, model.compile().faceCount)
        assertFailsWith<IllegalArgumentException> { model.layer(1, "...") }
        assertFailsWith<IllegalArgumentException> { model.set(0, 0, 3, 1) }
        model.layer(0, "111", "1.1", "111")
        assertEquals(16, model.compile().faceCount)
    }
}
