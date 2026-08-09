package com.example.pose.squat

import com.example.pose.model.Landmark
import com.example.pose.model.PoseLandmarkIndex
import com.example.pose.utils.AngleCalculator

enum class SquatState {
    STANDING,
    DOWN
}

data class SquatResult(
    val state: SquatState,
    val repCount: Int,
    val feedback: String,
    val isRepCounted: Boolean,
    val currentKneeAngle: Float,
    val isBodyVisible: Boolean
)

class SquatStateMachine(
    val targetReps: Int = 20,
    val standingThresholdAngle: Float = 155.0f,
    val downThresholdAngle: Float = 100.0f,
    val minVisibilityThreshold: Float = 0.5f,
    val minRepDurationMs: Long = 400L
) {
    var state: SquatState = SquatState.STANDING
        private set
    var repCount: Int = 0
        private set

    private var lastStateChangeTimeMs: Long = 0L
    private val angleHistory = mutableListOf<Float>()

    fun processFrame(landmarks: Map<Int, Landmark>, currentTimeMs: Long = System.currentTimeMillis()): SquatResult {
        val leftHip = landmarks[PoseLandmarkIndex.LEFT_HIP]
        val rightHip = landmarks[PoseLandmarkIndex.RIGHT_HIP]
        val leftKnee = landmarks[PoseLandmarkIndex.LEFT_KNEE]
        val rightKnee = landmarks[PoseLandmarkIndex.RIGHT_KNEE]
        val leftAnkle = landmarks[PoseLandmarkIndex.LEFT_ANKLE]
        val rightAnkle = landmarks[PoseLandmarkIndex.RIGHT_ANKLE]

        val isLeftLegVisible = leftHip != null && leftKnee != null && leftAnkle != null &&
                leftHip.visibility >= minVisibilityThreshold &&
                leftKnee.visibility >= minVisibilityThreshold &&
                leftAnkle.visibility >= minVisibilityThreshold

        val isRightLegVisible = rightHip != null && rightKnee != null && rightAnkle != null &&
                rightHip.visibility >= minVisibilityThreshold &&
                rightKnee.visibility >= minVisibilityThreshold &&
                rightAnkle.visibility >= minVisibilityThreshold

        if (!isLeftLegVisible && !isRightLegVisible) {
            return SquatResult(
                state = state,
                repCount = repCount,
                feedback = "Keep lower body visible",
                isRepCounted = false,
                currentKneeAngle = 0f,
                isBodyVisible = false
            )
        }

        val rawAngle = when {
            isLeftLegVisible && isRightLegVisible -> {
                val leftAngle = AngleCalculator.calculateAngle(leftHip!!, leftKnee!!, leftAnkle!!)
                val rightAngle = AngleCalculator.calculateAngle(rightHip!!, rightKnee!!, rightAnkle!!)
                (leftAngle + rightAngle) / 2.0f
            }
            isLeftLegVisible -> AngleCalculator.calculateAngle(leftHip!!, leftKnee!!, leftAnkle!!)
            else -> AngleCalculator.calculateAngle(rightHip!!, rightKnee!!, rightAnkle!!)
        }

        angleHistory.add(rawAngle)
        if (angleHistory.size > 3) angleHistory.removeAt(0)
        val smoothedAngle = angleHistory.average().toFloat()

        var feedback = ""
        var isRepCounted = false

        when (state) {
            SquatState.STANDING -> {
                if (smoothedAngle < downThresholdAngle) {
                    if (currentTimeMs - lastStateChangeTimeMs >= 150L) {
                        state = SquatState.DOWN
                        lastStateChangeTimeMs = currentTimeMs
                        feedback = "Stand up!"
                    } else {
                        feedback = "Squat deeper"
                    }
                } else {
                    feedback = "Bend knees & squat down"
                }
            }
            SquatState.DOWN -> {
                if (smoothedAngle > standingThresholdAngle) {
                    if (currentTimeMs - lastStateChangeTimeMs >= minRepDurationMs) {
                        state = SquatState.STANDING
                        repCount++
                        isRepCounted = true
                        lastStateChangeTimeMs = currentTimeMs
                        feedback = "Rep counted!"
                    } else {
                        feedback = "Stand fully"
                    }
                } else {
                    feedback = "Squat deeper"
                }
            }
        }

        return SquatResult(
            state = state,
            repCount = repCount,
            feedback = feedback,
            isRepCounted = isRepCounted,
            currentKneeAngle = smoothedAngle,
            isBodyVisible = true
        )
    }

    fun reset() {
        state = SquatState.STANDING
        repCount = 0
        lastStateChangeTimeMs = 0L
        angleHistory.clear()
    }
}
