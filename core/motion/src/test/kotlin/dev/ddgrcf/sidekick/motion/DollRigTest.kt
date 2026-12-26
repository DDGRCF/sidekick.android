package dev.ddgrcf.sidekick.motion

import kotlin.test.*

class DollRigTest {
    private val dolls = listOf("cat", "dog", "fox", "bunny", "tiger", "lion", "robot")
    private val preview = ModelPreview()
    private val points get() = preview.anchors
    private fun actor(id: String) = PixelStack.characters.first { it.id == id }

    @Test fun draggingDownFoldsOnlyTheEarUnderTheFinger() {
        val still = StackPose()
        for (id in dolls) {
            val model = actor(id)
            preview.render(model, still, ModelView.DEFAULT)
            val x = points.x("earL")
            val y = points.y("earL")
            val opposite = points.y("earR")
            // 尖耳最顶端可能不到一像素，沿耳缘寻找实际命中点。
            val grabbed = (-4..4).any { dy ->
                (-4..4).any { dx -> preview.beginDrag(x + dx * 0.01f, y + dy * 0.01f) }
            }
            assertTrue(grabbed, id)
            preview.dragBy(0f, 0.12f)
            preview.render(model, still, ModelView.DEFAULT)
            assertTrue(points.y("earL") > y + 0.02f, id)
            assertEquals(opposite, points.y("earR"), id)
            preview.endDrag(false)
        }
    }

    @Test fun crouchingLowersTheTorsoAndKeepsBothFeetPlanted() {
        for (id in dolls) {
            preview.render(actor(id), StackPose(), ModelView.DEFAULT)
            val head = points.y("head")
            val ground = points.y("footL")
            preview.render(actor(id), StackPose(compress = 1f), ModelView.DEFAULT)
            assertTrue(points.y("head") > head + 0.01f, id)
            for (foot in listOf("footL", "footR")) assertEquals(ground, points.y(foot), 0.0001f, id)
        }
    }

    @Test fun advancingThrowsTheEarsBackAsTheHandsReachForward() {
        val profile = ModelView.DEFAULT.orbit(0.25f, 0f)
        for (id in listOf("dog", "cat", "bunny", "robot")) {
            val model = actor(id)
            preview.render(model, StackPose(depth = -0.7f), profile)
            val ear = points.x("earL")
            val paw = points.x("pawL")
            preview.render(model, StackPose(depth = 0.7f, reach = 1f, pawL = 4f, pawR = 4f), profile)
            assertTrue(points.x("earL") < ear - 0.03f, id)
            assertTrue(points.x("pawL") > paw + 0.04f, id)
        }
    }
}
