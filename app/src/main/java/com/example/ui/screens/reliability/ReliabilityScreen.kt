package com.example.ui.screens.reliability

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.RepRiseApp
import com.example.data.preferences.AlarmEventLog

private data class CheckItem(
    val title: String,
    val why: String,
    val ok: Boolean?,          // null = can't be detected; user confirms manually
    val manualKey: String? = null,
    val open: (Context) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReliabilityScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("reprise_reliability", Context.MODE_PRIVATE) }
    var refresh by remember { mutableIntStateOf(0) }
    var showLog by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }

    val items = remember(refresh) {
        buildList {
            add(CheckItem("Exact alarms allowed", "Without it Android may delay the alarm by many minutes.",
                ReliabilityChecks.canScheduleExact(context), open = ReliabilityChecks::openExactAlarm))
            add(CheckItem("Notifications on", "The ringing alarm runs as a notification.",
                ReliabilityChecks.notificationsEnabled(context), open = ReliabilityChecks::openNotifications))
            add(CheckItem("Full-screen alarm allowed", "Lets the alarm screen open over the lock screen.",
                ReliabilityChecks.canUseFullScreen(context), open = ReliabilityChecks::openFullScreen))
            add(CheckItem("Battery: unrestricted", "Stops Android putting the app to sleep at night.",
                ReliabilityChecks.ignoresBatteryOptimizations(context), open = ReliabilityChecks::openBatteryExemption))
            add(CheckItem("RepRise protection ON (Accessibility)",
                "Needed for the bedtime lock, Reels/Shorts blocking and Settings protection. " +
                    ReliabilityChecks.RESTRICTED_SETTINGS_HELP,
                com.example.protection.ShortFormBlockerService.isEnabled(context),
                open = ReliabilityChecks::openAppDetails))
            add(CheckItem("Uninstall protection", "Stops the app (and your alarms/bedtime lock) being uninstalled on impulse.",
                com.example.protection.RepRiseDeviceAdmin.isActive(context),
                open = { it.startActivity(com.example.protection.RepRiseDeviceAdmin.enableIntent(it)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }))
            if (ReliabilityChecks.isXiaomi) {
                add(CheckItem("Xiaomi: Autostart ON",
                    "MOST IMPORTANT. Without Autostart, MIUI/HyperOS blocks the alarm when the app is not open. Turn RepRise ON.",
                    null, "xiaomi_autostart", ReliabilityChecks::openXiaomiAutostart))
                add(CheckItem("Xiaomi: Battery saver = No restrictions",
                    "In App battery saver, choose 'No restrictions' for RepRise.",
                    null, "xiaomi_battery", ReliabilityChecks::openXiaomiBattery))
                add(CheckItem("Xiaomi: Other permissions",
                    "Allow 'Show on lock screen' and 'Display pop-up windows while running in the background'.",
                    null, "xiaomi_other", ReliabilityChecks::openXiaomiOtherPermissions))
                add(CheckItem("Xiaomi: Lock app in Recents",
                    "Open Recents, long-press RepRise and tap the lock, so 'Clear all' doesn't kill it.",
                    null, "xiaomi_lock_recents", { }))
            }
        }
    }
    val doneCount = items.count { it.ok ?: prefs.getBoolean(it.manualKey, false) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Alarm health check") },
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
                    "$doneCount of ${items.size} done. Finish every item so the alarm rings every morning.",
                    fontWeight = FontWeight.Bold
                )
            }
            items(items) { item ->
                var manualDone by remember(refresh) {
                    mutableStateOf(item.manualKey?.let { prefs.getBoolean(it, false) } ?: false)
                }
                val ok = item.ok ?: manualDone
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (ok) "✓" else "!",
                                color = if (ok) Color(0xFF2E7D32) else Color(0xFFC62828),
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                            Text(item.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        }
                        Text(item.why, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            if (item.manualKey != "xiaomi_lock_recents") {
                                Button(onClick = { item.open(context) }) { Text(if (ok) "Open again" else "Fix now") }
                            }
                            if (item.manualKey != null) {
                                Checkbox(checked = manualDone, onCheckedChange = {
                                    manualDone = it
                                    prefs.edit().putBoolean(item.manualKey, it).apply()
                                    refresh++
                                })
                                Text("I've done this", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = {
                    (context.applicationContext as RepRiseApp).runHealthCheck("manual check")
                    showLog = true
                    refresh++
                }) { Text("Re-arm alarms now & show alarm log") }
            }
            if (showLog) {
                val entries = AlarmEventLog(context).entries()
                item { Text("Alarm log (newest first)", fontWeight = FontWeight.Bold) }
                if (entries.isEmpty()) item { Text("No events yet.", fontSize = 13.sp) }
                items(entries) { Text(it, fontSize = 12.sp) }
            }
        }
    }
}
