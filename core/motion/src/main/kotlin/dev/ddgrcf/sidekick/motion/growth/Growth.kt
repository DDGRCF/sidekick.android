package dev.ddgrcf.sidekick.motion.growth

import dev.ddgrcf.sidekick.motion.behavior.Temperament

enum class Activity { STUDY, TRAIN, BOND }

/** Fixed-size memory. Recent habits can change even after the companion matures. */
data class Growth(
    val seed: Int,
    val steps: Int = 0,
    val study: Int = 0,
    val train: Int = 0,
    val bond: Int = 0,
) {
    val temperament = Temperament(seed, this)

    fun experience(activity: Activity): Growth {
        fun next(value: Int, kind: Activity) = (value * 9 + 5) / 10 + if (activity == kind) 100 else 0
        return Growth(seed, (steps + 1).coerceAtMost(999999),
            next(study, Activity.STUDY), next(train, Activity.TRAIN), next(bond, Activity.BOND))
    }

    val preference: Activity?
        get() = when {
            steps == 0 -> null
            study >= maxOf(train, bond) -> Activity.STUDY
            train >= bond -> Activity.TRAIN
            else -> Activity.BOND
        }

    fun encode() = "1:$seed:$steps:$study:$train:$bond"

    companion object {
        fun decode(record: String?, fallback: Int): Growth {
            val fields = record?.split(':') ?: return Growth(fallback)
            if (fields.size != 6 || fields.first() != "1") return Growth(fallback)
            val n = fields.drop(1).map { it.toIntOrNull() ?: return Growth(fallback) }
            if (n[1] !in 0..999999 || n.drop(2).any { it !in 0..1000 }) return Growth(fallback)
            return Growth(n[0], n[1], n[2], n[3], n[4])
        }
    }
}
