package com.example.driving

import com.example.data.DrivePreferences
import com.example.data.RashEventType
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

data class MotionFilterOutput(
    val longitudinalG: Float,
    val lateralG: Float,
    val verticalBumpMs2: Float,
    val worldYawRateRadS: Float,
    val triggeredEvent: RashEventType?,
    val triggeredIntensityG: Double
)

/**
 * Gravity-aligned, bump-resistant driving maneuver detector.
 *
 * Uses the device gravity vector so turning (yaw) and vertical road jolts are separated
 * correctly regardless of whether the phone sits flat in a console or upright in a dash mount.
 */
class BumpResistantMotionFilter {

    private var smoothedLongMs2 = 0f
    private var smoothedLatMs2 = 0f
    private var smoothedYawRadS = 0f
    private var smoothedVerticalAbsMs2 = 0f

    private var baselineLatMs2 = 0f
    private var baselineLongMs2 = 0f
    private var calibrationSamples = 0
    private var calSumLat = 0f
    private var calSumLong = 0f

    private var lastSampleTimestampMs = 0L
    private var bumpHoldoffUntilMs = 0L

    private var candidateEvent: RashEventType? = null
    private var candidateStartMs = 0L
    private var candidatePeakG = 0.0

    fun reset() {
        smoothedLongMs2 = 0f
        smoothedLatMs2 = 0f
        smoothedYawRadS = 0f
        smoothedVerticalAbsMs2 = 0f
        baselineLatMs2 = 0f
        baselineLongMs2 = 0f
        calibrationSamples = 0
        calSumLat = 0f
        calSumLong = 0f
        lastSampleTimestampMs = 0L
        bumpHoldoffUntilMs = 0L
        candidateEvent = null
        candidateStartMs = 0L
        candidatePeakG = 0.0
    }

    fun finishCalibration() {
        if (calibrationSamples > 0) {
            baselineLatMs2 = calSumLat / calibrationSamples
            baselineLongMs2 = calSumLong / calibrationSamples
        }
    }

