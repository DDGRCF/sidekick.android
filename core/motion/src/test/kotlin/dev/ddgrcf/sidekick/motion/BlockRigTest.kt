package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BlockRigTest {
    private val pixels = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)

    private fun frame(slot: Int, pose: StackPose) = AvatarAnchors().also {
        PixelStack.render(PixelStack.character(slot), pose, pixels, maskScratch = null, anchors = it)
    }

    @Test fun movingOneArmAndLiftingOneFootLeavesTheOtherSidePlanted() {
        for (slot in 18..25) {
            val home = frame(slot, StackPose())
            val lifted = frame(slot, StackPose(stepLift = -0.8f, pawL = 4f))
            assertTrue(lifted.y("footL") < home.y("footL") - 0.01f, "footL $slot")
            assertEquals(home.y("footR"), lifted.y("footR"), 0.0001f, "footR $slot")
            assertTrue(lifted.x("kneeL") in 0.1f..0.9f)
            // 街机用按键和摇杆响应抬手。
            if (slot == 22) continue
            assertTrue(lifted.y("pawL") < home.y("pawL") - 0.01f, "pawL $slot")
            assertEquals(home.y("pawR"), lifted.y("pawR"), 0.0001f, "pawR $slot")
            assertTrue(lifted.x("elbowL") in 0.1f..0.9f)
        }
    }

    @Test fun forwardReachHasDepthInProfileEvenWithoutAnArmLift() {
        val side = StackPose(yaw = PI.toFloat() * 0.5f - 0.24f)
        for (slot in listOf(18, 19, 20, 21, 23, 24, 25)) {
            val home = frame(slot, side)
            val out = frame(slot, side.copy(reach = 0.9f))
            for (paw in listOf("pawL", "pawR")) {
                assertTrue(out.x(paw) > home.x(paw) + 0.015f, "$slot $paw")
            }
        }
    }

    @Test fun listeningTurnsOneEarWithoutMovingTheOther() {
        for (slot in listOf(18, 19, 23, 25, 27, 28, 29, 30, 32, 33)) {
            val home = frame(slot, StackPose())
            val listening = frame(slot, StackPose(earLeft = 0.75f))
            val dx = listening.x("earL") - home.x("earL")
            val dy = listening.y("earL") - home.y("earL")
            assertTrue(hypot(dx, dy) > 0.006f, "earL $slot")
            assertEquals(home.x("earR"), listening.x("earR"), 0.0001f, "earR $slot")
            assertEquals(home.y("earR"), listening.y("earR"), 0.0001f, "earR $slot")
        }
    }

    @Test fun offCenterScreensKeepEyesAlignedWithTheMouth() {
        for (slot in listOf(19, 29)) {
            val a = frame(slot, StackPose())
            assertEquals(a.x("mouth"), (a.x("eyeL") + a.x("eyeR")) * 0.5f, 0.0001f, "tv $slot")
        }
    }
}
