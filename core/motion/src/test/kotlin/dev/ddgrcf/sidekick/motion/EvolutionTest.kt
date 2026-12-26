package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.test.*

class EvolutionTest {
    @Test fun oldRecordsKeepTheirHistoryWithoutInventingCompletedTasks() {
        val old = Growth.decode("1:93:23:44:330:122", 7)
        assertEquals(Growth(93, 23, 44, 330, 122), old)
        val task = old.experience(Activity.STUDY, task = true).copy(ageDays = 16)
        val saved = task.experience(Activity.BOND)
        assertEquals(1, saved.tasks)
        assertEquals(25, saved.steps)
        assertEquals(1, saved.studies)
        assertEquals(1, saved.bonds)
        assertEquals(saved, Growth.decode(saved.encode(), 7))
        for (bad in listOf("2:1:1:1:1:1:2:0:0:0:0", "2:3:2:0:1:0:1:2:1:1:0", "2:42:2:1:0:0:1:0:0:1:-5")) {
            assertEquals(Growth(7), Growth.decode(bad, 7))
        }
    }

    @Test fun elapsedDaysAndTasksGrowIndependentlyAndCareCannotReplaceBoth() {
        val born = Growth(18)
        assertEquals(2, born.copy(ageDays = 90).form.stage)
        var care = born
        var work = born
        repeat(120) {
            val before = work.form.maturity
            care = care.experience(Activity.BOND)
            work = work.experience(Activity.STUDY, task = true)
            assertTrue(work.form.maturity > before)
        }
        assertEquals(0, care.tasks)
        assertTrue(care.form.maturity < work.form.maturity)
        assertEquals(2, work.form.stage)
        assertEquals(4, work.copy(ageDays = 90).form.stage)
        val switched = work.experience(Activity.TRAIN, task = true)
        assertTrue(switched.form.study > 0.95f)
        assertTrue(switched.form.reach > switched.form.strength)
        for (stage in 0..4) {
            val sample = work.preview(stage)
            assertEquals(stage, sample.form.stage)
            assertEquals(sample, Growth.decode(sample.encode(), 0))
        }
        assertEquals(0, work.ageDays)
    }

    @Test fun stagesHaveDifferentSilhouettesAndMatureModelsStayInFrame() {
        val n = PixelStack.RESOLUTION
        val pixels = IntArray(n * n)
        val errors = mutableSetOf<String>()
        for (slot in RoomModels.slots) {
            val young = Growth(slot)
            val actor = PixelStack.character(slot, young)
            val initial = PixelStack.renderFrame(actor, StackPose()).copyOf()
            PixelStack.render(PixelStack.character(slot, young.copy(ageDays = 90)), StackPose(), pixels)
            assertTrue(initial.indices.count { (initial[it] == 0) != (pixels[it] == 0) } > 50, actor.id)
            for (branch in Activity.entries) {
                var g = young.copy(ageDays = 90)
                repeat(120) { g = g.experience(branch, task = true) }
                val adult = PixelStack.character(slot, g)
                for (action in listOf("idle", "spin", "jump", PixelStack.signatureAction(actor.id))) {
                    for (i in 1..5) {
                        val ms = PixelStack.clipDurationMs(action) * i / 6
                        val pose = PixelStack.pose(action, ms, localElapsedMs = ms,
                            interaction = StackInteraction(tiltX = i % 3 - 1f))
                        PixelStack.render(adult, pose, pixels)
                        for (j in 0 until n) {
                            if (pixels[j * n + 2] != 0 || pixels[j * n + n - 3] != 0 ||
                                pixels[2 * n + j] != 0 || pixels[(n - 3) * n + j] != 0) {
                                errors.add("${actor.id} $branch $action")
                                break
                            }
                        }
                    }
                }
            }
            assertContentEquals(initial, PixelStack.renderFrame(actor, StackPose()))
        }
        assertTrue(errors.isEmpty(), errors.joinToString())
    }
}
