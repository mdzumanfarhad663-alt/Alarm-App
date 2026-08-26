package com.example.alarm.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.AlarmActivity
import com.example.R
import com.example.alarm.AlarmScheduler
import com.example.data.database.AppDatabase
import com.example.data.preferences.RingStateStore
import com.example.data.repository.AlarmRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AlarmService : Service() {
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var soundUri: String = "default"
    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private val ringStateStore by lazy { RingStateStore(applicationContext) }

    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private var audioFocusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null

    /** Alarm-stream volume as the user had it, restored when the alarm stops. */
    private var savedAlarmVolume: Int? = null
    private var volumeObserver: ContentObserver? = null

    /** Whether this alarm asked for strict mode — set once its config is loaded. */
    private var isStrictMode: Boolean = false

    private var isPausedByMission = false
    private var lastHeartbeatMs = 0L
    private var watchdogJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_STOP_ALARM -> {
                stopAlarm()
                // Cleared here and only here: the mission is genuinely over, so a reboot must not
                // resurrect it. Deliberately synchronous — losing this write means a phantom alarm.
                ringStateStore.clear()
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.cancel(NOTIFICATION_ID)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_ALARM -> {
                isPausedByMission = true
                lastHeartbeatMs = System.currentTimeMillis()
                pauseAlarmSoundAndVibration()
                return START_STICKY
            }
            ACTION_RESUME_ALARM -> {
                isPausedByMission = false
                startAlarmSoundAndVibration()
                return START_STICKY
            }
            ACTION_PULSE_VIBRATE -> {
                pulseVibration()
                return START_STICKY
            }
            ACTION_MISSION_HEARTBEAT -> {
                lastHeartbeatMs = System.currentTimeMillis()
                return START_STICKY
            }
            ACTION_REASSERT_FOREGROUND -> {
                reassertForeground()
                return START_STICKY
            }
        }

        val alarmId = intent?.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L) ?: -1L
        val alarmTitle = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "Wake Up!"
        val resumedFromBoot = intent?.getBooleanExtra(EXTRA_RESUMED_FROM_BOOT, false) ?: false

        startForeground(NOTIFICATION_ID, buildNotification(alarmId, alarmTitle))

        acquireWakeLock()
        lastHeartbeatMs = System.currentTimeMillis()

        serviceScope.launch {
            soundUri = if (resumedFromBoot) {
                // Resuming after a reboot: Room may still be locked (credential-encrypted storage),
                // so read the mirrored config instead. Also leaves the original ring timestamp
                // alone, so repeatedly rebooting can't keep refreshing the staleness window.
                val active = ringStateStore.getActive()
                isStrictMode = active?.isStrict ?: true
                active?.soundUri ?: "default"
            } else {
                loadAlarmAndMarkRinging(alarmId)
            }

            if (isStrictMode) {
                claimAlarmVolume()
            }
            startAlarmSoundAndVibration()
            startMissionWatchdog()
        }

        return START_STICKY
    }

    /**
     * Re-posts the full-screen intent so the alarm screen comes back to the front. Used when the
     * user leaves via Home or swipes the task away — a background `startActivity` would be silently
     * dropped on Android 10+, but a full-screen-intent notification is the sanctioned path.
     */
    private fun reassertForeground() {
        val active = ringStateStore.getActive() ?: return
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, buildNotification(active.alarmId, active.label))
    }

    /**
     * Resumes the alarm if the mission stops reporting in.
     *
     * The walking mission mutes the alarm while the user is actually walking, and the rule that
     * resumes it when they stop lives in the ringing screen's ViewModel. If that screen is killed
     * while muted — task swiped away, process death — nothing would ever un-mute the alarm and the
     * user goes back to sleep. This watchdog lives in the service, so it outlives the screen.
     */
    private fun startMissionWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            while (isActive) {
                delay(WATCHDOG_POLL_MS)
                val silentFor = System.currentTimeMillis() - lastHeartbeatMs
                if (isPausedByMission && silentFor > HEARTBEAT_TIMEOUT_MS) {
                    isPausedByMission = false
                    startAlarmSoundAndVibration()
                    reassertForeground()
                }
            }
        }
    }

    /**
     * Loads the alarm's ring configuration and records that it is now ringing, so the mission
     * survives this process — or the whole device — being killed before it is completed.
     */
    private suspend fun loadAlarmAndMarkRinging(alarmId: Long): String {
        return try {
            val repository = AlarmRepository(AppDatabase.getInstance(applicationContext).alarmDao())
            val alarm = repository.getAlarmById(alarmId)
            if (alarm != null) {
                isStrictMode = alarm.isStrictMode
                ringStateStore.markRinging(
                    alarmId = alarm.id,
                    label = alarm.label,
                    soundUri = alarm.soundUri,
                    targetSteps = alarm.targetSteps,
                    isStrict = alarm.isStrictMode,
                    isVibrate = alarm.isVibrate,
                    stopInactivityTimeoutSec = alarm.stopInactivityTimeoutSec,
                    scheduledTimeMs = alarm.nextTriggerTimeMs
                )
            }
            alarm?.soundUri ?: "default"
        } catch (e: Exception) {
            e.printStackTrace()
            "default"
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "RepRise Alarm",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Full screen alarm notifications for RepRise exercise challenge"
                setSound(null, null)
                enableVibration(true)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(alarmId: Long, alarmTitle: String): Notification {
        val fullScreenIntent = Intent(this, AlarmActivity::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            alarmId.toInt(),
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("WAKE UP - $alarmTitle")
            .setContentText("Complete your exercise challenge to silence the alarm")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setOngoing(true)
            .setSound(null)
            .build()
    }

    private fun startAlarmSoundAndVibration() {
        requestAudioFocus()
        try {
            if (mediaPlayer == null) {
                mediaPlayer = try {
                    buildMediaPlayer(resolveSoundUri(soundUri))
                } catch (e: Exception) {
                    e.printStackTrace()
                    buildMediaPlayer(defaultAlarmUri())
                }
            } else if (mediaPlayer?.isPlaying == false) {
                mediaPlayer?.start()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        try {
            if (vibrator == null) {
                vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                    manager.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
            }

            val pattern = longArrayOf(0, 800, 400, 800, 400)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "RepRise:AlarmService"
            ).apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        wakeLock = null
    }

    /**
     * Holds the alarm stream at full volume for the duration of the ring, so volume-down can't be
     * used to quietly sleep through the mission. The user's original level is saved and restored
     * in [releaseAlarmVolume] — leaving someone permanently pinned at max volume is a bug.
     */
    private fun claimAlarmVolume() {
        try {
            if (savedAlarmVolume == null) {
                savedAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            }
            forceMaxAlarmVolume()

            if (volumeObserver == null) {
                val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        // Something turned the alarm stream down — put it back.
                        forceMaxAlarmVolume()
                    }
                }
                contentResolver.registerContentObserver(
                    Settings.System.CONTENT_URI,
                    true,
                    observer
                )
                volumeObserver = observer
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun forceMaxAlarmVolume() {
        try {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            if (audioManager.getStreamVolume(AudioManager.STREAM_ALARM) < max) {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun releaseAlarmVolume() {
        try {
            volumeObserver?.let { contentResolver.unregisterContentObserver(it) }
            volumeObserver = null
            savedAlarmVolume?.let {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, it, 0)
            }
            savedAlarmVolume = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** Takes exclusive audio focus so music or a video can't play over the alarm. */
    private fun requestAudioFocus() {
        try {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest
                    .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(attributes)
                    .build()
                audioFocusRequest = request
                audioManager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_ALARM,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun abandonAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun buildMediaPlayer(uri: Uri): MediaPlayer {
        return MediaPlayer().apply {
            setDataSource(applicationContext, uri)
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            isLooping = true
            prepare()
            start()
        }
    }

    private fun resolveSoundUri(uriString: String): Uri {
        if (uriString != "default") {
            try {
                return Uri.parse(uriString)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return defaultAlarmUri()
    }

    private fun defaultAlarmUri(): Uri {
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getActualDefaultRingtoneUri(applicationContext, RingtoneManager.TYPE_NOTIFICATION)
            ?: Settings.System.DEFAULT_NOTIFICATION_URI
    }

    private fun pauseAlarmSoundAndVibration() {
        try {
            mediaPlayer?.apply {
                if (isPlaying) pause()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        try {
            vibrator?.cancel()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopAlarm() {
        watchdogJob?.cancel()
        watchdogJob = null
        isPausedByMission = false

        try {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
            mediaPlayer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }

        try {
            vibrator?.cancel()
            vibrator = null
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Every guard acquired for this ring is unwound here, whatever route we took to stop —
        // mission completed, emergency escape, or the service being torn down.
        abandonAudioFocus()
        releaseAlarmVolume()
        releaseWakeLock()
    }

    private fun pulseVibration() {
        try {
            if (vibrator == null) {
                vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                    manager.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(180)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Swiping the app out of recents must not count as completing the mission. The ring state is
     * still on disk, so bring the alarm screen straight back rather than letting it die quietly.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (ringStateStore.isRinging()) {
            isPausedByMission = false
            startAlarmSoundAndVibration()
            reassertForeground()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopAlarm()
        serviceJob.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "reprise_alarm_channel"
        const val NOTIFICATION_ID = 2001
        const val ACTION_STOP_ALARM = "com.example.action.STOP_ALARM"
        const val ACTION_PAUSE_ALARM = "com.example.action.PAUSE_ALARM"
        const val ACTION_RESUME_ALARM = "com.example.action.RESUME_ALARM"
        const val ACTION_PULSE_VIBRATE = "com.example.action.PULSE_VIBRATE"
        const val ACTION_MISSION_HEARTBEAT = "com.example.action.MISSION_HEARTBEAT"
        const val ACTION_REASSERT_FOREGROUND = "com.example.action.REASSERT_FOREGROUND"

        /** Marks a start that is resuming an alarm interrupted by a reboot rather than a fresh ring. */
        const val EXTRA_RESUMED_FROM_BOOT = "extra_resumed_from_boot"

        private const val WATCHDOG_POLL_MS = 1000L

        /** How long the mission can go silent while muted before the alarm resumes on its own. */
        private const val HEARTBEAT_TIMEOUT_MS = 6000L

        /** Safety cap so a wake lock can never be leaked indefinitely. */
        private const val WAKE_LOCK_TIMEOUT_MS = 60 * 60 * 1000L

        /**
         * Restarts an alarm that was still ringing when the device went down. Safe to call before
         * the user has unlocked — the service reads its config from [RingStateStore], not Room.
         */
        fun resumeAfterBoot(context: Context, alarmId: Long, alarmTitle: String) {
            val intent = Intent(context, AlarmService::class.java).apply {
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmScheduler.EXTRA_ALARM_TITLE, alarmTitle)
                putExtra(EXTRA_RESUMED_FROM_BOOT, true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, AlarmService::class.java).apply {
                action = ACTION_STOP_ALARM
            }
            context.startService(intent)
        }

        fun pauseService(context: Context) {
            val intent = Intent(context, AlarmService::class.java).apply {
                action = ACTION_PAUSE_ALARM
            }
            context.startService(intent)
        }

        fun resumeService(context: Context) {
            val intent = Intent(context, AlarmService::class.java).apply {
                action = ACTION_RESUME_ALARM
            }
            context.startService(intent)
        }

        fun pulseVibrate(context: Context) {
            val intent = Intent(context, AlarmService::class.java).apply {
                action = ACTION_PULSE_VIBRATE
            }
            context.startService(intent)
        }

        /** Tells the service the mission is still being worked on, so its watchdog stays quiet. */
        fun sendHeartbeat(context: Context) {
            val intent = Intent(context, AlarmService::class.java).apply {
                action = ACTION_MISSION_HEARTBEAT
            }
            context.startService(intent)
        }

        /** Asks the service to bring the alarm screen back to the front. */
        fun reassertForeground(context: Context) {
            val intent = Intent(context, AlarmService::class.java).apply {
                action = ACTION_REASSERT_FOREGROUND
            }
            context.startService(intent)
        }
    }
}
