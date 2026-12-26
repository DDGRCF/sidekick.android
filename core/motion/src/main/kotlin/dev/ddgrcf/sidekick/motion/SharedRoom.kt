package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth

enum class Scene { AUTO, CHAT, SPAR, SOLO }
enum class Cue { NEUTRAL, DISCOVERY, SUCCESS, SETBACK, REST, CHALLENGE }
enum class Line { HELLO, DISCOVER, FINISHED, STUCK, BREAK, READY, LISTEN, CHEER, HELP, TEA, GO }

/** A local classifier may suggest a cue. No conversation or executable actions cross this boundary. */
fun interface CuePolicy {
    fun suggest(activity: Activity?, failed: Boolean): Cue?
}

object LocalCues : CuePolicy {
    override fun suggest(activity: Activity?, failed: Boolean) = when {
        failed -> Cue.SETBACK
        activity == Activity.STUDY -> Cue.DISCOVERY
        activity == Activity.TRAIN -> Cue.SUCCESS
        else -> Cue.NEUTRAL
    }

    // Only inspect the outgoing prompt in place. Never retain the input or send it to other agents.
    fun prompt(text: String): Cue = when {
        text.contains("切磋") || text.contains("打架") || text.contains("duel", true) -> Cue.CHALLENGE
        text.contains("休息") || text.contains("晚安") || text.contains("good night", true) -> Cue.REST
        text.contains("谢谢") || text.contains("太棒") || text.contains("thanks", true) -> Cue.SUCCESS
        text.contains("报错") || text.contains("失败") || text.contains("error", true) -> Cue.SETBACK
        text.contains('?') || text.contains('？') -> Cue.DISCOVERY
        else -> Cue.NEUTRAL
    }
}

data class Performance(val action: String, val line: Line? = null, val approach: Float = 0f)

/** Two actors exchange roles while the others follow their own habits. */
object SharedRoom {
    const val CAPACITY = 3
    const val BEAT_MS = 1800L

    fun perform(mode: Scene, cue: Cue, members: List<Growth>, beat: Int): List<Performance> {
        require(members.size in 1..CAPACITY)
        val round = beat / 2
        val left = round % (members.size - 1).coerceAtLeast(1)
        val scene = when {
            members.size == 1 -> Scene.SOLO
            mode != Scene.AUTO -> mode
            round % 3 == 2 -> Scene.SOLO
            cue == Cue.CHALLENGE -> Scene.SPAR
            cue != Cue.NEUTRAL -> Scene.CHAT
            round % 3 == 1 -> Scene.SPAR
            else -> Scene.CHAT
        }
        val reply = beat % 2 == 1
        return members.mapIndexed { index, member ->
            val direction = if (index == left) 1f else -1f
            val speaking = (index == left) != reply
            when {
                scene == Scene.SOLO || index !in left..left + 1 -> {
                    val habit = member.preference ?: Activity.entries[(member.seed and Int.MAX_VALUE) % 3]
                    val action = when (habit) {
                        Activity.STUDY -> if (reply) "search" else "read"
                        Activity.TRAIN -> if (reply) "signature" else "working"
                        Activity.BOND -> if (reply) "dance" else "coffee"
                    }
                    Performance(action)
                }
                scene == Scene.SPAR -> if (speaking) {
                    Performance(if (reply) "jump" else "pounce", Line.GO, direction * 0.29f)
                } else Performance(if (reply) "bounce" else "squat", approach = -direction * 0.08f)
                !speaking -> Performance(if (reply) "nod" else "peek", approach = direction * 0.04f)
                else -> dialogue(cue, reply, round)
            }
        }
    }

    private fun dialogue(cue: Cue, reply: Boolean, round: Int): Performance {
        val topic = if (cue == Cue.NEUTRAL) listOf(Cue.NEUTRAL, Cue.REST, Cue.DISCOVERY)[round % 3] else cue
        return when (topic) {
            Cue.SETBACK -> if (reply) Performance("read", Line.HELP) else Performance("confused", Line.STUCK)
            Cue.SUCCESS -> if (reply) Performance("clap", Line.CHEER) else Performance("proud", Line.FINISHED)
            Cue.REST -> if (reply) Performance("coffee", Line.TEA) else Performance("stretch", Line.BREAK)
            Cue.DISCOVERY -> if (reply) Performance("nod", Line.LISTEN) else Performance("search", Line.DISCOVER)
            else -> if (reply) Performance("salute", Line.READY) else Performance("wave", Line.HELLO)
        }
    }
}
