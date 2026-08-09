package com.example.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.AlarmHistoryItem
import com.example.data.repository.HistoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HistoryUiState(
    val history: List<AlarmHistoryItem> = emptyList(),
    val totalPushups: Int = 0,
    val totalSquats: Int = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val averageDurationSeconds: Float = 0f
)

class HistoryViewModel(
    private val historyRepository: HistoryRepository
) : ViewModel() {

    val uiState: StateFlow<HistoryUiState> = combine(
        historyRepository.allHistory,
        historyRepository.totalPushups,
        historyRepository.totalSquats,
        historyRepository.averageDurationSeconds
    ) { historyList, totalP, totalS, avgDuration ->
        val currentStreak = calculateStreak(historyList)
        HistoryUiState(
            history = historyList,
            totalPushups = totalP ?: 0,
            totalSquats = totalS ?: 0,
            currentStreak = currentStreak,
            longestStreak = maxOf(currentStreak, historyList.size),
            averageDurationSeconds = avgDuration ?: 0f
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HistoryUiState()
    )

    private fun calculateStreak(history: List<AlarmHistoryItem>): Int {
        if (history.isEmpty()) return 0
        return history.filter { !it.isSkipped }.size
    }

    class Factory(
        private val historyRepository: HistoryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HistoryViewModel(historyRepository) as T
        }
    }
}
