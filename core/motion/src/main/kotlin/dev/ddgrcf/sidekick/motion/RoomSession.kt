package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.*
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.random.Random

class RoomMember(val id: String, val growth: Growth, val mind: CompanionMind = CompanionMind())

/** 一个来回分为两拍。同一拍复用计划，跳帧、换模式或中途退出不会补记关系。 */
class RoomSession(
    private val members: List<RoomMember>,
    private val visit: Visit = Visit(),
    private val random: Random = Random.Default,
) {
    init {
        require(members.size in 1..SharedRoom.CAPACITY)
        require(members.all { it.id.isNotBlank() } && members.distinctBy { it.id }.size == members.size)
    }

    private var lastBeat = -1
    private var lastMode = Scene.AUTO
    private var opening = false
    private var first = 0
    private var second = 0
    private var scene = Scene.SOLO
    private var topic = Cue.NEUTRAL
    private var bond = Bond()
    private var moves = emptyList<Performance>()

    fun step(mode: Scene, cue: Cue, beat: Int, now: Long): List<Performance> {
        require(beat >= 0)
        if (beat == lastBeat && mode == lastMode) return moves
        val consecutive = mode == lastMode && beat == lastBeat + 1
        val reply = beat % 2 == 1
        if (consecutive) {
            for (i in moves.indices) {
                val mind = members[i].mind
                val action = moves[i].action
                if ((action == "read" || action == "search") && mind.feeling(now) == Feeling.CURIOUS) {
                    mind.record(Experience.EXPLORE, now)
                }
            }
            if (!reply && opening) finish(now)
        }
        if (!reply || !consecutive) plan(mode, cue, beat / 2, now)
        opening = !reply || (consecutive && opening)
        lastBeat = beat
        lastMode = mode
        moves = members.mapIndexed { i, member ->
            when {
                scene == Scene.SOLO || (i != first && i != second) -> solo(member, reply, now)
                else -> exchange(i, reply, beat / 2)
            }
        }
        return moves
    }

    private fun finish(now: Long) {
        if (scene == Scene.SOLO) return
        visit.complete(members[first].id, members[second].id, scene)
        val event = when {
            scene == Scene.SPAR -> Experience.DUEL
            topic == Cue.REST -> Experience.BREAK
            else -> Experience.COMPANY
        }
        members[first].mind.record(event, now)
        members[second].mind.record(event, now)
    }

    private fun plan(mode: Scene, cue: Cue, round: Int, now: Long) {
        if (members.size == 1 || mode == Scene.SOLO) {
            scene = Scene.SOLO
            return
        }
        val pair = if (members.size == 3) round % 3 else 0
        first = if (pair == 1) 1 else 0
        second = if (pair == 0) 1 else 2
        val a = members[first]
        val b = members[second]
        bond = visit.bond(a.id, b.id)
        val left = a.mind.cue(now)
        val right = b.mind.cue(now)
        // 当前情境只引出第一轮话题。后续让有需要的角色先开口。
        topic = when {
            round == 0 && cue != Cue.NEUTRAL -> cue
            left == Cue.REST || right == Cue.REST -> Cue.REST
            left != Cue.NEUTRAL -> left
            else -> right
        }
        val guestStarts = topic == Cue.NEUTRAL && round > 0 &&
            random.nextFloat() < 0.5f + (b.growth.temperament.sociability - a.growth.temperament.sociability) * 0.4f
        if (guestStarts || (right == topic && left != topic && !(round == 0 && cue != Cue.NEUTRAL))) {
            val previous = first
            first = second
            second = previous
        }
        val wantsSpar = bond.duels > bond.chats ||
            a.growth.preference == Activity.TRAIN || b.growth.preference == Activity.TRAIN
        scene = when {
            mode != Scene.AUTO -> mode
            topic == Cue.CHALLENGE -> Scene.SPAR
            topic != Cue.NEUTRAL -> Scene.CHAT
            pair == 2 -> Scene.CHAT
            round > 0 && scene != Scene.SOLO && (round % 4 == 2 || scene == Scene.SPAR) -> Scene.SOLO
            wantsSpar && bond.level != Familiarity.NEW && scene != Scene.SPAR -> Scene.SPAR
            else -> Scene.CHAT
        }
    }

    private fun solo(member: RoomMember, reply: Boolean, now: Long): Performance {
        val habit = member.growth.preference ?: Activity.entries[(member.growth.seed and Int.MAX_VALUE) % 3]
        val fallback = when (habit) {
            Activity.STUDY -> if (reply) "search" else "read"
            Activity.TRAIN -> if (reply) "signature" else "working"
            Activity.BOND -> if (reply) "dance" else "coffee"
        }
        val action = member.mind.idle(now, member.growth.preference, fallback, member.growth.temperament)
        return Performance(action)
    }

    private fun exchange(index: Int, reply: Boolean, round: Int): Performance {
        val partner = if (index == first) second else first
        val direction = if (partner > index) 1f else -1f
        val speaking = (index == first) != reply
        val familiar = bond.level != Familiarity.NEW
        if (scene == Scene.SPAR) {
            val counter = reply != (round % 2 == 1)
            return if (speaking) {
                Performance(if (counter) "jump" else "pounce",
                    if (familiar && !reply) Line.REMATCH else Line.GO, direction * 0.29f)
            } else Performance(if (counter) "bounce" else "squat", approach = -direction * 0.08f)
        }
        if (!speaking) {
            val traits = members[index].growth.temperament
            val gesture = when {
                topic == Cue.REST -> "nod"
                topic == Cue.SETBACK -> if (reply) "nod" else "thinking"
                random.nextFloat() < traits.curiosity * 0.55f -> if (direction > 0f) "peek_right" else "peek"
                random.nextFloat() < traits.sociability -> "nod"
                else -> "idle"
            }
            return Performance(gesture, approach = direction * 0.04f)
        }
        val line = when (topic) {
            Cue.SETBACK -> if (!reply) Performance("confused", Line.STUCK)
                else if (familiar) Performance("love", Line.COMFORT) else Performance("read", Line.HELP)
            Cue.SUCCESS -> if (reply) Performance("clap", Line.CHEER) else Performance("proud", Line.FINISHED)
            Cue.REST -> if (reply) Performance("coffee", Line.TEA) else Performance("stretch", Line.BREAK)
            Cue.DISCOVERY -> if (reply) Performance("nod", Line.LISTEN) else Performance("search", Line.DISCOVER)
            else -> when {
                (round / (if (members.size == 3) 3 else 1)) % 3 == 1 -> if (reply) Performance("eat", Line.SHARE) else Performance("peek", Line.SNACK)
                bond.level == Familiarity.CLOSE -> if (reply) Performance("dance", Line.TOGETHER) else Performance("love", Line.WELCOME)
                familiar -> if (reply) Performance("salute", Line.READY) else Performance("wave", Line.AGAIN)
                else -> if (reply) Performance("salute", Line.READY) else Performance("wave", Line.HELLO)
            }
        }
        return line.copy(approach = direction * if (familiar) 0.09f else 0.03f)
    }
}
