package com.example.bedtime

import com.example.alarm.AlarmScheduler
import java.util.Calendar
import java.util.TimeZone

/** User's bedtime-lock settings. Times are minutes after midnight, local time. */
data class BedtimeConfig(
    val enabled: Boolean = false,
    val startMinute: Int = 23 * 60 + 30,
    val endMinute: Int = 5 * 60,
    val allowedPackages: Set<String> = emptySet(),
    val strict: Boolean = true,
    /** Minutes after the lock starts during which it can't be turned off/changed. 0 = all night. */
    val strictMinutes: Int = 60,
    /** Block the Settings and Security apps too, so the lock can't be bypassed by force-stopping. */
    val blockSettings: Boolean = true,
    val emergencySteps: Int = 50,
    val emergencyMinutes: Int = 5,
    val emergencyPassesPerNight: Int = 2,
    /** Test mode: a short lock from [testStartMs] until [testUntilMs] (strict, ends by itself). */
    val testStartMs: Long = 0L,
    val testUntilMs: Long = 0L
)

/** State for the current night. */
data class BedtimeRuntime(
    val windowStartMs: Long = 0L,
    val passesUsed: Int = 0,
    val graceUntilMs: Long = 0L
)

/** Pure bedtime-lock rules (no Android), so they can be unit-tested. */
object BedtimePolicy {

    const val MINUTE_MS = 60_000L

    /** Apps that can always be used, in addition to the user's list. */
    val SYSTEM_ALLOWED = setOf(
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.contacts",
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.android.emergency",
        "com.android.camera" // unlocking the screen can briefly show it; harmless
    )

    /** Apps that could be used to switch the lock off; blocked when [BedtimeConfig.blockSettings]. */
    val SETTINGS_APPS = setOf(
        "com.android.settings",
        "com.miui.securitycenter",
        "com.miui.powerkeeper",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.google.android.permissioncontroller"
    )

    fun isInWindow(minuteOfDay: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> minuteOfDay in start until end
        else -> minuteOfDay >= start || minuteOfDay < end // crosses midnight
    }

    /** Start instant of the bedtime window that contains [nowMs], or null if not in a window. */
    fun isTestActive(nowMs: Long, config: BedtimeConfig): Boolean =
        nowMs >= config.testStartMs && nowMs < config.testUntilMs

    fun activeWindowStartMs(nowMs: Long, tz: TimeZone, config: BedtimeConfig): Long? {
        if (isTestActive(nowMs, config)) return config.testStartMs
        if (!config.enabled) return null
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (!isInWindow(minuteOfDay, config.startMinute, config.endMinute)) return null
        cal.set(Calendar.HOUR_OF_DAY, config.startMinute / 60)
        cal.set(Calendar.MINUTE, config.startMinute % 60)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis > nowMs) cal.add(Calendar.DAY_OF_YEAR, -1) // started yesterday evening
        return cal.timeInMillis
    }

    /** Next time (strictly after now) that the clock shows [minuteOfDay]. */
    fun nextOccurrenceMs(nowMs: Long, tz: TimeZone, minuteOfDay: Int): Long =
        AlarmScheduler.calculateNextTriggerTimeMs(minuteOfDay / 60, minuteOfDay % 60, emptyList(), nowMs, tz)

    fun isAllowed(pkg: String?, config: BedtimeConfig, ownPackage: String, extraAllowed: Set<String> = emptySet()): Boolean {
        if (pkg == null) return true
        if (pkg == ownPackage || pkg in SYSTEM_ALLOWED || pkg in extraAllowed || pkg in config.allowedPackages) return true
        if (pkg in SETTINGS_APPS) return !config.blockSettings
        return false
    }

    /** Runtime for the night that started at [windowStartMs] (resets passes on a new night). */
    fun runtimeFor(windowStartMs: Long, stored: BedtimeRuntime): BedtimeRuntime =
        if (stored.windowStartMs == windowStartMs) stored else BedtimeRuntime(windowStartMs = windowStartMs)

    fun shouldBlock(
        nowMs: Long, tz: TimeZone, pkg: String?, config: BedtimeConfig, stored: BedtimeRuntime,
        ownPackage: String, extraAllowed: Set<String> = emptySet()
    ): Boolean {
        val windowStart = activeWindowStartMs(nowMs, tz, config) ?: return false
        if (isAllowed(pkg, config, ownPackage, extraAllowed)) return false
        return nowMs >= runtimeFor(windowStart, stored).graceUntilMs
    }

    /** When strict mode stops protecting the settings tonight; null if settings can be edited now. */
    fun settingsLockedUntilMs(nowMs: Long, tz: TimeZone, config: BedtimeConfig): Long? {
        if (isTestActive(nowMs, config)) return config.testUntilMs
        if (!config.enabled || !config.strict) return null
        val windowStart = activeWindowStartMs(nowMs, tz, config) ?: return null
        val until = if (config.strictMinutes <= 0) {
            nextOccurrenceMs(windowStart, tz, config.endMinute)
        } else {
            windowStart + config.strictMinutes * MINUTE_MS
        }
        return if (nowMs < until) until else null
    }

    fun canEditSettings(nowMs: Long, tz: TimeZone, config: BedtimeConfig): Boolean =
        settingsLockedUntilMs(nowMs, tz, config) == null

    fun passesLeft(nowMs: Long, tz: TimeZone, config: BedtimeConfig, stored: BedtimeRuntime): Int {
        val windowStart = activeWindowStartMs(nowMs, tz, config) ?: return config.emergencyPassesPerNight
        return (config.emergencyPassesPerNight - runtimeFor(windowStart, stored).passesUsed).coerceAtLeast(0)
    }

    /** Runtime after a completed emergency challenge, or null if no pass is left / not in a window. */
    fun grantEmergencyPass(nowMs: Long, tz: TimeZone, config: BedtimeConfig, stored: BedtimeRuntime): BedtimeRuntime? {
        val windowStart = activeWindowStartMs(nowMs, tz, config) ?: return null
        if (passesLeft(nowMs, tz, config, stored) <= 0) return null
        val rt = runtimeFor(windowStart, stored)
        return rt.copy(passesUsed = rt.passesUsed + 1, graceUntilMs = nowMs + config.emergencyMinutes * MINUTE_MS)
    }

    /** True if [new] is easier to escape than [old] (needs an unlock while protection is locked). */
    fun isWeakening(old: BedtimeConfig, new: BedtimeConfig): Boolean {
        if (old.enabled && !new.enabled) return true
        if (old.enabled && (old.startMinute != new.startMinute || old.endMinute != new.endMinute)) return true
        if (old.strict && !new.strict) return true
        if (old.strict && new.strict && strictStrength(new.strictMinutes) < strictStrength(old.strictMinutes)) return true
        if (old.blockSettings && !new.blockSettings) return true
        if (new.emergencyPassesPerNight > old.emergencyPassesPerNight) return true
        if (new.emergencySteps < old.emergencySteps) return true
        if (new.emergencyMinutes > old.emergencyMinutes) return true
        if (!old.allowedPackages.containsAll(new.allowedPackages)) return true
        return false
    }

    private fun strictStrength(minutes: Int) = if (minutes <= 0) Int.MAX_VALUE else minutes
}
