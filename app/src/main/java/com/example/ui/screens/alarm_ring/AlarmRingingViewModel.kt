package com.example.ui.screens.alarm_ring

import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.alarm.service.AlarmService
import com.example.data.model.AlarmHistoryItem
import com.example.data.model.AlarmItem
import com.example.data.model.ExerciseType
import com.example.data.model.MissionType
import com.example.data.preferences.AppSettings
import com.example.data.preferences.RingStateStore
import com.example.data.repository.AlarmRepository
import com.example.data.repository.HistoryRepository
import com.example.pose.PoseLandmarkProcessor
import com.example.pose.model.Landmark
import com.example.pose.pushup.PushUpStateMachine
import com.example.pose.squat.SquatStateMachine
import com.example.sensor.walking.AudioAction
import com.example.sensor.walking.WalkingMissionController
import com.example.sensor.walking.WalkingMissionUiModel
import com.example.sensor.walking.WalkingSensorManager
import com.example.sensor.walking.WalkingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RingStage {
    WAKE_PROMPT,
    WALKING_ACTIVE,
    EXERCISE_CAMERA,
    SUCCESS_SUMMARY
}

data class RingExerciseStep(
    val type: ExerciseType, // PUSHUPS_ONLY or SQUATS_ONLY
    val targetReps: Int
)

data class AlarmRingingUiState(
    val alarmItem: AlarmItem? = null,
    val missionType: MissionType = MissionType.WALKING,
    val stage: RingStage = RingStage.WALKING_ACTIVE,
    val walkingUiModel: WalkingMissionUiModel = WalkingMissionUiModel(),
    val exerciseSteps: List<RingExerciseStep> = emptyList(),
    val currentStepIndex: Int = 0,
    val pushupsDone: Int = 0,
    val squatsDone: Int = 0,
    val feedbackMessage: String = "Keep walking to silence the alarm!",
    val currentAngle: Float = 0f,
    val leftAngle: Float = 0f,
    val rightAngle: Float = 0f,
    val confidence: Float = 0f,
    val activeSideText: String = "",
    val stateText: String = "READY",
    val isPoseDetected: Boolean = false,
    val landmarks: Map<Int, Landmark> = emptyMap(),
    val durationSeconds: Long = 0L,
    val isFrontCamera: Boolean = true,
    val isTestingMode: Boolean = true,
    val showDebugOverlay: Boolean = true,
    val isAlarmPaused: Boolean = false
)

