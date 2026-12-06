package com.example.bedtime

import android.content.Context

/** Stores [BedtimeConfig] and tonight's [BedtimeRuntime]. */
class BedtimeSettings(context: Context) {
    private val prefs = context.getSharedPreferences("reprise_bedtime", Context.MODE_PRIVATE)

    var config: BedtimeConfig
        get() {
            val d = BedtimeConfig()
            return BedtimeConfig(
                enabled = prefs.getBoolean("enabled", d.enabled),
                startMinute = prefs.getInt("start", d.startMinute),
                endMinute = prefs.getInt("end", d.endMinute),
                allowedPackages = prefs.getStringSet("allowed", d.allowedPackages)?.toSet() ?: emptySet(),
                strict = prefs.getBoolean("strict", d.strict),
                strictMinutes = prefs.getInt("strict_minutes", d.strictMinutes),
                blockSettings = prefs.getBoolean("block_settings", d.blockSettings),
                emergencySteps = prefs.getInt("em_steps", d.emergencySteps),
                emergencyMinutes = prefs.getInt("em_minutes", d.emergencyMinutes),
                emergencyPassesPerNight = prefs.getInt("em_passes", d.emergencyPassesPerNight),
                testStartMs = prefs.getLong("test_start", 0L),
                testUntilMs = prefs.getLong("test_until", 0L)
            )
        }
        set(c) {
            prefs.edit()
                .putBoolean("enabled", c.enabled)
                .putInt("start", c.startMinute)
                .putInt("end", c.endMinute)
                .putStringSet("allowed", c.allowedPackages)
                .putBoolean("strict", c.strict)
                .putInt("strict_minutes", c.strictMinutes)
                .putBoolean("block_settings", c.blockSettings)
                .putInt("em_steps", c.emergencySteps)
                .putInt("em_minutes", c.emergencyMinutes)
                .putInt("em_passes", c.emergencyPassesPerNight)
                .putLong("test_start", c.testStartMs)
                .putLong("test_until", c.testUntilMs)
                .putBoolean("initialized", true)
                .apply()
        }

    val isInitialized: Boolean get() = prefs.getBoolean("initialized", false)

    var runtime: BedtimeRuntime
        get() = BedtimeRuntime(
            windowStartMs = prefs.getLong("rt_window", 0L),
            passesUsed = prefs.getInt("rt_passes", 0),
            graceUntilMs = prefs.getLong("rt_grace", 0L)
        )
        set(r) {
            prefs.edit()
                .putLong("rt_window", r.windowStartMs)
                .putInt("rt_passes", r.passesUsed)
                .putLong("rt_grace", r.graceUntilMs)
                .apply()
        }
}
