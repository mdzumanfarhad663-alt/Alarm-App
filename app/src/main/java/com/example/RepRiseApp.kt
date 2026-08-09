package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.example.data.database.AppDatabase
import com.example.data.repository.AlarmRepository
import com.example.data.repository.HistoryRepository

class RepRiseApp : Application() {
    val database by lazy { AppDatabase.getInstance(this) }
    val alarmRepository by lazy { AlarmRepository(database.alarmDao()) }
    val historyRepository by lazy { HistoryRepository(database.historyDao()) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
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
