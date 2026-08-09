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
        stateMachine = PushUpStateMachine(
            targetReps = 20,
            upThresholdAngle = 130.0f,
            downThresholdAngle = 115.0f,
            minVisibilityThreshold = 0.40f,
            minRepDurationMs = 0L
        )
    }

    @Test
    fun testLenientPushUpCycle_130_110_132() {
        // UP: 135 deg
        val upFrame = createArmWithAngle(135f)
        stateMachine.processFrame(upFrame, 1000L)

        // DOWN: 105 deg (send 4 frames so EMA smoothing settles below 115 deg)
        val downFrame = createArmWithAngle(105f)
        var lastRes = stateMachine.processFrame(downFrame, 1200L)
        lastRes = stateMachine.processFrame(downFrame, 1250L)
        lastRes = stateMachine.processFrame(downFrame, 1400L)
        assertEquals(PushUpState.DOWN, lastRes.state)

        // UP: 135 deg (send 4 frames so EMA smoothing settles above 130 deg) -> Rep counted!
        val upFrame2 = createArmWithAngle(135f)
        stateMachine.processFrame(upFrame2, 1750L)
        stateMachine.processFrame(upFrame2, 1800L)
        val r3 = stateMachine.processFrame(upFrame2, 1850L)

        assertEquals(PushUpState.UP, r3.state)
        assertEquals(1, r3.repCount)
        assertTrue(r3.isRepCounted)
    }

    @Test
    fun testLenientPushUpCycle_145_105_140() {
        val upFrame = createArmWithAngle(145f)
        stateMachine.processFrame(upFrame, 1000L)

        val downFrame = createArmWithAngle(105f)
        for (i in 1..4) {
            stateMachine.processFrame(downFrame, 1000L + i * 100)
        }

        val upFrame2 = createArmWithAngle(140f)
        for (i in 1..3) {
            stateMachine.processFrame(upFrame2, 1500L + i * 100)
        }
        val r3 = stateMachine.processFrame(upFrame2, 2000L)

        assertEquals(1, r3.repCount)
    }

    @Test
    fun testRepeatedDownFramesDoesNotDuplicateReps() {
        stateMachine.processFrame(createArmWithAngle(140f), 1000L)

        val downFrame = createArmWithAngle(100f)
        for (i in 1..20) {
            val res = stateMachine.processFrame(downFrame, 1000L + i * 50)
            assertEquals(PushUpState.DOWN, res.state)
            assertEquals(0, res.repCount)
        }

        val upFrame = createArmWithAngle(140f)
        for (i in 1..3) {
            stateMachine.processFrame(upFrame, 2200L + i * 100)
        }
        val resUp = stateMachine.processFrame(upFrame, 2600L)
        assertEquals(1, resUp.repCount)
    }

    @Test
    fun testOneArmHiddenStillWorks() {
        val leftHiddenFrame = mapOf(
            PoseLandmarkIndex.LEFT_SHOULDER to Landmark(PoseLandmarkIndex.LEFT_SHOULDER, 0.2f, 0.2f, visibility = 0.1f),
            PoseLandmarkIndex.LEFT_ELBOW to Landmark(PoseLandmarkIndex.LEFT_ELBOW, 0.5f, 0.2f, visibility = 0.1f),
            PoseLandmarkIndex.LEFT_WRIST to Landmark(PoseLandmarkIndex.LEFT_WRIST, 0.8f, 0.2f, visibility = 0.1f),

            PoseLandmarkIndex.RIGHT_SHOULDER to Landmark(PoseLandmarkIndex.RIGHT_SHOULDER, 0.2f, 0.3f, visibility = 0.9f),
            PoseLandmarkIndex.RIGHT_ELBOW to Landmark(PoseLandmarkIndex.RIGHT_ELBOW, 0.5f, 0.3f, visibility = 0.9f),
            PoseLandmarkIndex.RIGHT_WRIST to Landmark(PoseLandmarkIndex.RIGHT_WRIST, 0.8f, 0.3f, visibility = 0.9f)
        )

        val res = stateMachine.processFrame(leftHiddenFrame, 1000L)
        assertTrue(res.isBodyVisible)
        assertTrue(res.activeSideText.contains("RIGHT ARM"))
    }

    private fun createArmWithAngle(angleDeg: Float): Map<Int, Landmark> {
        val rad = Math.toRadians((180.0 - angleDeg.toDouble()))
        val wristX = (0.5 + 0.3 * Math.cos(rad)).toFloat()
        val wristY = (0.5 + 0.3 * Math.sin(rad)).toFloat()

        val shoulder = Landmark(PoseLandmarkIndex.LEFT_SHOULDER, 0.2f, 0.5f, visibility = 0.9f)
        val elbow = Landmark(PoseLandmarkIndex.LEFT_ELBOW, 0.5f, 0.5f, visibility = 0.9f)
        val wrist = Landmark(PoseLandmarkIndex.LEFT_WRIST, wristX, wristY, visibility = 0.9f)

        return mapOf(
            PoseLandmarkIndex.LEFT_SHOULDER to shoulder,
            PoseLandmarkIndex.LEFT_ELBOW to elbow,
            PoseLandmarkIndex.LEFT_WRIST to wrist
        )
    }
}
