package com.example.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.AlarmActivity
import com.example.alarm.receiver.AlarmReceiver
import com.example.data.model.AlarmItem
import java.util.*

class AlarmScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleAlarm(alarm: AlarmItem): Long {
        if (!alarm.isEnabled) return 0L
        return scheduleAt(alarm, calculateNextTriggerTimeMs(alarm.hour, alarm.minute, alarm.repeatDays))
    }

    /** Arms the single pending occurrence for [alarm] (replaces any existing one for that id). */
    fun scheduleAt(alarm: AlarmItem, nextTriggerMs: Long): Long {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_ID, alarm.id)
            putExtra(EXTRA_ALARM_TITLE, alarm.label)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Show Alarm Intent for Alarm Clock indicator
        val showIntent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(EXTRA_ALARM_ID, alarm.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val showPendingIntent = PendingIntent.getActivity(
            context,
            (alarm.id + 10000).toInt(),
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alarmClockInfo = AlarmManager.AlarmClockInfo(nextTriggerMs, showPendingIntent)
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMs, pendingIntent)
            } else {
                alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
            }
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMs, pendingIntent)
        }

        return nextTriggerMs
    }

    fun cancelAlarm(alarmId: Long) {
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarmId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }

    companion object {
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_ALARM_TITLE = "extra_alarm_title"

        /**
         * Next trigger strictly after [nowMs], at [targetHour]:[targetMinute] local time in [tz].
         * repeatDays uses 1=Mon..7=Sun; empty = one-time alarm.
         */
        fun calculateNextTriggerTimeMs(
            targetHour: Int,
            targetMinute: Int,
            repeatDays: List<Int>,
            nowMs: Long = System.currentTimeMillis(),
            tz: TimeZone = TimeZone.getDefault()
        ): Long {
            val calendar = Calendar.getInstance(tz)
            calendar.timeInMillis = nowMs
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            // Check today and the next 7 days; set the wall-clock time each day so DST shifts
            // never move the alarm off its local time.
            for (offset in 0..7) {
                if (offset > 0) calendar.add(Calendar.DAY_OF_YEAR, 1)
                calendar.set(Calendar.HOUR_OF_DAY, targetHour)
                calendar.set(Calendar.MINUTE, targetMinute)
                val candidate = calendar.timeInMillis
                if (candidate <= nowMs) continue
                if (repeatDays.isEmpty() || repeatDays.contains(toRepeatDay(calendar.get(Calendar.DAY_OF_WEEK)))) {
                    return candidate
                }
            }
            return calendar.timeInMillis
        }

        /** Next occurrence after an alarm that fired at [firedAtMs]; never the same instant. */
        fun calculateNextAfterFire(
            alarm: AlarmItem,
            firedAtMs: Long,
            nowMs: Long = System.currentTimeMillis(),
            tz: TimeZone = TimeZone.getDefault()
        ): Long = calculateNextTriggerTimeMs(
            alarm.hour, alarm.minute, alarm.repeatDays,
            maxOf(nowMs, firedAtMs) + 1_000L, tz
        )

        /** "Daily", "Weekdays", "Weekends", "Once" or e.g. "Mon, Wed, Fri". */
        fun repeatLabel(repeatDays: List<Int>): String {
            val set = repeatDays.toSet()
            return when {
                set.isEmpty() -> "Once"
                set == (1..7).toSet() -> "Daily"
                set == (1..5).toSet() -> "Weekdays"
                set == setOf(6, 7) -> "Weekends"
                else -> set.sorted().joinToString(", ") {
                    listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[it - 1]
                }
            }
        }

        private fun toRepeatDay(calDay: Int): Int = when (calDay) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
    }
}
