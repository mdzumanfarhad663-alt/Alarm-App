package com.example.data.preferences

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Small on-device diary of alarm events (last [MAX_ENTRIES]), so we can tell whether an alarm
 * never fired (phone killed the app) or fired but was not heard. Device-protected storage so it
 * also works before the phone is unlocked after a reboot.
 */
class AlarmEventLog(context: Context) {
    private val prefs = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
        context.createDeviceProtectedStorageContext() else context)
        .getSharedPreferences("reprise_alarm_log", Context.MODE_PRIVATE)

    @Synchronized
    fun add(message: String, nowMs: Long = System.currentTimeMillis()) {
        val line = "${format(nowMs)}  $message"
        val updated = (listOf(line) + entries()).take(MAX_ENTRIES)
        prefs.edit().putString(KEY, updated.joinToString(SEP)).apply()
    }

    /** Newest first. */
    fun entries(): List<String> =
        prefs.getString(KEY, null)?.split(SEP)?.filter { it.isNotBlank() } ?: emptyList()

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    companion object {
        const val MAX_ENTRIES = 50
        private const val KEY = "entries"
        private const val SEP = "\n"

        fun format(ms: Long): String =
            SimpleDateFormat("EEE dd MMM HH:mm:ss", Locale.getDefault()).format(Date(ms))
    }
}
