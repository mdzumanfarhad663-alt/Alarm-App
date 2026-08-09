package com.example.pose

import android.content.Context
import com.example.pose.model.Landmark
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult

class PoseLandmarkProcessor(private val context: Context) {
    private var poseLandmarker: PoseLandmarker? = null
    var onLandmarksDetected: ((Map<Int, Landmark>, Long) -> Unit)? = null

    init {
        initPoseLandmarker()
    }

    private fun initPoseLandmarker() {
        try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath("pose_landmarker_lite.task")
                .build()
            val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setResultListener { result: PoseLandmarkerResult, _ ->
                    processResult(result)
                }
                .build()
            poseLandmarker = PoseLandmarker.createFromOptions(context, options)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun processBitmap(bitmap: android.graphics.Bitmap, timestampMs: Long) {
        try {
            val mpImage = BitmapImageBuilder(bitmap).build()
            poseLandmarker?.detectAsync(mpImage, timestampMs)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun processResult(result: PoseLandmarkerResult) {
        val landmarksMap = mutableMapOf<Int, Landmark>()
        val poseLandmarksList = result.landmarks()
        if (poseLandmarksList.isNotEmpty()) {
            val firstPose = poseLandmarksList[0]
            for (i in firstPose.indices) {
                val lm = firstPose[i]
                landmarksMap[i] = Landmark(
                    id = i,
                    x = lm.x(),
                    y = lm.y(),
                    z = lm.z(),
                    visibility = lm.visibility().orElse(1.0f)
                )
            }
        }
        onLandmarksDetected?.invoke(landmarksMap, System.currentTimeMillis())
    }

    fun close() {
        try {
            poseLandmarker?.close()
            poseLandmarker = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
