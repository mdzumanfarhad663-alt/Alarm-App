package com.example.pose.pushup

import com.example.pose.model.Landmark
import com.example.pose.model.PoseLandmarkIndex
import com.example.pose.utils.AngleCalculator

enum class PushUpState {
    READY,
    DOWN,
    UP
}

data class PushUpResult(
    val state: PushUpState,
    val repCount: Int,
    val feedback: String,
    val isRepCounted: Boolean,
    val currentElbowAngle: Float,
    val isBodyVisible: Boolean
)

class PushUpStateMachine(
    val targetReps: Int = 20,
    val upThresholdAngle: Float = 150.0f,
    val downThresholdAngle: Float = 90.0f,
    val minVisibilityThreshold: Float = 0.5f,
    val minRepDurationMs: Long = 400L
) {
    var state: PushUpState = PushUpState.READY
        private set
    var repCount: Int = 0
        private set

    private var lastStateChangeTimeMs: Long = 0L
    private val angleHistory = mutableListOf<Float>()

    fun processFrame(landmarks: Map<Int, Landmark>, currentTimeMs: Long = System.currentTimeMillis()): PushUpResult {
        val leftShoulder = landmarks[PoseLandmarkIndex.LEFT_SHOULDER]
        val rightShoulder = landmarks[PoseLandmarkIndex.RIGHT_SHOULDER]
        val leftElbow = landmarks[PoseLandmarkIndex.LEFT_ELBOW]
        val rightElbow = landmarks[PoseLandmarkIndex.RIGHT_ELBOW]
        val leftWrist = landmarks[PoseLandmarkIndex.LEFT_WRIST]
        val rightWrist = landmarks[PoseLandmarkIndex.RIGHT_WRIST]

        val isLeftArmVisible = leftShoulder != null && leftElbow != null && leftWrist != null &&
                leftShoulder.visibility >= minVisibilityThreshold &&
                leftElbow.visibility >= minVisibilityThreshold &&
                leftWrist.visibility >= minVisibilityThreshold

        val isRightArmVisible = rightShoulder != null && rightElbow != null && rightWrist != null &&
                rightShoulder.visibility >= minVisibilityThreshold &&
                rightElbow.visibility >= minVisibilityThreshold &&
                rightWrist.visibility >= minVisibilityThreshold

        if (!isLeftArmVisible && !isRightArmVisible) {
            return PushUpResult(
                state = state,
                repCount = repCount,
                feedback = "Keep whole body visible",
                isRepCounted = false,
                currentElbowAngle = 0f,
                isBodyVisible = false
            )
        }

        val rawAngle = when {
            isLeftArmVisible && isRightArmVisible -> {
                val leftAngle = AngleCalculator.calculateAngle(leftShoulder!!, leftElbow!!, leftWrist!!)
                val rightAngle = AngleCalculator.calculateAngle(rightShoulder!!, rightElbow!!, rightWrist!!)
                (leftAngle + rightAngle) / 2.0f
            }
            isLeftArmVisible -> AngleCalculator.calculateAngle(leftShoulder!!, leftElbow!!, leftWrist!!)
            else -> AngleCalculator.calculateAngle(rightShoulder!!, rightElbow!!, rightWrist!!)
        }

        // Smoothing over 3 frames
        angleHistory.add(rawAngle)
        if (angleHistory.size > 3) angleHistory.removeAt(0)
        val smoothedAngle = angleHistory.average().toFloat()

        var feedback = ""
        var isRepCounted = false

        when (state) {
            PushUpState.READY, PushUpState.UP -> {
                if (smoothedAngle < downThresholdAngle) {
                    if (currentTimeMs - lastStateChangeTimeMs >= 150L) {
                        state = PushUpState.DOWN
                        lastStateChangeTimeMs = currentTimeMs
                        feedback = "Push up!"
                    } else {
                        feedback = "Go lower"
                    }
                } else {
                    feedback = "Bend arms & go lower"
                }
            }
            PushUpState.DOWN -> {
                if (smoothedAngle > upThresholdAngle) {
                    if (currentTimeMs - lastStateChangeTimeMs >= minRepDurationMs) {
                        state = PushUpState.UP
                        repCount++
                        isRepCounted = true
                        lastStateChangeTimeMs = currentTimeMs
                        feedback = "Rep counted!"
                    } else {
                        feedback = "Push up fully"
                    }
                } else {
                    feedback = "Go lower"
                }
            }
        }

        return PushUpResult(
            state = state,
            repCount = repCount,
            feedback = feedback,
            isRepCounted = isRepCounted,
            currentElbowAngle = smoothedAngle,
            isBodyVisible = true
        )
    }

    fun reset() {
        state = PushUpState.READY
        repCount = 0
        lastStateChangeTimeMs = 0L
        angleHistory.clear()
    }
}
