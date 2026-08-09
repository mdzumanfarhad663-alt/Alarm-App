package com.example.pose.utils

import com.example.pose.model.Landmark
import kotlin.math.abs
import kotlin.math.atan2

object AngleCalculator {
    /**
     * Calculates angle in degrees at middle landmark between first and last.
     * Return value range is [0.0, 180.0].
     */
    fun calculateAngle(first: Landmark, middle: Landmark, last: Landmark): Float {
        val angle1 = atan2((first.y - middle.y).toDouble(), (first.x - middle.x).toDouble())
        val angle2 = atan2((last.y - middle.y).toDouble(), (last.x - middle.x).toDouble())
        
        var angleDegrees = Math.toDegrees(abs(angle1 - angle2)).toFloat()
        if (angleDegrees > 180.0f) {
            angleDegrees = 360.0f - angleDegrees
        }
        return angleDegrees
    }
}
