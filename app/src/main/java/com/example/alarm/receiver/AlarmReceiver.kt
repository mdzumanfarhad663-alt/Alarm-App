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
import com.example.data.preferences.AlarmEventLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
        val alarmTitle = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "RepRise Alarm"
        val isReRing = intent.getBooleanExtra(EXTRA_IS_RERING, false)
        val firedAtMs = System.currentTimeMillis()
        val log = AlarmEventLog(context)

        if (isReRing || alarmId < 0 || !isUserUnlocked(context)) {
            log.add(if (isReRing) "Re-ring after phone restart (alarm #$alarmId)" else "FIRED alarm #$alarmId")
            startRinging(context, alarmId, alarmTitle, firedAtMs)
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.getInstance(context).alarmDao()
                val alarm = dao.getAlarmById(alarmId)
                if (alarm == null || !alarm.isEnabled) {
                    // Stale trigger for a deleted/disabled alarm: stay silent.
                    log.add("Ignored trigger for deleted/disabled alarm #$alarmId")
                    return@launch
                }
                log.add("FIRED alarm #$alarmId (${alarm.label})")
                startRinging(context, alarmId, alarm.label, firedAtMs)

                // Arm the next occurrence right away, so a recurring alarm always has exactly
                // one pending trigger even if it is never dismissed or the app is killed.
                if (alarm.repeatDays.isNotEmpty()) {
                    val next = AlarmScheduler.calculateNextAfterFire(alarm, firedAtMs)
                    AlarmScheduler(context).scheduleAt(alarm, next)
                    dao.updateAlarm(alarm.copy(nextTriggerTimeMs = next))
                    log.add("Next ring for #$alarmId set: ${AlarmEventLog.format(next)}")
                } else {
                    // One-time alarm: it has fired, so it must not re-arm (e.g. after reboot).
                    dao.updateAlarm(alarm.copy(isEnabled = false, nextTriggerTimeMs = 0L))
                }
            } catch (e: Exception) {
                e.printStackTrace()
                // Never stay silent because of a database problem.
                startRinging(context, alarmId, alarmTitle, firedAtMs)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_IS_RERING = "extra_is_rering"

        const val EXTRA_RING_TOKEN = "extra_ring_token"

        fun startRinging(
            context: Context,
            alarmId: Long,
            alarmTitle: String,
            ringToken: Long = System.currentTimeMillis()
        ) {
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
                putExtra(EXTRA_RING_TOKEN, ringToken)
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
