package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import android.os.Build

/**
 * Records that an alarm is currently ringing so the mission survives the process — or the whole
 * device — being killed mid-ring.
 *
 * Two deliberate choices here:
 *
 * 1. Backed by **device-protected storage**, so [getActive] is readable after a reboot but before
 *    the user unlocks. The Room database lives in credential-encrypted storage and is not, which is
 *    why the ring-relevant alarm fields are mirrored into this store rather than looked up again.
 *
 * 2. Writes use `commit()` rather than `apply()`. `apply()` returns before the write reaches disk,
 *    so an abrupt power cut can lose it — which is precisely the case this class exists to survive.
 *    Callers are already on a background thread.
 */
class RingStateStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val storageContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.createDeviceProtectedStorageContext()
        } else {
            context
        }
        storageContext.getSharedPreferences("reprise_ring_state", Context.MODE_PRIVATE)
    }

    /** Snapshot of an alarm that was ringing when the process/device died. */
    data class ActiveRing(
        val alarmId: Long,
        val label: String,
        val soundUri: String,
        val targetSteps: Int,
        val stepsCompleted: Int,
        val isStrict: Boolean,
        val isVibrate: Boolean,
        val stopInactivityTimeoutSec: Int,
        val ringStartedAtMs: Long,
        val scheduledTimeMs: Long
    )

    fun markRinging(
        alarmId: Long,
        label: String,
        soundUri: String,
        targetSteps: Int,
        isStrict: Boolean,
        isVibrate: Boolean,
        stopInactivityTimeoutSec: Int,
        scheduledTimeMs: Long
    ) {
        prefs.edit()
            .putLong(KEY_ALARM_ID, alarmId)
            .putString(KEY_LABEL, label)
            .putString(KEY_SOUND_URI, soundUri)
            .putInt(KEY_TARGET_STEPS, targetSteps)
            .putInt(KEY_STEPS_COMPLETED, 0)
            .putBoolean(KEY_IS_STRICT, isStrict)
            .putBoolean(KEY_IS_VIBRATE, isVibrate)
            .putInt(KEY_INACTIVITY_TIMEOUT, stopInactivityTimeoutSec)
            .putLong(KEY_RING_STARTED_AT, System.currentTimeMillis())
            .putLong(KEY_SCHEDULED_TIME, scheduledTimeMs)
            .commit()
    }

    /**
     * Checkpoints mission progress so a reboot mid-mission doesn't reset the user to zero steps.
     * Called at milestones rather than on every step to avoid thrashing the disk.
     */
    fun updateProgress(stepsCompleted: Int) {
        if (!isRinging()) return
        prefs.edit().putInt(KEY_STEPS_COMPLETED, stepsCompleted).commit()
    }

    fun isRinging(): Boolean = prefs.getLong(KEY_ALARM_ID, NO_ALARM) != NO_ALARM

    fun getActive(): ActiveRing? {
        val alarmId = prefs.getLong(KEY_ALARM_ID, NO_ALARM)
        if (alarmId == NO_ALARM) return null

        return ActiveRing(
            alarmId = alarmId,
            label = prefs.getString(KEY_LABEL, null) ?: "RepRise Alarm",
            soundUri = prefs.getString(KEY_SOUND_URI, null) ?: "default",
            targetSteps = prefs.getInt(KEY_TARGET_STEPS, 100),
            stepsCompleted = prefs.getInt(KEY_STEPS_COMPLETED, 0),
            isStrict = prefs.getBoolean(KEY_IS_STRICT, true),
            isVibrate = prefs.getBoolean(KEY_IS_VIBRATE, true),
            stopInactivityTimeoutSec = prefs.getInt(KEY_INACTIVITY_TIMEOUT, 4),
            ringStartedAtMs = prefs.getLong(KEY_RING_STARTED_AT, 0L),
            scheduledTimeMs = prefs.getLong(KEY_SCHEDULED_TIME, 0L)
        )
    }

    /**
     * Cleared only when the mission is completed or the user takes the emergency escape — never
     * from [android.app.Service.onDestroy], because the service dying is exactly the case we want
     * to survive.
     */
    fun clear() {
        prefs.edit().clear().commit()
    }

    /**
     * True if the recorded ring is old enough that resuming it would be surprising rather than
     * useful — e.g. the phone was switched off overnight and booted the next afternoon.
     */
    fun isStale(active: ActiveRing, nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - active.ringStartedAtMs > STALE_WINDOW_MS

    companion object {
        private const val NO_ALARM = -1L

        /** A recorded ring older than this is discarded rather than resumed. */
        const val STALE_WINDOW_MS = 2 * 60 * 60 * 1000L // 2 hours

        private const val KEY_ALARM_ID = "active_alarm_id"
        private const val KEY_LABEL = "active_label"
        private const val KEY_SOUND_URI = "active_sound_uri"
        private const val KEY_TARGET_STEPS = "active_target_steps"
        private const val KEY_STEPS_COMPLETED = "active_steps_completed"
        private const val KEY_IS_STRICT = "active_is_strict"
        private const val KEY_IS_VIBRATE = "active_is_vibrate"
        private const val KEY_INACTIVITY_TIMEOUT = "active_inactivity_timeout"
        private const val KEY_RING_STARTED_AT = "active_ring_started_at"
        private const val KEY_SCHEDULED_TIME = "active_scheduled_time"
    }
}
