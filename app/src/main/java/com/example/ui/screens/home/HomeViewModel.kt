package com.example.ui.screens.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.alarm.AlarmScheduler
import com.example.data.model.AlarmHistoryItem
import com.example.data.model.AlarmItem
import com.example.data.repository.AlarmRepository
import com.example.data.repository.HistoryRepository
import com.example.data.preferences.AppSettings
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class HomeUiState(
    val alarms: List<AlarmItem> = emptyList(),
    val nextAlarm: AlarmItem? = null,
    val timeRemainingText: String = "",
    val totalPushups: Int = 0,
    val totalSquats: Int = 0,
    val currentStreak: Int = 0,
    val history: List<AlarmHistoryItem> = emptyList(),
    val isTestingMode: Boolean = true,
    val showDebugOverlay: Boolean = true
)

class HomeViewModel(
    private val context: Context,
    private val alarmRepository: AlarmRepository,
    private val historyRepository: HistoryRepository,
    private val alarmScheduler: AlarmScheduler
) : ViewModel() {

    private val appSettings = AppSettings(context)
    private val _settingsState = MutableStateFlow(
        Pair(appSettings.isTestingModeEnabled, appSettings.showDebugOverlay)
    )

    val uiState: StateFlow<HomeUiState> = combine(
        alarmRepository.allAlarms,
        historyRepository.allHistory,
        historyRepository.totalPushups,
        historyRepository.totalSquats,
        _settingsState
    ) { alarms, history, totalP, totalS, settings ->
        val enabledAlarms = alarms.filter { it.isEnabled }
        val nextAlarm = enabledAlarms.minByOrNull {
            val trigger = AlarmScheduler.calculateNextTriggerTimeMs(it.hour, it.minute, it.repeatDays)
            if (trigger <= System.currentTimeMillis()) Long.MAX_VALUE else trigger
        }

        val timeRemaining = nextAlarm?.let {
            val nextMs = AlarmScheduler.calculateNextTriggerTimeMs(it.hour, it.minute, it.repeatDays)
            val diffMs = nextMs - System.currentTimeMillis()
            if (diffMs > 0) {
                val hours = diffMs / (1000 * 60 * 60)
                val minutes = (diffMs / (1000 * 60)) % 60
                "in ${hours}h ${minutes}m"
            } else ""
        } ?: "No upcoming alarm"

        val streak = calculateStreak(history)

        HomeUiState(
            alarms = alarms,
            nextAlarm = nextAlarm,
            timeRemainingText = timeRemaining,
            totalPushups = totalP ?: 0,
            totalSquats = totalS ?: 0,
            currentStreak = streak,
            history = history,
            isTestingMode = settings.first,
            showDebugOverlay = settings.second
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )

    fun setTestingMode(enabled: Boolean) {
        appSettings.isTestingModeEnabled = enabled
        _settingsState.value = _settingsState.value.copy(first = enabled)
    }

    fun setShowDebugOverlay(enabled: Boolean) {
        appSettings.showDebugOverlay = enabled
        _settingsState.value = _settingsState.value.copy(second = enabled)
    }

    fun toggleAlarm(alarm: AlarmItem, isEnabled: Boolean) {
        viewModelScope.launch {
            val updated = alarm.copy(isEnabled = isEnabled)
            if (isEnabled) {
                val nextMs = alarmScheduler.scheduleAlarm(updated)
                alarmRepository.saveAlarm(updated.copy(nextTriggerTimeMs = nextMs))
            } else {
                alarmScheduler.cancelAlarm(alarm.id)
                alarmRepository.saveAlarm(updated.copy(nextTriggerTimeMs = 0L))
            }
        }
    }

    fun deleteAlarm(alarm: AlarmItem) {
        viewModelScope.launch {
            alarmScheduler.cancelAlarm(alarm.id)
            alarmRepository.deleteAlarm(alarm)
        }
    }

    private fun calculateStreak(history: List<AlarmHistoryItem>): Int {
        if (history.isEmpty()) return 0
        val successful = history.filter { !it.isSkipped }
        return successful.size
    }

    class Factory(
        private val context: Context,
        private val alarmRepository: AlarmRepository,
        private val historyRepository: HistoryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(context, alarmRepository, historyRepository, AlarmScheduler(context)) as T
        }
    }
}
