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
    val leftKneeAngle: Float = 0f,
    val rightKneeAngle: Float = 0f,
    val confidence: Float = 0f,
    val activeSideText: String = "",
    val isBodyVisible: Boolean = true
)

class SquatStateMachine(
    val targetReps: Int = 20,
    val standingThresholdAngle: Float = 145.0f,
    val downThresholdAngle: Float = 125.0f,
    val minVisibilityThreshold: Float = 0.40f,
    val minRepDurationMs: Long = 300L
) {
    var state: SquatState = SquatState.STANDING
        private set
    var repCount: Int = 0
        private set

    private var lastStateChangeTimeMs: Long = 0L
    private var smoothedAngle: Float = 0f
    private var baselineHipY: Float? = null

    fun processFrame(landmarks: Map<Int, Landmark>, currentTimeMs: Long = System.currentTimeMillis()): SquatResult {
        val leftHip = landmarks[PoseLandmarkIndex.LEFT_HIP]
        val rightHip = landmarks[PoseLandmarkIndex.RIGHT_HIP]
        val leftKnee = landmarks[PoseLandmarkIndex.LEFT_KNEE]
        val rightKnee = landmarks[PoseLandmarkIndex.RIGHT_KNEE]
        val leftAnkle = landmarks[PoseLandmarkIndex.LEFT_ANKLE]
        val rightAnkle = landmarks[PoseLandmarkIndex.RIGHT_ANKLE]

        val leftLegVis = if (leftHip != null && leftKnee != null && leftAnkle != null) {
            (leftHip.visibility + leftKnee.visibility + leftAnkle.visibility) / 3.0f
        } else 0f

        val rightLegVis = if (rightHip != null && rightKnee != null && rightAnkle != null) {
            (rightHip.visibility + rightKnee.visibility + rightAnkle.visibility) / 3.0f
        } else 0f

        val leftAngle = if (leftLegVis > 0f) {
            AngleCalculator.calculateAngle(leftHip!!, leftKnee!!, leftAnkle!!)
        } else 0f

        val rightAngle = if (rightLegVis > 0f) {
            AngleCalculator.calculateAngle(rightHip!!, rightKnee!!, rightAnkle!!)
        } else 0f

        val isLeftLegValid = leftLegVis >= minVisibilityThreshold
        val isRightLegValid = rightLegVis >= minVisibilityThreshold

        if (!isLeftLegValid && !isRightLegValid) {
            return SquatResult(
                state = state,
                repCount = repCount,
                feedback = "Keep lower body visible in frame",
                isRepCounted = false,
                currentKneeAngle = smoothedAngle,
                leftKneeAngle = leftAngle,
                rightKneeAngle = rightAngle,
                confidence = maxOf(leftLegVis, rightLegVis),
                activeSideText = "NO LEG VISIBLE",
                isBodyVisible = false
            )
        }

        // Choose better-visible leg
        val useLeft = when {
            isLeftLegValid && isRightLegValid -> leftLegVis >= rightLegVis
            isLeftLegValid -> true
            else -> false
        }

        val rawAngle = if (useLeft) leftAngle else rightAngle
        val activeVis = if (useLeft) leftLegVis else rightLegVis
        val activeSideText = if (useLeft) "LEFT LEG (${(leftLegVis * 100).toInt()}%)" else "RIGHT LEG (${(rightLegVis * 100).toInt()}%)"

        // Light EMA smoothing
        smoothedAngle = if (smoothedAngle == 0f) rawAngle else 0.65f * smoothedAngle + 0.35f * rawAngle

        // Track hip movement as secondary signal
        val activeHip = if (useLeft) leftHip!! else rightHip!!
        val currentHipY = activeHip.y
        if (baselineHipY == null || state == SquatState.STANDING) {
            baselineHipY = currentHipY
        }
        val hipDrop = currentHipY - (baselineHipY ?: currentHipY)

        var feedback = ""
        var isRepCounted = false

        when (state) {
            SquatState.STANDING -> {
                val isKneeBent = smoothedAngle <= downThresholdAngle
                val isHipMovedDown = hipDrop > 0.05f && smoothedAngle <= (downThresholdAngle + 8f)

                if (isKneeBent || isHipMovedDown) {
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
                val isKneeExtended = smoothedAngle >= standingThresholdAngle
                val isHipReturnedUp = hipDrop < 0.02f && smoothedAngle >= (standingThresholdAngle - 8f)

                if (isKneeExtended || isHipReturnedUp) {
                    if (currentTimeMs - lastStateChangeTimeMs >= minRepDurationMs) {
                        state = SquatState.STANDING
                        repCount++
                        isRepCounted = true
                        lastStateChangeTimeMs = currentTimeMs
                        feedback = "Rep counted!"
                        baselineHipY = currentHipY
                    } else {
                        feedback = "Stand fully"
                    }
                } else {
                    feedback = "Stand back up"
                }
            }
        }

        return SquatResult(
            state = state,
            repCount = repCount,
            feedback = feedback,
            isRepCounted = isRepCounted,
            currentKneeAngle = smoothedAngle,
            leftKneeAngle = leftAngle,
            rightKneeAngle = rightAngle,
            confidence = activeVis,
            activeSideText = activeSideText,
            isBodyVisible = true
        )
    }

    fun incrementManualRep() {
        repCount++
        state = SquatState.STANDING
        lastStateChangeTimeMs = System.currentTimeMillis()
    }

    fun reset() {
        state = SquatState.STANDING
        repCount = 0
        lastStateChangeTimeMs = 0L
        smoothedAngle = 0f
        baselineHipY = null
    }
}
