package com.example.alarm.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.alarm.AlarmScheduler
import com.example.data.database.AppDatabase
import com.example.data.preferences.RingingStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isBoot = action == Intent.ACTION_BOOT_COMPLETED || action == ACTION_LOCKED_BOOT_COMPLETED
        if (action !in HANDLED_ACTIONS) return

        // An alarm was ringing when the phone was switched off: ring again.
        if (isBoot) scheduleReRingIfNeeded(context)

        // Room lives in credential-protected storage; wait for BOOT_COMPLETED (after unlock).
        if (action == ACTION_LOCKED_BOOT_COMPLETED) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getInstance(context)
                val scheduler = AlarmScheduler(context)
                for (alarm in db.alarmDao().getEnabledAlarmsSync()) {
                    val nextTriggerMs = scheduler.scheduleAlarm(alarm)
                    db.alarmDao().updateAlarm(alarm.copy(nextTriggerTimeMs = nextTriggerMs))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    /**
     * Re-ring via an exact alarm a few seconds out rather than starting the service here:
     * Android 15+ forbids starting a media-playback foreground service from BOOT_COMPLETED,
     * but allows it from an exact alarm.
     */
    private fun scheduleReRingIfNeeded(context: Context) {
        val store = RingingStateStore(context)
        val (alarmId, title) = store.pendingReRing() ?: return
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmScheduler.EXTRA_ALARM_TITLE, title)
            putExtra(AlarmReceiver.EXTRA_IS_RERING, true)
        }
        val pi = PendingIntent.getBroadcast(
            context, RERING_REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = System.currentTimeMillis() + 3_000L
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, pi), pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    companion object {
        private const val ACTION_LOCKED_BOOT_COMPLETED = "android.intent.action.LOCKED_BOOT_COMPLETED"
        private const val RERING_REQUEST_CODE = 999_001
        private val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
    }
}
