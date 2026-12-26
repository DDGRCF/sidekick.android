package dev.ddgrcf.sidekick.motion

import kotlin.math.*
import kotlin.test.*

class HeadRigTest {
    @Test fun linkLengthsStayFixedWhenTheTargetCannotBeReached() {
        val joint = TwoLink()
        for (length in listOf(25.5f, 37f)) for (side in listOf(-1, 1)) {
            for (x in -60..60 step 3) for (up in -10..65 step 5) {
                joint.solve(length, x.toFloat(), up.toFloat(), side)
                assertEquals(length / 2, hypot(joint.elbowX, joint.elbowY), 0.001f)
                assertEquals(length / 2, hypot(joint.tipX - joint.elbowX, joint.tipY - joint.elbowY), 0.001f)
                assertTrue(joint.tipY > 0f)
            }
        }
    }

    @Test fun roundedCornersStayClosedFromEveryDirection() {
        val canvas = SculptCanvas.Buffer().canvas
        for (angle in 0..31) {
            canvas.reset(angle * PI.toFloat() / 16, pitch = sin(angle.toFloat()) * 0.88f)
            canvas.bevel.draw(canvas, 0f, 0f, 0f, 48f, 38f, 38f, SculptCanvas.WHITE_ARGB, rotZ = 0.2f)
            val mask = canvas.buf.mask
            val n = canvas.buf.side
            for (row in 0 until n) {
                val first = (0 until n).firstOrNull { mask[row * n + it] } ?: continue
                val last = (n - 1 downTo first).first { mask[row * n + it] }
                for (x in first..last) assertTrue(mask[row * n + x], "hole at $angle $x $row")
            }
            assertTrue(mask.count { it } > 5000)
        }
    }

    @Test fun draggingMovesOnlyTheSelectedSideAndReturnsToAnimatedPose() {
        val preview = ModelPreview()
        val home = ModelView.DEFAULT
        val size = ModelPreview.SIZE
        val initial = StackPose()
        for (slot in 27..30) {
            val actor = PixelStack.character(slot)
            val original = preview.render(actor, initial, home).copyOf()
            assertFalse(preview.beginDrag(0.5f, 0.5f))
            assertFalse(preview.beginDrag(0f, 0f))
            for (side in listOf(-1, 1)) {
                val t = if (side == -1) 0.0f else 1f
                val pose = initial.copy(animSec = t)
                val before = preview.render(actor, pose, home).copyOf()
                val xs = if (side < 0) 15..47 else 53..85
                val found = (8..41).any { y -> xs.any { x -> preview.beginDrag(x / 100f, y / 100f) } }
                assertTrue(found, actor.id)
                preview.dragBy(side * 0.12f, 0.08f)
                val moved = preview.render(actor, pose, home).copyOf()
                assertTrue(before.indices.count { before[it] != moved[it] } > 150, actor.id)
                val far = if (side < 0) size * 2 / 3 until size else 0 until size / 3
                for (i in before.indices) if (i % size in far) assertEquals(before[i], moved[i])
                preview.endDrag()
                assertContentEquals(moved, preview.render(actor, pose, home))
                val later = initial.copy(animSec = t + 0.7f)
                assertContentEquals(ModelPreview().render(actor, later, home), preview.render(actor, later, home))
            }
            assertContentEquals(original, preview.render(actor, initial, home))
        }
        preview.render(PixelStack.character(36), initial, home)
        assertFalse(preview.beginDrag(0.4f, 0.2f))
    }

    @Test fun partPickingFollowsZoomAndRotationAndSupportsImmediateRelease() {
        val actor = PixelStack.character(27)
        val preview = ModelPreview()
        val pose = StackPose()
        val view = ModelView.DEFAULT.orbit(0.41f, 0.04f).transform(0.5f, 0.25f, 1.35f)
        val original = preview.render(actor, pose, view).copyOf()
        assertTrue((1..50).any { y -> (1..99).any { x -> preview.beginDrag(x / 100f, y / 100f) } })
        preview.dragBy(0.2f, 0.1f)
        assertFalse(original.contentEquals(preview.render(actor, pose, view)))
        preview.endDrag(false)
        assertContentEquals(original, preview.render(actor, pose, view))
    }

    @Test fun continuousStrokeKeepsDepthAndLightingBetweenItsEnds() {
        val b = SculptCanvas.Buffer()
        val c = b.canvas
        c.reset(0f)
        c.line(-25f, 0f, 0f, 25f, 0f, 0f, 5f, 5f, SculptCanvas.GOLD_ARGB)
        val center = b.side / 2 * (b.side + 1)
        assertTrue(b.depth[center] > 0f)
        for (x in -30..30) {
            assertEquals(b.depth[center], b.depth[center + x], 0.001f)
            assertEquals(b.out[center], b.out[center + x])
        }
        c.line(0f, 0f, 0f, 0f, 0f, 20f, 5f, 1f, SculptCanvas.SKY_ARGB)
        assertTrue(b.depth[center].isFinite() && b.depth[center] > b.depth[center + 20])
    }

    @Test fun contactShadingPreservesCoverage() {
        val lit = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
        val raw = IntArray(lit.size)
        for (id in 0..36) {
            val actor = PixelStack.character(id)
            PixelStack.render(actor, StackPose(), lit)
            PixelStack.render(actor, StackPose(ao = false), raw)
            assertTrue(raw.indices.all { (raw[it] == 0) == (lit[it] == 0) })
            assertEquals(id == 36, raw.contentEquals(lit), actor.id)
        }
    }
}
