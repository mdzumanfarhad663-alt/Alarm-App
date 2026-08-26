package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarm_history")
data class AlarmHistoryItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val alarmId: Long,
    val alarmTitle: String,
    val scheduledTimeMs: Long,
    val completionTimeMs: Long = System.currentTimeMillis(),
    val stepsCompleted: Int = 0,
    val pushupsCompleted: Int = 0,
    val squatsCompleted: Int,
    val durationSeconds: Long,
    val isSkipped: Boolean = false, // True if emergency escape was used
    // True if the alarm was abandoned rather than finished — e.g. the phone was powered off
    // mid-mission and left off long enough that resuming it would no longer make sense.
    val wasInterrupted: Boolean = false
)
