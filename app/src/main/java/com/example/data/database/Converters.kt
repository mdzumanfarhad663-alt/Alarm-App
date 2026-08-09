package com.example.data.database

import androidx.room.TypeConverter
import com.example.data.model.ExerciseType

class Converters {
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
