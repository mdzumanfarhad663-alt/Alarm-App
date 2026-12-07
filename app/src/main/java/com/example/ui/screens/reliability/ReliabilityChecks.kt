package com.example.ui.screens.reliability

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings

/** Status checks and settings shortcuts that decide whether alarms survive on real phones. */
object ReliabilityChecks {

    /** Android 13+ blocks Accessibility for apps installed from an APK until the user allows it. */
    const val RESTRICTED_SETTINGS_HELP =
        "Can't turn it on (\"For your security, this setting is currently unavailable\")? " +
            "1) Try to switch RepRise protection on in Accessibility once. " +
            "2) Tap 'Open RepRise app info', then the ⋮ menu (top-right) > 'Allow restricted settings', and confirm. " +
            "3) Go back to Accessibility > Downloaded apps > RepRise protection > On. " +
            "Do this before turning Settings protection on."

    val isXiaomi: Boolean
        get() = Build.MANUFACTURER.equals("Xiaomi", true) ||
            Build.BRAND.lowercase().let { it == "xiaomi" || it == "redmi" || it == "poco" }

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    fun notificationsEnabled(context: Context): Boolean =
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()

    fun canUseFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 ||
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).canUseFullScreenIntent()

    fun ignoresBatteryOptimizations(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .isIgnoringBatteryOptimizations(context.packageName)

    fun canDrawOverlays(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    @Suppress("DEPRECATION")
    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    // ---- Settings shortcuts (each falls back to the app's info page) ----

    fun openExactAlarm(context: Context) = open(context,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri(context)) else null)

    fun openNotifications(context: Context) = open(context,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) else null)

    fun openFullScreen(context: Context) = open(context,
        if (Build.VERSION.SDK_INT >= 34)
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri(context)) else null)

    @SuppressLint("BatteryLife")
    fun openBatteryExemption(context: Context) = open(context,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri(context)) else null)

    fun openOverlay(context: Context) = open(context,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri(context)) else null)

    fun openUsageAccess(context: Context) = open(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))

    fun openXiaomiAutostart(context: Context) = open(context,
        Intent().setComponent(ComponentName(
            "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")))

    fun openXiaomiBattery(context: Context) = open(context,
        Intent().setComponent(ComponentName(
            "com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"))
            .putExtra("package_name", context.packageName)
            .putExtra("package_label", "RepRise"))

    /** MIUI "Other permissions": show on lock screen, pop-up windows while in background. */
    fun openXiaomiOtherPermissions(context: Context) = open(context,
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName))

    fun openAppDetails(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri(context))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun pkgUri(context: Context) = Uri.parse("package:${context.packageName}")

    private fun open(context: Context, intent: Intent?) {
        if (intent != null) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
                // Not available on this phone/version: fall through.
            }
        }
        try {
            openAppDetails(context)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