    fun processSample(
        nowMs: Long,
        calibrating: Boolean,
        linearX: Float,
        linearY: Float,
        linearZ: Float,
        gravityX: Float,
        gravityY: Float,
        gravityZ: Float,
        gyroX: Float,
        gyroY: Float,
        gyroZ: Float,
        hasGyroscope: Boolean,
        displayRotationDegrees: Int,
        speedKmh: Double,
        prefs: DrivePreferences
    ): MotionFilterOutput {
        val dtSec = if (lastSampleTimestampMs > 0L) {
            ((nowMs - lastSampleTimestampMs) / 1000f).coerceIn(0.005f, 0.2f)
        } else {
            0.02f
        }
        lastSampleTimestampMs = nowMs

        // 1. Unit gravity vector (points along world vertical axis regardless of mount angle)
        val gMag = sqrt(gravityX * gravityX + gravityY * gravityY + gravityZ * gravityZ)
        val (gx, gy, gz) = if (gMag > 1.0f) {
            Triple(gravityX / gMag, gravityY / gMag, gravityZ / gMag)
        } else {
            Triple(0f, 0f, 1f)
        }

        // 2. Separate vertical road-bump component from pure horizontal driving forces
        val verticalAccelMs2 = linearX * gx + linearY * gy + linearZ * gz
        val horizX = linearX - verticalAccelMs2 * gx
        val horizY = linearY - verticalAccelMs2 * gy
        val horizZ = linearZ - verticalAccelMs2 * gz

        // 3. Build horizontal orthonormal basis aligned with screen orientation
        //    Pick screen-right vector projected onto the horizontal plane as lateral axis.
        val (rightX, rightY, rightZ) = when (displayRotationDegrees) {
            90 -> Triple(0f, 1f, 0f)
            180 -> Triple(-1f, 0f, 0f)
            270 -> Triple(0f, -1f, 0f)
            else -> Triple(1f, 0f, 0f)
        }
        val rDotG = rightX * gx + rightY * gy + rightZ * gz
        var latAxisX = rightX - rDotG * gx
        var latAxisY = rightY - rDotG * gy
        var latAxisZ = rightZ - rDotG * gz
        var latAxisMag = sqrt(latAxisX * latAxisX + latAxisY * latAxisY + latAxisZ * latAxisZ)

        // Fallback if phone is laid on its side edge with screen-right aligned to gravity
        if (latAxisMag < 0.2f) {
            latAxisX = -gy * gx
            latAxisY = 1f - gy * gy
            latAxisZ = -gy * gz
            latAxisMag = sqrt(latAxisX * latAxisX + latAxisY * latAxisY + latAxisZ * latAxisZ)
                .coerceAtLeast(1e-4f)
        }
        latAxisX /= latAxisMag
        latAxisY /= latAxisMag
        latAxisZ /= latAxisMag

        // Longitudinal axis = gravity x lateral (purely horizontal, perpendicular to lateral)
        val longAxisX = gy * latAxisZ - gz * latAxisY
        val longAxisY = gz * latAxisX - gx * latAxisZ
        val longAxisZ = gx * latAxisY - gy * latAxisX

        val rawLatMs2 = horizX * latAxisX + horizY * latAxisY + horizZ * latAxisZ
        val rawLongMs2 = horizX * longAxisX + horizY * longAxisY + horizZ * longAxisZ

        if (calibrating) {
            calSumLat += rawLatMs2
            calSumLong += rawLongMs2
            calibrationSamples++
            return MotionFilterOutput(0f, 0f, abs(verticalAccelMs2), 0f, null, 0.0)
        }

        // 4. World-vertical yaw rate = dot(gyro, gravityUnit)
        //    Ignores pitch/roll shocks from potholes or speed bumps at any mounting angle.
        val rawWorldYawRadS = if (hasGyroscope) {
            gyroX * gx + gyroY * gy + gyroZ * gz
        } else {
            0f
        }

        // 5. Frame-rate independent low-pass filtering (rejects brief <200ms road impulses)
        val accelTau = if (prefs.bumpFilterEnabled) ACCEL_TAU_FILTER_ON_SEC else ACCEL_TAU_FILTER_OFF_SEC
        val accelAlpha = 1f - exp(-dtSec / accelTau)
        val yawAlpha = 1f - exp(-dtSec / YAW_TAU_SEC)
        val vertAlpha = 1f - exp(-dtSec / VERT_TAU_SEC)

        smoothedLatMs2 += accelAlpha * ((rawLatMs2 - baselineLatMs2) - smoothedLatMs2)
        smoothedLongMs2 += accelAlpha * ((rawLongMs2 - baselineLongMs2) - smoothedLongMs2)
        smoothedYawRadS += yawAlpha * (rawWorldYawRadS - smoothedYawRadS)
        smoothedVerticalAbsMs2 += vertAlpha * (abs(verticalAccelMs2) - smoothedVerticalAbsMs2)

        // 6. Vertical road-bump blanking window (catches potholes, speed bumps, expansion joints)
        val absVert = abs(verticalAccelMs2)
        val isBumpSpike = prefs.bumpFilterEnabled &&
            (absVert >= VERTICAL_BUMP_SPIKE_MS2 || smoothedVerticalAbsMs2 >= VERTICAL_BUMP_AVG_MS2)
        if (isBumpSpike) {
            bumpHoldoffUntilMs = maxOf(bumpHoldoffUntilMs, nowMs + BUMP_HOLDOFF_MS)
            // Immediately cancel any turn candidate that started right as a bump hit
            if (candidateEvent == RashEventType.SHARP_TURN) {
                candidateEvent = null
                candidatePeakG = 0.0
            }
        }
        val inBumpHoldoff = prefs.bumpFilterEnabled && nowMs < bumpHoldoffUntilMs

        val longG = (smoothedLongMs2 / GRAVITY_MS2).coerceIn(-1.5f, 1.5f)
        val latG = (smoothedLatMs2 / GRAVITY_MS2).coerceIn(-1.5f, 1.5f)
        val absLongG = abs(longG)
        val absLatG = abs(latG)
        val absYaw = abs(smoothedYawRadS)

        // 7. Evaluate candidate event with world-yaw confirmation and sustained duration
        val speedMs = (speedKmh / 3.6).toFloat()
        val centripetalFromYawG = if (hasGyroscope && speedMs > MIN_YAW_SPEED_MS && absYaw >= MIN_TURN_YAW_RAD_S) {
            (speedMs * absYaw) / GRAVITY_MS2
        } else {
            0f
        }
        val effectiveLatG = maxOf(absLatG, centripetalFromYawG)

        val yawConfirmsTurn = if (hasGyroscope && prefs.bumpFilterEnabled) {
            absYaw >= MIN_TURN_YAW_RAD_S || absLatG >= prefs.turnThresholdG * STRONG_NO_YAW_MULTIPLIER
        } else {
            true
        }

        val detectedType: Pair<RashEventType, Double>? = if (inBumpHoldoff) {
            null
        } else {
            when {
                smoothedLongMs2 > prefs.accelThresholdMs2 && abs(smoothedLongMs2) >= abs(smoothedLatMs2) ->
                    RashEventType.HARSH_ACCEL to absLongG.toDouble()
                smoothedLongMs2 < -prefs.brakeThresholdMs2 && abs(smoothedLongMs2) >= abs(smoothedLatMs2) ->
                    RashEventType.HARSH_BRAKE to absLongG.toDouble()
                effectiveLatG > prefs.turnThresholdG && yawConfirmsTurn ->
                    RashEventType.SHARP_TURN to effectiveLatG.toDouble()
                else -> null
            }
        }

        var triggeredEvent: RashEventType? = null
        var triggeredIntensity = 0.0

        if (detectedType == null) {
            candidateEvent = null
            candidatePeakG = 0.0
        } else {
            val (type, intensityG) = detectedType
            if (candidateEvent != type) {
                candidateEvent = type
                candidateStartMs = nowMs
                candidatePeakG = intensityG
            } else {
                candidatePeakG = maxOf(candidatePeakG, intensityG)
            }

            val requiredDurationMs = when {
                !prefs.bumpFilterEnabled -> 0L
                type == RashEventType.SHARP_TURN -> {
                    if (hasGyroscope && absYaw < MIN_TURN_YAW_RAD_S) {
                        SHARP_TURN_NO_YAW_DURATION_MS
                    } else {
                        SHARP_TURN_MIN_DURATION_MS
                    }
                }
                else -> LONGITUDINAL_MIN_DURATION_MS
            }

            if (nowMs - candidateStartMs >= requiredDurationMs) {
                triggeredEvent = type
                triggeredIntensity = candidatePeakG
                candidateEvent = null
                candidatePeakG = 0.0
            }
        }

        return MotionFilterOutput(
            longitudinalG = longG,
            lateralG = latG,
            verticalBumpMs2 = absVert,
            worldYawRateRadS = absYaw,
            triggeredEvent = triggeredEvent,
            triggeredIntensityG = triggeredIntensity
        )
    }

