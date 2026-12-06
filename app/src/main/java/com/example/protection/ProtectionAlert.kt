package com.example.protection

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.preferences.AlarmEventLog

/** Loud warning when protection is on but its Accessibility service has been switched off. */
object ProtectionAlert {
    private const val CHANNEL_ID = "reprise_protection_channel"
    private const val NOTIFICATION_ID = 4001

    fun checkAndNotify(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val s = ProtectionSettings(context).current()
        if (!s.enabled || ShortFormBlockerService.isEnabled(context)) {
            nm.cancel(NOTIFICATION_ID)
            return
        }
        AlarmEventLog(context).add("WARNING: protection is ON but its Accessibility service is OFF")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Protection warnings", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            context, 4001,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        nm.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("RepRise protection is OFF")
                .setContentText("Turn the RepRise protection service back on in Accessibility.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(true)
                .setContentIntent(open)
                .build()
        )
    }
}
