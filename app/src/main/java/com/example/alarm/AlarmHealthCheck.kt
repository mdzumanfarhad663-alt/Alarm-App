package com.example.alarm

import android.content.Context
import com.example.alarm.receiver.AlarmReceiver
import com.example.data.database.AppDatabase
import com.example.data.model.AlarmItem
import com.example.data.preferences.AlarmEventLog

/**
 * Re-arms every enabled alarm. Xiaomi (MIUI/HyperOS) and other phones can force-stop the app to
 * save battery, which silently deletes all of its pending alarms. Running this from app start,
 * app open, boot, after each ring and from a periodic background job puts them back.
 *
 * Re-arming is idempotent: each alarm has one PendingIntent (request code = alarm id), so
 * scheduling again replaces the pending trigger instead of adding a duplicate.
 */
object AlarmHealthCheck {

    /** Grace period: an alarm whose stored trigger is older than this never fired. */
    const val MISSED_GRACE_MS = 2 * 60 * 1000L

    suspend fun ensureAllScheduled(context: Context, reason: String): Int {
        if (!AlarmReceiver.isUserUnlocked(context)) return 0
        val dao = AppDatabase.getInstance(context).alarmDao()
        val log = AlarmEventLog(context)
        val scheduler = AlarmScheduler(context)
        val now = System.currentTimeMillis()
        val alarms = dao.getEnabledAlarmsSync()
        for (alarm in alarms) {
            if (isMissed(alarm, now)) {
                log.add("MISSED alarm #${alarm.id} due ${AlarmEventLog.format(alarm.nextTriggerTimeMs)} " +
                    "(app was stopped by the phone; check Autostart / battery settings)")
            }
            val next = scheduler.scheduleAlarm(alarm)
            if (next != alarm.nextTriggerTimeMs) {
                dao.updateAlarm(alarm.copy(nextTriggerTimeMs = next))
            }
        }
        log.add("Re-armed ${alarms.size} alarm(s) [$reason]")
        return alarms.size
    }

    /** A stored trigger time well in the past means that occurrence never fired. */
    fun isMissed(alarm: AlarmItem, nowMs: Long): Boolean =
        alarm.isEnabled && alarm.nextTriggerTimeMs > 0 && nowMs - alarm.nextTriggerTimeMs > MISSED_GRACE_MS
}