    companion object {
        const val GRAVITY_MS2 = 9.80665f

        // Smooth time constants (seconds)
        private const val ACCEL_TAU_FILTER_ON_SEC = 0.24f
        private const val ACCEL_TAU_FILTER_OFF_SEC = 0.07f
        private const val YAW_TAU_SEC = 0.20f
        private const val VERT_TAU_SEC = 0.14f

        // Vertical road-bump rejection thresholds
        private const val VERTICAL_BUMP_SPIKE_MS2 = 2.8f
        private const val VERTICAL_BUMP_AVG_MS2 = 1.9f
        private const val BUMP_HOLDOFF_MS = 750L

        // Turn confirmation thresholds (world-vertical yaw rate around gravity vector)
        private const val MIN_YAW_SPEED_MS = 3.5f // ~12.6 km/h
        private const val MIN_TURN_YAW_RAD_S = 0.14f // ~8 deg/sec real steering rotation
        private const val STRONG_NO_YAW_MULTIPLIER = 1.35f

        // Sustained maneuver durations required before alerting
        private const val SHARP_TURN_MIN_DURATION_MS = 450L
        private const val SHARP_TURN_NO_YAW_DURATION_MS = 850L
        private const val LONGITUDINAL_MIN_DURATION_MS = 300L
    }
}
