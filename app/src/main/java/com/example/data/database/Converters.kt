package com.example.data.database

import androidx.room.TypeConverter
import com.example.data.model.ExerciseType
import com.example.data.model.MissionType

class Converters {
    @TypeConverter
    fun fromMissionType(type: MissionType?): String {
        return type?.name ?: MissionType.WALKING.name
    }

    @TypeConverter
    fun toMissionType(data: String?): MissionType {
        if (data.isNullOrEmpty()) return MissionType.WALKING
        return try {
            MissionType.valueOf(data)
        } catch (e: Exception) {
            MissionType.WALKING
        }
    }
    @TypeConverter
    fun fromRepeatDays(days: List<Int>?): String {
        return days?.joinToString(",") ?: ""
    }

    @TypeConverter
    fun toRepeatDays(data: String?): List<Int> {
        if (data.isNullOrEmpty()) return emptyList()
        return data.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    @TypeConverter
    fun fromExerciseType(type: ExerciseType?): String {
        return type?.name ?: ExerciseType.PUSHUPS_AND_SQUATS.name
    }

    @TypeConverter
    fun toExerciseType(data: String?): ExerciseType {
        if (data.isNullOrEmpty()) return ExerciseType.PUSHUPS_AND_SQUATS
        return try {
            ExerciseType.valueOf(data)
        } catch (e: Exception) {
            ExerciseType.PUSHUPS_AND_SQUATS
        }
    }
}
