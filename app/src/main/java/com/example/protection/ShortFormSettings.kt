package com.example.protection

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ShortFormSettings(context: Context) {
    private val prefs = context.getSharedPreferences("reprise_short_form", Context.MODE_PRIVATE)

    fun isBlocked(pkg: String): Boolean = prefs.getBoolean("block_$pkg", true)
    fun setBlocked(pkg: String, value: Boolean) = prefs.edit().putBoolean("block_$pkg", value).apply()

    /** true = only during the bedtime window; false = all day. */
    var onlyDuringBedtime: Boolean
        get() = prefs.getBoolean("only_bedtime", false)
        set(v) { prefs.edit().putBoolean("only_bedtime", v).apply() }

    fun blockedToday(): Int = prefs.getInt("count_${today()}", 0)

    fun recordBlock() {
        val key = "count_${today()}"
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }

    private fun today() = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
}
