package com.example.data.repository

import com.example.data.database.HistoryDao
import com.example.data.model.AlarmHistoryItem
import kotlinx.coroutines.flow.Flow

class HistoryRepository(private val historyDao: HistoryDao) {
    val allHistory: Flow<List<AlarmHistoryItem>> = historyDao.getAllHistory()
    val totalSteps: Flow<Int?> = historyDao.getTotalSteps()
    val totalPushups: Flow<Int?> = historyDao.getTotalPushups()
    val totalSquats: Flow<Int?> = historyDao.getTotalSquats()
    val averageDurationSeconds: Flow<Float?> = historyDao.getAverageDurationSeconds()

    suspend fun recordCompletion(historyItem: AlarmHistoryItem): Long {
        return historyDao.insertHistory(historyItem)
    }
}
