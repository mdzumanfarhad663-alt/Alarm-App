package com.example.ui.screens.bedtime

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.bedtime.BedtimeConfig
import com.example.bedtime.BedtimePolicy
import com.example.bedtime.BedtimeScheduler
import com.example.bedtime.BedtimeSettings
import android.provider.Settings
import com.example.protection.RepRiseDeviceAdmin
import com.example.protection.ShortFormBlockerService
import com.example.protection.ShortFormDetector
import com.example.protection.ShortFormSettings
import com.example.ui.screens.reliability.ReliabilityChecks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private data class AppEntry(val pkg: String, val label: String)

/** Apps the user is likely to want at night, pre-selected the first time. */
private val SUGGESTED = setOf(
    "com.whatsapp", "com.whatsapp.w4b", "com.freelancer.android.messenger"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BedtimeScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { BedtimeSettings(context) }
    val apps = remember { launcherApps(context) }
    var config by remember {
        mutableStateOf(
            if (settings.isInitialized) settings.config
            else BedtimeConfig(allowedPackages = apps.map { it.pkg }.filter { it in SUGGESTED }.toSet())
        )
    }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }

    val lockedUntil = remember(refresh, config) {
        BedtimePolicy.settingsLockedUntilMs(System.currentTimeMillis(), TimeZone.getDefault(), settings.config)
    }
    val canEdit = lockedUntil == null
    val hasUsage = remember(refresh) { ReliabilityChecks.hasUsageAccess(context) }
    val hasOverlay = remember(refresh) { ReliabilityChecks.canDrawOverlays(context) }
    val adminOn = remember(refresh) { RepRiseDeviceAdmin.isActive(context) }
    val blockerOn = remember(refresh) { ShortFormBlockerService.isEnabled(context) }
    val shortForm = remember { ShortFormSettings(context) }

    fun save(new: BedtimeConfig) {
        if (!canEdit) return
        config = new
        settings.config = new
        BedtimeScheduler.ensure(context)
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Bedtime lock") },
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
            if (!canEdit) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        "Strict mode: settings are locked until " +
                            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(lockedUntil!!)) +
                            ". Go to sleep.",
                        modifier = Modifier.padding(16.dp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (!hasUsage || !hasOverlay) item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Two permissions are needed for the lock to work", fontWeight = FontWeight.Bold)
                        if (!hasUsage) Button(onClick = { ReliabilityChecks.openUsageAccess(context) }) {
                            Text("Allow Usage access (find RepRise)")
                        }
                        if (!hasOverlay) Button(onClick = { ReliabilityChecks.openOverlay(context) }) {
                            Text("Allow Display over other apps")
                        }
                    }
                }
            }

            item {
                SettingRow("Bedtime lock on", config.enabled, canEdit) { save(config.copy(enabled = it)) }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(enabled = canEdit, onClick = {
                        pickTime(context, config.startMinute) { save(config.copy(startMinute = it)) }
                    }) { Text("Starts ${formatMinute(config.startMinute)}") }
                    OutlinedButton(enabled = canEdit, onClick = {
                        pickTime(context, config.endMinute) { save(config.copy(endMinute = it)) }
                    }) { Text("Ends ${formatMinute(config.endMinute)}") }
                }
            }
            item {
                SettingRow("Strict mode (can't turn off once it starts)", config.strict, canEdit) {
                    save(config.copy(strict = it))
                }
            }
            if (config.strict) item {
                ChoiceRow("Locked for", listOf(30 to "30 min", 60 to "1 h", 120 to "2 h", 0 to "All night"),
                    config.strictMinutes, canEdit) { save(config.copy(strictMinutes = it)) }
            }
            item {
                SettingRow("Also block Settings & Security apps", config.blockSettings, canEdit) {
                    save(config.copy(blockSettings = it))
                }
            }
            item {
                ChoiceRow("Emergency passes per night", listOf(0 to "0", 1 to "1", 2 to "2", 3 to "3"),
                    config.emergencyPassesPerNight, canEdit) { save(config.copy(emergencyPassesPerNight = it)) }
            }
            item {
                ChoiceRow("Steps to walk for a pass", listOf(30 to "30", 50 to "50", 100 to "100"),
                    config.emergencySteps, canEdit) { save(config.copy(emergencySteps = it)) }
            }
            item {
                ChoiceRow("Minutes per pass", listOf(3 to "3", 5 to "5", 10 to "10"),
                    config.emergencyMinutes, canEdit) { save(config.copy(emergencyMinutes = it)) }
            }

            item {
                ProtectionCard(
                    title = "Uninstall protection",
                    on = adminOn,
                    body = "Stops RepRise being uninstalled. To remove it later, turn this off in " +
                        "Settings > Device admin apps (blocked during strict bedtime).",
                    buttonText = "Turn on",
                    onClick = { context.startActivity(RepRiseDeviceAdmin.enableIntent(context)) }
                )
            }
            item {
                ProtectionCard(
                    title = "Block Reels & Shorts",
                    on = blockerOn,
                    body = "YouTube, Instagram and Facebook stay usable; their Shorts/Reels are closed " +
                        "automatically. Turn on \"RepRise Reels & Shorts blocker\" in Accessibility " +
                        "(on Xiaomi: Settings > Additional settings > Accessibility > Downloaded apps). " +
                        "Blocked today: ${shortForm.blockedToday()}",
                    buttonText = "Open Accessibility settings",
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                )
            }
            item {
                Column {
                    for ((pkg, label) in listOf(
                        ShortFormDetector.YOUTUBE to "Block YouTube Shorts",
                        ShortFormDetector.INSTAGRAM to "Block Instagram Reels",
                        ShortFormDetector.FACEBOOK to "Block Facebook Reels (best effort)"
                    )) {
                        var on by remember(refresh) { mutableStateOf(shortForm.isBlocked(pkg)) }
                        SettingRow(label, on, canEdit) { on = it; shortForm.setBlocked(pkg, it) }
                    }
                    var onlyNight by remember(refresh) { mutableStateOf(shortForm.onlyDuringBedtime) }
                    SettingRow("Only during bedtime (off = all day)", onlyNight, canEdit) {
                        onlyNight = it; shortForm.onlyDuringBedtime = it
                    }
                }
            }

            item {
                Text("Apps allowed during bedtime", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text("Phone calls and SMS are always allowed.", fontSize = 12.sp)
            }
            items(apps, key = { it.pkg }) { app ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = app.pkg in config.allowedPackages,
                        enabled = canEdit,
                        onCheckedChange = { checked ->
                            val set = if (checked) config.allowedPackages + app.pkg else config.allowedPackages - app.pkg
                            save(config.copy(allowedPackages = set))
                        }
                    )
                    Text(app.label)
                }
            }
        }
    }
}

@Composable
private fun ProtectionCard(title: String, on: Boolean, body: String, buttonText: String, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$title: ${if (on) "ON" else "OFF"}", fontWeight = FontWeight.Bold)
            Text(body, fontSize = 13.sp)
            if (!on) Button(onClick = onClick) { Text(buttonText) }
        }
    }
}

@Composable
private fun SettingRow(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceRow(title: String, options: List<Pair<Int, String>>, selected: Int, enabled: Boolean, onPick: (Int) -> Unit) {
    Column {
        Text(title)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((value, label) in options) {
                FilterChip(selected = value == selected, enabled = enabled, onClick = { onPick(value) },
                    label = { Text(label) })
            }
        }
    }
}

private fun formatMinute(m: Int): String {
    val h = m / 60
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%d:%02d %s".format(h12, m % 60, if (h < 12) "AM" else "PM")
}

private fun pickTime(context: Context, current: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(context, { _, h, m -> onPicked(h * 60 + m) }, current / 60, current % 60, false).show()
}

private fun launcherApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.pkg != context.packageName }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}
