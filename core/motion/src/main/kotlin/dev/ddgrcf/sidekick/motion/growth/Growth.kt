package dev.ddgrcf.sidekick.motion.growth

import dev.ddgrcf.sidekick.motion.behavior.Temperament
import kotlin.math.sqrt

enum class Activity { STUDY, TRAIN, BOND }

/** 近期习惯会衰减，累计经历和陪伴天数单独记录。旧存档的 steps 不推算为任务。 */
data class Growth(
    val seed: Int,
    val steps: Int = 0,
    val study: Int = 0,
    val train: Int = 0,
    val bond: Int = 0,
    val tasks: Int = 0,
    val studies: Int = 0,
    val trainings: Int = 0,
    val bonds: Int = 0,
    val ageDays: Int = 0,
) {
    val temperament = Temperament(seed, this)
    val form = Evolution(this)

    fun experience(activity: Activity, task: Boolean = false): Growth {
        fun next(value: Int, kind: Activity) = (value * 9 + 5) / 10 + if (activity == kind) 100 else 0
        fun count(value: Int, matches: Boolean) = if (matches && steps < LIMIT) value + 1 else value
        return Growth(seed, count(steps, true),
            next(study, Activity.STUDY), next(train, Activity.TRAIN), next(bond, Activity.BOND),
            count(tasks, task), count(studies, activity == Activity.STUDY),
            count(trainings, activity == Activity.TRAIN), count(bonds, activity == Activity.BOND), ageDays)
    }

    /** 只供预览。按原来的习惯比例生成样本，不能写回伙伴档案。 */
    fun preview(stage: Int): Growth {
        val i = stage.coerceIn(0, 4)
        if (i == 0) return Growth(seed)
        val tasks = intArrayOf(0, 9, 34, 74, 120)[i]
        return copy(steps = tasks, tasks = tasks, ageDays = intArrayOf(0, 6, 24, 56, 90)[i],
            studies = (tasks * form.study).toInt(), trainings = (tasks * form.train).toInt(),
            bonds = (tasks * form.bond).toInt())
    }

    val preference: Activity?
        get() = when {
            steps == 0 -> null
            study >= maxOf(train, bond) -> Activity.STUDY
            train >= bond -> Activity.TRAIN
            else -> Activity.BOND
        }

    fun encode() = "2:$seed:$steps:$study:$train:$bond:$tasks:$studies:$trainings:$bonds:$ageDays"

    companion object {
        private const val LIMIT = 999999

        fun decode(record: String?, fallback: Int): Growth {
            val fields = record?.split(':', limit = 12) ?: return Growth(fallback)
            val legacy = fields.size == 6 && fields[0] == "1"
            if (!legacy && (fields.size != 11 || fields[0] != "2")) return Growth(fallback)
            val n = fields.drop(1).map { it.toIntOrNull() ?: return Growth(fallback) }
            if (n[1] !in 0..LIMIT || (2..4).any { n[it] !in 0..1000 }) return Growth(fallback)
            if (legacy) return Growth(n[0], n[1], n[2], n[3], n[4])
            if ((5..8).any { n[it] !in 0..n[1] } || n[6] + n[7] + n[8] > n[1] ||
                n[9] !in 0..LIMIT) return Growth(fallback)
            return Growth(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8], n[9])
        }
    }
}

/** 阶段只负责显示。骨骼和网格使用连续权重，多个方向可以同时发展。 */
class Evolution(g: Growth) {
    private val care = (g.steps - g.tasks).coerceIn(0, 80) * 0.25f
    val age = sqrt((g.ageDays / 90f).coerceIn(0f, 1f))
    val experience = sqrt(((g.tasks + care) / 120f).coerceIn(0f, 1f))
    val maturity = age * 0.42f + experience * 0.58f
    val stage = when {
        maturity >= 0.90f -> 4
        maturity >= 0.66f -> 3
        maturity >= 0.40f -> 2
        maturity >= 0.16f -> 1
        else -> 0
    }

    // 近期习惯相当于最多四次经历。切换任务时，长出的部件不会随一次活动消失。
    private val total = g.studies + g.trainings + g.bonds + (g.study + g.train + g.bond) * 0.004f
    private fun share(count: Int, recent: Int) = (count + recent * 0.004f) / total.coerceAtLeast(1f)
    val study = share(g.studies, g.study)
    val train = share(g.trainings, g.train)
    val bond = share(g.bonds, g.bond)
    val reach = maturity * (0.72f + 0.58f * study)
    val strength = maturity * (0.72f + 0.58f * train)
    val softness = maturity * (0.72f + 0.58f * bond)
    val crest = ((maturity - 0.30f) / 0.70f).coerceIn(0f, 1f)
    val radiance = ((maturity - 0.62f) / 0.38f).coerceIn(0f, 1f)
}
