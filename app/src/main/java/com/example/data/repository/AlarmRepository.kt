package com.example.data.repository

import com.example.data.database.AlarmDao
import com.example.data.model.AlarmItem
import kotlinx.coroutines.flow.Flow

class AlarmRepository(private val alarmDao: AlarmDao) {
    val allAlarms: Flow<List<AlarmItem>> = alarmDao.getAllAlarms()

    suspend fun getEnabledAlarmsSync(): List<AlarmItem> = alarmDao.getEnabledAlarmsSync()

    suspend fun getAlarmById(id: Long): AlarmItem? = alarmDao.getAlarmById(id)

    fun getAlarmByIdFlow(id: Long): Flow<AlarmItem?> = alarmDao.getAlarmByIdFlow(id)

    suspend fun saveAlarm(alarm: AlarmItem): Long {
        return if (alarm.id == 0L) {
            alarmDao.insertAlarm(alarm)
        } else {
            alarmDao.updateAlarm(alarm)
            alarm.id
        }
    }

    suspend fun deleteAlarm(alarm: AlarmItem) {
        alarmDao.deleteAlarm(alarm)
    }

    suspend fun deleteAlarmById(id: Long) {
        alarmDao.deleteAlarmById(id)
    }
}
