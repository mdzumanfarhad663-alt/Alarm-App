package com.example.sensor.walking

import kotlin.math.sqrt

enum class WalkingState {
    WAITING_TO_WALK,
    WALKING,
    STOPPED,
    COMPLETED
}

enum class WalkingSensorType(val label: String) {
    STEP_DETECTOR("STEP DETECTOR"),
    STEP_COUNTER("STEP COUNTER"),
    ACCELEROMETER_FALLBACK("ACCELEROMETER FALLBACK"),
    NO_SENSOR("NO SUPPORTED SENSOR")
}

enum class AudioAction {
    MUTE,
    RESUME,
    STOP,
    PULSE_VIBRATE
}

data class WalkingMissionUiModel(
    val state: WalkingState = WalkingState.WAITING_TO_WALK,
    val currentSteps: Int = 0,
    val targetSteps: Int = 100,
    val remainingSteps: Int = 100,
    val progressFraction: Float = 0f,
    val sensorType: WalkingSensorType = WalkingSensorType.NO_SENSOR,
    val rawSensorCount: Long = 0L,
    val baselineStepCount: Long = -1L,
    val lastStepTimeMs: Long = 0L,
    val secondsSinceLastStep: Float = 0f,
    val inactivityTimeoutSec: Float = 4.0f,
    val alarmAudioState: String = "RINGING" // "RINGING", "MUTED", "STOPPED"
)

