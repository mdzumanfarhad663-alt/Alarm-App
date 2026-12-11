package com.example.bedtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.ui.screens.reliability.ReliabilityChecks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Always-on bedtime guard. It runs all day as a quiet notification and checks the clock itself,
 * so the lock starts every night without relying on an alarm broadcast (which MIUI/HyperOS
 * blocks when it has killed the app). Inside the window it checks the app in front once a
 * second (UsageStatsManager) and covers non-allowed apps with [BedtimeOverlay].
 */
class BedtimeLockService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: BedtimeOverlay? = null
    private var lastForeground: String? = null
    private var lastQueryMs = 0L
    private var suppressUntilMs = 0L
    private lateinit var extraAllowed: Set<String>
    private var lastActive: Boolean? = null

    private val tick = object : Runnable {
        override fun run() {
            val active = poll() ?: return // service stopping
            val interactive = (getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
            val delay = when {
                !active -> 60_000L      // daytime: just watch the clock
                interactive -> 1_000L
                else -> 3_000L
            }
            handler.postDelayed(this, delay)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        extraAllowed = defaultSystemApps(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    /** Returns whether the lock window is active now, or null if the service stopped. */
    private fun poll(): Boolean? {
        val settings = BedtimeSettings(this)
        val config = settings.config
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault()
        val active = BedtimePolicy.activeWindowStartMs(now, tz, config) != null
        if (!active && !config.enabled) {
            // Turned off (and no test lock running): nothing to guard.
            stopEverything()
            return null
        }
        if (active != lastActive) {
            lastActive = active
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTIFICATION_ID, buildNotification())
        }
        if (!active) {
            overlay?.hide()
            return false
        }
        val fg = foregroundPackage(now)
        val block = now >= suppressUntilMs &&
            BedtimePolicy.shouldBlock(now, tz, fg, config, settings.runtime, packageName, extraAllowed)
        if (block && ReliabilityChecks.canDrawOverlays(this)) {
            if (overlay == null) {
                overlay = BedtimeOverlay(this, config, onLaunchAllowed = ::onAllowedAppLaunched)
            }
            overlay?.show(passesLeft = BedtimePolicy.passesLeft(now, tz, config, settings.runtime))
        } else {
            overlay?.hide()
        }
        return true
    }

    private fun onAllowedAppLaunched() {
        suppressUntilMs = System.currentTimeMillis() + 2_500L
        overlay?.hide()
    }

    /** Package of the app currently in front, from usage events (needs Usage access). */
    @Suppress("DEPRECATION")
    private fun foregroundPackage(now: Long): String? {
        if (!ReliabilityChecks.hasUsageAccess(this)) return lastForeground
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val begin = if (lastQueryMs == 0L) now - 60 * 60_000L else lastQueryMs - 2_000L
        val events = usm.queryEvents(begin, now)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                lastForeground = event.packageName
            }
        }
        lastQueryMs = now
        return lastForeground
    }

    private fun stopEverything() {
        handler.removeCallbacks(tick)
        overlay?.hide()
        overlay = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        overlay?.hide()
        overlay = null
        isRunning = false
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Bedtime lock", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val config = BedtimeSettings(this).config
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault()
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val active = BedtimePolicy.activeWindowStartMs(now, tz, config) != null
        val text = when {
            BedtimePolicy.isTestActive(now, config) -> "TEST lock is on until ${fmt.format(Date(config.testUntilMs))}."
            active -> "On until ${fmt.format(Date(BedtimePolicy.nextOccurrenceMs(now, tz, config.endMinute)))}. Go to sleep."
            else -> "Armed: starts by itself at ${fmt.format(Date(BedtimePolicy.nextOccurrenceMs(now, tz, config.startMinute)))}."
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (active) "Bedtime lock is ON" else "Bedtime lock armed")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "reprise_bedtime_channel"
        const val NOTIFICATION_ID = 3001
        const val ACTION_STOP = "com.example.bedtime.STOP_SERVICE"

        @Volatile
        var isRunning = false
            private set

        /** Returns false if Android refused (e.g. started from the background on Android 12+). */
        fun start(context: Context): Boolean {
            val intent = Intent(context, BedtimeLockService::class.java)
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                else context.startService(intent)
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

        fun stop(context: Context) {
            if (!isRunning) return
            try {
                context.startService(Intent(context, BedtimeLockService::class.java).setAction(ACTION_STOP))
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        /** Default phone and SMS apps for this phone (always usable). */
        fun defaultSystemApps(context: Context): Set<String> {
            val set = mutableSetOf<String>()
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager)
                        .defaultDialerPackage?.let { set += it }
                }
                Telephony.Sms.getDefaultSmsPackage(context)?.let { set += it }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return set
        }
    }
}
