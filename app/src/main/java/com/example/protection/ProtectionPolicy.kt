package com.example.protection

/**
 * Self-protection state. While locked, RepRise's protections can't be weakened; to change them,
 * request an unlock, wait [delayHours], then a [WINDOW_MS] window opens.
 */
data class ProtectionState(
    val enabled: Boolean = false,
    val delayHours: Int = 24,
    val requestedAtMs: Long = 0L,
    /** Practice mode (Test mode): acts locked with a 1-minute delay until this time. */
    val practiceUntilMs: Long = 0L
)

object ProtectionPolicy {
    const val HOUR_MS = 60 * 60_000L
    const val WINDOW_MS = 15 * 60_000L
    const val PRACTICE_DELAY_MS = 60_000L
    const val PRACTICE_LENGTH_MS = 10 * 60_000L
    val PRESET_HOURS = listOf(12, 24, 48)
    const val MIN_HOURS = 1
    const val MAX_HOURS = 168

    fun inPractice(s: ProtectionState, now: Long) = now < s.practiceUntilMs

    fun isActive(s: ProtectionState, now: Long) = s.enabled || inPractice(s, now)

    fun delayMs(s: ProtectionState, now: Long): Long =
        if (inPractice(s, now)) PRACTICE_DELAY_MS else s.delayHours.coerceIn(MIN_HOURS, MAX_HOURS) * HOUR_MS

    /** When the unlock window opens, or null if no request is pending. */
    fun unlockAt(s: ProtectionState, now: Long): Long? =
        if (s.requestedAtMs > 0) s.requestedAtMs + delayMs(s, now) else null

    fun isLocked(s: ProtectionState, now: Long): Boolean {
        if (!isActive(s, now)) return false
        val opens = unlockAt(s, now) ?: return true
        return !(now >= opens && now < opens + WINDOW_MS)
    }

    /** A request whose 15-minute window has passed is used up. */
    fun isRequestExpired(s: ProtectionState, now: Long): Boolean {
        val opens = unlockAt(s, now) ?: return false
        return now >= opens + WINDOW_MS
    }

    fun normalize(s: ProtectionState, now: Long): ProtectionState =
        if (isRequestExpired(s, now)) s.copy(requestedAtMs = 0L) else s

    /** Longer delay is always fine; shorter only while unlocked. */
    fun canChangeDelay(s: ProtectionState, now: Long, newHours: Int): Boolean =
        newHours in MIN_HOURS..MAX_HOURS && (newHours >= s.delayHours || !isLocked(s, now))

    fun canWeaken(s: ProtectionState, now: Long): Boolean = !isLocked(s, now)

    /** Practice can't be used as an escape: only when the real protection isn't locked. */
    fun canStartPractice(s: ProtectionState, now: Long): Boolean = !isLocked(s, now)
}
