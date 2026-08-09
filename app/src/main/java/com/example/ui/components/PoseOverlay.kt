package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import com.example.pose.model.Landmark
import com.example.pose.model.PoseLandmarkIndex
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonOrange

@Composable
fun PoseOverlay(
    landmarks: Map<Int, Landmark>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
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
}
