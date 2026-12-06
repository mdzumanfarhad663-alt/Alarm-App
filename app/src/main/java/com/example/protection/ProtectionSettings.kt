package com.example.protection

import android.content.Context

class ProtectionSettings(context: Context) {
    private val prefs = context.getSharedPreferences("reprise_protection", Context.MODE_PRIVATE)

    var state: ProtectionState
        get() = ProtectionState(
            enabled = prefs.getBoolean("enabled", false),
            delayHours = prefs.getInt("delay_hours", 24),
            requestedAtMs = prefs.getLong("requested_at", 0L),
            practiceUntilMs = prefs.getLong("practice_until", 0L)
        )
        set(s) {
            prefs.edit()
                .putBoolean("enabled", s.enabled)
                .putInt("delay_hours", s.delayHours)
                .putLong("requested_at", s.requestedAtMs)
                .putLong("practice_until", s.practiceUntilMs)
                .apply()
        }

    /** Current state with any used-up unlock request cleared. */
    fun current(now: Long = System.currentTimeMillis()): ProtectionState {
        val s = state
        val n = ProtectionPolicy.normalize(s, now)
        if (n != s) state = n
        return n
    }

    fun isLocked(now: Long = System.currentTimeMillis()) = ProtectionPolicy.isLocked(current(now), now)
}
