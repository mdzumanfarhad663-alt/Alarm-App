package com.example.pose.pushup

import com.example.pose.model.Landmark
import com.example.pose.model.PoseLandmarkIndex
import com.example.pose.utils.AngleCalculator
import kotlin.math.abs

enum class PushUpState {
    READY,
    UP,
    DOWN
}

data class PushUpResult(
    val state: PushUpState,
    val repCount: Int,
    val feedback: String,
    val isRepCounted: Boolean,
    val currentElbowAngle: Float,
    val leftElbowAngle: Float = 0f,
    val rightElbowAngle: Float = 0f,
    val confidence: Float = 0f,
    val activeSideText: String = "",
    val isBodyVisible: Boolean = true
)

class PushUpStateMachine(
    val targetReps: Int = 20,
    val upThresholdAngle: Float = 130.0f,
    val downThresholdAngle: Float = 115.0f,
    val minVisibilityThreshold: Float = 0.40f,
    val minRepDurationMs: Long = 300L
) {
    var state: PushUpState = PushUpState.READY
        private set
    var repCount: Int = 0
        private set

    private var lastStateChangeTimeMs: Long = 0L
    private var smoothedAngle: Float = 0f
    private var baselineShoulderY: Float? = null

    fun processFrame(landmarks: Map<Int, Landmark>, currentTimeMs: Long = System.currentTimeMillis()): PushUpResult {
        val leftShoulder = landmarks[PoseLandmarkIndex.LEFT_SHOULDER]
        val rightShoulder = landmarks[PoseLandmarkIndex.RIGHT_SHOULDER]
        val leftElbow = landmarks[PoseLandmarkIndex.LEFT_ELBOW]
        val rightElbow = landmarks[PoseLandmarkIndex.RIGHT_ELBOW]
        val leftWrist = landmarks[PoseLandmarkIndex.LEFT_WRIST]
        val rightWrist = landmarks[PoseLandmarkIndex.RIGHT_WRIST]

        val leftArmVis = if (leftShoulder != null && leftElbow != null && leftWrist != null) {
            (leftShoulder.visibility + leftElbow.visibility + leftWrist.visibility) / 3.0f
        } else 0f

        val rightArmVis = if (rightShoulder != null && rightElbow != null && rightWrist != null) {
            (rightShoulder.visibility + rightElbow.visibility + rightWrist.visibility) / 3.0f
        } else 0f

        val leftAngle = if (leftArmVis > 0f) {
            AngleCalculator.calculateAngle(leftShoulder!!, leftElbow!!, leftWrist!!)
        } else 0f

        val rightAngle = if (rightArmVis > 0f) {
            AngleCalculator.calculateAngle(rightShoulder!!, rightElbow!!, rightWrist!!)
        } else 0f

        val isLeftArmValid = leftArmVis >= minVisibilityThreshold
        val isRightArmValid = rightArmVis >= minVisibilityThreshold

        if (!isLeftArmValid && !isRightArmValid) {
            return PushUpResult(
                state = state,
                repCount = repCount,
                feedback = "Place phone sideways so upper body is visible",
                isRepCounted = false,
                currentElbowAngle = smoothedAngle,
                leftElbowAngle = leftAngle,
                rightElbowAngle = rightAngle,
                confidence = maxOf(leftArmVis, rightArmVis),
                activeSideText = "NO ARM VISIBLE",
                isBodyVisible = false
            )
        }

        // Choose better-visible arm
        val useLeft = when {
            isLeftArmValid && isRightArmValid -> leftArmVis >= rightArmVis
            isLeftArmValid -> true
            else -> false
        }

        val rawAngle = if (useLeft) leftAngle else rightAngle
        val activeVis = if (useLeft) leftArmVis else rightArmVis
        val activeSideText = if (useLeft) "LEFT ARM (${(leftArmVis * 100).toInt()}%)" else "RIGHT ARM (${(rightArmVis * 100).toInt()}%)"

        // Light Exponential Moving Average (EMA) smoothing
        smoothedAngle = if (smoothedAngle == 0f) rawAngle else 0.65f * smoothedAngle + 0.35f * rawAngle

        // Track shoulder movement as secondary signal
        val activeShoulder = if (useLeft) leftShoulder!! else rightShoulder!!
        val currentShoulderY = activeShoulder.y
        if (baselineShoulderY == null || state == PushUpState.READY) {
            baselineShoulderY = currentShoulderY
        }
        val shoulderDrop = currentShoulderY - (baselineShoulderY ?: currentShoulderY)

        var feedback = ""
        var isRepCounted = false

        when (state) {
            PushUpState.READY, PushUpState.UP -> {
                // Check if elbow angle drops <= DOWN threshold OR significant shoulder drop with elbow bend
                val isElbowBent = smoothedAngle <= downThresholdAngle
                val isShoulderMovedDown = shoulderDrop > 0.05f && smoothedAngle <= (downThresholdAngle + 8f)

                if (isElbowBent || isShoulderMovedDown) {
                    if (currentTimeMs - lastStateChangeTimeMs >= 150L) {
                        state = PushUpState.DOWN
                        lastStateChangeTimeMs = currentTimeMs
                        feedback = "Push up!"
                    } else {
                        feedback = "Go lower"
                    }
                } else {
                    feedback = "Bend arms & lower body"
                }
            }
            PushUpState.DOWN -> {
                // Check if elbow extends >= UP threshold OR shoulder returns upward
                val isElbowExtended = smoothedAngle >= upThresholdAngle
                val isShoulderReturnedUp = shoulderDrop < 0.02f && smoothedAngle >= (upThresholdAngle - 8f)

                if (isElbowExtended || isShoulderReturnedUp) {
                    if (currentTimeMs - lastStateChangeTimeMs >= minRepDurationMs) {
                        state = PushUpState.UP
                        repCount++
                        isRepCounted = true
                        lastStateChangeTimeMs = currentTimeMs
                        feedback = "Rep counted!"
                        baselineShoulderY = currentShoulderY // Reset baseline after completed rep
                    } else {
                        feedback = "Push up fully"
                    }
                } else {
                    feedback = "Push back up"
                }
            }
        }

        return PushUpResult(
            state = state,
            repCount = repCount,
            feedback = feedback,
            isRepCounted = isRepCounted,
            currentElbowAngle = smoothedAngle,
            leftElbowAngle = leftAngle,
            rightElbowAngle = rightAngle,
            confidence = activeVis,
            activeSideText = activeSideText,
            isBodyVisible = true
        )
    }

    fun incrementManualRep() {
        repCount++
        state = PushUpState.UP
        lastStateChangeTimeMs = System.currentTimeMillis()
    }

    fun reset() {
        state = PushUpState.READY
        repCount = 0
        lastStateChangeTimeMs = 0L
        smoothedAngle = 0f
        baselineShoulderY = null
    }
}
