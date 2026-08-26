package com.example.alarm.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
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
import kotlinx.coroutines.launch

class AlarmService : Service() {
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var soundUri: String = "default"
    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private val ringStateStore by lazy { RingStateStore(applicationContext) }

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
                pauseAlarmSoundAndVibration()
                return START_STICKY
            }
            ACTION_RESUME_ALARM -> {
                startAlarmSoundAndVibration()
                return START_STICKY
            }
            ACTION_PULSE_VIBRATE -> {
                pulseVibration()
                return START_STICKY
            }
        }

        val alarmId = intent?.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L) ?: -1L
        val alarmTitle = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "Wake Up!"
        val resumedFromBoot = intent?.getBooleanExtra(EXTRA_RESUMED_FROM_BOOT, false) ?: false

        startForeground(NOTIFICATION_ID, buildNotification(alarmId, alarmTitle))

        serviceScope.launch {
            soundUri = if (resumedFromBoot) {
                // Resuming after a reboot: Room may still be locked (credential-encrypted storage),
                // so read the mirrored config instead. Also leaves the original ring timestamp
                // alone, so repeatedly rebooting can't keep refreshing the staleness window.
                ringStateStore.getActive()?.soundUri ?: "default"
            } else {
                loadAlarmAndMarkRinging(alarmId)
            }
            startAlarmSoundAndVibration()
        }

        return START_STICKY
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

        /** Marks a start that is resuming an alarm interrupted by a reboot rather than a fresh ring. */
        const val EXTRA_RESUMED_FROM_BOOT = "extra_resumed_from_boot"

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
    }
}
