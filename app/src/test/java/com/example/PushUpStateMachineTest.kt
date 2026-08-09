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
        stateMachine = PushUpStateMachine(targetReps = 20, minRepDurationMs = 0L)
    }

    @Test
    fun testPushUpCompleteCycleIncrementsRep() {
        // 1. Extended arms (~170 degrees elbow) -> READY state
        val readyLandmarks = createArmLandmarks(elbowX = 0.5f, elbowY = 0.5f) // straight line
        val result1 = stateMachine.processFrame(readyLandmarks, currentTimeMs = 1000L)

        assertEquals(PushUpState.READY, result1.state)
        assertEquals(0, result1.repCount)

        // 2. Bent arms (~70 degrees elbow) -> DOWN state
        val bentLandmarks = createBentArmLandmarks()
        val result2 = stateMachine.processFrame(bentLandmarks, currentTimeMs = 1200L)

        assertEquals(PushUpState.DOWN, result2.state)
        assertEquals(0, result2.repCount)

        // 3. Return to extended arms (~170 degrees elbow) -> UP state & rep incremented!
        val result3 = stateMachine.processFrame(readyLandmarks, currentTimeMs = 1700L)

        assertEquals(PushUpState.UP, result3.state)
        assertEquals(1, result3.repCount)
        assertTrue(result3.isRepCounted)
    }

    @Test
    fun testLowVisibilityPausesState() {
        val lowVisLandmarks = mapOf(
            PoseLandmarkIndex.LEFT_SHOULDER to Landmark(PoseLandmarkIndex.LEFT_SHOULDER, 0.5f, 0.2f, visibility = 0.1f)
        )
        val result = stateMachine.processFrame(lowVisLandmarks, currentTimeMs = 1000L)

        assertFalse(result.isBodyVisible)
        assertEquals("Keep whole body visible", result.feedback)
        assertEquals(0, result.repCount)
    }

    private fun createArmLandmarks(elbowX: Float, elbowY: Float): Map<Int, Landmark> {
        return mapOf(
            PoseLandmarkIndex.LEFT_SHOULDER to Landmark(PoseLandmarkIndex.LEFT_SHOULDER, 0.2f, 0.2f, visibility = 0.9f),
            PoseLandmarkIndex.LEFT_ELBOW to Landmark(PoseLandmarkIndex.LEFT_ELBOW, 0.5f, 0.2f, visibility = 0.9f),
            PoseLandmarkIndex.LEFT_WRIST to Landmark(PoseLandmarkIndex.LEFT_WRIST, 0.8f, 0.2f, visibility = 0.9f),
            PoseLandmarkIndex.RIGHT_SHOULDER to Landmark(PoseLandmarkIndex.RIGHT_SHOULDER, 0.2f, 0.3f, visibility = 0.9f),
            PoseLandmarkIndex.RIGHT_ELBOW to Landmark(PoseLandmarkIndex.RIGHT_ELBOW, 0.5f, 0.3f, visibility = 0.9f),
            PoseLandmarkIndex.RIGHT_WRIST to Landmark(PoseLandmarkIndex.RIGHT_WRIST, 0.8f, 0.3f, visibility = 0.9f)
        )
    }

    private fun createBentArmLandmarks(): Map<Int, Landmark> {
        // Shoulder at (0.2, 0.2), Elbow at (0.5, 0.5), Wrist at (0.2, 0.5) -> ~90 degree bend
        return mapOf(
            PoseLandmarkIndex.LEFT_SHOULDER to Landmark(PoseLandmarkIndex.LEFT_SHOULDER, 0.2f, 0.2f, visibility = 0.9f),
            PoseLandmarkIndex.LEFT_ELBOW to Landmark(PoseLandmarkIndex.LEFT_ELBOW, 0.5f, 0.5f, visibility = 0.9f),
            PoseLandmarkIndex.LEFT_WRIST to Landmark(PoseLandmarkIndex.LEFT_WRIST, 0.2f, 0.5f, visibility = 0.9f)
        )
    }
}
