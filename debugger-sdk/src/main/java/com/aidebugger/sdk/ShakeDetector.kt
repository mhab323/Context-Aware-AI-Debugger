package com.aidebugger.sdk

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlin.math.sqrt

/**
 * Detects a deliberate "shake" gesture from the accelerometer and invokes
 * [onShake]. Registered and unregistered by [DebuggerSDK] around the foreground
 * Activity's resume/pause so it never drains the battery in the background.
 *
 * A shake is counted when the total acceleration exceeds
 * [SHAKE_THRESHOLD_GRAVITY] g. Repeated triggers within [SHAKE_SLOP_TIME_MS] are
 * ignored so a single vigorous shake fires the report sheet exactly once.
 *
 * Events are delivered on the thread whose Looper was active when
 * `registerListener` was called — the main thread, in our case — so [onShake]
 * may touch the UI directly.
 */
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

        // Total g-force; ~1.0 at rest, well above the threshold during a shake.
        val gForce = sqrt(gX * gX + gY * gY + gZ * gZ)

        // Lightweight diagnostics: log only when movement is noticeable so we
        // can see how close a shake got to the threshold without spamming.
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
        // No-op: accuracy changes don't affect shake detection.
    }
}
