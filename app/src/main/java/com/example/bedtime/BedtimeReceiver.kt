package com.example.bedtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BedtimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_START -> BedtimeLockService.start(context)
            ACTION_END -> BedtimeLockService.stop(context)
        }
        BedtimeScheduler.scheduleBoundaries(context)
    }

    companion object {
        const val ACTION_START = "com.example.bedtime.START"
        const val ACTION_END = "com.example.bedtime.END"
    }
}
