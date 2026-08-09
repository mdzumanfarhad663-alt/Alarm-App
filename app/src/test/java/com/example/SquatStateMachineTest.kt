package com.example

import com.example.pose.model.Landmark
import com.example.pose.model.PoseLandmarkIndex
import com.example.pose.squat.SquatState
import com.example.pose.squat.SquatStateMachine
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SquatStateMachineTest {

    private lateinit var stateMachine: SquatStateMachine

    @Before
    fun setUp() {
        stateMachine = SquatStateMachine(
            targetReps = 20,
            standingThresholdAngle = 145.0f,
            downThresholdAngle = 125.0f,
            minVisibilityThreshold = 0.40f,
            minRepDurationMs = 0L
        )
    }

    @Test
    fun testSquatCycle_150_120_150() {
        val standingFrame = createLegWithAngle(150f)
        stateMachine.processFrame(standingFrame, 1000L)

        val downFrame = createLegWithAngle(115f)
        for (i in 1..4) {
            stateMachine.processFrame(downFrame, 1000L + i * 100)
        }

        val standingFrame2 = createLegWithAngle(150f)
        for (i in 1..3) {
            stateMachine.processFrame(standingFrame2, 1500L + i * 100)
        }
        val r3 = stateMachine.processFrame(standingFrame2, 1900L)

        assertEquals(SquatState.STANDING, r3.state)
        assertEquals(1, r3.repCount)
        assertTrue(r3.isRepCounted)
    }

    @Test
    fun testSquatCycle_160_110_155() {
        stateMachine.processFrame(createLegWithAngle(160f), 1000L)

        val downFrame = createLegWithAngle(110f)
        for (i in 1..4) {
            stateMachine.processFrame(downFrame, 1000L + i * 100)
        }

        val standingFrame = createLegWithAngle(155f)
        for (i in 1..3) {
            stateMachine.processFrame(standingFrame, 1500L + i * 100)
        }
        val r3 = stateMachine.processFrame(standingFrame, 1900L)

        assertEquals(1, r3.repCount)
    }

    @Test
    fun testSmallKneeMovementDoesNotCount() {
        stateMachine.processFrame(createLegWithAngle(155f), 1000L)
        stateMachine.processFrame(createLegWithAngle(140f), 1200L)
        val r3 = stateMachine.processFrame(createLegWithAngle(155f), 1600L)
        assertEquals(0, r3.repCount)
    }

    @Test
    fun testOneLegPoorlyDetectedUsesBetterLeg() {
        val leftPoorLeg = mapOf(
            PoseLandmarkIndex.LEFT_HIP to Landmark(PoseLandmarkIndex.LEFT_HIP, 0.5f, 0.2f, visibility = 0.1f),
            PoseLandmarkIndex.LEFT_KNEE to Landmark(PoseLandmarkIndex.LEFT_KNEE, 0.5f, 0.5f, visibility = 0.1f),
            PoseLandmarkIndex.LEFT_ANKLE to Landmark(PoseLandmarkIndex.LEFT_ANKLE, 0.5f, 0.8f, visibility = 0.1f),

            PoseLandmarkIndex.RIGHT_HIP to Landmark(PoseLandmarkIndex.RIGHT_HIP, 0.5f, 0.2f, visibility = 0.8f),
            PoseLandmarkIndex.RIGHT_KNEE to Landmark(PoseLandmarkIndex.RIGHT_KNEE, 0.5f, 0.5f, visibility = 0.8f),
            PoseLandmarkIndex.RIGHT_ANKLE to Landmark(PoseLandmarkIndex.RIGHT_ANKLE, 0.5f, 0.8f, visibility = 0.8f)
        )

        val res = stateMachine.processFrame(leftPoorLeg, 1000L)
        assertTrue(res.isBodyVisible)
        assertTrue(res.activeSideText.contains("RIGHT LEG"))
    }

    private fun createLegWithAngle(angleDeg: Float): Map<Int, Landmark> {
        val rad = Math.toRadians((180.0 - angleDeg.toDouble()))
        val ankleX = (0.5 + 0.3 * Math.cos(rad)).toFloat()
        val ankleY = (0.5 + 0.3 * Math.sin(rad)).toFloat()

        val hip = Landmark(PoseLandmarkIndex.LEFT_HIP, 0.2f, 0.5f, visibility = 0.9f)
        val knee = Landmark(PoseLandmarkIndex.LEFT_KNEE, 0.5f, 0.5f, visibility = 0.9f)
        val ankle = Landmark(PoseLandmarkIndex.LEFT_ANKLE, ankleX, ankleY, visibility = 0.9f)

        return mapOf(
            PoseLandmarkIndex.LEFT_HIP to hip,
            PoseLandmarkIndex.LEFT_KNEE to knee,
            PoseLandmarkIndex.LEFT_ANKLE to ankle
        )
    }
}
