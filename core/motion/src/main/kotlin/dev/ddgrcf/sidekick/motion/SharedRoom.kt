package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.motion.behavior.CompanionMind
import kotlin.random.Random

enum class Scene { AUTO, CHAT, SPAR, SOLO }
enum class Cue { NEUTRAL, DISCOVERY, SUCCESS, SETBACK, REST, CHALLENGE }
enum class Line { HELLO, DISCOVER, FINISHED, STUCK, BREAK, READY, LISTEN, CHEER, HELP, TEA, GO, AGAIN, TOGETHER, WELCOME, COMFORT, REMATCH, SNACK, SHARE }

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
        // 无状态调用也要保证同一轮的两拍由相同的一方发起。
        val actors = members.mapIndexed { i, growth ->
            RoomMember(i.toString(), growth, CompanionMind(Random(growth.seed xor beat)))
        }
        return RoomSession(actors, random = Random(beat / 2)).step(mode, cue, beat, beat * BEAT_MS)
    }
}
