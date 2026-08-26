package com.example.alarm

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import com.example.data.preferences.RingStateStore

/**
 * Dismisses the system power menu while a strict-mode alarm is ringing.
 *
 * This is the only mechanism available to an ordinary app that can actually close the power menu —
 * `KEYCODE_POWER` is never dispatched to apps, and `ACTION_CLOSE_SYSTEM_DIALOGS` was restricted in
 * API 31. It is genuinely limited:
 *
 * - It cannot stop a forced shutdown (holding power for ~10 seconds), which is handled below the
 *   OS. That case is covered by resuming the alarm on the next boot instead.
 * - The user must enable it by hand in Settings → Accessibility; it cannot be granted in-app.
 * - Google Play restricts accessibility APIs to accessibility purposes, so shipping this on Play
 *   carries real policy risk. It is an optional enhancement and nothing depends on it.
 *
 * The guard is hard-gated on an alarm actually ringing in strict mode. If that gate ever leaked it
 * would eat the user's power menu permanently, which is why it is the very first thing checked.
 */
class PowerMenuGuardService : AccessibilityService() {

    private val ringStateStore by lazy { RingStateStore(applicationContext) }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Gate first, always. Everything below is inert unless a strict alarm is mid-ring.
        val active = ringStateStore.getActive() ?: return
        if (!active.isStrict) return

        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (event.packageName != SYSTEM_UI_PACKAGE) return

        if (isPowerMenu(event.className)) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    override fun onInterrupt() = Unit

    /**
     * The power dialog's class name differs across OEM skins (AOSP's GlobalActionsDialog and
     * GlobalActionsDialogLite, Samsung's power menu, MIUI's variants), so match on substrings
     * rather than an exact list. Coverage is best-effort; an unrecognised skin simply means the
     * menu opens as normal.
     */
    private fun isPowerMenu(className: CharSequence?): Boolean {
        if (TextUtils.isEmpty(className)) return false
        val name = className.toString().lowercase()
        return POWER_MENU_MARKERS.any { name.contains(it) }
    }

    companion object {
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        private val POWER_MENU_MARKERS = listOf(
            "globalactions",
            "powermenu",
            "poweroff",
            "shutdown"
        )

        /**
         * Whether the user has enabled this service. There is no way to turn it on programmatically
         * — [openAccessibilitySettings] is the only route.
         */
        fun isEnabled(context: Context): Boolean {
            return try {
                val enabledServices = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                val target = "${context.packageName}/${PowerMenuGuardService::class.java.name}"
                enabledServices.split(':').any { it.equals(target, ignoreCase = true) }
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

        fun openAccessibilitySettings(context: Context) {
            try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
