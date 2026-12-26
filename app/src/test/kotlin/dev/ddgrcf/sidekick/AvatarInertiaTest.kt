package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.GravityFilter
import dev.ddgrcf.sidekick.ui.GravitySample
import dev.ddgrcf.sidekick.ui.TranslationSpring
import dev.ddgrcf.sidekick.ui.ListMotionSampler
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarInertiaTest {
    @Test fun listSamplesIgnoreNoiseLimitFramesAndHoldTheLastAngleUntilNeutral() {
        val frames = ListMotionSampler()
        val neutral = GravitySample()
        val tilt = GravitySample(tiltX = 0.42f)
        assertEquals(null, frames.next(GravitySample(tiltX = 0.02f), 0L))
        assertEquals(tilt, frames.next(tilt, 5L))
        assertEquals(null, frames.next(GravitySample(tiltX = 0.48f), 25L))
        assertEquals(null, frames.next(tilt.copy(jerkX = 1f), 50L))
        assertEquals(null, frames.next(tilt.copy(tiltX = 0.44f), 100L))
        val more = tilt.copy(tiltX = 0.46f)
        assertEquals(more, frames.next(more, 150L))
        assertEquals(null, frames.next(more, 3600L))
        assertEquals(neutral, frames.next(GravitySample(driftY = 0.01f), 3700L))
        assertEquals(null, frames.next(neutral, 3800L))
    }

    @Test fun naturalHoldIsNeutralAndSmallTiltsRemainDistinctFromSliding() {
        val filter = GravityFilter()
        filter.onGravityOrAccel(0f, 7f, 7f, false, 0L)
        assertEquals(0f, filter.lastSample.jerkY, 0f)
        assertEquals(0f, filter.lastSample.tiltY, 0f)
        for (ms in 20L..440L step 20L) filter.onGravityOrAccel(-2.45f, 9.47f, 0f, false, ms)
        val tilted = filter.lastSample
        assertTrue(tilted.tiltX in 0.50f..0.60f)
        assertTrue(tilted.gravityX in 0.24f..0.26f)
        assertTrue(tilted.tiltY < -0.8f)
        // 横屏后的第一帧不带入旧坐标系的冲量。
        filter.onGravityOrAccel(9.47f, 2.45f, 0f, false, 460L, 1)
        assertEquals(tilted.tiltX, filter.lastSample.tiltX, 0.01f)
        assertEquals(0f, filter.lastSample.jerkX, 0f)
        filter.onGravityOrAccel(1.2f, 0f, 9.7f, false, 1500L)
        assertEquals(0f, filter.lastSample.gravityX, 0f)
        assertEquals(1f, filter.lastSample.gravityY, 0f)
    }

    @Test fun wristTurnDecaysAndHoldingUpsideDownOnlyFiresOnce() {
        val filter = GravityFilter()
        filter.onGravityOrAccel(0f, 9.81f, 0f, false, 0L)
        assertFalse(filter.onGyro(0f, 0f, -2f, 20L))
        filter.onGravityOrAccel(0f, 9.81f, 0f, false, 40L)
        assertTrue(filter.lastSample.tiltX > 0.20f)
        filter.onGravityOrAccel(0f, 9.81f, 0f, false, 480L)
        assertEquals(0f, filter.lastSample.tiltX, 0.005f)
        filter.onGravityOrAccel(0f, -9.81f, 0f, false, 2000L)
        assertTrue(filter.checkUpsideDown(2000L))
        assertFalse(filter.checkUpsideDown(8000L))
    }

    @Test fun retreatLeadsTheReachThenBouncesForwardAndSettlesAcrossSampleRates() {
        for (interval in listOf(5L, 10L, 20L, 40L)) {
            val spring = TranslationSpring()
            val samples = (0L..1800L step interval).associateWith { ms ->
                val acceleration = when (ms) {
                    in 1L..120L -> -6f
                    in 161L..280L -> 6f
                    else -> 0f
                }
                spring.advance(0f, 0f, acceleration, ms)
                spring.sample(GravitySample())
            }
            val retreat = samples.getValue(160L)
            val forward = samples.getValue(320L)
            assertTrue(retreat.depth < -0.75f)
            assertTrue(forward.depth > 0.5f)
            assertTrue(forward.catchReach > retreat.catchReach + 0.25f)
            assertTrue(samples.values.all { abs(it.depth) <= 1f && it.catchReach in 0f..1f })
            val rest = samples.getValue(1800L)
            assertTrue(abs(rest.depth) < 0.002f && rest.catchReach < 0.004f)
        }
    }

    @Test fun lateralDriftFollowsScreenAndCannotSurviveRotationOrResume() {
        val spring = TranslationSpring()
        for (ms in 0L..100L step 20L) spring.advance(4f, -8f, 0f, ms, 1)
        val sample = spring.sample(GravitySample())
        assertTrue(sample.driftX < -0.5f && sample.driftY > 0.3f)
        assertEquals(0f, sample.depth, 0f)
        spring.advance(0f, 0f, 0f, 120L, 0)
        assertEquals(GravitySample(), spring.sample(GravitySample()))
        spring.advance(0f, 0f, -9f, 140L)
        spring.advance(0f, 0f, 0f, 900L)
        assertEquals(GravitySample(), spring.sample(GravitySample()))
    }

    @Test fun accelerometerFallbackSubtractsGravityAndIgnoresTinyMotion() {
        val filter = GravityFilter()
        for (ms in 0L..600L step 20L) {
            val x = if (ms % 40L == 0L) 0.08f else -0.08f
            filter.onGravityOrAccel(x, 9.81f, 0f, true, ms)
            filter.onRawAcceleration(x, 9.81f, 0f, ms, 0)
        }
        assertFalse(filter.translation.sample(filter.lastSample).moving)
        for (ms in 620L..740L step 20L) {
            filter.onGravityOrAccel(0f, 9.81f, -7f, true, ms)
            filter.onRawAcceleration(0f, 9.81f, -7f, ms, 0)
        }
        assertTrue(filter.translation.sample(filter.lastSample).depth < -0.35f)
        assertFalse(filter.onLinearShake(0f, 0f, -10f, 900L))
        assertTrue(filter.onLinearShake(10f, 0f, 0f, 940L))
    }
}
