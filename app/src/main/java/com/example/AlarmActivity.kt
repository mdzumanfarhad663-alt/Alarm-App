package com.example

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.alarm.AlarmScheduler
import com.example.ui.screens.alarm_ring.AlarmRingingScreen
import com.example.ui.screens.alarm_ring.AlarmRingingViewModel
import com.example.ui.theme.RepRiseTheme

class AlarmActivity : ComponentActivity() {

    private lateinit var viewModel: AlarmRingingViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        turnScreenOnAndShowOnKeyguard()

        val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
        val app = application as RepRiseApp

        val factory = AlarmRingingViewModel.Factory(
            context = applicationContext,
            alarmId = alarmId,
            alarmRepository = app.alarmRepository,
            historyRepository = app.historyRepository
        )
        viewModel = ViewModelProvider(this, factory)[AlarmRingingViewModel::class.java]

        // Strict Mode: Intercept Back button so user cannot back out of ringing alarm
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Do nothing to prevent back button from bypassing the exercise challenge
            }
        })

        setContent {
            RepRiseTheme {
                AlarmRingingScreen(
                    viewModel = viewModel,
                    onDismissActivity = { finish() }
                )
            }
        }
    }

    /**
     * Swallows the hardware keys that would otherwise silence the alarm without doing the mission.
     *
     * Note the power button is absent on purpose: `KEYCODE_POWER` is consumed by the system and
     * never dispatched to an app, so there is nothing to intercept here. A power-off is handled by
     * resuming the alarm on the next boot instead.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (isMuteKey(keyCode) && viewModel.isStrictModeActive()) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (isMuteKey(keyCode) && viewModel.isStrictModeActive()) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun isMuteKey(keyCode: Int): Boolean = keyCode in MUTE_KEYS

    /**
     * Fires when the user leaves via Home or the app switcher. The mission isn't done, so ask the
     * service to bring the alarm screen back.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!isFinishing) {
            viewModel.onUserTriedToLeave()
        }
    }

    private fun turnScreenOnAndShowOnKeyguard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            keyguardManager.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        private val MUTE_KEYS = setOf(
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_CAMERA
        )
    }
}
