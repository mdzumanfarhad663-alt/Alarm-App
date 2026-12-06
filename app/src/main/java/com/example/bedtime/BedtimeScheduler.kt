package com.example.bedtime

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.TimeZone

/**
 * Arms exact alarms for the bedtime start and end, and starts the lock if we are inside the
 * window right now. Starting via an exact alarm (not directly) is what lets the foreground
 * service start from the background on Android 12+.
 */
object BedtimeScheduler {
    private const val RC_START = 7001
    private const val RC_END = 7002
    private const val RC_START_NOW = 7003

    fun ensure(context: Context) {
        val config = BedtimeSettings(context).config
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pi(context, BedtimeReceiver.ACTION_START, RC_START))
        am.cancel(pi(context, BedtimeReceiver.ACTION_END, RC_END))

        if (!config.enabled) {
            BedtimeLockService.stop(context)
            return
        }
        scheduleBoundaries(context)

        val now = System.currentTimeMillis()
        if (BedtimePolicy.activeWindowStartMs(now, TimeZone.getDefault(), config) != null &&
            !BedtimeLockService.isRunning
        ) {
            setExact(am, now + 1_500L, pi(context, BedtimeReceiver.ACTION_START, RC_START_NOW))
        }
    }

    /** Next start and end triggers only. */
    fun scheduleBoundaries(context: Context) {
        val config = BedtimeSettings(context).config
        if (!config.enabled) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault()
        setExact(am, BedtimePolicy.nextOccurrenceMs(now, tz, config.startMinute),
            pi(context, BedtimeReceiver.ACTION_START, RC_START))
        setExact(am, BedtimePolicy.nextOccurrenceMs(now, tz, config.endMinute),
            pi(context, BedtimeReceiver.ACTION_END, RC_END))
    }

    private fun pi(context: Context, action: String, rc: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, rc,
            Intent(context, BedtimeReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun setExact(am: AlarmManager, atMs: Long, pi: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, atMs, pi)
            }
        } catch (e: SecurityException) {
            am.set(AlarmManager.RTC_WAKEUP, atMs, pi)
        }
    }
}
