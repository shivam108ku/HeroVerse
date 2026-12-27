package com.roamies.screenpets.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/**
 * Lightweight SHAKE-only listener (NOT tilt-gravity!).
 * Only fires when the user briskly shakes the phone (> 19 m/s^2 spike),
 * letting Spider-Man briefly play his dizzy spinning-stars reaction (`emo_06`).
 */
class ShakeDetector(
    context: Context,
    private val onShake: () -> Unit
) : SensorEventListener {

    private val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var registered = false
    private var lastShakeMs = 0L

    fun start() {
        val s = accel ?: return
        if (!registered) {
            sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)
            registered = true
        }
    }

    fun stop() {
        if (registered) {
            sm.unregisterListener(this)
            registered = false
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val mag = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
        if (mag > 19.5f) {
            val now = System.currentTimeMillis()
            if (now - lastShakeMs > 1800L) {
                lastShakeMs = now
                onShake()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
