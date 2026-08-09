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
    private var activeSensor: Sensor? = null
    private var isListening = false

    fun initAndStartListening(): WalkingSensorType {
        if (isListening) stopListening()

        // 1. Try STEP_DETECTOR
        val stepDetector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        if (stepDetector != null) {
            activeSensor = stepDetector
            controller.sensorType = WalkingSensorType.STEP_DETECTOR
            sensorManager.registerListener(this, stepDetector, SensorManager.SENSOR_DELAY_FASTEST)
            isListening = true
            return WalkingSensorType.STEP_DETECTOR
        }

        // 2. Try STEP_COUNTER
        val stepCounter = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepCounter != null) {
            activeSensor = stepCounter
            controller.sensorType = WalkingSensorType.STEP_COUNTER
            sensorManager.registerListener(this, stepCounter, SensorManager.SENSOR_DELAY_NORMAL)
            isListening = true
            return WalkingSensorType.STEP_COUNTER
        }

        // 3. Fallback to ACCELEROMETER
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accel != null) {
            activeSensor = accel
            controller.sensorType = WalkingSensorType.ACCELEROMETER_FALLBACK
            sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
            isListening = true
            return WalkingSensorType.ACCELEROMETER_FALLBACK
        }

        controller.sensorType = WalkingSensorType.NO_SENSOR
        return WalkingSensorType.NO_SENSOR
    }

    fun stopListening() {
        if (isListening) {
            sensorManager.unregisterListener(this)
            isListening = false
            activeSensor = null
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return

        when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> {
                if (event.values.isNotEmpty() && event.values[0] > 0f) {
                    controller.onStepDetected()
                }
            }
            Sensor.TYPE_STEP_COUNTER -> {
                if (event.values.isNotEmpty()) {
                    controller.onStepCounterEvent(event.values[0].toLong())
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (event.values.size >= 3) {
                    controller.onAccelerometerSample(event.values[0], event.values[1], event.values[2])
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op
    }
}
