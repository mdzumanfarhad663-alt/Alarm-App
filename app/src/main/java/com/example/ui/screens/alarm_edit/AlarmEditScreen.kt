package com.example.ui.screens.alarm_edit

import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.PowerMenuGuardService
import com.example.data.model.ExerciseType
import com.example.data.model.MissionType
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditScreen(
    viewModel: AlarmEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    var showTimePicker by remember { mutableStateOf(false) }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val pickedUri: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            viewModel.updateSoundUri(pickedUri?.toString() ?: "default")
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (uiState.alarmId == 0L) "Create Alarm" else "Edit Alarm",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        onClick = { viewModel.saveAlarm() },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonOrange),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("save_alarm_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 40.dp)
        ) {
            // Time Display Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { showTimePicker = true },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val formattedTime = com.example.ui.components.formatTime(uiState.hour, uiState.minute)
                        Text(
                            text = formattedTime,
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonOrange
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap to change alarm time",
                            fontSize = 13.sp,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Alarm Name Label
            item {
                OutlinedTextField(
                    value = uiState.label,
                    onValueChange = { viewModel.updateLabel(it) },
                    label = { Text("Alarm Name") },
                    placeholder = { Text("e.g. Morning Alarm") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alarm_name_input"),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonOrange,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )
            }

            // Alarm Sound Picker
            item {
                AlarmSoundCard(
                    soundUri = uiState.soundUri,
                    onPickSound = {
                        val existingUri = if (uiState.soundUri != "default") {
                            Uri.parse(uiState.soundUri)
                        } else {
                            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        }
                        val pickerIntent = android.content.Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
                        }
                        ringtonePickerLauncher.launch(pickerIntent)
                    }
                )
            }

            // Repeat Days Selector
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Repeat Days",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                            for (i in 1..7) {
                                val isSelected = uiState.repeatDays.contains(i)
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) NeonOrange else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .clickable { viewModel.toggleRepeatDay(i) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = days[i - 1].take(2),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Wake-Up Mission Title
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DirectionsWalk, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Walking Mission",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Walk required steps to permanently silence the alarm",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            // Walking Mission Settings
            item {
                TargetStepSliderCard(
                    title = "Target Steps",
                    value = uiState.targetSteps,
                    accentColor = NeonCyan,
                    onValueChange = { viewModel.updateTargetSteps(it) }
                )
            }

            item {
                InactivityTimeoutCard(
                    valueSec = uiState.stopInactivityTimeoutSec,
                    onValueChange = { viewModel.updateStopInactivityTimeoutSec(it) }
                )
            }

            // Strict Mode & Snooze Options
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = NeonOrange, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "STRICT MODE",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Requires completing mission before alarm silences",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = uiState.isStrictMode,
                                onCheckedChange = { viewModel.updateStrictMode(it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = NeonOrange)
                            )
                        }

                        if (uiState.isStrictMode) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Volume keys and the Home button won't silence this alarm, " +
                                        "and if you restart your phone it picks up where it left off.",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "A forced power-off can't be blocked by any app — but it won't help you either.",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = NeonOrange
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            PowerMenuGuardRow()
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outline)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Allow One 5-Min Snooze",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Off by default in strict wake-up mode",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                            Switch(
                                checked = uiState.allowSnooze,
                                onCheckedChange = { viewModel.updateAllowSnooze(it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = NeonCyan)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = uiState.hour,
            initialMinute = uiState.minute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateTime(timePickerState.hour, timePickerState.minute)
                    showTimePicker = false
                }) {
                    Text("OK", color = NeonOrange, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
            text = {
                TimePicker(state = timePickerState)
            }
        )
    }
}

/**
 * Offers the optional power-menu guard. Deliberately presented as an extra rather than a
 * requirement — Strict Mode is fully functional without it, and it needs a permission that can only
 * be granted from system settings.
 */
