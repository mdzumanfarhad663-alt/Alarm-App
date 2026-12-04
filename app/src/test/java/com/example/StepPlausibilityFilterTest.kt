package com.example

import com.example.sensor.walking.AudioAction
import com.example.sensor.walking.WalkingMissionController
import com.example.sensor.walking.WalkingSensorType
import com.example.sensor.walking.WalkingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Uses synthetic accelerometer/step traces (no recorded device logs exist in the repo).
 * Gravity is on the z axis (phone upright in hand / pocket); 50 Hz sampling.
 */
class StepPlausibilityFilterTest {

    private fun controller(type: WalkingSensorType, target: Int = 30): Pair<WalkingMissionController, MutableList<AudioAction>> {
        val actions = mutableListOf<AudioAction>()
        val c = WalkingMissionController()
        c.onAudioAction = { actions += it }
        c.startMission(target, 4)
        c.sensorType = type
        return c to actions
    }

    /** Feeds [seconds] of samples: gravity + vertical walking bounce + horizontal component. */
    private fun feed(
        c: WalkingMissionController, startMs: Long, seconds: Double,
        vertical: (Double) -> Double, horizontal: (Double) -> Double = { 0.0 },
        onSample: (Long) -> Unit = {}
    ): Long {
        val n = (seconds * 50).toInt()
        var t = startMs
        for (i in 0 until n) {
            t = startMs + i * 20L
            val sec = i / 50.0
            c.onAccelerometerSample(horizontal(sec).toFloat(), 0f, (9.81 + vertical(sec)).toFloat(), t, t)
            onSample(t)
        }
        return t
    }

    @Test
    fun accelerometerFallbackCountsNormalWalkingInHand() {
        val (c, actions) = controller(WalkingSensorType.ACCELEROMETER_FALLBACK, target = 30)
        // 1.8 steps/s, 3 m/s² vertical bounce, slight sway.
        feed(c, 1_000, 25.0, { 3.0 * sin(2 * PI * 1.8 * it) }, { 1.0 * sin(2 * PI * 0.9 * it) })
        assertEquals(WalkingState.COMPLETED, c.state)
        assertEquals(30, c.currentSteps)
        assertEquals(1, actions.count { it == AudioAction.STOP })
    }

    @Test
    fun accelerometerFallbackCountsPocketWalking() {
        val (c, _) = controller(WalkingSensorType.ACCELEROMETER_FALLBACK, target = 20)
        // Pocket: stronger, sharper bounce (fundamental + harmonic), 2 steps/s.
        feed(c, 1_000, 20.0, { 5.0 * sin(2 * PI * 2.0 * it) + 1.5 * sin(2 * PI * 4.0 * it) })
        assertEquals(WalkingState.COMPLETED, c.state)
    }

    @Test
    fun violentHandShakingIsRejected() {
        val (c, _) = controller(WalkingSensorType.ACCELEROMETER_FALLBACK, target = 10)
        // 5 Hz shake, ±25 m/s² along x and some vertical: 30 seconds.
        feed(c, 1_000, 30.0, { 6.0 * sin(2 * PI * 5.0 * it) }, { 25.0 * sin(2 * PI * 5.0 * it) })
        assertEquals(0, c.currentSteps)
        assertTrue(c.state != WalkingState.COMPLETED)
    }

    @Test
    fun fastModerateShakingIsRejected() {
        val (c, _) = controller(WalkingSensorType.ACCELEROMETER_FALLBACK, target = 10)
        // 4 Hz, ±12 m/s² (below the violent threshold) mixed vertical/horizontal.
        feed(c, 1_000, 30.0, { 8.0 * sin(2 * PI * 4.0 * it) }, { 12.0 * sin(2 * PI * 4.0 * it) })
        assertEquals(0, c.currentSteps)
    }

    @Test
    fun standingStillCountsNothing() {
        val (c, _) = controller(WalkingSensorType.ACCELEROMETER_FALLBACK, target = 10)
        feed(c, 1_000, 30.0, { 0.1 * sin(2 * PI * 0.3 * it) })
        assertEquals(0, c.currentSteps)
    }

    @Test
    fun stepDetectorEventsDuringShakeAreRejected() {
        // Phone has a step detector that (wrongly) fires while the user shakes it.
        val (c, _) = controller(WalkingSensorType.STEP_DETECTOR, target = 10)
        var nextStepAt = 1_000L
        feed(c, 1_000, 20.0, { 6.0 * sin(2 * PI * 5.0 * it) }, { 25.0 * sin(2 * PI * 5.0 * it) }) { t ->
            if (t >= nextStepAt) { c.onStepDetectorEvent(t, t); nextStepAt += 500 }
        }
        assertEquals(0, c.currentSteps)
    }

    @Test
    fun stepDetectorBurstFasterThanWalkingIsRejected() {
        val (c, _) = controller(WalkingSensorType.STEP_DETECTOR, target = 10)
        var t = 1_000L
        repeat(40) { c.onStepDetectorEvent(t, t); t += 120 } // 8 steps/s: not walking
        assertEquals(0, c.currentSteps)
    }

    @Test
    fun isolatedOrIrregularDetectorEventsAreNotCredited() {
        val (c, _) = controller(WalkingSensorType.STEP_DETECTOR, target = 10)
        val times = longArrayOf(1000, 3500, 6000, 6300, 7400, 7700, 9900, 13000)
        times.forEach { c.onStepDetectorEvent(it, it) }
        assertEquals(0, c.currentSteps)
    }

    @Test
    fun stepDetectorWalkingDismissesAtExactTarget() {
        val (c, actions) = controller(WalkingSensorType.STEP_DETECTOR, target = 20)
        var t = 1_000L
        repeat(19) { c.onStepDetectorEvent(t, t); t += 550 }
        assertEquals(19, c.currentSteps)
        assertEquals(WalkingState.WALKING, c.state)
        c.onStepDetectorEvent(t, t)
        assertEquals(20, c.currentSteps)
        assertEquals(WalkingState.COMPLETED, c.state)
        assertEquals(1, actions.count { it == AudioAction.STOP })
        repeat(5) { t += 550; c.onStepDetectorEvent(t, t) }
        assertEquals(20, c.currentSteps)
    }

    @Test
    fun firstStepsOfAValidRunAreCreditedOnceConfirmed() {
        val (c, _) = controller(WalkingSensorType.STEP_DETECTOR, target = 100)
        var t = 1_000L
        repeat(5) { c.onStepDetectorEvent(t, t); t += 500 }
        assertEquals(0, c.currentSteps)
        c.onStepDetectorEvent(t, t)
        assertEquals(6, c.currentSteps)
    }
}
