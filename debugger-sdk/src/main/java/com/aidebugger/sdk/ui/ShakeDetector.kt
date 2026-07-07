package com.aidebugger.sdk.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlin.math.sqrt

internal class ShakeDetector(private val onShake: () -> Unit) : SensorEventListener {

    private companion object {
        const val TAG = "AIDebugger"
        const val SHAKE_THRESHOLD_GRAVITY = 1.8f
        const val SHAKE_SLOP_TIME_MS = 1000L
    }

    private var lastShakeTimeMs = 0L
    private var peakSinceLog = 0f

    override fun onSensorChanged(event: SensorEvent) {
        val gX = event.values[0] / SensorManager.GRAVITY_EARTH
        val gY = event.values[1] / SensorManager.GRAVITY_EARTH
        val gZ = event.values[2] / SensorManager.GRAVITY_EARTH

        val gForce = sqrt(gX * gX + gY * gY + gZ * gZ)

        if (gForce > 1.5f && gForce > peakSinceLog) {
            peakSinceLog = gForce
            Log.d(TAG, "accelerometer peak g-force=%.2f (threshold %.2f)".format(gForce, SHAKE_THRESHOLD_GRAVITY))
        }

        if (gForce <= SHAKE_THRESHOLD_GRAVITY) return

        val now = System.currentTimeMillis()
        if (now - lastShakeTimeMs < SHAKE_SLOP_TIME_MS) return
        lastShakeTimeMs = now
        peakSinceLog = 0f
        Log.i(TAG, "Shake detected (g-force=%.2f) — opening report sheet".format(gForce))
        onShake()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
    }
}
