package com.example.driving

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.view.Display
import android.view.Surface
import androidx.core.content.ContextCompat
import com.example.data.DriveEventRecord
import com.example.data.DrivePreferences
import com.example.data.DriveSession
import com.example.data.LiveTelemetryState
import com.example.data.RashEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

class DriveTelemetryEngine(
    context: Context,
    private val beepAlertPlayer: BeepAlertPlayer,
    private val preferencesProvider: () -> DrivePreferences
) : SensorEventListener, LocationListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(SensorManager::class.java)
    private val locationManager = appContext.getSystemService(LocationManager::class.java)
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)

    private val linearAccelSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val accelerometerSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscopeSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timerJob: Job? = null
    private var alertClearJob: Job? = null

    private val _state = MutableStateFlow(
        LiveTelemetryState(
            hasLinearAccelSensor = linearAccelSensor != null,
            hasGyroscope = gyroscopeSensor != null,
            gpsAvailable = locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
        )
    )
    val state: StateFlow<LiveTelemetryState> = _state.asStateFlow()

    // Gravity estimation for fallback when TYPE_LINEAR_ACCELERATION is unavailable
    private val gravity = FloatArray(3)
    private var gravityInitialized = false

    // Calibration baseline for smooth zeroing across phone mounts
    private var baselineAx = 0f
    private var baselineAy = 0f
    private var calibrationSamples = 0
    private var calibrationSumX = 0f
    private var calibrationSumY = 0f
    private var calibrationStartMs = 0L

    // Low-pass smoothed acceleration (m/s^2)
    private var smoothedLongMs2 = 0f
    private var smoothedLatMs2 = 0f
    private var latestYawRateRadS = 0f

    // Tracking accumulators
    private var lastLocation: Location? = null
    private var speedSumKmh = 0.0
    private var speedSamples = 0
    private val recordedEvents = mutableListOf<DriveEventRecord>()
    private val lastAlertByTypeMs = mutableMapOf<RashEventType, Long>()
    private var lastAnyAlertMs = 0L

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun refreshSensorAvailability() {
        val gpsEnabled = try {
            locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
        } catch (_: Exception) {
            false
        }
        _state.update {
            it.copy(
                gpsAvailable = gpsEnabled,
                hasLinearAccelSensor = linearAccelSensor != null,
                hasGyroscope = gyroscopeSensor != null
            )
        }
    }

    fun startDrive() {
        if (_state.value.tracking) return

        val now = System.currentTimeMillis()
        recordedEvents.clear()
        lastAlertByTypeMs.clear()
        lastAnyAlertMs = 0L
        lastLocation = null
        speedSumKmh = 0.0
        speedSamples = 0
        gravityInitialized = false
        smoothedLongMs2 = 0f
        smoothedLatMs2 = 0f
        latestYawRateRadS = 0f
        baselineAx = 0f
        baselineAy = 0f
        calibrationSamples = 0
        calibrationSumX = 0f
        calibrationSumY = 0f
        calibrationStartMs = now

        val gpsEnabled = try {
            locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
        } catch (_: Exception) {
            false
        }

        _state.value = LiveTelemetryState(
            tracking = true,
            calibrating = true,
            startedAtMs = now,
            gpsAvailable = gpsEnabled,
            hasLinearAccelSensor = linearAccelSensor != null,
            hasGyroscope = gyroscopeSensor != null
        )

        registerSensors()
        startLocationUpdatesIfPermitted()
        startTimer()
    }

    fun stopDrive(): DriveSession {
        val current = _state.value
        stopListeners()

        val avgSpeed = if (speedSamples > 0) speedSumKmh / speedSamples else 0.0
        val source = if (current.gpsLocked) "GPS_AND_SENSORS" else "SENSORS"

        val session = DriveSession(
            startedAtMs = if (current.startedAtMs > 0L) current.startedAtMs else System.currentTimeMillis(),
            durationSec = current.elapsedSec.coerceAtLeast(1L),
            distanceKm = current.distanceKm,
            avgSpeedKmh = avgSpeed,
            maxSpeedKmh = current.maxSpeedKmh,
            ecoScore = current.ecoScore.toLong().coerceIn(0L, 100L),
            harshAccelCount = current.harshAccelCount.toLong(),
            harshBrakeCount = current.harshBrakeCount.toLong(),
            sharpTurnCount = current.sharpTurnCount.toLong(),
            peakAccelG = current.peakAccelG,
            peakBrakeG = current.peakBrakeG,
            peakLateralG = current.peakLateralG,
            sensorSource = source,
            events = recordedEvents.toList()
        )

        _state.value = LiveTelemetryState(
            tracking = false,
            gpsAvailable = current.gpsAvailable,
            hasLinearAccelSensor = current.hasLinearAccelSensor,
            hasGyroscope = current.hasGyroscope
        )
        return session
    }

    fun testAlert(type: RashEventType) {
        beepAlertPlayer.playAlert(type, preferencesProvider())
    }

    fun destroy() {
        stopListeners()
        beepAlertPlayer.release()
    }

    private fun stopListeners() {
        timerJob?.cancel()
        timerJob = null
        alertClearJob?.cancel()
        alertClearJob = null
        sensorManager?.unregisterListener(this)
        try {
            locationManager?.removeUpdates(this)
        } catch (_: Exception) {
        }
    }

    private fun registerSensors() {
        val accelToUse = linearAccelSensor ?: accelerometerSensor
        accelToUse?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        gyroscopeSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdatesIfPermitted() {
        if (!hasLocationPermission() || locationManager == null) return
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    2f,
                    this,
                    Looper.getMainLooper()
                )
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    2000L,
                    5f,
                    this,
                    Looper.getMainLooper()
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (_state.value.tracking) {
                delay(1000L)
                _state.update { current ->
                    val newElapsed = current.elapsedSec + 1L
                    val calibrationDone = current.calibrating &&
                        (System.currentTimeMillis() - calibrationStartMs) >= CALIBRATION_MS
                    if (calibrationDone && calibrationSamples > 0) {
                        baselineAx = calibrationSumX / calibrationSamples
                        baselineAy = calibrationSumY / calibrationSamples
                    }
                    // Slowly recover eco score (+1 every 30 smooth seconds) up to 100
                    val smoothBonus = if (current.activeAlert == null && newElapsed % 30L == 0L) 1 else 0
                    current.copy(
                        elapsedSec = newElapsed,
                        calibrating = if (calibrationDone) false else current.calibrating,
                        ecoScore = (current.ecoScore + smoothBonus).coerceIn(0, 100)
                    )
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !_state.value.tracking) return

        when (event.sensor.type) {
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                processLinearAcceleration(event.values[0], event.values[1], event.values[2])
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (linearAccelSensor != null) return
                if (!gravityInitialized) {
                    gravity[0] = event.values[0]
                    gravity[1] = event.values[1]
                    gravity[2] = event.values[2]
                    gravityInitialized = true
                    return
                }
                val alpha = 0.85f
                gravity[0] = alpha * gravity[0] + (1 - alpha) * event.values[0]
                gravity[1] = alpha * gravity[1] + (1 - alpha) * event.values[1]
                gravity[2] = alpha * gravity[2] + (1 - alpha) * event.values[2]

                val lx = event.values[0] - gravity[0]
                val ly = event.values[1] - gravity[1]
                val lz = event.values[2] - gravity[2]
                processLinearAcceleration(lx, ly, lz)
            }
            Sensor.TYPE_GYROSCOPE -> {
                latestYawRateRadS = abs(event.values[2])
            }
        }
    }

    private fun processLinearAcceleration(rawX: Float, rawY: Float, rawZ: Float) {
        // Remap horizontal plane by DisplayManager rotation (API 24-37+ safe)
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val (rx, ry) = when (rotation) {
            Surface.ROTATION_90 -> -rawY to rawX
            Surface.ROTATION_180 -> -rawX to -rawY
            Surface.ROTATION_270 -> rawY to -rawX
            else -> rawX to rawY
        }

        val current = _state.value
        if (current.calibrating) {
            calibrationSumX += rx
            calibrationSumY += ry
            calibrationSamples++
            return
        }

        // Combine Z gently when mounted upright vs flat in console
        val adjX = rx - baselineAx
        val adjY = (ry - baselineAy) + (rawZ * 0.25f)

        val filter = 0.28f
        smoothedLatMs2 = smoothedLatMs2 * (1f - filter) + adjX * filter
        smoothedLongMs2 = smoothedLongMs2 * (1f - filter) + adjY * filter

        val longG = (smoothedLongMs2 / GRAVITY_MS2).coerceIn(-1.5f, 1.5f)
        val latG = (smoothedLatMs2 / GRAVITY_MS2).coerceIn(-1.5f, 1.5f)

        val peakAccelG = maxOf(current.peakAccelG, if (longG > 0f) longG.toDouble() else 0.0)
        val peakBrakeG = maxOf(current.peakBrakeG, if (longG < 0f) abs(longG.toDouble()) else 0.0)
        val peakLatG = maxOf(current.peakLateralG, abs(latG.toDouble()))

        _state.update {
            it.copy(
                longitudinalG = longG,
                lateralG = latG,
                peakAccelG = peakAccelG,
                peakBrakeG = peakBrakeG,
                peakLateralG = peakLatG
            )
        }

        evaluateRashThresholds(smoothedLongMs2, abs(smoothedLatMs2), abs(longG), abs(latG))
    }

    private fun evaluateRashThresholds(
        longMs2: Float,
        absLatMs2: Float,
        absLongG: Float,
        absLatG: Float
    ) {
        val now = System.currentTimeMillis()
        if (now - lastAnyAlertMs < GLOBAL_COOLDOWN_MS) return

        val prefs = preferencesProvider()
        val speedKmh = _state.value.speedKmh
        val speedMs = (speedKmh / 3.6).toFloat()

        // Detect sharp cornering from lateral G OR gyro yaw rate when moving (or high lateral force)
        val effectiveLatG = if (speedMs > 4f && latestYawRateRadS > 0.25f) {
            maxOf(absLatG, ((speedMs * latestYawRateRadS) / GRAVITY_MS2))
        } else {
            absLatG
        }

        val triggered: Pair<RashEventType, Double>? = when {
            longMs2 > prefs.accelThresholdMs2 && abs(longMs2) >= absLatMs2 ->
                RashEventType.HARSH_ACCEL to absLongG.toDouble()
            longMs2 < -prefs.brakeThresholdMs2 && abs(longMs2) >= absLatMs2 ->
                RashEventType.HARSH_BRAKE to absLongG.toDouble()
            effectiveLatG > prefs.turnThresholdG ->
                RashEventType.SHARP_TURN to effectiveLatG.toDouble()
            else -> null
        }

        if (triggered == null) return
        val (eventType, intensityG) = triggered
        val lastSameType = lastAlertByTypeMs[eventType] ?: 0L
        if (now - lastSameType < SAME_TYPE_COOLDOWN_MS) return

        lastAnyAlertMs = now
        lastAlertByTypeMs[eventType] = now

        val offsetSec = _state.value.elapsedSec
        val record = DriveEventRecord(
            type = eventType.name,
            intensityG = intensityG.coerceIn(0.0, 5.0),
            speedKmh = speedKmh,
            offsetSec = offsetSec
        )
        if (recordedEvents.size < 50) {
            recordedEvents.add(0, record)
        }

        val penalty = when (eventType) {
            RashEventType.HARSH_ACCEL -> if (intensityG > 0.5) 7 else 4
            RashEventType.HARSH_BRAKE -> if (intensityG > 0.55) 8 else 5
            RashEventType.SHARP_TURN -> if (intensityG > 0.55) 8 else 5
        }

        _state.update { current ->
            current.copy(
                harshAccelCount = current.harshAccelCount + if (eventType == RashEventType.HARSH_ACCEL) 1 else 0,
                harshBrakeCount = current.harshBrakeCount + if (eventType == RashEventType.HARSH_BRAKE) 1 else 0,
                sharpTurnCount = current.sharpTurnCount + if (eventType == RashEventType.SHARP_TURN) 1 else 0,
                ecoScore = (current.ecoScore - penalty).coerceIn(0, 100),
                activeAlert = eventType,
                activeAlertIntensityG = intensityG,
                recentEvents = recordedEvents.toList()
            )
        }

        beepAlertPlayer.playAlert(eventType, prefs)

        alertClearJob?.cancel()
        alertClearJob = scope.launch {
            delay(2600L)
            _state.update { it.copy(activeAlert = null, activeAlertIntensityG = 0.0) }
        }
    }

    override fun onLocationChanged(location: Location) {
        if (!_state.value.tracking) return

        val speedKmh = if (location.hasSpeed()) {
            (location.speed * 3.6).coerceIn(0.0, 320.0)
        } else {
            val prev = lastLocation
            if (prev != null) {
                val dtSec = (location.time - prev.time) / 1000.0
                if (dtSec > 0.2) {
                    val distM = prev.distanceTo(location).toDouble()
                    ((distM / dtSec) * 3.6).coerceIn(0.0, 320.0)
                } else 0.0
            } else 0.0
        }

        val addedKm = lastLocation?.let { prev ->
            val d = prev.distanceTo(location)
            if (d in 1.5f..500f && location.accuracy <= 35f) d / 1000.0 else 0.0
        } ?: 0.0

        lastLocation = location
        if (speedKmh > 1.0) {
            speedSumKmh += speedKmh
            speedSamples++
        }

        _state.update { current ->
            current.copy(
                gpsLocked = true,
                speedKmh = speedKmh,
                maxSpeedKmh = maxOf(current.maxSpeedKmh, speedKmh),
                distanceKm = current.distanceKm + addedKm
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onProviderEnabled(provider: String) {
        refreshSensorAvailability()
    }

    override fun onProviderDisabled(provider: String) {
        refreshSensorAvailability()
    }

    companion object {
        private const val GRAVITY_MS2 = 9.80665f
        private const val CALIBRATION_MS = 1100L
        private const val GLOBAL_COOLDOWN_MS = 2200L
        private const val SAME_TYPE_COOLDOWN_MS = 3800L

        fun totalG(longG: Float, latG: Float): Float = hypot(longG, latG)
    }
}
