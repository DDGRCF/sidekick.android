package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.TouchZone
import dev.ddgrcf.sidekick.motion.behavior.Feeling
import dev.ddgrcf.sidekick.motion.behavior.Temperament
import kotlin.random.Random

/** 每次触摸根据落点、性格和当下状态选一次。保存上两次结果，不在每帧重新抽取。 */
internal class AvatarTouch(private val random: Random = Random.Default) {
    private var last = ""
    private var previous = ""
    private var x = 0f
    private var y = 0f
    private var touched = Long.MIN_VALUE

    fun follow(horizontal: Float, vertical: Float, now: Long) {
        x = (horizontal * 2f - 1f).coerceIn(-1f, 1f)
        y = (1f - vertical * 2f).coerceIn(-1f, 1f)
        touched = now
    }

    fun lookX(now: Long, fallback: Float) = if (now < touched + 520L) x else fallback
    fun lookY(now: Long, fallback: Float) = if (now < touched + 520L) y else fallback

    // 顶栏没有三维深度缓冲，用按钮内的落点近似判断部位。无障碍点击默认点中心。
    fun headerZone(now: Long) = when {
        now >= touched + 520L -> TouchZone.CENTER
        y > 0.38f -> TouchZone.TOP
        y < -0.46f -> TouchZone.BASE
        kotlin.math.abs(x) > 0.48f -> TouchZone.SIDE
        else -> TouchZone.CENTER
    }

    fun reaction(zone: TouchZone, species: String, traits: Temperament, feeling: Feeling): AvatarReactionStep {
        val gentle = feeling == Feeling.TIRED || feeling == Feeling.WORRIED
        val choices = when {
            gentle -> listOf("nod", "shy", "stretch", "love")
            zone == TouchZone.TOP -> listOf("love", "shy", "nod", "laugh")
            zone == TouchZone.SIDE -> listOf(if (x > 0f) "peek_right" else "peek", "surprised", "confused",
                if (supportsGrip(species)) "wave" else "nod")
            zone == TouchZone.BASE -> listOf("bounce", "stretch", "dance", if (floats(species)) "spin" else "jump")
            else -> listOf("laugh", "love", "bounce", "proud", "nod")
        }
        val preferred = when {
            gentle || traits.sociability > traits.energy -> "love"
            traits.curiosity > traits.energy -> "nod"
            else -> "bounce"
        }
        val available = choices.filter { it != last && it != previous }
        val action = if (preferred in available && random.nextFloat() < 0.35f) preferred else available.random(random)
        previous = last
        last = action
        val burst = when (action) {
            "love", "shy" -> "heart"
            "laugh", "dance" -> "note"
            "surprised" -> "exclaim"
            "confused" -> "qmark"
            "jump", "bounce", "spin" -> "spark"
            else -> null
        }
        return AvatarReactionStep(action, 950L, burst, if (gentle) 1 else random.nextInt(2, 5))
    }
}
