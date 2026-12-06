package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.example.alarm.AlarmHealthCheck
import com.example.alarm.AlarmWatchdogWorker
import com.example.alarm.receiver.AlarmReceiver
import com.example.bedtime.BedtimeScheduler
import com.example.data.database.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.example.data.repository.AlarmRepository
import com.example.data.repository.HistoryRepository

class RepRiseApp : Application() {
    val database by lazy { AppDatabase.getInstance(this) }
    val alarmRepository by lazy { AlarmRepository(database.alarmDao()) }
    val historyRepository by lazy { HistoryRepository(database.historyDao()) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // Room and WorkManager live in credential storage: only touch them once unlocked
        // (the app can start before unlock for a direct-boot alarm).
        if (AlarmReceiver.isUserUnlocked(this)) {
            AlarmWatchdogWorker.enqueue(this)
            runHealthCheck("app start")
        }
    }

    /** Re-arms alarms and bedtime lock in the background; safe to call often. */
    fun runHealthCheck(reason: String) {
        appScope.launch {
            try {
                AlarmHealthCheck.ensureAllScheduled(this@RepRiseApp, reason)
                BedtimeScheduler.ensure(this@RepRiseApp)
                com.example.protection.ProtectionAlert.checkAndNotify(this@RepRiseApp)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ALARM_CHANNEL_ID,
                "RepRise Alarm Channel",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Loud alarm notifications for RepRise exercise challenge"
                enableVibration(true)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val ALARM_CHANNEL_ID = "reprise_alarm_channel"
    }
}
