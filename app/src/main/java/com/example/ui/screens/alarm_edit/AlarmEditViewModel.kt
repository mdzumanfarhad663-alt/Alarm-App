package com.example.ui.screens.alarm_edit

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.alarm.AlarmScheduler
import com.example.data.model.AlarmItem
import com.example.data.model.ExerciseType
import com.example.data.model.MissionType
import com.example.data.repository.AlarmRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AlarmEditUiState(
    val alarmId: Long = 0L,
    val hour: Int = 7,
    val minute: Int = 0,
    val label: String = "Morning Alarm",
    val repeatDays: List<Int> = listOf(1, 2, 3, 4, 5),
    val missionType: MissionType = MissionType.WALKING,
    val targetSteps: Int = 100,
    val stopInactivityTimeoutSec: Int = 4,
    val exerciseType: ExerciseType = ExerciseType.PUSHUPS_AND_SQUATS,
    val pushupTarget: Int = 20,
    val squatTarget: Int = 20,
    val isStrictMode: Boolean = true,
    val allowSnooze: Boolean = false,
    val snoozeCountMax: Int = 1,
    val isVibrate: Boolean = true,
    val soundUri: String = "default",
    val isSaved: Boolean = false
)

class AlarmEditViewModel(
    private val alarmId: Long,
    private val alarmRepository: AlarmRepository,
    private val alarmScheduler: AlarmScheduler
) : ViewModel() {

    private val _uiState = MutableStateFlow(AlarmEditUiState(alarmId = alarmId))
    val uiState: StateFlow<AlarmEditUiState> = _uiState.asStateFlow()

    init {
        if (alarmId != 0L) {
            viewModelScope.launch {
                val alarm = alarmRepository.getAlarmById(alarmId)
                alarm?.let {
                    _uiState.value = AlarmEditUiState(
                        alarmId = it.id,
                        hour = it.hour,
                        minute = it.minute,
                        label = it.label,
                        repeatDays = it.repeatDays,
                        missionType = it.missionType,
                        targetSteps = it.targetSteps,
                        stopInactivityTimeoutSec = it.stopInactivityTimeoutSec,
                        exerciseType = it.exerciseType,
                        pushupTarget = it.pushupTarget,
                        squatTarget = it.squatTarget,
                        isStrictMode = it.isStrictMode,
                        allowSnooze = it.allowSnooze,
                        snoozeCountMax = it.snoozeCountMax,
                        isVibrate = it.isVibrate,
                        soundUri = it.soundUri
                    )
                }
            }
        }
    }

    fun updateTime(hour: Int, minute: Int) {
        _uiState.value = _uiState.value.copy(hour = hour, minute = minute)
    }

    fun updateLabel(label: String) {
        _uiState.value = _uiState.value.copy(label = label)
    }

    fun toggleRepeatDay(day: Int) {
        val currentDays = _uiState.value.repeatDays.toMutableList()
        if (currentDays.contains(day)) {
            currentDays.remove(day)
        } else {
            currentDays.add(day)
        }
        _uiState.value = _uiState.value.copy(repeatDays = currentDays.sorted())
    }

    fun updateMissionType(type: MissionType) {
        _uiState.value = _uiState.value.copy(missionType = type)
    }

    fun updateTargetSteps(steps: Int) {
        _uiState.value = _uiState.value.copy(targetSteps = steps.coerceIn(10, 5000))
    }

    fun updateStopInactivityTimeoutSec(sec: Int) {
        _uiState.value = _uiState.value.copy(stopInactivityTimeoutSec = sec.coerceIn(2, 10))
    }

    fun updateExerciseType(type: ExerciseType) {
        _uiState.value = _uiState.value.copy(exerciseType = type)
    }

    fun updatePushupTarget(target: Int) {
        _uiState.value = _uiState.value.copy(pushupTarget = target.coerceIn(5, 50))
    }

    fun updateSquatTarget(target: Int) {
        _uiState.value = _uiState.value.copy(squatTarget = target.coerceIn(5, 50))
    }

    fun updateStrictMode(isStrict: Boolean) {
        _uiState.value = _uiState.value.copy(isStrictMode = isStrict)
    }

    fun updateAllowSnooze(allow: Boolean) {
        _uiState.value = _uiState.value.copy(allowSnooze = allow)
    }

    fun updateSoundUri(uri: String) {
        _uiState.value = _uiState.value.copy(soundUri = uri)
    }

    fun saveAlarm() {
        viewModelScope.launch {
            val state = _uiState.value
            val alarmItem = AlarmItem(
                id = state.alarmId,
                hour = state.hour,
                minute = state.minute,
                isEnabled = true,
                repeatDays = state.repeatDays,
                label = state.label,
                missionType = state.missionType,
                targetSteps = state.targetSteps,
                stopInactivityTimeoutSec = state.stopInactivityTimeoutSec,
                exerciseType = state.exerciseType,
                pushupTarget = state.pushupTarget,
                squatTarget = state.squatTarget,
                isStrictMode = state.isStrictMode,
                allowSnooze = state.allowSnooze,
                snoozeCountMax = state.snoozeCountMax,
                isVibrate = state.isVibrate,
                soundUri = state.soundUri
            )

            val savedId = alarmRepository.saveAlarm(alarmItem)
            val nextMs = alarmScheduler.scheduleAlarm(alarmItem.copy(id = savedId))
            alarmRepository.saveAlarm(alarmItem.copy(id = savedId, nextTriggerTimeMs = nextMs))

            _uiState.value = _uiState.value.copy(isSaved = true)
        }
    }

    class Factory(
        private val context: Context,
        private val alarmId: Long,
        private val alarmRepository: AlarmRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AlarmEditViewModel(alarmId, alarmRepository, AlarmScheduler(context)) as T
        }
    }
}
