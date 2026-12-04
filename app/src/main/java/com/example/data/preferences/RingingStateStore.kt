package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import android.os.Build

/**
 * Remembers an alarm that is ringing but not yet completed, so it can ring again after the
 * phone is switched off and back on. Stored in device-protected storage so it is readable
 * at LOCKED_BOOT_COMPLETED, before the user unlocks the phone.
 */
class RingingStateStore(context: Context) {
    private val prefs: SharedPreferences = storageContext(context)
        .getSharedPreferences("reprise_ringing_state", Context.MODE_PRIVATE)

    var reRingAfterPowerOff: Boolean
        get() = prefs.getBoolean(KEY_RERING_ENABLED, true)
        set(value) { prefs.edit().putBoolean(KEY_RERING_ENABLED, value).apply() }

    fun markRinging(alarmId: Long, title: String, startedAtMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_ALARM_ID, alarmId)
            .putString(KEY_TITLE, title)
            .putLong(KEY_STARTED_AT, startedAtMs)
            .commit()
    }

    fun clear() {
        prefs.edit().remove(KEY_ALARM_ID).remove(KEY_TITLE).remove(KEY_STARTED_AT).commit()
    }

    /** The ringing alarm to resume after a reboot, or null. */
    fun pendingReRing(nowMs: Long = System.currentTimeMillis()): Pair<Long, String>? {
        if (!reRingAfterPowerOff || !prefs.contains(KEY_ALARM_ID)) return null
        return shouldReRing(prefs.getLong(KEY_STARTED_AT, 0L), nowMs)
            .takeIf { it }
            ?.let { prefs.getLong(KEY_ALARM_ID, -1L) to (prefs.getString(KEY_TITLE, null) ?: "Wake Up!") }
    }

    companion object {
        private const val KEY_RERING_ENABLED = "rering_after_power_off"
        private const val KEY_ALARM_ID = "ringing_alarm_id"
        private const val KEY_TITLE = "ringing_alarm_title"
        private const val KEY_STARTED_AT = "ringing_started_at"
        const val MAX_RERING_WINDOW_MS = 2 * 60 * 60 * 1000L

        fun shouldReRing(startedAtMs: Long, nowMs: Long): Boolean =
            startedAtMs > 0 && nowMs - startedAtMs in 0..MAX_RERING_WINDOW_MS

        private fun storageContext(context: Context): Context =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) context.createDeviceProtectedStorageContext() else context
    }
}
