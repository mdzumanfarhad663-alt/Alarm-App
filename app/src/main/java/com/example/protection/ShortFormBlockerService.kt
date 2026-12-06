package com.example.protection

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.example.bedtime.BedtimePolicy
import com.example.bedtime.BedtimeSettings
import java.util.TimeZone

/** Presses Back whenever a Reels/Shorts player opens in YouTube, Instagram or Facebook. */
class ShortFormBlockerService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastCheckMs = 0L
    private var lastToastMs = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in ShortFormDetector.PACKAGES) return
        val now = System.currentTimeMillis()
        if (now - lastCheckMs < 300) return
        lastCheckMs = now

        val settings = ShortFormSettings(this)
        if (!settings.isBlocked(pkg)) return
        if (settings.onlyDuringBedtime &&
            BedtimePolicy.activeWindowStartMs(now, TimeZone.getDefault(), BedtimeSettings(this).config) == null
        ) return

        if (isOnShortForm(pkg)) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            settings.recordBlock()
            if (now - lastToastMs > 3_000) {
                lastToastMs = now
                Toast.makeText(this, "Reels/Shorts are blocked by RepRise", Toast.LENGTH_SHORT).show()
            }
            // Some players need a second Back (e.g. Shorts opened from the home feed).
            handler.postDelayed({ if (isOnShortForm(pkg)) performGlobalAction(GLOBAL_ACTION_BACK) }, 500)
        }
    }

    private fun isOnShortForm(pkg: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != pkg) return false
        val ids = HashSet<String>()
        val descs = ArrayList<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 400) {
            val node = queue.removeFirst()
            visited++
            node.viewIdResourceName?.let { ids += it }
            node.contentDescription?.let { descs += it.toString() }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return ShortFormDetector.isShortForm(pkg, ids, descs)
    }

    override fun onInterrupt() = Unit

    companion object {
        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val me = ComponentName(context, ShortFormBlockerService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