@Composable
fun PowerMenuGuardRow() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isGuardEnabled by remember { mutableStateOf(PowerMenuGuardService.isEnabled(context)) }

    // The user grants this in system settings, so re-check whenever we come back to this screen.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isGuardEnabled = PowerMenuGuardService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = !isGuardEnabled) {
                PowerMenuGuardService.openAccessibilitySettings(context)
            }
            .padding(12.dp)
            .testTag("power_menu_guard_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isGuardEnabled) Icons.Default.Check else Icons.Default.PowerSettingsNew,
            contentDescription = null,
            tint = if (isGuardEnabled) NeonCyan else NeonOrange,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Block the power menu",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (isGuardEnabled) {
                    "Active while a Strict Mode alarm rings"
                } else {
                    "Optional — needs permission in Accessibility settings"
                },
                fontSize = 12.sp,
                color = TextSecondary
            )
        }
        if (!isGuardEnabled) {
            Text(
                text = "Set up",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = NeonOrange
            )
        }
    }
}

@Composable
fun AlarmSoundCard(
    soundUri: String,
    onPickSound: () -> Unit
) {
    val context = LocalContext.current
    val soundName = remember(soundUri) {
        try {
            if (soundUri == "default") {
                "Default Alarm Sound"
            } else {
                RingtoneManager.getRingtone(context, Uri.parse(soundUri))?.getTitle(context)
                    ?: "Default Alarm Sound"
            }
        } catch (e: Exception) {
            "Default Alarm Sound"
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onPickSound)
            .testTag("alarm_sound_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.MusicNote, contentDescription = null, tint = NeonOrange, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Alarm Sound",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = soundName,
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            }
            Text(
                text = "Change",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = NeonOrange
            )
        }
    }
}

@Composable
fun TargetStepSliderCard(
    title: String,
    value: Int,
    accentColor: androidx.compose.ui.graphics.Color,
    onValueChange: (Int) -> Unit
) {
    val presets = remember { listOf(20, 50, 100, 150, 200) }
    var isCustomSelected by remember(value) { mutableStateOf(!presets.contains(value)) }
    var customText by remember(value) { mutableStateOf(value.toString()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$value STEPS",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Presets row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    val isSelected = !isCustomSelected && value == preset
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            isCustomSelected = false
                            errorMessage = null
                            onValueChange(preset)
                        },
                        label = { Text("$preset", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accentColor,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }

                FilterChip(
                    selected = isCustomSelected,
                    onClick = {
                        isCustomSelected = true
                        customText = value.toString()
                    },
                    label = { Text("CUSTOM", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accentColor,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
            }

            if (isCustomSelected) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = customText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() }) {
                            customText = input
                            if (input.isEmpty()) {
                                errorMessage = "Step count cannot be empty"
                            } else {
                                val parsed = input.toIntOrNull()
                                if (parsed == null || parsed == 0) {
                                    errorMessage = "Step count cannot be 0"
                                } else if (parsed < 10) {
                                    errorMessage = "Minimum target is 10 steps"
                                } else if (parsed > 5000) {
                                    errorMessage = "Maximum target is 5000 steps"
                                } else {
                                    errorMessage = null
                                    onValueChange(parsed)
                                }
                            }
                        }
                    },
                    label = { Text("Custom Steps (10 - 5000)") },
                    placeholder = { Text("e.g. 350") },
                    isError = errorMessage != null,
                    supportingText = {
                        if (errorMessage != null) {
                            Text(errorMessage!!, color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Enter target steps between 10 and 5000")
                        }
                    },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_step_input"),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    )
                )
            }
        }
    }
}

@Composable
fun InactivityTimeoutCard(
    valueSec: Int,
    onValueChange: (Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Resume Alarm If Stopped",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$valueSec Seconds",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = NeonOrange
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "If user stops stepping for this long before target, alarm resumes ringing.",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val timeoutOptions = listOf(3, 4, 5, 7)
                timeoutOptions.forEach { sec ->
                    val isSelected = valueSec == sec
                    FilterChip(
                        selected = isSelected,
                        onClick = { onValueChange(sec) },
                        label = { Text("${sec}s", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonOrange,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }
        }
    }
}
