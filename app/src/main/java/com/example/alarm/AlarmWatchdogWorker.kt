package com.example.alarm

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.bedtime.BedtimeScheduler
import java.util.concurrent.TimeUnit

/** Periodic safety net: re-arms alarms and the bedtime lock in case the phone removed them. */
class AlarmWatchdogWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AlarmHealthCheck.ensureAllScheduled(applicationContext, "watchdog")
        BedtimeScheduler.ensure(applicationContext)
        com.example.protection.ProtectionAlert.checkAndNotify(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "alarm_watchdog"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<AlarmWatchdogWorker>(3, TimeUnit.HOURS).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
