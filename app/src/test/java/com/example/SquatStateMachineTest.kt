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
        stateMachine = SquatStateMachine(targetReps = 20, minRepDurationMs = 0L)
    }

    @Test
    fun testSquatCompleteCycleIncrementsRep() {
        // 1. Standing legs (~180 degrees knee angle) -> STANDING state
        val standingLandmarks = createLegLandmarks(kneeX = 0.5f, kneeY = 0.5f)
        val result1 = stateMachine.processFrame(standingLandmarks, currentTimeMs = 1000L)

        assertEquals(SquatState.STANDING, result1.state)
        assertEquals(0, result1.repCount)

        // 2. Deep squat (~90 degrees knee angle) -> DOWN state
        val deepSquatLandmarks = createDeepSquatLandmarks()
        val result2 = stateMachine.processFrame(deepSquatLandmarks, currentTimeMs = 1200L)

        assertEquals(SquatState.DOWN, result2.state)
        assertEquals(0, result2.repCount)

        // 3. Return to standing position -> STANDING state & rep incremented!
        val result3 = stateMachine.processFrame(standingLandmarks, currentTimeMs = 1700L)

        assertEquals(SquatState.STANDING, result3.state)
        assertEquals(1, result3.repCount)
        assertTrue(result3.isRepCounted)
    }

    private fun createLegLandmarks(kneeX: Float, kneeY: Float): Map<Int, Landmark> {
        return mapOf(
            PoseLandmarkIndex.LEFT_HIP to Landmark(PoseLandmarkIndex.LEFT_HIP, 0.5f, 0.2f, visibility = 0.9f),
            PoseLandmarkIndex.LEFT_KNEE to Landmark(PoseLandmarkIndex.LEFT_KNEE, kneeX, kneeY, visibility = 0.9f),
            PoseLandmarkIndex.LEFT_ANKLE to Landmark(PoseLandmarkIndex.LEFT_ANKLE, 0.5f, 0.8f, visibility = 0.9f)
        )
    }

    private fun createDeepSquatLandmarks(): Map<Int, Landmark> {
        // Hip at (0.5, 0.2), Knee at (0.8, 0.5), Ankle at (0.5, 0.8) -> ~90 degree bend
        return mapOf(
            PoseLandmarkIndex.LEFT_HIP to Landmark(PoseLandmarkIndex.LEFT_HIP, 0.5f, 0.2f, visibility = 0.9f),
            PoseLandmarkIndex.LEFT_KNEE to Landmark(PoseLandmarkIndex.LEFT_KNEE, 0.8f, 0.5f, visibility = 0.9f),
            PoseLandmarkIndex.LEFT_ANKLE to Landmark(PoseLandmarkIndex.LEFT_ANKLE, 0.5f, 0.8f, visibility = 0.9f)
        )
    }
}
