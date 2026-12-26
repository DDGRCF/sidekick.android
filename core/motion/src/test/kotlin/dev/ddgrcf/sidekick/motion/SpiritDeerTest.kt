package dev.ddgrcf.sidekick.motion

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpiritDeerTest {
    private val deer = PixelStack.characters.first { it.id == "spirit_deer" }
    private val size = PixelStack.RESOLUTION
    private val pixels = IntArray(size * size)
    private val mask = BooleanArray(size * size)
    private val anchors = AvatarAnchors()
    private val hooves = listOf("footL", "footR", "pawL", "pawR")

    private fun render(pose: StackPose) {
        PixelStack.render(deer, pose, pixels, mask, anchors)
    }

    // 在无描边的投影上数横截面，防止近远腿或左右角在默认视角下重新重叠。
    private fun spans(y: Int): Int = (1 until size).count { x ->
        val i = y * size + x
        mask[i] && !mask[i - 1]
    }

    @Test fun standingDeerShowsFourLegsAndForkedAntlers() {
        render(StackPose())
        val floor = anchors.y("feet")
        for (foot in hooves) assertEquals(floor, anchors.y(foot), foot)
        val bottom = (floor * size).toInt()
        assertEquals(4, spans(bottom - 2))
        assertEquals(4, spans(bottom - 18))
        val top = mask.indexOfFirst { it } / size
        assertTrue(top > 2)
        assertTrue((top..top + 20).any { spans(it) >= 5 })
    }

    @Test fun eachStrideRaisesOnlyTheOppositePairAndPawingKeepsThreeContacts() {
        fun lifted(pose: StackPose): List<String> {
            render(pose)
            return hooves.filter { anchors.y(it) < anchors.y("feet") - 0.02f }
        }
        assertEquals(listOf("footL", "pawR"), lifted(StackPose(stride = 0.8f)))
        assertEquals(listOf("footR", "pawL"), lifted(StackPose(stride = -0.8f)))
        assertEquals(listOf("pawR"), lifted(StackPose(animSec = 3.1f)))
        assertTrue(lifted(StackPose(animSec = 3.1f, mood = "stopped")).isEmpty())
    }

    @Test fun draggingAnEarLeavesTheAntlersAndOtherEarInPlace() {
        val preview = ModelPreview()
        val pose = StackPose()
        val still = preview.render(deer, pose, ModelView.DEFAULT).copyOf()
        val earX = preview.anchors.x("earL")
        val earY = preview.anchors.y("earL")
        val opposite = preview.anchors.y("earR")
        assertTrue((1..14).any { dx ->
            preview.beginDrag(earX + dx / ModelPreview.SIZE.toFloat(), earY + dx * 0.002f)
        })
        preview.dragBy(0f, 0.04f)
        val pulled = preview.render(deer, pose, ModelView.DEFAULT)
        assertTrue(preview.anchors.y("earL") > earY + 0.02f)
        assertEquals(opposite, preview.anchors.y("earR"))
        val crown = ModelPreview.SIZE * (ModelPreview.SIZE * (earY - 0.05f)).toInt()
        assertContentEquals(still.copyOf(crown), pulled.copyOf(crown))
        preview.endDrag(animate = false)
        assertContentEquals(still, preview.render(deer, pose, ModelView.DEFAULT))
    }
}
