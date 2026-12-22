package com.example.driving

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.data.BeepStyle
import com.example.data.DrivePreferences
import com.example.data.RashEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BeepAlertPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var lastVolumePercent = -1
    private var toneGenerator: ToneGenerator? = null

    private fun getOrCreateToneGenerator(volumeFloat: Float): ToneGenerator? {
        val volumePercent = (volumeFloat * 100).toInt().coerceIn(10, 100)
        if (toneGenerator == null || lastVolumePercent != volumePercent) {
            releaseToneGenerator()
            toneGenerator = try {
                lastVolumePercent = volumePercent
                ToneGenerator(AudioManager.STREAM_MUSIC, volumePercent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to initialize ToneGenerator", e)
                null
            }
        }
        return toneGenerator
    }

    fun playAlert(type: RashEventType, prefs: DrivePreferences) {
        if (prefs.beepEnabled) {
            scope.launch {
                val tg = getOrCreateToneGenerator(prefs.beepVolume)
                try {
                    when (prefs.beepStyle) {
                        BeepStyle.STANDARD -> {
                            val tone = toneForEvent(type)
                            tg?.startTone(tone, 240)
                        }
                        BeepStyle.DOUBLE_PULSE -> {
                            val tone = toneForEvent(type)
                            tg?.startTone(tone, 140)
                            delay(200)
                            tg?.startTone(tone, 180)
                        }
                        BeepStyle.SOFT_CHIME -> {
                            val tone = when (type) {
                                RashEventType.HARSH_ACCEL -> ToneGenerator.TONE_PROP_ACK
                                RashEventType.HARSH_BRAKE -> ToneGenerator.TONE_PROP_NACK
                                RashEventType.SHARP_TURN -> ToneGenerator.TONE_SUP_PIP
                            }
                            tg?.startTone(tone, 220)
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to play alert beep", e)
                }
            }
        }

        if (prefs.hapticEnabled) {
            triggerVibration(type)
        }
    }

    private fun toneForEvent(type: RashEventType): Int = when (type) {
        RashEventType.HARSH_ACCEL -> ToneGenerator.TONE_PROP_BEEP2
        RashEventType.HARSH_BRAKE -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
        RashEventType.SHARP_TURN -> ToneGenerator.TONE_PROP_BEEP
    }

    private fun triggerVibration(type: RashEventType) {
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = appContext.getSystemService(VibratorManager::class.java)
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }

            if (vibrator?.hasVibrator() != true) return

            val pattern = when (type) {
                RashEventType.HARSH_ACCEL -> longArrayOf(0, 120, 60, 120)
                RashEventType.HARSH_BRAKE -> longArrayOf(0, 220, 80, 220)
                RashEventType.SHARP_TURN -> longArrayOf(0, 150)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, -1)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Vibration unavailable", e)
        }
    }

    private fun releaseToneGenerator() {
        try {
            toneGenerator?.release()
        } catch (_: Exception) {
        }
        toneGenerator = null
    }

    fun release() {
        releaseToneGenerator()
    }

    private companion object {
        const val TAG = "BeepAlertPlayer"
    }
}
