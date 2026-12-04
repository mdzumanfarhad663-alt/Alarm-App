package com.example.sensor.walking

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

class WalkingSensorManager(
    private val context: Context,
    private val controller: WalkingMissionController
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var isListening = false

    /**
     * Registers one step source (OS step detector, else step counter, else our accelerometer
     * detector) plus the accelerometer as a shake guard. Safe to call repeatedly: any previous
     * registration is removed first, so listeners are never duplicated.
     */
    fun initAndStartListening(): WalkingSensorType {
        stopListening()

        val stepDetector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        val stepCounter = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        val type = when {
            stepDetector != null -> {
                sensorManager.registerListener(this, stepDetector, SensorManager.SENSOR_DELAY_FASTEST)
                WalkingSensorType.STEP_DETECTOR
            }
            stepCounter != null -> {
                // maxReportLatency 0: no batching, so counts arrive promptly.
                sensorManager.registerListener(this, stepCounter, SensorManager.SENSOR_DELAY_NORMAL, 0)
                WalkingSensorType.STEP_COUNTER
            }
            accel != null -> WalkingSensorType.ACCELEROMETER_FALLBACK
            else -> WalkingSensorType.NO_SENSOR
        }

        if (accel != null) {
            sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
        }

        controller.sensorType = type
        isListening = type != WalkingSensorType.NO_SENSOR
        return type
    }

    fun stopListening() {
        sensorManager.unregisterListener(this)
        isListening = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !isListening) return
        // SensorEvent.timestamp is nanoseconds on one monotonic clock shared by all sensors.
        val sensorTimeMs = event.timestamp / 1_000_000L

        when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> {
                if (event.values.isNotEmpty() && event.values[0] > 0f) {
                    controller.onStepDetectorEvent(sensorTimeMs)
                }
            }
            Sensor.TYPE_STEP_COUNTER -> {
                if (event.values.isNotEmpty()) {
                    controller.onStepCounterEvent(event.values[0].toLong(), sensorTimeMs)
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (event.values.size >= 3) {
                    controller.onAccelerometerSample(
                        event.values[0], event.values[1], event.values[2], sensorTimeMs
                    )
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
