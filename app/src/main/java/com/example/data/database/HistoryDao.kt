package com.example.data.database

import androidx.room.*
import com.example.data.model.AlarmHistoryItem
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM alarm_history ORDER BY completionTimeMs DESC")
    fun getAllHistory(): Flow<List<AlarmHistoryItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(historyItem: AlarmHistoryItem): Long

    // Totals count only missions the user actually finished: skipped (emergency escape) and
    // interrupted (phone powered off mid-mission) rows are both excluded.
    @Query("SELECT SUM(stepsCompleted) FROM alarm_history WHERE isSkipped = 0 AND wasInterrupted = 0")
    fun getTotalSteps(): Flow<Int?>

    @Query("SELECT SUM(pushupsCompleted) FROM alarm_history WHERE isSkipped = 0 AND wasInterrupted = 0")
    fun getTotalPushups(): Flow<Int?>

    @Query("SELECT SUM(squatsCompleted) FROM alarm_history WHERE isSkipped = 0 AND wasInterrupted = 0")
    fun getTotalSquats(): Flow<Int?>

    @Query("SELECT AVG(durationSeconds) FROM alarm_history WHERE isSkipped = 0 AND wasInterrupted = 0")
    fun getAverageDurationSeconds(): Flow<Float?>
}
