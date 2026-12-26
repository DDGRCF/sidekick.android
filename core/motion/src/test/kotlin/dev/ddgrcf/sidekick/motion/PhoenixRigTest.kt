package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class PhoenixRigTest {
    private val phoenix = PixelStack.characters.first { it.id == "phoenix" }
    private val preview = ModelPreview()

    @Test fun wristBendsRelativeToElbowAndThenGlides() {
        // 只测腕相对肘的高度，过滤整个角色的上下漂移。
        fun wristDrop(seconds: Float): Float {
            preview.render(phoenix, StackPose(animSec = seconds), ModelView.DEFAULT)
            return preview.anchors.y("pawR") - preview.anchors.y("elbowR")
        }
        assertTrue(wristDrop(0f) < -0.06f)
        assertTrue(wristDrop(0.36f) > 0.02f)
        assertTrue(abs(wristDrop(1.8f) - wristDrop(2.1f)) < 0.03f)
    }

    @Test fun wavingRaisesTheRequestedWing() {
        val pose = StackPose(animSec = 0.36f)
        preview.render(phoenix, pose.copy(pawR = 4f), ModelView.DEFAULT)
        assertTrue(preview.anchors.y("pawR") < preview.anchors.y("pawL"))
        preview.render(phoenix, pose.copy(pawL = 4f), ModelView.DEFAULT)
        assertTrue(preview.anchors.y("pawL") < preview.anchors.y("pawR"))
    }

    @Test fun forwardReachAdvancesBeakAndWristsRelativeToBody() {
        val side = ModelView.DEFAULT.orbit(0.25f, 0f)
        fun forward(part: String) = preview.anchors.x(part) - preview.anchors.x("body")
        preview.render(phoenix, StackPose(depth = -1f), side)
        val mouth = forward("mouth")
        val wrist = forward("pawL")
        preview.render(phoenix, StackPose(depth = 1f, reach = 1f), side)
        assertTrue(forward("mouth") > mouth + 0.06f)
        assertTrue(forward("pawL") > wrist + 0.01f)
    }

    @Test fun localActionClockCannotRestartWingbeatOrTailWave() {
        val pose = StackPose(elapsedSec = 0.9f, animSec = 0.55f)
        val first = preview.render(phoenix, pose, ModelView.DEFAULT).copyOf()
        assertContentEquals(first, preview.render(phoenix, pose.copy(elapsedSec = 0f), ModelView.DEFAULT))
    }
}
