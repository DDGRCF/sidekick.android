package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.test.*

class LocomotionTest {
    private val flyers = listOf("dragon", "azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon", "phoenix", "cube_owl")
    private val swimmers = listOf("star_jellyfish", "koi_fish")

    private fun assertNoSteps(pose: StackPose, id: String) {
        assertEquals(0f, pose.airborne, id)
        assertEquals(0f, pose.stride, id)
        assertEquals(0f, pose.stepLift, id)
        assertEquals(0f, pose.compress, id)
        assertEquals(1f, pose.squash, 0.0001f, id)
    }

    @Test fun tracksAndDirectRenderingTranslateGroundActionsBeforeDrawing() {
        for (id in flyers + swimmers) {
            val actor = PixelStack.characters.first { it.id == id }
            val clip = if (id in flyers) "soar" else "swim"
            val duration = PixelStack.clipDurationMs(clip)
            for (request in listOf("jump", "bounce", "pounce", "hyper_hop", "squat", "run", "cartwheel", "flip", "celebrate")) {
                val track = MotionTrack(17)
                var peak = 0f
                for (step in 0..24) {
                    val t = duration * step / 24
                    val pose = track.sample(actor, request, t)
                    assertEquals(clip, pose.mood, "$id $request")
                    assertNoSteps(pose, id)
                    peak = maxOf(peak, pose.reach)
                    val local = PixelStack.clipDurationMs(request) * step / 24
                    val direct = HiResSculpt.orient(id, PixelStack.pose(request, local))
                    assertNoSteps(direct, id)
                    assertEquals(clip, direct.mood, id)
                }
                assertTrue(peak > 0.55f, id)
            }
            for (t in listOf(0L, duration)) {
                val pose = PixelStack.pose(clip, t)
                assertEquals(0f, pose.bobY, 0.0001f)
                assertEquals(0f, pose.reach)
                assertEquals(0f, pose.roll, 0.0001f)
            }
        }
        assertTrue(HiResSculpt.orient("spirit_deer", PixelStack.pose("jump", 420)).airborne > 0.9f)
    }

    @Test fun roomPokesAndCatchesDoNotAddABallisticOffsetOrLanding() {
        for (id in flyers + swimmers) {
            val model = PixelStack.characters.first { it.id == id }
            val room = Playroom(listOf(RoomMember("player", Growth(1))))
            val actor = room.actors.single()
            room.advance(0, Scene.SOLO, Cue.NEUTRAL, 0)
            room.pose(0, model, 0, false, false)
            room.poke(0)
            for (i in 1..220) {
                if (i == 100) room.toss(240f, 164f)
                val now = i * 20L
                room.advance(20, Scene.SOLO, Cue.NEUTRAL, now)
                val pose = room.pose(0, model, now, false, false)
                assertNoSteps(pose, id)
                assertEquals(0f, actor.jump, id)
                assertEquals(0f, actor.land, id)
            }
            assertEquals(1, room.passes, id)
        }
    }
}
