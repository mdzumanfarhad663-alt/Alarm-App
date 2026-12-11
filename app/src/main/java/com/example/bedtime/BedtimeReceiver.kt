package com.example.bedtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BedtimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Both just make sure the always-on guard is running; it decides from the clock.
        if (intent.action == ACTION_START || intent.action == ACTION_END) {
            BedtimeLockService.start(context)
        }
        BedtimeScheduler.scheduleBoundaries(context)
    }

    companion object {
        const val ACTION_START = "com.example.bedtime.START"
        const val ACTION_END = "com.example.bedtime.END"
    }
}
