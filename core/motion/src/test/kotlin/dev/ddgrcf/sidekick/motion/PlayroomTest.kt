package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Visit
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.math.*
import kotlin.test.*

class PlayroomTest {
    private fun field(count: Int) = Playroom(List(count) { RoomMember("test$it", Growth(it)) })

    @Test fun staticPlayStillPlacesTheBallAndCompletesOneExchangeWithoutAnimation() {
        val visit = Visit()
        val room = Playroom(List(2) { RoomMember("test$it", Growth(it)) }, visit, reduced = true)
        val start = room.actors.map { it.x to it.y }
        room.advance(0L, Scene.CHAT, Cue.NEUTRAL, 0L)
        room.toss(260f, 162f)
        room.poke(0)
        assertEquals(260f, room.ballX)
        assertEquals(162f, room.ballY)
        assertEquals(0f, room.flash)
        assertEquals(-1, room.catcher)
        room.advance(1700L, Scene.CHAT, Cue.NEUTRAL, 1700L)
        assertEquals(100L, room.untilBeatMs)
        room.advance(100L, Scene.CHAT, Cue.NEUTRAL, 1800L)
        assertEquals(0, visit.bond("test0", "test1").chats)
        room.advance(1800L, Scene.CHAT, Cue.NEUTRAL, 3600L)
        assertEquals(1, visit.bond("test0", "test1").chats)
        assertEquals(start, room.actors.map { it.x to it.y })
    }

    @Test fun editorPlatformHasASolidSurface() {
        val pixels = RoomRenderer.platform
        assertTrue(pixels.take(Playroom.WIDTH * 90).all { it == 0 })
        assertEquals(255, pixels[159 * Playroom.WIDTH + 192] ushr 24)
        val renderer = RoomRenderer(listOf(PixelStack.character(4)))
        val frame = renderer.render(field(1), 100)
        assertEquals(0, frame.first())
        assertEquals(0, frame.last())
        assertTrue(frame.any { it ushr 24 == 255 })
    }

    @Test fun curatedSlotsKeepLegacyAppearance() {
        assertEquals(36, RoomModels.slots.toSet().size)
        assertEquals(listOf(9, 9, 9, 9), RoomModels.slots.groupingBy(RoomModels::section).eachCount().values.toList())
        assertFalse(36 in RoomModels.slots)
        assertEquals("head_bot", PixelStack.character(27).id)
        assertEquals("sprout", PixelStack.character(36).id)
        for (id in listOf("codex", "pi", "claude", "agy", "omp", "opencode", "devin", "grok")) {
            assertTrue(PixelStack.defaultSlot(id) in RoomModels.slots)
        }
    }

    @Test fun limbsKeepBothLengthsEvenWhenFullyExtendedOrFolded() {
        val link = Limb()
        fun length(x: Float,y: Float,z: Float) = sqrt(x*x + y*y + z*z)
        for (x in -60..60 step 5) for (y in -60..60 step 5) for (z in -30..45 step 5) {
            for (pole in -1..1) with(link) {
                solve(28f,x.toFloat(),y.toFloat(),z.toFloat(),pole)
                assertEquals(14f,length(midX,midY,midZ),0.002f)
                assertEquals(14f,length(this.x-midX,this.y-midY,this.z-midZ),0.002f)
            }
        }
    }

    @Test fun visibleEarsCanBePulledAndSpringBack() {
        val view = ModelPreview()
        for (slot in RoomModels.slots) {
            val ch = PixelStack.character(slot)
            if (!ModelPreview.hasJoints(ch.id)) continue
            val still = view.render(ch, StackPose(), ModelView.DEFAULT).copyOf()
            assertTrue((3..45).any { y -> (5..95).any { x -> view.beginDrag(x/100f, y/100f) } },ch.id)
            view.dragBy(0.09f,-0.03f)
            assertFalse(view.render(ch, StackPose(), ModelView.DEFAULT).contentEquals(still), ch.id)
            view.endDrag()
            view.render(ch, StackPose(animSec = 1f), ModelView.DEFAULT)
            assertContentEquals(still,view.render(ch, StackPose(), ModelView.DEFAULT),ch.id)
        }
    }

    @Test fun aTossReachesEveryoneWithoutTeleportingOrLeavingTheFloor() {
        for (size in 1..3) for (x in listOf(-15f,192f,420f)) {
            val play = field(size)
            play.advance(0,Scene.CHAT,Cue.NEUTRAL,0)
            play.toss(x,229f)
            var peak = 0f
            repeat(500) { index ->
                val prev = play.actors.map { it.x to it.y }
                play.advance(16, Scene.CHAT,Cue.NEUTRAL,index * 16L)
                peak = max(peak, play.height)
                for ((i,a) in play.actors.withIndex()) {
                    assertTrue(a.x in 46f..338f && a.y in 121f..209f)
                    assertTrue(hypot((a.x-Playroom.CX)/153f,(a.y-Playroom.CY)/51f) <= 1.001f)
                    assertTrue(hypot(a.x-prev[i].first,a.y-prev[i].second) < 5f)
                    for (j in 0 until i) {
                        val b = play.actors[j]
                        assertTrue(hypot(a.x-b.x,1.45f*(a.y-b.y)) > 59f)
                    }
                }
            }
            assertTrue(peak > 20f)
            assertEquals(size,play.passes,"x=$x")
            assertEquals(-1,play.catcher)
        }
    }

    @Test fun anEarTouchHasItsOwnDampedReaction() {
        val play = field(3)
        play.advance(0, Scene.CHAT,Cue.NEUTRAL,0)
        play.poke(0,-1)
        play.advance(64,Scene.CHAT,Cue.NEUTRAL,64)
        val pose = play.pose(0, PixelStack.character(4),64,false,false)
        assertTrue(pose.earLeft > pose.earRight + 0.24f)
        assertEquals(0f,play.actors[0].jump)
        assertEquals(0f,play.pose(0,PixelStack.character(4),64,false,true).earLeft)
    }

    @Test fun aTapOnTheRenderedHandRaisesOnlyThatHand() {
        for (slot in RoomModels.dolls) {
            val play = field(1)
            val model = PixelStack.character(slot)
            val renderer = RoomRenderer(listOf(model))
            val actor = play.actors.single()
            renderer.render(play, 0L, reduced = true)
            val markers = AvatarAnchors()
            val pixels = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
            PixelStack.render(model, play.pose(0,model,0L,false,true), pixels, null, markers)
            for ((hand,side) in listOf("pawL" to -1, "pawR" to 1)) {
                val x = actor.x + actor.size * (markers.x(hand) - 0.5f)
                val y = actor.y + actor.size * (markers.y(hand) - 0.845f)
                assertEquals(0,renderer.touch(play,x,y))
                assertEquals(side,actor.wave, "${model.id} $hand")
                assertEquals(0f,actor.jump)
            }
        }
    }
}
