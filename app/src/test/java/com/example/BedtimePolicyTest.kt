package com.example

import com.example.alarm.AlarmScheduler
import com.example.bedtime.BedtimeConfig
import com.example.bedtime.BedtimePolicy
import com.example.bedtime.BedtimeRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class BedtimePolicyTest {
    private val tz = TimeZone.getTimeZone("Asia/Dhaka")
    private val own = "com.aistudio.reprise.alarm"
    private val config = BedtimeConfig(
        enabled = true,
        startMinute = 23 * 60 + 30,
        endMinute = 5 * 60,
        allowedPackages = setOf("com.whatsapp", "com.freelancer.android.messenger"),
        strict = true,
        strictMinutes = 60,
        blockSettings = true,
        emergencyPassesPerNight = 2,
        emergencyMinutes = 5
    )

    private fun at(d: Int, h: Int, m: Int) = Calendar.getInstance(tz).apply {
        clear(); set(2026, 11, d, h, m, 0)
    }.timeInMillis

    @Test
    fun windowCrossesMidnight() {
        assertTrue(BedtimePolicy.isInWindow(23 * 60 + 45, config.startMinute, config.endMinute))
        assertTrue(BedtimePolicy.isInWindow(2 * 60, config.startMinute, config.endMinute))
        assertFalse(BedtimePolicy.isInWindow(5 * 60, config.startMinute, config.endMinute))
        assertFalse(BedtimePolicy.isInWindow(22 * 60, config.startMinute, config.endMinute))
        assertTrue(BedtimePolicy.isInWindow(13 * 60, 13 * 60, 14 * 60))
        assertFalse(BedtimePolicy.isInWindow(13 * 60, 13 * 60, 13 * 60))
    }

    @Test
    fun windowStartIsYesterdayEveningAfterMidnight() {
        assertEquals(at(6, 23, 30), BedtimePolicy.activeWindowStartMs(at(7, 2, 0), tz, config))
        assertEquals(at(6, 23, 30), BedtimePolicy.activeWindowStartMs(at(6, 23, 31), tz, config))
        assertNull(BedtimePolicy.activeWindowStartMs(at(7, 12, 0), tz, config))
        assertNull(BedtimePolicy.activeWindowStartMs(at(7, 2, 0), tz, config.copy(enabled = false)))
    }

    @Test
    fun blocksOnlyNonAllowedAppsInsideWindow() {
        val night = at(7, 1, 0)
        val rt = BedtimeRuntime()
        assertTrue(BedtimePolicy.shouldBlock(night, tz, "com.facebook.katana", config, rt, own))
        assertTrue(BedtimePolicy.shouldBlock(night, tz, "com.google.android.youtube", config, rt, own))
        assertFalse(BedtimePolicy.shouldBlock(night, tz, "com.whatsapp", config, rt, own))
        assertFalse(BedtimePolicy.shouldBlock(night, tz, "com.freelancer.android.messenger", config, rt, own))
        assertFalse(BedtimePolicy.shouldBlock(night, tz, "com.android.systemui", config, rt, own))
        assertFalse(BedtimePolicy.shouldBlock(night, tz, own, config, rt, own))
        assertFalse(BedtimePolicy.shouldBlock(night, tz, "com.custom.dialer", config, rt, own, setOf("com.custom.dialer")))
        assertFalse(BedtimePolicy.shouldBlock(at(7, 14, 0), tz, "com.facebook.katana", config, rt, own))
    }

    @Test
    fun settingsAppsBlockedOnlyWhenConfigured() {
        val night = at(7, 1, 0)
        assertTrue(BedtimePolicy.shouldBlock(night, tz, "com.android.settings", config, BedtimeRuntime(), own))
        assertTrue(BedtimePolicy.shouldBlock(night, tz, "com.miui.securitycenter", config, BedtimeRuntime(), own))
        assertFalse(BedtimePolicy.shouldBlock(night, tz, "com.android.settings",
            config.copy(blockSettings = false), BedtimeRuntime(), own))
    }

    @Test
    fun strictLocksSettingsForConfiguredMinutes() {
        assertTrue(BedtimePolicy.canEditSettings(at(6, 23, 0), tz, config))         // before window
        assertFalse(BedtimePolicy.canEditSettings(at(6, 23, 45), tz, config))       // 15 min in
        assertEquals(at(7, 0, 30), BedtimePolicy.settingsLockedUntilMs(at(6, 23, 45), tz, config))
        assertTrue(BedtimePolicy.canEditSettings(at(7, 0, 31), tz, config))         // after 60 min
        assertTrue(BedtimePolicy.canEditSettings(at(6, 23, 45), tz, config.copy(strict = false)))
    }

    @Test
    fun strictAllNightLocksUntilEnd() {
        val allNight = config.copy(strictMinutes = 0)
        assertEquals(at(7, 5, 0), BedtimePolicy.settingsLockedUntilMs(at(7, 3, 0), tz, allNight))
        assertTrue(BedtimePolicy.canEditSettings(at(7, 5, 1), tz, allNight))
    }

    @Test
    fun emergencyPassesGiveGraceAndRunOut() {
        var rt = BedtimeRuntime()
        val t1 = at(7, 0, 10)
        rt = BedtimePolicy.grantEmergencyPass(t1, tz, config, rt)!!
        assertFalse(BedtimePolicy.shouldBlock(t1 + 4 * 60_000, tz, "com.facebook.katana", config, rt, own))
        assertTrue(BedtimePolicy.shouldBlock(t1 + 5 * 60_000, tz, "com.facebook.katana", config, rt, own))
        assertEquals(1, BedtimePolicy.passesLeft(t1, tz, config, rt))

        rt = BedtimePolicy.grantEmergencyPass(at(7, 1, 0), tz, config, rt)!!
        assertEquals(0, BedtimePolicy.passesLeft(at(7, 1, 0), tz, config, rt))
        assertNull(BedtimePolicy.grantEmergencyPass(at(7, 2, 0), tz, config, rt))

        // Next night: passes reset.
        assertEquals(2, BedtimePolicy.passesLeft(at(7, 23, 40), tz, config, rt))
        assertNotNull(BedtimePolicy.grantEmergencyPass(at(7, 23, 40), tz, config, rt))
    }

    @Test
    fun repeatLabels() {
        assertEquals("Daily", AlarmScheduler.repeatLabel(listOf(1, 2, 3, 4, 5, 6, 7)))
        assertEquals("Weekdays", AlarmScheduler.repeatLabel(listOf(1, 2, 3, 4, 5)))
        assertEquals("Once", AlarmScheduler.repeatLabel(emptyList()))
        assertEquals("Mon, Wed", AlarmScheduler.repeatLabel(listOf(3, 1)))
    }

    @Test
    fun testWindowLocksEvenWhenBedtimeOffAndEndsByItself() {
        val t = at(7, 14, 0)
        val test = config.copy(enabled = false, testStartMs = t, testUntilMs = t + 5 * 60_000)
        assertTrue(BedtimePolicy.shouldBlock(t + 60_000, tz, "com.facebook.katana", test, BedtimeRuntime(), own))
        assertFalse(BedtimePolicy.shouldBlock(t + 60_000, tz, "com.whatsapp", test, BedtimeRuntime(), own))
        assertFalse(BedtimePolicy.canEditSettings(t + 60_000, tz, test))
        assertFalse(BedtimePolicy.shouldBlock(t + 5 * 60_000, tz, "com.facebook.katana", test, BedtimeRuntime(), own))
        assertTrue(BedtimePolicy.canEditSettings(t + 5 * 60_000, tz, test))
    }

    @Test
    fun weakeningDetection() {
        assertTrue(BedtimePolicy.isWeakening(config, config.copy(enabled = false)))
        assertTrue(BedtimePolicy.isWeakening(config, config.copy(startMinute = 0)))
        assertTrue(BedtimePolicy.isWeakening(config, config.copy(strictMinutes = 30)))
        assertTrue(BedtimePolicy.isWeakening(config, config.copy(allowedPackages = config.allowedPackages + "com.facebook.katana")))
        assertTrue(BedtimePolicy.isWeakening(config, config.copy(emergencyPassesPerNight = 3)))
        assertFalse(BedtimePolicy.isWeakening(config, config.copy(strictMinutes = 0)))
        assertFalse(BedtimePolicy.isWeakening(config, config.copy(allowedPackages = setOf("com.whatsapp"))))
        assertFalse(BedtimePolicy.isWeakening(config, config.copy(emergencyPassesPerNight = 1, emergencySteps = 100)))
        assertFalse(BedtimePolicy.isWeakening(config.copy(enabled = false), config))
    }
}
