package com.example.ui.screens.test

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.RepRiseApp
import com.example.alarm.AlarmScheduler
import com.example.bedtime.BedtimeScheduler
import com.example.bedtime.BedtimeSettings
import com.example.data.model.AlarmItem
import com.example.data.preferences.AlarmEventLog
import com.example.protection.ProtectionPolicy
import com.example.protection.ProtectionSettings
import com.example.protection.ShortFormBlockerService
import com.example.protection.ShortFormDetector
import com.example.protection.ShortFormSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/** Short, self-ending tests. They only add restrictions, so they can't be used to escape. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestModeScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val bedtime = remember { BedtimeSettings(context) }
    val protection = remember { ProtectionSettings(context) }
    val testUntil = bedtime.config.testUntilMs
    val prot = protection.current(now)

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Test mode") },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )
    }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "Try every feature with short timers. Tests end by themselves and can only add " +
                        "restrictions, so they can't switch your real protection off.",
                    fontSize = 13.sp
                )
            }
            item {
                TestCard(
                    "1. Alarm in about 1 minute",
                    "Creates a one-time TEST alarm. Close the app and lock the screen, then wait. " +
                        "Walk the steps to stop it.",
                    "Start alarm test"
                ) {
                    scope.launch { createTestAlarm(context) }
                }
            }
            item {
                val left = ((testUntil - now) / 1000).coerceAtLeast(0)
                TestCard(
                    "2. Bedtime lock for 5 minutes",
                    if (left > 0) "Running: ${left / 60}:%02d left. Open YouTube or Facebook to see the lock; WhatsApp should still open.".format(left % 60)
                    else "Starts a strict 5-minute bedtime lock now, with your allowed apps.",
                    "Start 5-minute lock",
                    enabled = left == 0L
                ) {
                    val t = System.currentTimeMillis()
                    bedtime.config = bedtime.config.copy(testStartMs = t, testUntilMs = t + 5 * 60_000L)
                    BedtimeScheduler.ensure(context)
                    AlarmEventLog(context).add("TEST bedtime lock started (5 min)")
                }
            }
            item {
                val practiceLeft = ((prot.practiceUntilMs - now) / 1000).coerceAtLeast(0)
                val canStart = ProtectionPolicy.canStartPractice(prot, now) && practiceLeft == 0L
                TestCard(
                    "3. Settings protection practice (10 minutes)",
                    if (practiceLeft > 0)
                        "Running: ${practiceLeft / 60}:%02d left. Now try Settings > Apps > RepRise, or Display over other apps: you should be sent Home. Then go to Bedtime lock > Request unlock; after 1 minute the 15-minute window opens.".format(practiceLeft % 60)
                    else if (!canStart) "Your real protection is locked, so practice isn't needed."
                    else "Locks protection with a 1-minute wait instead of ${prot.delayHours} h. Needs the RepRise protection service ON in Accessibility.",
                    "Start practice",
                    enabled = canStart
                ) {
                    protection.state = protection.current().copy(
                        practiceUntilMs = System.currentTimeMillis() + ProtectionPolicy.PRACTICE_LENGTH_MS,
                        requestedAtMs = 0L
                    )
                    AlarmEventLog(context).add("TEST protection practice started (10 min)")
                }
            }
            item {
                val on = ShortFormBlockerService.isEnabled(context)
                TestCard(
                    "4. Reels & Shorts",
                    "Protection service: ${if (on) "ON" else "OFF"}. Blocked today: ${ShortFormSettings(context).blockedToday()}. " +
                        "Open Shorts in YouTube: it should close with a message." +
                        if (on) "" else "\n\n" + com.example.ui.screens.reliability.ReliabilityChecks.RESTRICTED_SETTINGS_HELP,
                    "Open YouTube"
                ) {
                    val launch = context.packageManager.getLaunchIntentForPackage(ShortFormDetector.YOUTUBE)
                    if (launch != null) context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    else Toast.makeText(context, "YouTube isn't installed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun TestCard(title: String, body: String, button: String, enabled: Boolean = true, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(body, fontSize = 13.sp)
            Button(onClick = onClick, enabled = enabled) { Text(button) }
        }
    }
}

private suspend fun createTestAlarm(context: Context) {
    val app = context.applicationContext as RepRiseApp
    // Next whole minute at least 45 s away.
    val cal = Calendar.getInstance().apply {
        add(Calendar.SECOND, 45)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.MINUTE, 1)
    }
    val alarm = AlarmItem(
        hour = cal.get(Calendar.HOUR_OF_DAY),
        minute = cal.get(Calendar.MINUTE),
        repeatDays = emptyList(),
        label = "TEST alarm",
        targetSteps = 20
    )
    val id = app.alarmRepository.saveAlarm(alarm)
    val saved = alarm.copy(id = id)
    val at = AlarmScheduler(context).scheduleAt(saved, cal.timeInMillis)
    app.alarmRepository.saveAlarm(saved.copy(nextTriggerTimeMs = at))
    AlarmEventLog(context).add("TEST alarm #$id set for ${AlarmEventLog.format(at)}")
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
        Toast.makeText(context, "Test alarm set for ${AlarmEventLog.format(at)}", Toast.LENGTH_LONG).show()
    }
}
