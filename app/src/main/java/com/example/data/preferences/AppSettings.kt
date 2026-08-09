package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences

class AppSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("reprise_settings", Context.MODE_PRIVATE)

    var isTestingModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_TESTING_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_TESTING_MODE, value).apply()

    var showDebugOverlay: Boolean
        get() = prefs.getBoolean(KEY_DEBUG_OVERLAY, false)
        set(value) = prefs.edit().putBoolean(KEY_DEBUG_OVERLAY, value).apply()

    companion object {
        private const val KEY_TESTING_MODE = "testing_mode_enabled"
        private const val KEY_DEBUG_OVERLAY = "debug_overlay_enabled"
    }
}
