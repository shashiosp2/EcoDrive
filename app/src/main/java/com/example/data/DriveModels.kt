package com.example.data

enum class RashEventType(val label: String, val shortLabel: String) {
    HARSH_ACCEL("Harsh Acceleration", "Accel"),
    HARSH_BRAKE("Hard Braking", "Brake"),
    SHARP_TURN("Sharp Turn", "Turn");

    companion object {
        fun fromRaw(raw: String?): RashEventType =
            entries.firstOrNull { it.name == raw } ?: HARSH_ACCEL
    }
}

enum class BeepStyle(val label: String, val description: String) {
    STANDARD("Standard", "Crisp single alert tone"),
    DOUBLE_PULSE("Double Pulse", "Two quick tones for cabin clarity"),
    SOFT_CHIME("Soft Chime", "Gentle lower-pitch reminder")
}

enum class SensitivityPreset(
    val label: String,
    val description: String,
    val accelThresholdMs2: Float,
    val brakeThresholdMs2: Float,
    val turnThresholdG: Float
) {
    GENTLE(
        label = "Gentle",
        description = "Strict eco coaching for maximum efficiency",
        accelThresholdMs2 = 2.4f,
        brakeThresholdMs2 = 2.8f,
        turnThresholdG = 0.28f
    ),
    BALANCED(
        label = "Balanced",
        description = "Recommended for everyday city & highway drives",
        accelThresholdMs2 = 3.2f,
        brakeThresholdMs2 = 3.8f,
        turnThresholdG = 0.36f
    ),
    SPORT(
        label = "Relaxed",
        description = "Only alerts on strongly aggressive maneuvers",
        accelThresholdMs2 = 4.2f,
        brakeThresholdMs2 = 4.8f,
        turnThresholdG = 0.46f
    )
}

data class DriveEventRecord(
    val type: String = RashEventType.HARSH_ACCEL.name,
    val intensityG: Double = 0.0,
    val speedKmh: Double = 0.0,
    val offsetSec: Long = 0L
) {
    val eventType: RashEventType
        get() = RashEventType.fromRaw(type)
}

data class DriveSession(
    val id: Long = 0L,
    val startedAtMs: Long = 0L,
    val durationSec: Long = 0L,
    val distanceKm: Double = 0.0,
    val avgSpeedKmh: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val ecoScore: Long = 100L,
    val harshAccelCount: Long = 0L,
    val harshBrakeCount: Long = 0L,
    val sharpTurnCount: Long = 0L,
    val peakAccelG: Double = 0.0,
    val peakBrakeG: Double = 0.0,
    val peakLateralG: Double = 0.0,
    val sensorSource: String = "SENSORS",
    val events: List<DriveEventRecord> = emptyList(),
    val coachingSummary: String? = null,
    val coachingHighlight: String? = null,
    val coachingTips: List<String> = emptyList(),
    val estimatedFuelSavedPct: Double? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val totalRashEvents: Long
        get() = harshAccelCount + harshBrakeCount + sharpTurnCount
}

data class DrivePreferences(
    val beepEnabled: Boolean = true,
    val hapticEnabled: Boolean = true,
    val beepVolume: Float = 0.8f,
    val beepStyle: BeepStyle = BeepStyle.DOUBLE_PULSE,
    val accelThresholdMs2: Float = SensitivityPreset.BALANCED.accelThresholdMs2,
    val brakeThresholdMs2: Float = SensitivityPreset.BALANCED.brakeThresholdMs2,
    val turnThresholdG: Float = SensitivityPreset.BALANCED.turnThresholdG,
    val useMph: Boolean = false,
    val bumpFilterEnabled: Boolean = true
) {
    val activePreset: SensitivityPreset?
        get() = SensitivityPreset.entries.firstOrNull {
            kotlin.math.abs(it.accelThresholdMs2 - accelThresholdMs2) < 0.08f &&
                kotlin.math.abs(it.brakeThresholdMs2 - brakeThresholdMs2) < 0.08f &&
                kotlin.math.abs(it.turnThresholdG - turnThresholdG) < 0.02f
        }
}

data class EcoCoachingResult(
    val summary: String,
    val highlight: String,
    val tips: List<String>,
    val estimatedFuelSavedPct: Double
)

data class DatabaseTransferSummary(
    val importedCount: Int,
    val skippedCount: Int
)

data class LiveTelemetryState(
    val tracking: Boolean = false,
    val calibrating: Boolean = false,
    val elapsedSec: Long = 0L,
    val distanceKm: Double = 0.0,
    val speedKmh: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val longitudinalG: Float = 0f,
    val lateralG: Float = 0f,
    val peakAccelG: Double = 0.0,
    val peakBrakeG: Double = 0.0,
    val peakLateralG: Double = 0.0,
    val ecoScore: Int = 100,
    val harshAccelCount: Int = 0,
    val harshBrakeCount: Int = 0,
    val sharpTurnCount: Int = 0,
    val activeAlert: RashEventType? = null,
    val activeAlertIntensityG: Double = 0.0,
    val gpsAvailable: Boolean = false,
    val gpsLocked: Boolean = false,
    val hasLinearAccelSensor: Boolean = false,
    val hasGyroscope: Boolean = false,
    val recentEvents: List<DriveEventRecord> = emptyList(),
    val startedAtMs: Long = 0L
) {
    val totalRashEvents: Int
        get() = harshAccelCount + harshBrakeCount + sharpTurnCount
}

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
