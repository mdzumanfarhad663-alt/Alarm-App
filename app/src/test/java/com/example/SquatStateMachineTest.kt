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
        stateMachine = SquatStateMachine()
    }

    private fun createLegMapWithAngle(angleDegrees: Float): Map<Int, Landmark> {
        val hip = Landmark(id = PoseLandmarkIndex.LEFT_HIP, x = 0.5f, y = 0.3f, z = 0.0f, visibility = 0.9f)
        val knee = Landmark(id = PoseLandmarkIndex.LEFT_KNEE, x = 0.5f, y = 0.6f, z = 0.0f, visibility = 0.9f)
        val rad = Math.toRadians((180.0 - angleDegrees))
        val ankleX = 0.5f + 0.3f * Math.sin(rad).toFloat()
        val ankleY = 0.6f + 0.3f * Math.cos(rad).toFloat()
        val ankle = Landmark(id = PoseLandmarkIndex.LEFT_ANKLE, x = ankleX, y = ankleY, z = 0.0f, visibility = 0.9f)

        val rightHip = Landmark(id = PoseLandmarkIndex.RIGHT_HIP, x = 0.5f, y = 0.3f, z = 0.0f, visibility = 0.9f)
        val rightKnee = Landmark(id = PoseLandmarkIndex.RIGHT_KNEE, x = 0.5f, y = 0.6f, z = 0.0f, visibility = 0.9f)
        val rightAnkle = Landmark(id = PoseLandmarkIndex.RIGHT_ANKLE, x = ankleX, y = ankleY, z = 0.0f, visibility = 0.9f)

        return mapOf(
            PoseLandmarkIndex.LEFT_HIP to hip,
            PoseLandmarkIndex.LEFT_KNEE to knee,
            PoseLandmarkIndex.LEFT_ANKLE to ankle,
            PoseLandmarkIndex.RIGHT_HIP to rightHip,
            PoseLandmarkIndex.RIGHT_KNEE to rightKnee,
            PoseLandmarkIndex.RIGHT_ANKLE to rightAnkle
        )
    }

    @Test
    fun testInitialStateIsStanding() {
        val result = stateMachine.processFrame(createLegMapWithAngle(160f), 1000L)
        assertEquals(SquatState.STANDING, result.state)
        assertEquals(0, result.repCount)
    }

    @Test
    fun testSquatCycle() {
        // STANDING: 160 deg
        val standingFrame = createLegMapWithAngle(160f)
        for (i in 1..3) {
            stateMachine.processFrame(standingFrame, 1000L + i * 100)
        }

        // SQUAT DOWN: 110 deg
        val downFrame = createLegMapWithAngle(110f)
        for (i in 1..4) {
            stateMachine.processFrame(downFrame, 1400L + i * 100)
        }

        // STANDING: 160 deg -> Rep counted!
        val standingFrame2 = createLegMapWithAngle(160f)
        for (i in 1..3) {
            stateMachine.processFrame(standingFrame2, 1900L + i * 100)
        }
        val r3 = stateMachine.processFrame(standingFrame2, 2300L)

        assertEquals(SquatState.STANDING, r3.state)
        assertEquals(1, r3.repCount)
    }

    @Test
    fun testSmallKneeMovementDoesNotCount() {
        stateMachine.processFrame(createLegMapWithAngle(160f), 1000L)
        stateMachine.processFrame(createLegMapWithAngle(140f), 1200L)
        val r3 = stateMachine.processFrame(createLegMapMapWithAngleIfPossible(160f), 1600L)
        assertEquals(0, r3.repCount)
    }

    private fun createLegMapMapWithAngleIfPossible(angle: Float): Map<Int, Landmark> = createLegMapWithAngle(angle)
}
