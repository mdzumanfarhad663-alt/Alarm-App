package com.example

import com.example.sensor.walking.AudioAction
import com.example.sensor.walking.WalkingMissionController
import com.example.sensor.walking.WalkingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WalkingMissionControllerTest {

    private lateinit var controller: WalkingMissionController
    private var lastAudioAction: AudioAction? = null
    private var lastState: WalkingState? = null

    @Before
    fun setUp() {
        controller = WalkingMissionController(targetSteps = 100, inactivityTimeoutMs = 4000L)
        lastAudioAction = null
        lastState = null

        controller.onAudioAction = { action ->
            lastAudioAction = action
        }
        controller.onStateChanged = { state ->
            lastState = state
        }
        controller.startMission(target = 100, timeoutSec = 4)
    }

    @Test
    fun initialStateIsWaitingToWalkAndZeroSteps() {
        assertEquals(WalkingState.WAITING_TO_WALK, controller.state)
        assertEquals(0, controller.currentSteps)
        assertEquals("RINGING", controller.alarmAudioState)
    }

    @Test
    fun firstStepTransitionsToWalkingAndMutesAudio() {
        val now = 1000L
        controller.onStepDetected(now)

        assertEquals(1, controller.currentSteps)
        assertEquals(WalkingState.WALKING, controller.state)
        assertEquals("MUTED", controller.alarmAudioState)
        assertEquals(AudioAction.MUTE, lastAudioAction)
    }

    @Test
    fun stepIncrementsCounter() {
        val startTime = 1000L
        for (i in 1..47) {
            controller.onStepDetected(startTime + i * 500L)
        }

        assertEquals(47, controller.currentSteps)
        assertEquals(WalkingState.WALKING, controller.state)
    }

    @Test
    fun inactivityFor4SecondsResumesAudioAndChangesStateToStopped() {
        val startTime = 1000L
        for (i in 1..47) {
            controller.onStepDetected(startTime + i * 500L)
        }
        val lastStepTime = startTime + 47 * 500L // 24500ms

        // Check inactivity after 2 seconds -> still WALKING
        controller.checkInactivityTimeout(lastStepTime + 2000L)
        assertEquals(WalkingState.WALKING, controller.state)

        // Check inactivity after 4.1 seconds -> STOPPED and RESUME audio
        controller.checkInactivityTimeout(lastStepTime + 4100L)
        assertEquals(WalkingState.STOPPED, controller.state)
        assertEquals("RINGING", controller.alarmAudioState)
        assertEquals(AudioAction.RESUME, lastAudioAction)
    }

    @Test
    fun steppingAfterStopResumesWalkingStateWithoutResettingSteps() {
        val startTime = 1000L
        for (i in 1..47) {
            controller.onStepDetected(startTime + i * 500L)
        }
        val lastStepTime = startTime + 47 * 500L

        // Trigger timeout
        controller.checkInactivityTimeout(lastStepTime + 4500L)
        assertEquals(47, controller.currentSteps)
        assertEquals(WalkingState.STOPPED, controller.state)

        // User starts stepping again
        controller.onStepDetected(lastStepTime + 5000L)
        assertEquals(48, controller.currentSteps)
        assertEquals(WalkingState.WALKING, controller.state)
        assertEquals("MUTED", controller.alarmAudioState)
        assertEquals(AudioAction.MUTE, lastAudioAction)
    }

    @Test
    fun reachingTargetStepsCompletesMissionAndStopsAudioPermanently() {
        val startTime = 1000L
        for (i in 1..100) {
            controller.onStepDetected(startTime + i * 300L)
        }

        assertEquals(100, controller.currentSteps)
        assertEquals(WalkingState.COMPLETED, controller.state)
        assertEquals("STOPPED", controller.alarmAudioState)
        assertEquals(AudioAction.STOP, lastAudioAction)
    }

    @Test
    fun testSimulateWalkingAndSimulateStopping() {
        controller.simulateWalking()
        assertEquals(WalkingState.WALKING, controller.state)
        assertEquals("MUTED", controller.alarmAudioState)
        assertEquals(AudioAction.MUTE, lastAudioAction)

        controller.simulateStopping()
        assertEquals(WalkingState.STOPPED, controller.state)
        assertEquals("RINGING", controller.alarmAudioState)
        assertEquals(AudioAction.RESUME, lastAudioAction)
    }

    @Test
    fun stepCounterUsesFreshBaselinePerMission() {
        // Cumulative count since boot is already 12000: none of those may count.
        controller.onStepCounterEvent(12_000L, 1_000L, 1_000L)
        assertEquals(0, controller.currentSteps)
        controller.onStepCounterEvent(12_010L, 6_000L, 6_000L)
        assertEquals(10, controller.currentSteps)

        // Next alarm: counter continued to 15000; mission must restart from zero.
        controller.startMission(target = 100, timeoutSec = 4)
        assertEquals(0, controller.currentSteps)
        controller.onStepCounterEvent(15_000L, 10_000L, 10_000L)
        assertEquals(0, controller.currentSteps)
        assertEquals(15_000L, controller.baselineStepCount)
        controller.onStepCounterEvent(15_003L, 12_000L, 12_000L)
        assertEquals(3, controller.currentSteps)
    }

    @Test
    fun stepCounterReachingTargetDismissesExactlyOnce() {
        var stops = 0
        controller.onAudioAction = { if (it == AudioAction.STOP) stops++ }
        controller.startMission(target = 50, timeoutSec = 4)
        controller.onStepCounterEvent(500L, 1_000L, 1_000L)
        controller.onStepCounterEvent(549L, 30_000L, 30_000L)
        assertEquals(49, controller.currentSteps)
        assertEquals(WalkingState.WALKING, controller.state)
        controller.onStepCounterEvent(560L, 32_000L, 32_000L)
        assertEquals(50, controller.currentSteps)
        assertEquals(WalkingState.COMPLETED, controller.state)
        assertEquals(1, stops)
    }

    @Test
    fun resetMissionClearsStaleSteps() {
        repeat(30) { controller.onStepDetected(1_000L + it * 500L) }
        controller.startMission(target = 100, timeoutSec = 4)
        assertEquals(0, controller.currentSteps)
        assertEquals(WalkingState.WAITING_TO_WALK, controller.state)
        assertEquals(-1L, controller.baselineStepCount)
    }
}
