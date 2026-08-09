package com.example

import com.example.pose.model.Landmark
import com.example.pose.model.PoseLandmarkIndex
import com.example.pose.pushup.PushUpState
import com.example.pose.pushup.PushUpStateMachine
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class PushUpStateMachineTest {

    private lateinit var stateMachine: PushUpStateMachine

    @Before
    fun setUp() {
        stateMachine = PushUpStateMachine()
    }

    private fun createArmMapWithAngle(angleDegrees: Float): Map<Int, Landmark> {
        val shoulder = Landmark(id = PoseLandmarkIndex.LEFT_SHOULDER, x = 0.5f, y = 0.2f, z = 0.0f, visibility = 0.9f)
        val elbow = Landmark(id = PoseLandmarkIndex.LEFT_ELBOW, x = 0.5f, y = 0.5f, z = 0.0f, visibility = 0.9f)
        val rad = Math.toRadians((180.0 - angleDegrees))
        val wristX = 0.5f + 0.3f * Math.sin(rad).toFloat()
        val wristY = 0.5f + 0.3f * Math.cos(rad).toFloat()
        val wrist = Landmark(id = PoseLandmarkIndex.LEFT_WRIST, x = wristX, y = wristY, z = 0.0f, visibility = 0.9f)

        val rightShoulder = Landmark(id = PoseLandmarkIndex.RIGHT_SHOULDER, x = 0.5f, y = 0.2f, z = 0.0f, visibility = 0.9f)
        val rightElbow = Landmark(id = PoseLandmarkIndex.RIGHT_ELBOW, x = 0.5f, y = 0.5f, z = 0.0f, visibility = 0.9f)
        val rightWrist = Landmark(id = PoseLandmarkIndex.RIGHT_WRIST, x = wristX, y = wristY, z = 0.0f, visibility = 0.9f)

        return mapOf(
            PoseLandmarkIndex.LEFT_SHOULDER to shoulder,
            PoseLandmarkIndex.LEFT_ELBOW to elbow,
            PoseLandmarkIndex.LEFT_WRIST to wrist,
            PoseLandmarkIndex.RIGHT_SHOULDER to rightShoulder,
            PoseLandmarkIndex.RIGHT_ELBOW to rightElbow,
            PoseLandmarkIndex.RIGHT_WRIST to rightWrist
        )
    }

    @Test
    fun testInitialStateIsReady() {
        assertEquals(PushUpState.READY, stateMachine.state)
        val result = stateMachine.processFrame(createArmMapWithAngle(150f), 1000L)
        assertEquals(0, result.repCount)
    }

    @Test
    fun testPushUpCycle() {
        // UP: 140 deg
        val upFrame = createArmMapWithAngle(140f)
        stateMachine.processFrame(upFrame, 1000L)

        // DOWN: 100 deg
        val downFrame = createArmMapWithAngle(100f)
        for (i in 1..4) {
            stateMachine.processFrame(downFrame, 1000L + i * 100)
        }

        // UP: 140 deg -> Rep counted!
        val upFrame2 = createArmMapWithAngle(140f)
        for (i in 1..3) {
            stateMachine.processFrame(upFrame2, 1500L + i * 100)
        }
        val r3 = stateMachine.processFrame(upFrame2, 1900L)

        assertEquals(PushUpState.UP, r3.state)
        assertEquals(1, r3.repCount)
    }

    @Test
    fun testRepeatedDownFramesDoesNotDuplicateReps() {
        val upFrame = createArmMapWithAngle(140f)
        for (i in 1..3) {
            stateMachine.processFrame(upFrame, 1000L + i * 100)
        }

        val downFrame = createArmMapWithAngle(100f)
        for (i in 1..10) {
            val res = stateMachine.processFrame(downFrame, 1500L + i * 50)
            assertEquals(0, res.repCount)
        }

        val upFrame2 = createArmMapWithAngle(140f)
        for (i in 1..4) {
            stateMachine.processFrame(upFrame2, 2100L + i * 100)
        }
        val finalRes = stateMachine.processFrame(upFrame2, 2600L)

        assertEquals(1, finalRes.repCount)
    }
}
