package dev.ddgrcf.sidekick.motion

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwimmingCreaturesTest {
    private val dragons = listOf("azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon")
    private val swimmers = listOf("koi_fish", "star_jellyfish")
    private val pixels = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
    private val anchors = AvatarAnchors()

    private fun render(id: String, pose: StackPose) {
        PixelStack.render(PixelStack.characters.first { it.id == id }, pose, pixels, null, anchors)
    }

    @Test fun hornsStayAboveMuzzleAsEachDragonTurns() {
        for (id in dragons) for (t in listOf(0f, 0.58f, 1.4f, 2.7f, 4.8f)) {
            render(id, StackPose(animSec = t))
            assertTrue(anchors.y("head") + 0.045f < anchors.y("mouth"), "$id at $t")
        }
    }

    @Test fun liftingOneFinOrTendrilLeavesItsPartnerInPlace() {
        for (id in swimmers) {
            val pose = StackPose(animSec = 0.58f)
            render(id, pose)
            val left = anchors.y("pawL")
            val right = anchors.y("pawR")
            render(id, pose.copy(pawR = 4f))
            assertEquals(left, anchors.y("pawL"), id)
            assertTrue(anchors.y("pawR") < right - 0.05f, id)
        }
    }

    @Test fun koiLeadsWithItsMouthAndFoldsThePectorals() {
        render("koi_fish", StackPose(compress = 1f))
        val mouth = anchors.x("mouth") - anchors.x("body")
        val fin = anchors.x("pawR") - anchors.x("body")
        render("koi_fish", StackPose(reach = 1f))
        assertTrue(anchors.x("mouth") - anchors.x("body") < mouth - 0.04f)
        assertTrue(anchors.x("pawR") - anchors.x("body") < fin - 0.05f)
    }

    @Test fun changingTheLocalActionClockDoesNotRestartSwimming() {
        for (id in swimmers + dragons) {
            val pose = StackPose(animSec = 0.94f, elapsedSec = 0.61f)
            render(id, pose)
            val expected = pixels.copyOf()
            render(id, pose.copy(elapsedSec = 0f))
            assertContentEquals(expected, pixels, id)
        }
    }
}
