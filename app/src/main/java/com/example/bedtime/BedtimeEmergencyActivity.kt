package com.example.bedtime

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sensor.walking.WalkingMissionController
import com.example.sensor.walking.WalkingSensorManager
import com.example.sensor.walking.WalkingState
import com.example.ui.theme.RepRiseTheme
import java.util.TimeZone

/** Walk N steps to earn a few minutes of free phone use during the bedtime lock. */
class BedtimeEmergencyActivity : ComponentActivity() {
    private val controller = WalkingMissionController()
    private lateinit var sensors: WalkingSensorManager
    private val steps = mutableStateOf(0)
    private val message = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = BedtimeSettings(this)
        val config = settings.config
        val now = System.currentTimeMillis()
        val passes = BedtimePolicy.passesLeft(now, TimeZone.getDefault(), config, settings.runtime)

        sensors = WalkingSensorManager(this, controller)
        if (passes > 0) {
            controller.startMission(config.emergencySteps, 30)
            controller.onProgressUpdated = { steps.value = it.currentSteps }
            controller.onStateChanged = { state ->
                if (state == WalkingState.COMPLETED) {
                    sensors.stopListening()
                    val granted = BedtimePolicy.grantEmergencyPass(
                        System.currentTimeMillis(), TimeZone.getDefault(), settings.config, settings.runtime
                    )
                    if (granted != null) {
                        settings.runtime = granted
                        message.value = "Done. You have ${config.emergencyMinutes} minutes."
                    } else {
                        message.value = "No pass available."
                    }
                    finish()
                }
            }
            sensors.initAndStartListening()
            message.value = "Walk ${config.emergencySteps} steps for ${config.emergencyMinutes} free minutes."
        } else {
            message.value = "No emergency passes left tonight. Go to sleep."
        }

        setContent {
            RepRiseTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val current by steps
                    val msg by message
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(msg, fontSize = 18.sp, textAlign = TextAlign.Center)
                        if (passes > 0) {
                            Text("$current / ${config.emergencySteps}", fontSize = 48.sp, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(
                                progress = { (current.toFloat() / config.emergencySteps).coerceIn(0f, 1f) }
                            )
                            Text("Shaking the phone doesn't count.", fontSize = 13.sp)
                        }
                        OutlinedButton(onClick = { finish() }) { Text("Cancel") }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        sensors.stopListening()
        super.onDestroy()
    }
}
