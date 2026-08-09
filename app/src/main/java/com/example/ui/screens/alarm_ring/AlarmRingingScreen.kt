package com.example.ui.screens.alarm_ring

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ExerciseType
import com.example.ui.components.CameraPreview
import com.example.ui.components.PoseOverlay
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
            RingStage.WAKE_PROMPT -> {
                WakePromptStage(
                    alarmItem = uiState.alarmItem,
                    onStartChallenge = { viewModel.startChallenge() },
                    onEmergencyEscape = { viewModel.executeEmergencyEscape() }
                )
            }
            RingStage.EXERCISE_CAMERA -> {
                ExerciseCameraStage(
                    uiState = uiState,
                    onFrameAvailable = { bitmap, ts -> viewModel.processCameraFrame(bitmap, ts) },
                    onToggleCamera = { viewModel.toggleCameraLens() },
                    onEmergencyEscape = { viewModel.executeEmergencyEscape() }
                )
            }
            RingStage.SUCCESS_SUMMARY -> {
                SuccessSummaryStage(
                    pushupsDone = uiState.pushupsDone,
                    squatsDone = uiState.squatsDone,
                    durationSeconds = uiState.durationSeconds,
                    onFinish = onDismissActivity
                )
            }
        }
    }
}

@Composable
fun WakePromptStage(
    alarmItem: com.example.data.model.AlarmItem?,
    onStartChallenge: () -> Unit,
    onEmergencyEscape: () -> Unit
) {
    var currentTimeString by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            val cal = Calendar.getInstance()
            currentTimeString = formatTime(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
            delay(1000)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 40.dp)
        ) {
            Text(
                text = "WAKE UP",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp,
                color = NeonOrange
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = currentTimeString.ifEmpty { "07:00 AM" },
                fontSize = 54.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = alarmItem?.label ?: "Morning Workout",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary
            )
        }

        // Challenge Box
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.FitnessCenter,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))

                val challengeText = when (alarmItem?.exerciseType) {
                    ExerciseType.PUSHUPS_ONLY -> "${alarmItem.pushupTarget} PUSH-UPS"
                    ExerciseType.SQUATS_ONLY -> "${alarmItem.squatTarget} SQUATS"
                    else -> "${alarmItem?.pushupTarget ?: 20} PUSH-UPS\n+\n${alarmItem?.squatTarget ?: 20} SQUATS"
                }

                Text(
                    text = challengeText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = NeonCyan,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Complete your challenge to silence the alarm.",
                    fontSize = 14.sp,
                    color = TextSecondary
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Button(
                onClick = onStartChallenge,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .testTag("start_challenge_button"),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonOrange)
            ) {
                Text(
                    text = "START CHALLENGE",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }

            // Emergency Safety Escape Button (Press & Hold)
            EmergencyHoldButton(onHoldComplete = onEmergencyEscape)
        }
    }
}

@Composable
fun ExerciseCameraStage(
    uiState: AlarmRingingUiState,
    onFrameAvailable: (android.graphics.Bitmap, Long) -> Unit,
    onToggleCamera: () -> Unit,
    onEmergencyEscape: () -> Unit
) {
    val currentStep = uiState.exerciseSteps.getOrNull(uiState.currentStepIndex)
    val exerciseName = when (currentStep?.type) {
        ExerciseType.PUSHUPS_ONLY -> "PUSH-UPS"
        ExerciseType.SQUATS_ONLY -> "SQUATS"
        else -> "EXERCISE"
    }

    val currentDone = if (currentStep?.type == ExerciseType.PUSHUPS_ONLY) uiState.pushupsDone else uiState.squatsDone
    val targetReps = currentStep?.targetReps ?: 20
    val progressFraction = (currentDone.toFloat() / targetReps.toFloat()).coerceIn(0f, 1f)

    Box(modifier = Modifier.fillMaxSize()) {
        // Camera Preview
        CameraPreview(
            isFrontCamera = uiState.isFrontCamera,
            onFrameAvailable = onFrameAvailable,
            modifier = Modifier.fillMaxSize()
        )

        // Pose Overlay
        PoseOverlay(
            landmarks = uiState.landmarks,
            modifier = Modifier.fillMaxSize()
        )

        // Top Overlay Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(20.dp)
                .background(DarkBackground.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = exerciseName,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan
                    )
                    Text(
                        text = "$currentDone / $targetReps REPS",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonOrange
                    )
                }

                IconButton(
                    onClick = onToggleCamera,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.Default.Cameraswitch,
                        contentDescription = "Switch Camera",
                        tint = NeonCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Progress Bar
            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp)),
                color = NeonOrange,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = uiState.feedbackMessage,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // Bottom Emergency Escape
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
        ) {
            EmergencyHoldButton(onHoldComplete = onEmergencyEscape)
        }
    }
}

@Composable
fun SuccessSummaryStage(
    pushupsDone: Int,
    squatsDone: Int,
    durationSeconds: Long,
    onFinish: () -> Unit
) {
    val totalReps = pushupsDone + squatsDone
    val minutes = durationSeconds / 60
    val seconds = durationSeconds % 60
    val durationText = String.format(Locale.getDefault(), "%dm %02ds", minutes, seconds)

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
            text = "$totalReps REPS COMPLETED",
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            color = NeonOrange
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