class AlarmRingingViewModel(
    private val context: Context,
    private val alarmId: Long,
    private val alarmRepository: AlarmRepository,
    private val historyRepository: HistoryRepository
) : ViewModel() {

    private val appSettings = AppSettings(context)
    private val ringStateStore = RingStateStore(context)
    private var lastCheckpointedSteps = 0
    private val _uiState = MutableStateFlow(
        AlarmRingingUiState(
            isTestingMode = appSettings.isTestingModeEnabled,
            showDebugOverlay = appSettings.showDebugOverlay
        )
    )
    val uiState: StateFlow<AlarmRingingUiState> = _uiState.asStateFlow()

    private val walkingController = WalkingMissionController()
    private val walkingSensorManager = WalkingSensorManager(context, walkingController)
    private var inactivityTickerJob: Job? = null

    private var pushUpStateMachine: PushUpStateMachine? = null
    private var squatStateMachine: SquatStateMachine? = null
    private var landmarkProcessor: PoseLandmarkProcessor? = null
    private var startTimeMs: Long = System.currentTimeMillis()

    init {
        viewModelScope.launch {
            val alarm = alarmRepository.getAlarmById(alarmId) ?: AlarmItem(label = "Morning Alarm")
            val steps = buildSteps(alarm)
            
            _uiState.value = _uiState.value.copy(
                alarmItem = alarm,
                missionType = MissionType.WALKING,
                stage = RingStage.WALKING_ACTIVE,
                isTestingMode = false,
                showDebugOverlay = false
            )

            setupWalkingMission(alarm)
        }
    }

    private fun setupWalkingMission(alarm: AlarmItem) {
        // If the device was powered off mid-mission, pick up where the user left off rather than
        // resetting them to zero — the alarm still has to be earned, but a reboot isn't a reset.
        val resumedSteps = ringStateStore.getActive()
            ?.takeIf { it.alarmId == alarm.id }
            ?.stepsCompleted
            ?: 0
        lastCheckpointedSteps = resumedSteps

        walkingController.startMission(
            target = alarm.targetSteps,
            timeoutSec = alarm.stopInactivityTimeoutSec,
            resumeFromSteps = resumedSteps
        )

        walkingController.onAudioAction = { action ->
            when (action) {
                AudioAction.MUTE -> {
                    AlarmService.pauseService(context)
                    _uiState.value = _uiState.value.copy(isAlarmPaused = true)
                }
                AudioAction.RESUME -> {
                    AlarmService.resumeService(context)
                    _uiState.value = _uiState.value.copy(isAlarmPaused = false)
                }
                AudioAction.STOP -> {
                    AlarmService.stopService(context)
                    _uiState.value = _uiState.value.copy(isAlarmPaused = true)
                }
                AudioAction.PULSE_VIBRATE -> {
                    AlarmService.pulseVibrate(context)
                }
            }
        }

        walkingController.onProgressUpdated = { model ->
            _uiState.value = _uiState.value.copy(walkingUiModel = model)
            checkpointProgress(model.currentSteps)
        }

        walkingController.onStateChanged = { state ->
            if (state == WalkingState.COMPLETED) {
                completeChallenge(isSkipped = false)
            }
        }

        walkingSensorManager.initAndStartListening()

        inactivityTickerJob?.cancel()
        inactivityTickerJob = viewModelScope.launch {
            var sinceHeartbeat = 0L
            while (isActive) {
                delay(TICK_INTERVAL_MS)
                walkingController.checkInactivityTimeout()

                // Tells the service this screen is still alive. If these stop arriving while the
                // alarm is muted for walking, the service assumes we were killed and resumes it.
                sinceHeartbeat += TICK_INTERVAL_MS
                if (sinceHeartbeat >= HEARTBEAT_INTERVAL_MS) {
                    sinceHeartbeat = 0L
                    AlarmService.sendHeartbeat(context)
                }
            }
        }
    }

    /**
     * Whether this alarm is guarding against being escaped. Defaults to true until the alarm loads,
     * because briefly over-guarding is a far smaller failure than briefly leaving a gap.
     */
    fun isStrictModeActive(): Boolean = _uiState.value.alarmItem?.isStrictMode ?: true

    /** Called when the user leaves the alarm screen without finishing the mission. */
    fun onUserTriedToLeave() {
        if (!isStrictModeActive()) return
        if (_uiState.value.stage == RingStage.SUCCESS_SUMMARY) return
        AlarmService.reassertForeground(context)
    }

    /**
     * Persists mission progress so it survives the device being powered off. Written every
     * [CHECKPOINT_STEP_INTERVAL] steps rather than on every step — this is a synchronous disk write
     * and step callbacks can arrive in bursts.
     */
    private fun checkpointProgress(currentSteps: Int) {
        if (currentSteps - lastCheckpointedSteps < CHECKPOINT_STEP_INTERVAL) return
        lastCheckpointedSteps = currentSteps
        viewModelScope.launch(Dispatchers.IO) {
            ringStateStore.updateProgress(currentSteps)
        }
    }

    private fun setupExerciseMission(steps: List<RingExerciseStep>) {
        landmarkProcessor = PoseLandmarkProcessor(context).apply {
            onLandmarksDetected = { landmarks, timestampMs ->
                handlePoseLandmarks(landmarks, timestampMs)
            }
        }
        initStateMachineForCurrentStep(steps.firstOrNull())
    }

    private fun buildSteps(alarm: AlarmItem): List<RingExerciseStep> {
        return when (alarm.exerciseType) {
            ExerciseType.PUSHUPS_ONLY -> listOf(RingExerciseStep(ExerciseType.PUSHUPS_ONLY, alarm.pushupTarget))
            ExerciseType.SQUATS_ONLY -> listOf(RingExerciseStep(ExerciseType.SQUATS_ONLY, alarm.squatTarget))
            ExerciseType.PUSHUPS_AND_SQUATS -> listOf(
                RingExerciseStep(ExerciseType.PUSHUPS_ONLY, alarm.pushupTarget),
                RingExerciseStep(ExerciseType.SQUATS_ONLY, alarm.squatTarget)
            )
        }
    }

    private fun initStateMachineForCurrentStep(step: RingExerciseStep?) {
        if (step == null) return
        if (step.type == ExerciseType.PUSHUPS_ONLY) {
            pushUpStateMachine = PushUpStateMachine(targetReps = step.targetReps)
            squatStateMachine = null
        } else {
            squatStateMachine = SquatStateMachine(targetReps = step.targetReps)
            pushUpStateMachine = null
        }
    }

    fun startChallenge() {
        startTimeMs = System.currentTimeMillis()
        if (_uiState.value.missionType == MissionType.WALKING) {
            _uiState.value = _uiState.value.copy(stage = RingStage.WALKING_ACTIVE)
        } else {
            _uiState.value = _uiState.value.copy(stage = RingStage.EXERCISE_CAMERA)
        }
    }

    // Walking Mission Developer Actions
    fun addTestStep() {
        walkingController.addTestStep()
    }

    fun simulateWalking() {
        walkingController.simulateWalking()
    }

    fun simulateStopping() {
        walkingController.simulateStopping()
    }

    fun toggleCameraLens() {
        _uiState.value = _uiState.value.copy(isFrontCamera = !_uiState.value.isFrontCamera)
    }

    fun processCameraFrame(bitmap: Bitmap, timestampMs: Long) {
        if (_uiState.value.stage == RingStage.EXERCISE_CAMERA) {
            landmarkProcessor?.processBitmap(bitmap, timestampMs)
        }
    }

    private fun handlePoseLandmarks(landmarks: Map<Int, Landmark>, timestampMs: Long) {
        val state = _uiState.value
        if (state.stage != RingStage.EXERCISE_CAMERA) return

        val currentStep = state.exerciseSteps.getOrNull(state.currentStepIndex) ?: return

        if (currentStep.type == ExerciseType.PUSHUPS_ONLY) {
            val result = pushUpStateMachine?.processFrame(landmarks, timestampMs) ?: return
            val totalPushups = result.repCount

            _uiState.value = _uiState.value.copy(
                landmarks = landmarks,
                pushupsDone = totalPushups,
                feedbackMessage = result.feedback,
                currentAngle = result.currentElbowAngle,
                leftAngle = result.leftElbowAngle,
                rightAngle = result.rightElbowAngle,
                confidence = result.confidence,
                activeSideText = result.activeSideText,
                stateText = result.state.name,
                isPoseDetected = result.isBodyVisible
            )

            if (totalPushups >= currentStep.targetReps) {
                advanceStepOrFinish()
            }
        } else {
            val result = squatStateMachine?.processFrame(landmarks, timestampMs) ?: return
            val totalSquats = result.repCount

            _uiState.value = _uiState.value.copy(
                landmarks = landmarks,
                squatsDone = totalSquats,
                feedbackMessage = result.feedback,
                currentAngle = result.currentKneeAngle,
                leftAngle = result.leftKneeAngle,
                rightAngle = result.rightKneeAngle,
                confidence = result.confidence,
                activeSideText = result.activeSideText,
                stateText = result.state.name,
                isPoseDetected = result.isBodyVisible
            )

            if (totalSquats >= currentStep.targetReps) {
                advanceStepOrFinish()
            }
        }
    }

    private fun advanceStepOrFinish() {
        val nextIndex = _uiState.value.currentStepIndex + 1
        if (nextIndex < _uiState.value.exerciseSteps.size) {
            _uiState.value = _uiState.value.copy(
                currentStepIndex = nextIndex,
                feedbackMessage = "Great job! Get ready for next exercise."
            )
            initStateMachineForCurrentStep(_uiState.value.exerciseSteps[nextIndex])
        } else {
            completeChallenge(isSkipped = false)
        }
    }

    fun togglePauseAlarm() {
        val currentPause = _uiState.value.isAlarmPaused
        if (currentPause) {
            AlarmService.resumeService(context)
            _uiState.value = _uiState.value.copy(isAlarmPaused = false)
        } else {
            AlarmService.pauseService(context)
            _uiState.value = _uiState.value.copy(isAlarmPaused = true)
        }
    }

    fun stopTestAlarm(onDismiss: () -> Unit) {
        walkingSensorManager.stopListening()
        inactivityTickerJob?.cancel()
        AlarmService.stopService(context)
        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifManager.cancel(AlarmService.NOTIFICATION_ID)
        onDismiss()
    }

    fun addTestRep() {
        val state = _uiState.value
        val currentStep = state.exerciseSteps.getOrNull(state.currentStepIndex) ?: return

        if (currentStep.type == ExerciseType.PUSHUPS_ONLY) {
            pushUpStateMachine?.incrementManualRep()
            val total = pushUpStateMachine?.repCount ?: (state.pushupsDone + 1)
            _uiState.value = _uiState.value.copy(pushupsDone = total)
            if (total >= currentStep.targetReps) {
                advanceStepOrFinish()
            }
        } else {
            squatStateMachine?.incrementManualRep()
            val total = squatStateMachine?.repCount ?: (state.squatsDone + 1)
            _uiState.value = _uiState.value.copy(squatsDone = total)
            if (total >= currentStep.targetReps) {
                advanceStepOrFinish()
            }
        }
    }

    fun executeEmergencyEscape() {
        completeChallenge(isSkipped = true)
    }

    private fun completeChallenge(isSkipped: Boolean) {
        walkingSensorManager.stopListening()
        inactivityTickerJob?.cancel()

        val durationSec = (System.currentTimeMillis() - startTimeMs) / 1000
        val alarm = _uiState.value.alarmItem

        _uiState.value = _uiState.value.copy(
            stage = RingStage.SUCCESS_SUMMARY,
            durationSeconds = durationSec
        )

        AlarmService.stopService(context)

        viewModelScope.launch {
            historyRepository.recordCompletion(
                AlarmHistoryItem(
                    alarmId = alarm?.id ?: -1L,
                    alarmTitle = alarm?.label ?: "Morning Alarm",
                    scheduledTimeMs = System.currentTimeMillis(),
                    stepsCompleted = _uiState.value.walkingUiModel.currentSteps,
                    pushupsCompleted = _uiState.value.pushupsDone,
                    squatsCompleted = _uiState.value.squatsDone,
                    durationSeconds = durationSec,
                    isSkipped = isSkipped
                )
            )
        }
    }

    override fun onCleared() {
        walkingSensorManager.stopListening()
        inactivityTickerJob?.cancel()
        landmarkProcessor?.close()
        super.onCleared()
    }

    companion object {
        /** Steps between progress checkpoints written to disk. */
        private const val CHECKPOINT_STEP_INTERVAL = 5

        private const val TICK_INTERVAL_MS = 400L
        private const val HEARTBEAT_INTERVAL_MS = 2000L
    }

    class Factory(
        private val context: Context,
        private val alarmId: Long,
        private val alarmRepository: AlarmRepository,
        private val historyRepository: HistoryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AlarmRingingViewModel(context, alarmId, alarmRepository, historyRepository) as T
        }
    }
}
