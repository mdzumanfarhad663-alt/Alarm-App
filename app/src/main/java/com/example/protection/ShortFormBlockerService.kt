package com.example.protection

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.example.bedtime.BedtimeLockService
import com.example.bedtime.BedtimeOverlay
import com.example.bedtime.BedtimePolicy
import com.example.bedtime.BedtimeSettings
import com.example.data.preferences.AlarmEventLog
import java.util.TimeZone

/**
 * RepRise protection service (Accessibility):
 *  1. Settings guard: while protection is locked, leaves Settings pages that could switch
 *     RepRise off (Android hides normal overlays there, but Accessibility can still act).
 *  2. Bedtime cover: drawn as an accessibility overlay, so it doesn't need the
 *     "Display over other apps" permission and reacts to app switches instantly.
 *  3. Reels/Shorts blocker.
 */
class ShortFormBlockerService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastShortCheckMs = 0L
    private var lastGuardMs = 0L
    private var lastToastMs = 0L
    private var foregroundPkg: String? = null
    private var overlay: BedtimeOverlay? = null
    private var extraAllowed: Set<String> = emptySet()

    private val bedtimeTick = object : Runnable {
        override fun run() {
            updateBedtimeCover()
            handler.postDelayed(this, 2_000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        extraAllowed = BedtimeLockService.defaultSystemApps(this)
        handler.post(bedtimeTick)
        AlarmEventLog(this).add("Protection service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val eventPkg = event.packageName?.toString() ?: return
        if (eventPkg == packageName) return // our own cover / screens

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val active = rootInActiveWindow?.packageName?.toString()
            foregroundPkg = active ?: eventPkg
            updateBedtimeCover()
        }

        val now = System.currentTimeMillis()
        if (eventPkg in ProtectionGuard.GUARDED_PACKAGES) {
            if (now - lastGuardMs >= 250) {
                lastGuardMs = now
                guardSettings(eventPkg, event)
            }
            return
        }
        if (eventPkg in ShortFormDetector.PACKAGES && now - lastShortCheckMs >= 300) {
            lastShortCheckMs = now
            blockShortForm(eventPkg, now)
        }
    }

    // ---- 1. Settings guard ----
    private fun guardSettings(pkg: String, event: AccessibilityEvent) {
        if (!ProtectionSettings(this).isLocked()) return
        val texts = ArrayList<String>()
        event.text?.forEach { texts += it.toString() }
        collect(pkg, ids = null, texts = texts)
        if (ProtectionGuard.isProtectedScreen(pkg, texts)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            toast("Protected by RepRise. Request unlock in the app first.")
            AlarmEventLog(this).add("Guard: left a protected Settings page ($pkg)")
        }
    }

    // ---- 2. Bedtime cover ----
    private fun updateBedtimeCover() {
        val config = BedtimeSettings(this).config
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault()
        val settings = BedtimeSettings(this)
        val block = BedtimePolicy.shouldBlock(
            now, tz, foregroundPkg, config, settings.runtime, packageName, extraAllowed
        )
        if (block) {
            if (overlay == null) {
                overlay = BedtimeOverlay(
                    this, config,
                    windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    onLaunchAllowed = { overlay?.hide() }
                )
            }
            overlay?.show(BedtimePolicy.passesLeft(now, tz, config, settings.runtime))
        } else {
            overlay?.hide()
            overlay = null
        }
    }

    // ---- 3. Reels / Shorts ----
    private fun blockShortForm(pkg: String, now: Long) {
        val settings = ShortFormSettings(this)
        if (!settings.isBlocked(pkg)) return
        if (settings.onlyDuringBedtime &&
            BedtimePolicy.activeWindowStartMs(now, TimeZone.getDefault(), BedtimeSettings(this).config) == null
        ) return

        if (isOnShortForm(pkg)) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            settings.recordBlock()
            toast("Reels/Shorts are blocked by RepRise")
            // Some players need a second Back (e.g. Shorts opened from the home feed).
            handler.postDelayed({ if (isOnShortForm(pkg)) performGlobalAction(GLOBAL_ACTION_BACK) }, 500)
        }
    }

    private fun isOnShortForm(pkg: String): Boolean {
        val ids = HashSet<String>()
        val descs = ArrayList<String>()
        if (!collect(pkg, ids, descs)) return false
        return ShortFormDetector.isShortForm(pkg, ids, descs)
    }

    /** BFS over the active window (capped). Returns false if another app is in front. */
    private fun collect(pkg: String, ids: MutableSet<String>?, texts: MutableList<String>): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != pkg) return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 500) {
            val node = queue.removeFirst()
            visited++
            if (ids != null) node.viewIdResourceName?.let { ids += it }
            node.text?.let { texts += it.toString() }
            node.contentDescription?.let { texts += it.toString() }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return true
    }

    private fun toast(msg: String) {
        val now = System.currentTimeMillis()
        if (now - lastToastMs < 3_000) return
        lastToastMs = now
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        overlay?.hide()
        overlay = null
        instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: ShortFormBlockerService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val me = ComponentName(context, ShortFormBlockerService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
