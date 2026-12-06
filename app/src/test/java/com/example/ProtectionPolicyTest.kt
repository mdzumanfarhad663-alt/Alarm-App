package com.example

import com.example.protection.ProtectionPolicy
import com.example.protection.ProtectionPolicy.HOUR_MS
import com.example.protection.ProtectionPolicy.WINDOW_MS
import com.example.protection.ProtectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionPolicyTest {
    private val t0 = 1_000_000_000L
    private val on = ProtectionState(enabled = true, delayHours = 24)

    @Test
    fun offIsNeverLocked() {
        assertFalse(ProtectionPolicy.isLocked(ProtectionState(), t0))
    }

    @Test
    fun lockedUntilDelayPassesThenFifteenMinuteWindow() {
        assertTrue(ProtectionPolicy.isLocked(on, t0))
        val req = on.copy(requestedAtMs = t0)
        assertTrue(ProtectionPolicy.isLocked(req, t0 + 23 * HOUR_MS))
        assertFalse(ProtectionPolicy.isLocked(req, t0 + 24 * HOUR_MS))
        assertFalse(ProtectionPolicy.isLocked(req, t0 + 24 * HOUR_MS + WINDOW_MS - 1))
        assertTrue(ProtectionPolicy.isLocked(req, t0 + 24 * HOUR_MS + WINDOW_MS))
        assertTrue(ProtectionPolicy.isRequestExpired(req, t0 + 24 * HOUR_MS + WINDOW_MS))
        assertEquals(0L, ProtectionPolicy.normalize(req, t0 + 25 * HOUR_MS).requestedAtMs)
    }

    @Test
    fun customDelayIsUsed() {
        val req = on.copy(delayHours = 6, requestedAtMs = t0)
        assertTrue(ProtectionPolicy.isLocked(req, t0 + 5 * HOUR_MS))
        assertFalse(ProtectionPolicy.isLocked(req, t0 + 6 * HOUR_MS))
    }

    @Test
    fun delayCanGrowAnytimeButShrinkOnlyWhenUnlocked() {
        assertTrue(ProtectionPolicy.canChangeDelay(on, t0, 48))
        assertTrue(ProtectionPolicy.canChangeDelay(on, t0, 100))
        assertFalse(ProtectionPolicy.canChangeDelay(on, t0, 12))
        assertFalse(ProtectionPolicy.canChangeDelay(on, t0, 0))
        assertFalse(ProtectionPolicy.canChangeDelay(on, t0, 200))
        val open = on.copy(requestedAtMs = t0)
        assertTrue(ProtectionPolicy.canChangeDelay(open, t0 + 24 * HOUR_MS, 12))
    }

    @Test
    fun practiceUsesOneMinuteAndCantStartWhileLocked() {
        val practice = ProtectionState(practiceUntilMs = t0 + 10 * 60_000)
        assertTrue(ProtectionPolicy.isLocked(practice, t0))
        val req = practice.copy(requestedAtMs = t0)
        assertTrue(ProtectionPolicy.isLocked(req, t0 + 59_000))
        assertFalse(ProtectionPolicy.isLocked(req, t0 + 60_000))
        assertFalse(ProtectionPolicy.isLocked(practice, t0 + 10 * 60_000)) // practice over
        assertFalse(ProtectionPolicy.canStartPractice(on, t0))
        assertTrue(ProtectionPolicy.canStartPractice(ProtectionState(), t0))
    }
}
