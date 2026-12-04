package com.example.sensor.walking

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Decides which step candidates count toward the walking mission.
 *
 * Step candidates come from the OS step detector, the step counter, or (on phones without a
 * pedometer) our own accelerometer peak detector. Shaking the phone by hand can trigger all
 * three, so a candidate is only credited when:
 *  - it is part of a run of [minRunSteps] steps at a walking cadence
 *    ([minIntervalMs]..[maxIntervalMs] apart, roughly 40–240 steps/min) with a steady rhythm, and
 *  - the accelerometer has not seen a shake signature recently: a gravity-removed acceleration
 *    spike above [shakeLinearThreshold], or several strong peaks less than
 *    [shakeFastPeakIntervalMs] apart (fast back-and-forth hand shaking).
 *
 * All timestamps are sensor time in milliseconds (one shared monotonic clock).
 */
class StepPlausibilityFilter(
    private val minRunSteps: Int = 6,
    private val minIntervalMs: Long = 250L,
    private val maxIntervalMs: Long = 1500L,
    private val shakeHoldMs: Long = 1500L,
    private val shakeLinearThreshold: Float = 21.5f, // ≈ 2.2 g above gravity
    private val shakeFastPeakMag: Float = 8f,
    private val shakeFastPeakIntervalMs: Long = 170L,
    private val shakeFastPeakCount: Int = 3,
    private val accelPeakHigh: Float = 1.8f,  // m/s² of vertical accel to start a peak
    private val accelPeakLow: Float = 0.6f,   // must fall below this before the next peak
    private val gravityTimeConstantMs: Float = 300f
) {
    private val run = ArrayList<Long>()
    private var runConfirmed = false
    private var shakeUntilMs = Long.MIN_VALUE

    // Accelerometer state
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var lastAccelMs = -1L
    private var aboveHigh = false
    private var peakTimeMs = 0L
    private var lastPeakMs = Long.MIN_VALUE / 2
    private var shakeAbove = false
    private var lastShakePeakMs = Long.MIN_VALUE / 2
    private var fastPeakStreak = 0

    var rejectedCandidates: Int = 0
        private set

    fun reset() {
        run.clear()
        runConfirmed = false
        shakeUntilMs = Long.MIN_VALUE
        lastAccelMs = -1L
        aboveHigh = false
        lastPeakMs = Long.MIN_VALUE / 2
        shakeAbove = false
        lastShakePeakMs = Long.MIN_VALUE / 2
        fastPeakStreak = 0
        rejectedCandidates = 0
    }

    fun isShaking(timeMs: Long): Boolean = timeMs < shakeUntilMs

    /**
     * Feed one accelerometer sample (m/s², including gravity).
     * Returns true when this sample completes a step-like peak in vertical acceleration; that is
     * only used as a step candidate when the phone has no step detector/counter.
     */
    fun onAccelerometer(x: Float, y: Float, z: Float, timeMs: Long): Boolean {
        if (lastAccelMs < 0) {
            gx = x; gy = y; gz = z
            lastAccelMs = timeMs
            return false
        }
        val dt = (timeMs - lastAccelMs).coerceIn(1L, 200L).toFloat()
        lastAccelMs = timeMs
        val alpha = gravityTimeConstantMs / (gravityTimeConstantMs + dt)
        gx = alpha * gx + (1 - alpha) * x
        gy = alpha * gy + (1 - alpha) * y
        gz = alpha * gz + (1 - alpha) * z
        val lx = x - gx
        val ly = y - gy
        val lz = z - gz
        val linear = sqrt(lx * lx + ly * ly + lz * lz)
        val gNorm = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.1f)
        val vertical = (lx * gx + ly * gy + lz * gz) / gNorm

        // Shake guard 1: violent motion no walk produces.
        if (linear > shakeLinearThreshold) markShake(timeMs)

        // Shake guard 2: rapid oscillation in any direction (≥ ~3 Hz back-and-forth).
        if (!shakeAbove) {
            if (linear > shakeFastPeakMag) {
                shakeAbove = true
                val interval = timeMs - lastShakePeakMs
                lastShakePeakMs = timeMs
                if (interval in 0 until shakeFastPeakIntervalMs) {
                    fastPeakStreak++
                    if (fastPeakStreak >= shakeFastPeakCount) markShake(timeMs)
                } else {
                    fastPeakStreak = 0
                }
            }
        } else if (linear < shakeFastPeakMag / 2) {
            shakeAbove = false
        }

        // Step candidate: one upward peak in vertical acceleration per step.
        if (!aboveHigh) {
            if (vertical > accelPeakHigh) {
                aboveHigh = true
                peakTimeMs = timeMs
            }
            return false
        }
        if (vertical >= accelPeakLow) return false
        aboveHigh = false
        val interval = peakTimeMs - lastPeakMs
        lastPeakMs = peakTimeMs
        if (interval in 0 until minIntervalMs) return false
        return !isShaking(timeMs)
    }

    /** One step candidate (step detector or accelerometer peak). Returns steps to credit now. */
    fun onStepCandidate(timeMs: Long): Int {
        if (isShaking(timeMs)) return reject()
        val last = run.lastOrNull()
        if (last != null) {
            val interval = timeMs - last
            if (interval < minIntervalMs) {
                // Faster than any walking cadence: typical of shaking.
                markShake(timeMs)
                return reject()
            }
            if (interval > maxIntervalMs) {
                run.clear()
                runConfirmed = false
            }
        }
        run.add(timeMs)
        if (run.size > minRunSteps * 2) run.removeAt(0)

        if (runConfirmed) return 1
        if (run.size >= minRunSteps && isSteadyRhythm()) {
            runConfirmed = true
            return run.size
        }
        return 0
    }

    /**
     * Steps from the cumulative step counter (already cadence-checked by the OS, often delivered
     * in batches). Only the shake guard applies.
     */
    fun onCounterSteps(delta: Int, timeMs: Long): Int {
        if (delta <= 0) return 0
        if (isShaking(timeMs)) {
            rejectedCandidates += delta
            return 0
        }
        return delta
    }

    private fun isSteadyRhythm(): Boolean {
        val intervals = run.zipWithNext { a, b -> b - a }.takeLast(minRunSteps - 1)
        if (intervals.isEmpty()) return false
        val mean = intervals.average()
        // Every interval within ±40% of the mean: walking is rhythmic, random jiggling is not.
        return intervals.all { abs(it - mean) <= 0.4 * mean }
    }

    private fun markShake(timeMs: Long) {
        shakeUntilMs = maxOf(shakeUntilMs, timeMs + shakeHoldMs)
        rejectedCandidates += run.size.takeIf { !runConfirmed } ?: 0
        run.clear()
        runConfirmed = false
    }

    private fun reject(): Int {
        rejectedCandidates++
        return 0
    }
}
