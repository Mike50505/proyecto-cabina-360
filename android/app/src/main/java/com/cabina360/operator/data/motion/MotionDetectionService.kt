package com.cabina360.operator.data.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/** One-shot detector for a sustained spin of the phone mounted on a 360 booth arm. */
class MotionDetectionService(context: Context) : SensorEventListener {
    private val sensorManager = context.applicationContext
        .getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val linearAcceleration = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val sensor = gyroscope ?: linearAcceleration ?: accelerometer
    private val usesGyroscope = gyroscope != null
    private val usesRawAccelerometer = !usesGyroscope && linearAcceleration == null

    private val events = Channel<Unit>(Channel.CONFLATED)
    val motionEvents: Flow<Unit> = events.receiveAsFlow()

    private var listening = false
    private var motionStartedAtNanos = 0L
    private var gravity = FloatArray(3)
    private var gravityInitialized = false

    suspend fun start(): Boolean = withContext(Dispatchers.Main.immediate) {
        val availableSensor = sensor ?: return@withContext false
        resetDetection()
        events.tryReceive()
        listening = sensorManager.registerListener(
            this@MotionDetectionService,
            availableSensor,
            SensorManager.SENSOR_DELAY_GAME,
        )
        listening
    }

    fun stop() {
        if (listening) sensorManager.unregisterListener(this@MotionDetectionService)
        listening = false
        resetDetection()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!listening || event.sensor != sensor) return
        val values = event.values
        val magnitude = if (usesGyroscope) {
            vectorMagnitude(values)
        } else if (usesRawAccelerometer) {
            linearAccelerationMagnitude(values)
        } else {
            vectorMagnitude(values)
        }
        val threshold = if (usesGyroscope) ROTATION_THRESHOLD_RAD_PER_SECOND else ACCELERATION_THRESHOLD
        if (magnitude < threshold) {
            motionStartedAtNanos = 0L
            return
        }

        if (motionStartedAtNanos == 0L) motionStartedAtNanos = event.timestamp
        if (event.timestamp - motionStartedAtNanos >= REQUIRED_MOTION_NANOS) {
            listening = false
            sensorManager.unregisterListener(this)
            events.trySend(Unit)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun linearAccelerationMagnitude(values: FloatArray): Float {
        if (!gravityInitialized) {
            for (axis in 0..2) gravity[axis] = values[axis]
            gravityInitialized = true
        }
        var x = 0f
        var y = 0f
        var z = 0f
        for (axis in 0..2) {
            gravity[axis] = GRAVITY_FILTER_ALPHA * gravity[axis] +
                (1f - GRAVITY_FILTER_ALPHA) * values[axis]
            val linear = values[axis] - gravity[axis]
            when (axis) {
                0 -> x = linear
                1 -> y = linear
                else -> z = linear
            }
        }
        return sqrt(x * x + y * y + z * z)
    }

    private fun vectorMagnitude(values: FloatArray): Float =
        sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])

    private fun resetDetection() {
        motionStartedAtNanos = 0L
        gravity = FloatArray(3)
        gravityInitialized = false
    }

    private companion object {
        const val ROTATION_THRESHOLD_RAD_PER_SECOND = 0.9f
        const val ACCELERATION_THRESHOLD = 1.8f
        const val REQUIRED_MOTION_NANOS = 350_000_000L
        const val GRAVITY_FILTER_ALPHA = 0.8f
    }
}
