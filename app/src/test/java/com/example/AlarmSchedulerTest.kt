package com.example

import com.example.alarm.AlarmScheduler
import com.example.data.model.AlarmItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AlarmSchedulerTest {

    private val dhaka = TimeZone.getTimeZone("Asia/Dhaka")
    private val newYork = TimeZone.getTimeZone("America/New_York")
    private val everyDay = listOf(1, 2, 3, 4, 5, 6, 7)

    private fun at(tz: TimeZone, y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0, ms: Int = 0): Long =
        Calendar.getInstance(tz).apply {
            clear()
            set(y, mo - 1, d, h, mi, s)
            set(Calendar.MILLISECOND, ms)
        }.timeInMillis

    @Test
    fun dailyFiveAmBeforeFiveRingsToday() {
        val now = at(dhaka, 2026, 12, 4, 4, 59)
        assertEquals(at(dhaka, 2026, 12, 4, 5, 0), AlarmScheduler.calculateNextTriggerTimeMs(5, 0, everyDay, now, dhaka))
    }

    @Test
    fun dailyFiveAmAfterFiringSchedulesTomorrowFiveAm() {
        val alarm = AlarmItem(id = 1, hour = 5, minute = 0, repeatDays = everyDay)
        // Fired exactly at 5:00:00.000, and slightly late at 5:00:00.200.
        for (firedAt in listOf(at(dhaka, 2026, 12, 4, 5, 0), at(dhaka, 2026, 12, 4, 5, 0, 0, 200))) {
            val next = AlarmScheduler.calculateNextAfterFire(alarm, firedAt, firedAt, dhaka)
            assertEquals(at(dhaka, 2026, 12, 5, 5, 0), next)
        }
    }

    @Test
    fun dailyFiveAmRingsEveryDayForAWeek() {
        val alarm = AlarmItem(id = 1, hour = 5, minute = 0, repeatDays = everyDay)
        var fired = at(dhaka, 2026, 12, 4, 5, 0)
        for (day in 5..11) {
            fired = AlarmScheduler.calculateNextAfterFire(alarm, fired, fired, dhaka)
            assertEquals(at(dhaka, 2026, 12, day, 5, 0), fired)
        }
    }

    @Test
    fun alarmFiredButHandledLateStillSchedulesNextDayNotSameDay() {
        // Rang at 5:00 but nobody dismissed; scheduling happens at 5:00 regardless of later timeout.
        val alarm = AlarmItem(id = 1, hour = 5, minute = 0, repeatDays = everyDay)
        val firedAt = at(dhaka, 2026, 12, 4, 5, 0)
        val now = at(dhaka, 2026, 12, 4, 5, 45)
        assertEquals(at(dhaka, 2026, 12, 5, 5, 0), AlarmScheduler.calculateNextAfterFire(alarm, firedAt, now, dhaka))
    }

    @Test
    fun weekdayAlarmSkipsWeekend() {
        // 2026-12-04 is a Friday.
        val weekdays = listOf(1, 2, 3, 4, 5)
        val fired = at(dhaka, 2026, 12, 4, 5, 0)
        val alarm = AlarmItem(id = 1, hour = 5, minute = 0, repeatDays = weekdays)
        assertEquals(at(dhaka, 2026, 12, 7, 5, 0), AlarmScheduler.calculateNextAfterFire(alarm, fired, fired, dhaka))
    }

    @Test
    fun oneTimeAlarmIsStrictlyInFuture() {
        val now = at(dhaka, 2026, 12, 4, 5, 0)
        assertEquals(at(dhaka, 2026, 12, 5, 5, 0), AlarmScheduler.calculateNextTriggerTimeMs(5, 0, emptyList(), now, dhaka))
        val earlier = at(dhaka, 2026, 12, 4, 4, 0)
        assertEquals(at(dhaka, 2026, 12, 4, 5, 0), AlarmScheduler.calculateNextTriggerTimeMs(5, 0, emptyList(), earlier, dhaka))
    }

    @Test
    fun dailyAlarmKeepsLocalTimeAcrossDstChange() {
        // US DST starts 2027-03-14 at 2:00.
        val alarm = AlarmItem(id = 1, hour = 5, minute = 0, repeatDays = everyDay)
        val fired = at(newYork, 2027, 3, 13, 5, 0)
        val next = AlarmScheduler.calculateNextAfterFire(alarm, fired, fired, newYork)
        assertEquals(at(newYork, 2027, 3, 14, 5, 0), next)
        val cal = Calendar.getInstance(newYork).apply { timeInMillis = next }
        assertEquals(5, cal.get(Calendar.HOUR_OF_DAY))
        assertTrue(next - fired == 23L * 60 * 60 * 1000)
    }
}
