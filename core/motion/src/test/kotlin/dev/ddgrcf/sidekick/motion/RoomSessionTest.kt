package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.*
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.test.*

class RoomSessionTest {
    private fun member(id: String) = RoomMember(id, Growth(1))
    private fun RoomSession.play(beat: Int, mode: Scene = Scene.CHAT, cue: Cue = Cue.NEUTRAL) =
        step(mode, cue, beat, beat * SharedRoom.BEAT_MS)

    @Test fun onlyCompletedPairsCountAndFrameRepeatsAreFree() {
        val visit = Visit()
        val room = RoomSession(listOf(member("a"), member("b"), member("c")), visit)
        val first = room.play(0)
        assertSame(first, room.play(0))
        room.play(1)
        assertEquals(Bond(), visit.bond("a", "b"))
        room.play(2)
        assertEquals(Bond(1), visit.bond("b", "a"))
        assertEquals(Bond(), visit.bond("c", "a"))
        for (beat in 3..6) room.play(beat)
        assertEquals(Bond(1), visit.bond("a", "c"))
        assertEquals(Bond(1), visit.bond("b", "c"))
        for (beat in 7..100) room.play(beat)
        assertEquals(Bond(2), visit.bond("a", "b"))
    }

    @Test fun missedBeatsAndModeSwitchesDoNotFarmTrust() {
        val visit = Visit()
        val room = RoomSession(listOf(member("a"), member("b")), visit)
        room.play(0)
        room.play(2)
        room.play(3, Scene.SPAR)
        room.play(4, Scene.SPAR)
        room.play(5, Scene.SPAR)
        room.play(6, Scene.SOLO)
        assertEquals(Bond(), visit.bond("a", "b"))
    }

    @Test fun sharedHistoryChangesResponsesAndTiredPartnersPreferRest() {
        val guest = member("b")
        val cast = listOf(member("a"), guest)
        val friends = Friendships()
        friends.add("b", "a", Bond(1, 5))
        val visit = Visit(friends)
        val room = RoomSession(cast, visit)
        assertEquals(Line.REMATCH, room.play(0, Scene.AUTO)[0].line)
        val response = RoomSession(cast, visit)
        response.play(0, Scene.CHAT, Cue.SETBACK)
        assertEquals(Line.COMFORT, response.play(1)[1].line)
        guest.mind.work(true, 0)
        val rest = RoomSession(cast, visit).step(Scene.AUTO, Cue.NEUTRAL, 0, 120_000)
        assertEquals(Line.BREAK, rest[1].line)
        assertNull(rest[0].line)
    }

    @Test fun friendshipsHaveSymmetricKeysAndBoundedStorage() {
        val graph = Friendships()
        repeat(70) { graph.add("a", "b$it", Bond(1)) }
        assertEquals(Bond(), graph["b5", "a"])
        assertEquals(Bond(1), graph["b6", "a"])
        graph.replace("a", "z")
        assertEquals(Bond(1), graph["z", "b69"])
        graph.replace("z")
        assertEquals(Bond(), graph["z", "b69"])
    }
}
