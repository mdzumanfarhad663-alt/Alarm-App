package com.example.protection

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.data.preferences.AlarmEventLog

/** Active device admin = Android refuses to uninstall the app until it is switched off. */
class RepRiseDeviceAdmin : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        AlarmEventLog(context).add("Uninstall protection ON")
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Turning this off lets RepRise be uninstalled, and your bedtime lock with it. Are you sure?"

    override fun onDisabled(context: Context, intent: Intent) {
        AlarmEventLog(context).add("Uninstall protection OFF")
    }

    companion object {
        fun component(context: Context) = ComponentName(context, RepRiseDeviceAdmin::class.java)

        fun isActive(context: Context): Boolean =
            (context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager)
                .isAdminActive(component(context))

        fun enableIntent(context: Context): Intent =
            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(context))
                .putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Stops RepRise being uninstalled to escape the bedtime lock. No other powers are used."
                )
    }
}
