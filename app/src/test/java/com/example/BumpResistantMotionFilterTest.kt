package com.example

import com.example.data.DrivePreferences
import com.example.data.RashEventType
import com.example.driving.BumpResistantMotionFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BumpResistantMotionFilterTest {

    private fun runCalibratedFilter(): BumpResistantMotionFilter {
        val filter = BumpResistantMotionFilter()
        // 1 second of calm upright dash-mount calibration (gravity along +Y)
        for (i in 0..50) {
            filter.processSample(
                nowMs = i * 20L,
                calibrating = true,
                linearX = 0f,
                linearY = 0f,
                linearZ = 0f,
                gravityX = 0f,
                gravityY = 9.81f,
                gravityZ = 0f,
                gyroX = 0f,
                gyroY = 0f,
                gyroZ = 0f,
                hasGyroscope = true,
                displayRotationDegrees = 0,
                speedKmh = 50.0,
                prefs = DrivePreferences()
            )
        }
        filter.finishCalibration()
        return filter
    }

    @Test
    fun uprightMount_roadBumpWithPitchAndRollWobble_doesNotTriggerSharpTurn() {
        val filter = runCalibratedFilter()
        val prefs = DrivePreferences(bumpFilterEnabled = true)
        var triggered: RashEventType? = null

        // Simulate driving straight at 60 km/h over a sharp speed bump / pothole
        for (i in 51..130) {
            val isBump = i in 60..70 // 200ms vertical bump + lateral shake + Z-axis wobble
            val out = filter.processSample(
                nowMs = i * 20L,
                calibrating = false,
                linearX = if (isBump) 5.5f else 0f,
                linearY = if (isBump) 6.5f else 0f,
                linearZ = if (isBump) 2.5f else 0f,
                gravityX = 0f,
                gravityY = 9.81f,
                gravityZ = 0f,
                gyroX = if (isBump) 0.55f else 0f, // Pitch over bump
                gyroY = 0f,                         // Zero true steering yaw!
                gyroZ = if (isBump) 0.65f else 0f, // Dash-mount roll wobble (old bug read Z!)
                hasGyroscope = true,
                displayRotationDegrees = 0,
                speedKmh = 60.0,
                prefs = prefs
            )
            if (out.triggeredEvent != null) {
                triggered = out.triggeredEvent
            }
        }

        assertNull("Road bump should not trigger any alert", triggered)
    }

    @Test
    fun flatConsole_briefLateralJoltWithoutYaw_doesNotTriggerSharpTurn() {
        val filter = BumpResistantMotionFilter()
        for (i in 0..50) {
            filter.processSample(
                nowMs = i * 20L,
                calibrating = true,
                linearX = 0f,
                linearY = 0f,
                linearZ = 0f,
                gravityX = 0f,
                gravityY = 0f,
                gravityZ = 9.81f,
                gyroX = 0f,
                gyroY = 0f,
                gyroZ = 0f,
                hasGyroscope = true,
                displayRotationDegrees = 0,
                speedKmh = 55.0,
                prefs = DrivePreferences()
            )
        }
        filter.finishCalibration()

        var triggered: RashEventType? = null
        // 160ms lateral jolt from pothole with no vertical rotation
        for (i in 51..110) {
            val jolt = i in 60..68
            val out = filter.processSample(
                nowMs = i * 20L,
                calibrating = false,
                linearX = if (jolt) 5.0f else 0f,
                linearY = 0f,
                linearZ = if (jolt) 3.4f else 0f,
                gravityX = 0f,
                gravityY = 0f,
                gravityZ = 9.81f,
                gyroX = 0f,
                gyroY = 0f,
                gyroZ = 0f,
                hasGyroscope = true,
                displayRotationDegrees = 0,
                speedKmh = 55.0,
                prefs = DrivePreferences(bumpFilterEnabled = true)
            )
            if (out.triggeredEvent != null) triggered = out.triggeredEvent
        }

        assertNull("Brief pothole jolt should not trigger sharp turn", triggered)
    }

    @Test
    fun uprightMount_sustainedSharpTurn_triggersSharpTurn() {
        val filter = runCalibratedFilter()
        val prefs = DrivePreferences(bumpFilterEnabled = true)
        var triggered: RashEventType? = null

        // Real 1.4-second sharp turn at 40 km/h on upright dash mount (yaw is around +Y!)
        for (i in 51..130) {
            val out = filter.processSample(
                nowMs = i * 20L,
                calibrating = false,
                linearX = 4.6f, // ~0.47 G lateral
                linearY = 0.1f,
                linearZ = 0f,
                gravityX = 0f,
                gravityY = 9.81f,
                gravityZ = 0f,
                gyroX = 0f,
                gyroY = 0.42f, // Real steering rotation around gravity (+Y)
                gyroZ = 0f,
                hasGyroscope = true,
                displayRotationDegrees = 0,
                speedKmh = 40.0,
                prefs = prefs
            )
            if (out.triggeredEvent != null) {
                triggered = out.triggeredEvent
                break
            }
        }

        assertEquals(RashEventType.SHARP_TURN, triggered)
    }

    @Test
    fun flatConsole_sustainedHardBrake_triggersHarshBrake() {
        val filter = BumpResistantMotionFilter()
        for (i in 0..50) {
            filter.processSample(
                nowMs = i * 20L,
                calibrating = true,
                linearX = 0f,
                linearY = 0f,
                linearZ = 0f,
                gravityX = 0f,
                gravityY = 0f,
                gravityZ = 9.81f,
                gyroX = 0f,
                gyroY = 0f,
                gyroZ = 0f,
                hasGyroscope = true,
                displayRotationDegrees = 0,
                speedKmh = 60.0,
                prefs = DrivePreferences()
            )
        }
        filter.finishCalibration()

        var triggered: RashEventType? = null
        // Sustained hard braking (negative Y when flat on console)
        for (i in 51..120) {
            val out = filter.processSample(
                nowMs = i * 20L,
                calibrating = false,
                linearX = 0f,
                linearY = -5.2f,
                linearZ = 0f,
                gravityX = 0f,
                gravityY = 0f,
                gravityZ = 9.81f,
                gyroX = 0f,
                gyroY = 0f,
                gyroZ = 0f,
                hasGyroscope = true,
                displayRotationDegrees = 0,
                speedKmh = 50.0,
                prefs = DrivePreferences(bumpFilterEnabled = true)
            )
            if (out.triggeredEvent != null) {
                triggered = out.triggeredEvent
                break
            }
        }

        assertEquals(RashEventType.HARSH_BRAKE, triggered)
    }
}
