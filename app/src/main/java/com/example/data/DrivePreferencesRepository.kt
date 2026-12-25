package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DrivePreferencesRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _preferences = MutableStateFlow(load())
    val preferences: StateFlow<DrivePreferences> = _preferences.asStateFlow()

    private fun load(): DrivePreferences {
        val styleName = prefs.getString(KEY_BEEP_STYLE, BeepStyle.DOUBLE_PULSE.name)
        val style = BeepStyle.entries.firstOrNull { it.name == styleName } ?: BeepStyle.DOUBLE_PULSE
        return DrivePreferences(
            beepEnabled = prefs.getBoolean(KEY_BEEP_ENABLED, true),
            hapticEnabled = prefs.getBoolean(KEY_HAPTIC_ENABLED, true),
            beepVolume = prefs.getFloat(KEY_BEEP_VOLUME, 0.8f).coerceIn(0.1f, 1.0f),
            beepStyle = style,
            accelThresholdMs2 = prefs.getFloat(
                KEY_ACCEL_THRESHOLD,
                SensitivityPreset.BALANCED.accelThresholdMs2
            ).coerceIn(1.5f, 6.0f),
            brakeThresholdMs2 = prefs.getFloat(
                KEY_BRAKE_THRESHOLD,
                SensitivityPreset.BALANCED.brakeThresholdMs2
            ).coerceIn(1.8f, 7.0f),
            turnThresholdG = prefs.getFloat(
                KEY_TURN_THRESHOLD,
                SensitivityPreset.BALANCED.turnThresholdG
            ).coerceIn(0.18f, 0.70f),
            useMph = prefs.getBoolean(KEY_USE_MPH, false),
            bumpFilterEnabled = prefs.getBoolean(KEY_BUMP_FILTER_ENABLED, true)
        )
    }

    fun update(transform: (DrivePreferences) -> DrivePreferences) {
        val updated = transform(_preferences.value)
        _preferences.value = updated
        prefs.edit()
            .putBoolean(KEY_BEEP_ENABLED, updated.beepEnabled)
            .putBoolean(KEY_HAPTIC_ENABLED, updated.hapticEnabled)
            .putFloat(KEY_BEEP_VOLUME, updated.beepVolume)
            .putString(KEY_BEEP_STYLE, updated.beepStyle.name)
            .putFloat(KEY_ACCEL_THRESHOLD, updated.accelThresholdMs2)
            .putFloat(KEY_BRAKE_THRESHOLD, updated.brakeThresholdMs2)
            .putFloat(KEY_TURN_THRESHOLD, updated.turnThresholdG)
            .putBoolean(KEY_USE_MPH, updated.useMph)
            .putBoolean(KEY_BUMP_FILTER_ENABLED, updated.bumpFilterEnabled)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "ecodrive_prefs"
        const val KEY_BEEP_ENABLED = "beep_enabled"
        const val KEY_HAPTIC_ENABLED = "haptic_enabled"
        const val KEY_BEEP_VOLUME = "beep_volume"
        const val KEY_BEEP_STYLE = "beep_style"
        const val KEY_ACCEL_THRESHOLD = "accel_threshold_ms2"
        const val KEY_BRAKE_THRESHOLD = "brake_threshold_ms2"
        const val KEY_TURN_THRESHOLD = "turn_threshold_g"
        const val KEY_USE_MPH = "use_mph"
        const val KEY_BUMP_FILTER_ENABLED = "bump_filter_enabled"
    }
}
