package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class AlarmItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val hour: Int = 7,
    val minute: Int = 0,
    val isEnabled: Boolean = true,
    val repeatDays: List<Int> = listOf(1, 2, 3, 4, 5), // 1=Mon, 2=Tue, 3=Wed, 4=Thu, 5=Fri, 6=Sat, 7=Sun
    val label: String = "Morning Alarm",
    val missionType: MissionType = MissionType.WALKING,
    val targetSteps: Int = 100,
    val stopInactivityTimeoutSec: Int = 4,
    val exerciseType: ExerciseType = ExerciseType.PUSHUPS_AND_SQUATS,
    val pushupTarget: Int = 20,
    val squatTarget: Int = 20,
    val soundUri: String = "default",
    val isVibrate: Boolean = true,
    val isGradualVolume: Boolean = false,
    val isStrictMode: Boolean = true,
    val allowSnooze: Boolean = false,
    val snoozeCountMax: Int = 1,
    val nextTriggerTimeMs: Long = 0L
)
