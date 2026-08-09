package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pose.model.Landmark
import com.example.pose.model.PoseLandmarkIndex
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.SuccessGreen

@Composable
fun PoseOverlay(
    landmarks: Map<Int, Landmark>,
    showDebugOverlay: Boolean = false,
    isPoseDetected: Boolean = false,
    leftAngle: Float = 0f,
    rightAngle: Float = 0f,
    stateText: String = "UNKNOWN",
    repCount: Int = 0,
    targetReps: Int = 20,
    confidence: Float = 0f,
    activeSideText: String = "",
    exerciseType: String = "PUSHUPS",
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (landmarks.isEmpty()) return@Canvas

            val canvasWidth = size.width
            val canvasHeight = size.height

            fun getPoint(index: Int): Offset? {
                val lm = landmarks[index] ?: return null
                if (lm.visibility < 0.3f) return null
                return Offset(lm.x * canvasWidth, lm.y * canvasHeight)
            }

            // Bone connections
            val connections = listOf(
                PoseLandmarkIndex.LEFT_SHOULDER to PoseLandmarkIndex.RIGHT_SHOULDER,
                PoseLandmarkIndex.LEFT_SHOULDER to PoseLandmarkIndex.LEFT_ELBOW,
                PoseLandmarkIndex.LEFT_ELBOW to PoseLandmarkIndex.LEFT_WRIST,
                PoseLandmarkIndex.RIGHT_SHOULDER to PoseLandmarkIndex.RIGHT_ELBOW,
                PoseLandmarkIndex.RIGHT_ELBOW to PoseLandmarkIndex.RIGHT_WRIST,
                PoseLandmarkIndex.LEFT_SHOULDER to PoseLandmarkIndex.LEFT_HIP,
                PoseLandmarkIndex.RIGHT_SHOULDER to PoseLandmarkIndex.RIGHT_HIP,
                PoseLandmarkIndex.LEFT_HIP to PoseLandmarkIndex.RIGHT_HIP,
                PoseLandmarkIndex.LEFT_HIP to PoseLandmarkIndex.LEFT_KNEE,
                PoseLandmarkIndex.LEFT_KNEE to PoseLandmarkIndex.LEFT_ANKLE,
                PoseLandmarkIndex.RIGHT_HIP to PoseLandmarkIndex.RIGHT_KNEE,
                PoseLandmarkIndex.RIGHT_KNEE to PoseLandmarkIndex.RIGHT_ANKLE
            )

            for ((startIdx, endIdx) in connections) {
                val start = getPoint(startIdx)
                val end = getPoint(endIdx)
                if (start != null && end != null) {
                    drawLine(
                        color = NeonCyan.copy(alpha = 0.8f),
                        start = start,
                        end = end,
                        strokeWidth = 8f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Landmark Joints
            for ((_, lm) in landmarks) {
                if (lm.visibility >= 0.3f) {
                    drawCircle(
                        color = NeonOrange,
                        radius = 12f,
                        center = Offset(lm.x * canvasWidth, lm.y * canvasHeight)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 6f,
                        center = Offset(lm.x * canvasWidth, lm.y * canvasHeight)
                    )
                }
            }
        }

        if (showDebugOverlay) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
                    .background(DarkBackground.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "DETECTION DEBUG INFO",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "POSE DETECTED: ${if (isPoseDetected) "YES" else "NO"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isPoseDetected) SuccessGreen else Color.Red,
                        fontFamily = FontFamily.Monospace
                    )
                    if (exerciseType.contains("PUSHUP")) {
                        Text(
                            text = "LEFT ELBOW: ${leftAngle.toInt()}°",
                            fontSize = 12.sp,
                            color = Color.White,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "RIGHT ELBOW: ${rightAngle.toInt()}°",
                            fontSize = 12.sp,
                            color = Color.White,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        Text(
                            text = "LEFT KNEE: ${leftAngle.toInt()}°",
                            fontSize = 12.sp,
                            color = Color.White,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "RIGHT KNEE: ${rightAngle.toInt()}°",
                            fontSize = 12.sp,
                            color = Color.White,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(
                        text = "STATE: $stateText",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonOrange,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "REP COUNT: $repCount / $targetReps",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "CONFIDENCE: ${String.format("%.2f", confidence)}",
                        fontSize = 11.sp,
                        color = Color.LightGray,
                        fontFamily = FontFamily.Monospace
                    )
                    if (activeSideText.isNotEmpty()) {
                        Text(
                            text = activeSideText,
                            fontSize = 10.sp,
                            color = NeonCyan,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}