class WalkingMissionController(
    var targetSteps: Int = 100,
    var inactivityTimeoutMs: Long = 4000L
) {
    var state: WalkingState = WalkingState.WAITING_TO_WALK
        private set

    var sensorType: WalkingSensorType = WalkingSensorType.NO_SENSOR

    var currentSteps: Int = 0
        private set

    var lastStepTimestampMs: Long = 0L
        private set

    var rawSensorCount: Long = 0L
        private set

    var baselineStepCount: Long = -1L
        private set

    var alarmAudioState: String = "RINGING"
        private set

    private var milestone25Fired = false
    private var milestone50Fired = false
    private var milestone75Fired = false

    // Accelerometer peak detection fields
    private var lastAccelStepTimeMs: Long = 0L
    private val accelMinStepIntervalMs: Long = 320L
    private val accelThresholdMagnitude: Float = 12.2f

    var onStateChanged: ((WalkingState) -> Unit)? = null
    var onAudioAction: ((AudioAction) -> Unit)? = null
    var onProgressUpdated: ((WalkingMissionUiModel) -> Unit)? = null

    /**
     * @param resumeFromSteps steps already credited before an interruption (e.g. the device was
     * powered off mid-mission). Restoring them means a reboot doesn't silently reset the user's
     * progress to zero, and already-passed milestones don't fire their feedback a second time.
     */
    fun startMission(
        target: Int = targetSteps,
        timeoutSec: Int = (inactivityTimeoutMs / 1000).toInt(),
        resumeFromSteps: Int = 0
    ) {
        this.targetSteps = target
        this.inactivityTimeoutMs = timeoutSec * 1000L
        this.currentSteps = resumeFromSteps.coerceIn(0, (target - 1).coerceAtLeast(0))
        this.lastStepTimestampMs = 0L
        this.rawSensorCount = 0L
        this.baselineStepCount = -1L
        this.state = WalkingState.WAITING_TO_WALK
        this.alarmAudioState = "RINGING"

        val resumedFraction = if (target > 0) this.currentSteps.toFloat() / target.toFloat() else 0f
        this.milestone25Fired = resumedFraction >= 0.25f
        this.milestone50Fired = resumedFraction >= 0.50f
        this.milestone75Fired = resumedFraction >= 0.75f

        notifyUpdates()
    }

    fun onStepDetected(timestampMs: Long = System.currentTimeMillis()) {
        if (state == WalkingState.COMPLETED) return

        currentSteps++
        lastStepTimestampMs = timestampMs

        // Milestone feedback
        val fraction = currentSteps.toFloat() / targetSteps.toFloat()
        if (fraction >= 0.25f && !milestone25Fired) {
            milestone25Fired = true
            onAudioAction?.invoke(AudioAction.PULSE_VIBRATE)
        }
        if (fraction >= 0.50f && !milestone50Fired) {
            milestone50Fired = true
            onAudioAction?.invoke(AudioAction.PULSE_VIBRATE)
        }
        if (fraction >= 0.75f && !milestone75Fired) {
            milestone75Fired = true
            onAudioAction?.invoke(AudioAction.PULSE_VIBRATE)
        }

        if (currentSteps >= targetSteps) {
            state = WalkingState.COMPLETED
            alarmAudioState = "STOPPED"
            onAudioAction?.invoke(AudioAction.STOP)
            onStateChanged?.invoke(WalkingState.COMPLETED)
        } else {
            if (state != WalkingState.WALKING) {
                state = WalkingState.WALKING
                alarmAudioState = "MUTED"
                onAudioAction?.invoke(AudioAction.MUTE)
                onStateChanged?.invoke(WalkingState.WALKING)
            }
        }

        notifyUpdates()
    }

    fun checkInactivityTimeout(currentTimestampMs: Long = System.currentTimeMillis()) {
        if (state == WalkingState.WALKING) {
            if (lastStepTimestampMs > 0 && (currentTimestampMs - lastStepTimestampMs) >= inactivityTimeoutMs) {
                state = WalkingState.STOPPED
                alarmAudioState = "RINGING"
                onAudioAction?.invoke(AudioAction.RESUME)
                onStateChanged?.invoke(WalkingState.STOPPED)
                notifyUpdates()
            }
        }
    }

    fun onStepCounterEvent(sensorValue: Long, timestampMs: Long = System.currentTimeMillis()) {
        rawSensorCount = sensorValue
        if (baselineStepCount == -1L) {
            baselineStepCount = sensorValue
            notifyUpdates()
            return
        }

        val calculatedMissionSteps = (sensorValue - baselineStepCount).toInt().coerceAtLeast(0)
        if (calculatedMissionSteps > currentSteps) {
            val delta = calculatedMissionSteps - currentSteps
            for (i in 0 until delta) {
                onStepDetected(timestampMs)
            }
        } else {
            notifyUpdates()
        }
    }

    fun onAccelerometerSample(x: Float, y: Float, z: Float, timestampMs: Long = System.currentTimeMillis()) {
        val magnitude = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
        if (magnitude > accelThresholdMagnitude) {
            if (timestampMs - lastAccelStepTimeMs >= accelMinStepIntervalMs) {
                lastAccelStepTimeMs = timestampMs
                onStepDetected(timestampMs)
            }
        }
    }

    // Developer / Test Controls
    fun addTestStep(nowMs: Long = System.currentTimeMillis()) {
        onStepDetected(nowMs)
    }

    fun simulateWalking() {
        if (state != WalkingState.COMPLETED) {
            state = WalkingState.WALKING
            alarmAudioState = "MUTED"
            lastStepTimestampMs = System.currentTimeMillis()
            onAudioAction?.invoke(AudioAction.MUTE)
            onStateChanged?.invoke(WalkingState.WALKING)
            notifyUpdates()
        }
    }

    fun simulateStopping() {
        if (state != WalkingState.COMPLETED) {
            state = WalkingState.STOPPED
            alarmAudioState = "RINGING"
            onAudioAction?.invoke(AudioAction.RESUME)
            onStateChanged?.invoke(WalkingState.STOPPED)
            notifyUpdates()
        }
    }

    fun buildUiModel(nowMs: Long = System.currentTimeMillis()): WalkingMissionUiModel {
        val remaining = (targetSteps - currentSteps).coerceAtLeast(0)
        val frac = if (targetSteps > 0) (currentSteps.toFloat() / targetSteps.toFloat()).coerceIn(0f, 1f) else 1f
        val secSinceLast = if (lastStepTimestampMs > 0) ((nowMs - lastStepTimestampMs) / 1000f).coerceAtLeast(0f) else 0f

        return WalkingMissionUiModel(
            state = state,
            currentSteps = currentSteps,
            targetSteps = targetSteps,
            remainingSteps = remaining,
            progressFraction = frac,
            sensorType = sensorType,
            rawSensorCount = rawSensorCount,
            baselineStepCount = baselineStepCount,
            lastStepTimeMs = lastStepTimestampMs,
            secondsSinceLastStep = secSinceLast,
            inactivityTimeoutSec = inactivityTimeoutMs / 1000f,
            alarmAudioState = alarmAudioState
        )
    }

    private fun notifyUpdates() {
        onProgressUpdated?.invoke(buildUiModel())
    }
}
