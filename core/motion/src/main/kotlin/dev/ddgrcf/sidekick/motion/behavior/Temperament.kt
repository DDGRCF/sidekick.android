package dev.ddgrcf.sidekick.motion.behavior

import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.random.Random

/** 天性只从个体种子推导，近期习惯最多改变每项倾向的三成。 */
class Temperament(seed: Int, growth: Growth? = null) {
    val curiosity: Float
    val energy: Float
    val sociability: Float
    val offsetMs: Long

    init {
        val random = Random(seed)
        fun trait(practice: Int): Float {
            val innate = random.nextFloat()
            return innate + (1f - innate) * practice * 0.0003f
        }
        curiosity = trait(growth?.study ?: 0)
        energy = trait(growth?.train ?: 0)
        sociability = trait(growth?.bond ?: 0)
        offsetMs = random.nextLong(3700L)
    }
}
