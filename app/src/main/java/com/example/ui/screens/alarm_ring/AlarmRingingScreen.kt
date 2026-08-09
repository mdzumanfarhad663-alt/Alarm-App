package com.example.ui.screens.alarm_ring

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.MissionType
import com.example.sensor.walking.WalkingSensorType
import com.example.sensor.walking.WalkingState
import com.example.ui.components.formatTime
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale

@Composable
fun AlarmRingingScreen(
    viewModel: AlarmRingingViewModel,
    onDismissActivity: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        when (uiState.stage) {
            RingStage.SUCCESS_SUMMARY -> {
                SuccessSummaryStage(
                    missionType = uiState.missionType,
                    stepsDone = uiState.walkingUiModel.currentSteps,
                    targetSteps = uiState.walkingUiModel.targetSteps,
                    pushupsDone = uiState.pushupsDone,
                    squatsDone = uiState.squatsDone,
                    durationSeconds = uiState.durationSeconds,
                    onFinish = onDismissActivity
                )
            }
            else -> {
                WalkingMissionStage(
                    uiState = uiState,
                    onEmergencyEscape = { viewModel.executeEmergencyEscape() }
                )
            }
        }
    }
}

@Composable
fun WalkingMissionStage(
    uiState: AlarmRingingUiState,
    onEmergencyEscape: () -> Unit
) {
    val context = LocalContext.current
    var currentTimeString by remember { mutableStateOf("") }

    var hasPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION
                ) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasPermission = isGranted
    }

    LaunchedEffect(Unit) {
        while (true) {
            val cal = Calendar.getInstance()
            currentTimeString = formatTime(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
            delay(1000)
        }
    }

    val walkingModel = uiState.walkingUiModel

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Time & Label Header
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text(
                text = "WALKING MISSION",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                color = NeonCyan
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = currentTimeString.ifEmpty { "07:00 AM" },
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = uiState.alarmItem?.label ?: "Morning Alarm",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Status Badge & Instructions Card
        val (badgeColor, badgeText, headlineText, bodyText) = when (walkingModel.state) {
            WalkingState.WALKING -> Quadruple(
                SuccessGreen,
                "● ALARM SILENT (ACTIVELY WALKING)",
                "KEEP MOVING!",
                "Alarm remains muted while you step. Don't stop for >4s!"
            )
            WalkingState.STOPPED -> Quadruple(
                NeonOrange,
                "● ALARM RINGING (STOPPED MOVING)",
                "DON'T STOP!",
                "You stopped walking. Start stepping again to mute alarm!"
            )
            WalkingState.WAITING_TO_WALK -> Quadruple(
                NeonCyan,
                "● ALARM RINGING (START WALKING)",
                "START WALKING",
                "Take your phone and start stepping to silence the alarm."
            )
            WalkingState.COMPLETED -> Quadruple(
                SuccessGreen,
                "● MISSION COMPLETE",
                "TARGET REACHED!",
                "You completed ${walkingModel.targetSteps} steps. Good morning!"
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Status Chip
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = badgeColor.copy(alpha = 0.15f),
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Text(
                    text = headlineText,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Step Count Display Box
                Box(
                    modifier = Modifier
                        .size(170.dp)
                        .clip(CircleShape)
                        .background(DarkBackground)
                        .border(4.dp, badgeColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.DirectionsWalk,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${walkingModel.currentSteps}",
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "/ ${walkingModel.targetSteps} STEPS",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Linear Progress Indicator
                LinearProgressIndicator(
                    progress = { walkingModel.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    color = badgeColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "${(walkingModel.progressFraction * 100).toInt()}% • ${walkingModel.remainingSteps} steps remaining",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = bodyText,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Permission Card (if missing on Android Q+)
        if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Spacer(modifier = Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "PHYSICAL ACTIVITY ACCESS NEEDED",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Allow physical activity permission for hardware step counter support.",
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("GRANT ACTIVITY PERMISSION", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Emergency Hold Escape Button
        EmergencyHoldButton(onHoldComplete = onEmergencyEscape)
    }
}

@Composable
fun SuccessSummaryStage(
    missionType: MissionType,
    stepsDone: Int,
    targetSteps: Int,
    pushupsDone: Int,
    squatsDone: Int,
    durationSeconds: Long,
    onFinish: () -> Unit
) {
    val minutes = durationSeconds / 60
    val seconds = durationSeconds % 60
    val durationText = String.format(Locale.getDefault(), "%dm %02ds", minutes, seconds)

    val summaryTitle = if (missionType == MissionType.WALKING) {
        "$stepsDone STEPS COMPLETED"
    } else {
        "${pushupsDone + squatsDone} REPS COMPLETED"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = SuccessGreen,
            modifier = Modifier.size(96.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "MISSION COMPLETE",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = summaryTitle,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = NeonOrange,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Completed in $durationText. You're fully awake!",
            fontSize = 16.sp,
            color = TextSecondary
        )

        Spacer(modifier = Modifier.height(48.dp))

        Button(
            onClick = onFinish,
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .testTag("im_awake_button"),
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
        ) {
            Text(
                text = "I'M AWAKE!",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = DarkBackground
            )
        }
    }
}

@Composable
fun EmergencyHoldButton(onHoldComplete: () -> Unit) {
    var holdSeconds by remember { mutableStateOf(0) }
    var isHolding by remember { mutableStateOf(false) }

    LaunchedEffect(isHolding) {
        if (isHolding) {
            while (holdSeconds < 10) {
                delay(1000)
                holdSeconds++
            }
            if (holdSeconds >= 10) {
                onHoldComplete()
            }
        } else {
            holdSeconds = 0
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isHolding = true
                            tryAwaitRelease()
                            isHolding = false
                        }
                    )
                },
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                Text(
                    text = if (isHolding) "HOLD FOR SAFETY ESCAPE (${10 - holdSeconds}s)" else "EMERGENCY SAFETY ESCAPE (HOLD 10s)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary
                )
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
