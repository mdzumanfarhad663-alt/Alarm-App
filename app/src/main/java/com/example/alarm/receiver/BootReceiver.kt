package com.example.alarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import com.example.alarm.AlarmScheduler
import com.example.alarm.service.AlarmService
import com.example.data.database.AppDatabase
import com.example.data.model.AlarmHistoryItem
import com.example.data.preferences.RingStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED_ACTIONS) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Deliberately first: an alarm the user tried to escape by powering off matters
                // more than rescheduling future ones, and this path works before unlock.
                resumeInterruptedAlarm(context)

                if (isUserUnlocked(context)) {
                    rescheduleFutureAlarms(context)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    /**
     * If an alarm was still ringing when the device went down, start it back up. This is what makes
     * powering the phone off pointless rather than a way out of the mission.
     */
    private suspend fun resumeInterruptedAlarm(context: Context) {
        val ringStateStore = RingStateStore(context)
        val active = ringStateStore.getActive() ?: return

        if (ringStateStore.isStale(active)) {
            // Phone was off long enough that ringing now would be surprising rather than useful.
            // Leave a locked device alone; the post-unlock BOOT_COMPLETED will clean it up, and by
            // then the database is reachable so the interruption can be recorded.
            if (isUserUnlocked(context)) {
                recordInterruption(context, active)
                ringStateStore.clear()
            }
            return
        }

        AlarmService.resumeAfterBoot(context, active.alarmId, active.label)
    }

    /** Leaves a visible trace that this alarm was abandoned rather than completed. */
    private suspend fun recordInterruption(context: Context, active: RingStateStore.ActiveRing) {
        try {
            AppDatabase.getInstance(context).historyDao().insertHistory(
                AlarmHistoryItem(
                    alarmId = active.alarmId,
                    alarmTitle = active.label,
                    scheduledTimeMs = active.scheduledTimeMs,
                    stepsCompleted = active.stepsCompleted,
                    squatsCompleted = 0,
                    durationSeconds = 0L,
                    wasInterrupted = true
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun rescheduleFutureAlarms(context: Context) {
        val db = AppDatabase.getInstance(context)
        val enabledAlarms = db.alarmDao().getEnabledAlarmsSync()
        val scheduler = AlarmScheduler(context)

        for (alarm in enabledAlarms) {
            val nextTriggerMs = scheduler.scheduleAlarm(alarm)
            db.alarmDao().updateAlarm(alarm.copy(nextTriggerTimeMs = nextTriggerMs))
        }
    }

    /**
     * Room lives in credential-encrypted storage, so it is unreadable between LOCKED_BOOT_COMPLETED
     * and the user unlocking. Any database work has to wait for this to be true.
     */
    private fun isUserUnlocked(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        return userManager?.isUserUnlocked ?: true
    }

    companion object {
        private val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            // Non-standard fast-boot broadcasts used by some OEM skins.
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON"
        )
    }
}
