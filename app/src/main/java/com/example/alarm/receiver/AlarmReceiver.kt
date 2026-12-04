package com.example.alarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import com.example.AlarmActivity
import com.example.alarm.AlarmScheduler
import com.example.alarm.service.AlarmService
import com.example.data.database.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
        val alarmTitle = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "RepRise Alarm"
        val isReRing = intent.getBooleanExtra(EXTRA_IS_RERING, false)
        val firedAtMs = System.currentTimeMillis()

        // Ring first: never let DB work delay or block the alarm.
        startRinging(context, alarmId, alarmTitle)

        if (isReRing || alarmId < 0 || !isUserUnlocked(context)) return

        // Arm the next occurrence right away, so a recurring alarm always has exactly one
        // pending trigger even if the alarm is never dismissed or the app is killed.
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.getInstance(context).alarmDao()
                val alarm = dao.getAlarmById(alarmId) ?: return@launch
                if (!alarm.isEnabled) return@launch
                val scheduler = AlarmScheduler(context)
                if (alarm.repeatDays.isNotEmpty()) {
                    val next = AlarmScheduler.calculateNextAfterFire(alarm, firedAtMs)
                    scheduler.scheduleAt(alarm, next)
                    dao.updateAlarm(alarm.copy(nextTriggerTimeMs = next))
                } else {
                    // One-time alarm: it has fired, so it must not re-arm (e.g. after reboot).
                    dao.updateAlarm(alarm.copy(isEnabled = false, nextTriggerTimeMs = 0L))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_IS_RERING = "extra_is_rering"

        fun startRinging(context: Context, alarmId: Long, alarmTitle: String) {
            val serviceIntent = Intent(context, AlarmService::class.java).apply {
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmScheduler.EXTRA_ALARM_TITLE, alarmTitle)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }

            // The ringing screen reads the database, which is only available once unlocked;
            // before that, the service's full-screen notification is shown instead.
            if (!isUserUnlocked(context)) return
            val activityIntent = Intent(context, AlarmActivity::class.java).apply {
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            }
            try {
                context.startActivity(activityIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        fun isUserUnlocked(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.N ||
                (context.getSystemService(Context.USER_SERVICE) as UserManager).isUserUnlocked
    }
}
