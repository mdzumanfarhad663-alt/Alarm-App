package com.example.bedtime

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Full-screen "go to sleep" cover drawn over blocked apps (plain Views: it lives in a Service). */
class BedtimeOverlay(
    private val context: Context,
    private val config: BedtimeConfig,
    private val windowType: Int? = null,
    private val onLaunchAllowed: () -> Unit
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: View? = null
    private var emergencyButton: Button? = null
    private var clock: TextView? = null

    fun show(passesLeft: Int) {
        if (root == null) {
            root = build()
            try {
                wm.addView(root, params())
            } catch (e: Exception) {
                e.printStackTrace()
                root = null
                return
            }
        }
        clock?.text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        emergencyButton?.apply {
            isEnabled = passesLeft > 0
            text = if (passesLeft > 0)
                "Emergency ${config.emergencyMinutes} min (walk ${config.emergencySteps} steps) • $passesLeft left"
            else "No emergency passes left tonight"
        }
    }

    fun hide() {
        root?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        root = null
    }

    private fun params(): WindowManager.LayoutParams {
        @Suppress("DEPRECATION")
        val type = windowType ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        ).apply { gravity = Gravity.CENTER }
    }

    private fun build(): View {
        val pad = (24 * context.resources.displayMetrics.density).toInt()
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad * 2, pad, pad)
            setBackgroundColor(Color.parseColor("#0B0F1A"))
        }

        clock = text("", 56f, true).also { column.addView(it) }
        column.addView(text("Bedtime. Put the phone down and sleep.", 20f, true))
        val endText = "%d:%02d".format(config.endMinute / 60, config.endMinute % 60)
        val endsText = if (BedtimePolicy.isTestActive(System.currentTimeMillis(), config))
            "TEST lock: ends by itself in a few minutes."
        else "Lock ends at $endText. Your phone keeps calls and the apps you allowed."
        column.addView(text(endsText, 15f, false))

        column.addView(text("Allowed apps", 16f, true).apply { setPadding(0, pad, 0, pad / 3) })
        val pm = context.packageManager
        val allowed = (config.allowedPackages + BedtimeLockService.defaultSystemApps(context))
            .mapNotNull { pkg ->
                val launch = pm.getLaunchIntentForPackage(pkg) ?: return@mapNotNull null
                val label = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }
                label to launch
            }
            .sortedBy { it.first.lowercase() }
        for ((label, launch) in allowed) {
            column.addView(Button(context).apply {
                text = label
                setOnClickListener {
                    onLaunchAllowed()
                    context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            })
        }

        emergencyButton = Button(context).apply {
            setOnClickListener {
                onLaunchAllowed()
                context.startActivity(
                    Intent(context, BedtimeEmergencyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        column.addView(emergencyButton)

        return object : ScrollView(context) {
            // Swallow Back so it can't dismiss the cover.
            override fun dispatchKeyEvent(event: KeyEvent): Boolean =
                if (event.keyCode == KeyEvent.KEYCODE_BACK) true else super.dispatchKeyEvent(event)
        }.apply {
            isFocusableInTouchMode = true
            setBackgroundColor(Color.parseColor("#0B0F1A"))
            addView(column)
        }
    }

    private fun text(value: String, sizeSp: Float, bold: Boolean) = TextView(context).apply {
        text = value
        textSize = sizeSp
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, 8, 0, 8)
    }

}
