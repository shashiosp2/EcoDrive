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
    private val gravitySensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val accelerometerSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscopeSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private val motionFilter = BumpResistantMotionFilter()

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

    // Gravity vector (from TYPE_GRAVITY when available, or low-pass TYPE_ACCELEROMETER fallback)
    private val gravityVec = floatArrayOf(0f, 0f, BumpResistantMotionFilter.GRAVITY_MS2)
    private var gravityInitialized = false

    // Full 3D gyroscope vector (rad/s) for gravity-aligned yaw computation
    private val gyroVec = floatArrayOf(0f, 0f, 0f)

    private var calibrationStartMs = 0L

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
        gyroVec[0] = 0f
        gyroVec[1] = 0f
        gyroVec[2] = 0f
        calibrationStartMs = now
        motionFilter.reset()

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
        gravitySensor?.let {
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
                    if (calibrationDone) {
                        motionFilter.finishCalibration()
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
            Sensor.TYPE_GRAVITY -> {
                gravityVec[0] = event.values[0]
                gravityVec[1] = event.values[1]
                gravityVec[2] = event.values[2]
                gravityInitialized = true
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                processLinearAcceleration(event.values[0], event.values[1], event.values[2])
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (gravitySensor == null) {
                    if (!gravityInitialized) {
                        gravityVec[0] = event.values[0]
                        gravityVec[1] = event.values[1]
                        gravityVec[2] = event.values[2]
                        gravityInitialized = true
                    } else {
                        val alpha = 0.88f
                        gravityVec[0] = alpha * gravityVec[0] + (1f - alpha) * event.values[0]
                        gravityVec[1] = alpha * gravityVec[1] + (1f - alpha) * event.values[1]
                        gravityVec[2] = alpha * gravityVec[2] + (1f - alpha) * event.values[2]
                    }
                }
                if (linearAccelSensor == null) {
                    val lx = event.values[0] - gravityVec[0]
                    val ly = event.values[1] - gravityVec[1]
                    val lz = event.values[2] - gravityVec[2]
                    processLinearAcceleration(lx, ly, lz)
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                gyroVec[0] = event.values[0]
                gyroVec[1] = event.values[1]
                gyroVec[2] = event.values[2]
            }
        }
    }

    private fun processLinearAcceleration(rawX: Float, rawY: Float, rawZ: Float) {
        val current = _state.value
        val nowMs = System.currentTimeMillis()
        val rotationDegrees = when (displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }

        val prefs = preferencesProvider()
        val output = motionFilter.processSample(
            nowMs = nowMs,
            calibrating = current.calibrating,
            linearX = rawX,
            linearY = rawY,
            linearZ = rawZ,
            gravityX = gravityVec[0],
            gravityY = gravityVec[1],
            gravityZ = gravityVec[2],
            gyroX = gyroVec[0],
            gyroY = gyroVec[1],
            gyroZ = gyroVec[2],
            hasGyroscope = gyroscopeSensor != null,
            displayRotationDegrees = rotationDegrees,
            speedKmh = current.speedKmh,
            prefs = prefs
        )

        if (current.calibrating) return

        val peakAccelG = maxOf(
            current.peakAccelG,
            if (output.longitudinalG > 0f) output.longitudinalG.toDouble() else 0.0
        )
        val peakBrakeG = maxOf(
            current.peakBrakeG,
            if (output.longitudinalG < 0f) abs(output.longitudinalG.toDouble()) else 0.0
        )
        val peakLatG = maxOf(current.peakLateralG, abs(output.lateralG.toDouble()))

        _state.update {
            it.copy(
                longitudinalG = output.longitudinalG,
                lateralG = output.lateralG,
                peakAccelG = peakAccelG,
                peakBrakeG = peakBrakeG,
                peakLateralG = peakLatG
            )
        }

        val eventType = output.triggeredEvent ?: return
        dispatchAlertIfReady(
            nowMs = nowMs,
            eventType = eventType,
            intensityG = output.triggeredIntensityG,
            prefs = prefs
        )
    }

    private fun dispatchAlertIfReady(
        nowMs: Long,
        eventType: RashEventType,
        intensityG: Double,
        prefs: DrivePreferences
    ) {
        if (nowMs - lastAnyAlertMs < GLOBAL_COOLDOWN_MS) return
        val lastSameType = lastAlertByTypeMs[eventType] ?: 0L
        if (nowMs - lastSameType < SAME_TYPE_COOLDOWN_MS) return

        lastAnyAlertMs = nowMs
        lastAlertByTypeMs[eventType] = nowMs

        val current = _state.value
        val record = DriveEventRecord(
            type = eventType.name,
            intensityG = intensityG.coerceIn(0.0, 5.0),
            speedKmh = current.speedKmh,
            offsetSec = current.elapsedSec
        )
        if (recordedEvents.size < 50) {
            recordedEvents.add(0, record)
        }

        val penalty = when (eventType) {
            RashEventType.HARSH_ACCEL -> if (intensityG > 0.5) 7 else 4
            RashEventType.HARSH_BRAKE -> if (intensityG > 0.55) 8 else 5
            RashEventType.SHARP_TURN -> if (intensityG > 0.55) 8 else 5
        }

        _state.update { stateNow ->
            stateNow.copy(
                harshAccelCount = stateNow.harshAccelCount + if (eventType == RashEventType.HARSH_ACCEL) 1 else 0,
                harshBrakeCount = stateNow.harshBrakeCount + if (eventType == RashEventType.HARSH_BRAKE) 1 else 0,
                sharpTurnCount = stateNow.sharpTurnCount + if (eventType == RashEventType.SHARP_TURN) 1 else 0,
                ecoScore = (stateNow.ecoScore - penalty).coerceIn(0, 100),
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
        private const val CALIBRATION_MS = 1100L
        private const val GLOBAL_COOLDOWN_MS = 2200L
        private const val SAME_TYPE_COOLDOWN_MS = 3800L

        fun totalG(longG: Float, latG: Float): Float = hypot(longG, latG)
    }
}
