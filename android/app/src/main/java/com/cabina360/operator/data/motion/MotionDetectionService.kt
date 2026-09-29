package com.cabina360.operator.data.motion

import kotlinx.coroutines.flow.Flow

/** Boundary for a future camera-frame motion detector. No motion is simulated. */
interface MotionDetectionService {
    val motionEvents: Flow<Unit>
    suspend fun start()
    suspend fun stop()
}

object UnavailableMotionDetectionService {
    const val supported: Boolean = false
}
