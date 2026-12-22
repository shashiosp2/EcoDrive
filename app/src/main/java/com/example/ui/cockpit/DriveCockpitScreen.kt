package com.example.ui.cockpit

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DrivePreferences
import com.example.data.LiveTelemetryState
import com.example.data.RashEventType
import com.example.ui.components.LiveGForceGauge
import com.example.ui.components.ecoScoreColor
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.EmeraldEco
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale

@Composable
fun DriveCockpitScreen(
    telemetry: LiveTelemetryState,
    preferences: DrivePreferences,
    hasLocationPermission: Boolean,
    savingDrive: Boolean,
    onStartDrive: () -> Unit,
    onEndDrive: () -> Unit,
    onToggleBeep: () -> Unit,
    onPermissionResult: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    DisposableEffect(telemetry.tracking) {
        view.keepScreenOn = telemetry.tracking
        onDispose { view.keepScreenOn = false }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onPermissionResult()
        onStartDrive()
    }

    val speedDisplay = if (preferences.useMph) telemetry.speedKmh * 0.621371 else telemetry.speedKmh
    val speedUnit = if (preferences.useMph) "MPH" else "KM/H"
    val distDisplay = if (preferences.useMph) telemetry.distanceKm * 0.621371 else telemetry.distanceKm
    val distUnit = if (preferences.useMph) "mi" else "km"

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top telemetry status header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (telemetry.tracking) "Active Drive" else "EcoDrive",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusDotPill(
                            icon = if (telemetry.gpsLocked) Icons.Filled.GpsFixed else Icons.Filled.GpsOff,
                            text = when {
                                telemetry.gpsLocked -> "GPS Lock"
                                hasLocationPermission -> "GPS Waiting"
                                else -> "Sensors Only"
                            },
                            tint = if (telemetry.gpsLocked) EmeraldEco else CyanTelemetry
                        )
                        StatusDotPill(
                            icon = Icons.Filled.Sensors,
                            text = if (telemetry.hasLinearAccelSensor) "IMU Active" else "Accel Active",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Quick mute toggle (48dp touch target)
                Surface(
                    shape = CircleShape,
                    color = if (preferences.beepEnabled) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    IconButton(
                        onClick = onToggleBeep,
                        modifier = Modifier.testTag("toggle_beep_mute_button")
                    ) {
                        Icon(
                            imageVector = if (preferences.beepEnabled) {
                                Icons.AutoMirrored.Filled.VolumeUp
                            } else {
                                Icons.AutoMirrored.Filled.VolumeOff
                            },
                            contentDescription = if (preferences.beepEnabled) {
                                "Mute beep alerts"
                            } else {
                                "Unmute beep alerts"
                            },
                            tint = if (preferences.beepEnabled) {
                                EmeraldEco
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Flashing live rash-driving alert banner
            AnimatedVisibility(
                visible = telemetry.activeAlert != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val alert = telemetry.activeAlert ?: RashEventType.HARSH_ACCEL
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = CoralAlert,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Rash driving alert",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = alert.label.uppercase(Locale.US),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Peak %.2f G • Ease smoothly for better eco score",
                                    telemetry.activeAlertIntensityG
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }

            // Hero live G-force & Eco Gauge
            LiveGForceGauge(
                longitudinalG = telemetry.longitudinalG,
                lateralG = telemetry.lateralG,
                ecoScore = telemetry.ecoScore,
                speedValue = speedDisplay,
                speedUnit = speedUnit,
                tracking = telemetry.tracking,
                activeAlert = telemetry.activeAlert,
                calibrating = telemetry.calibrating,
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .widthIn(max = 310.dp)
                    .aspectRatio(1f)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Primary trip metrics strip
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    MetricCell(
                        label = "DURATION",
                        value = formatDuration(telemetry.elapsedSec),
                        valueColor = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCell(
                        label = "DISTANCE",
                        value = String.format(Locale.US, "%.2f %s", distDisplay, distUnit),
                        valueColor = CyanTelemetry,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCell(
                        label = "ECO SCORE",
                        value = "${telemetry.ecoScore}",
                        valueColor = ecoScoreColor(telemetry.ecoScore),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Live rash-event counter row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EventCounterChip(
                    icon = Icons.Filled.Bolt,
                    label = "Accel",
                    count = telemetry.harshAccelCount,
                    tint = AmberCaution,
                    modifier = Modifier.weight(1f)
                )
                EventCounterChip(
                    icon = Icons.Filled.Warning,
                    label = "Brake",
                    count = telemetry.harshBrakeCount,
                    tint = CoralAlert,
                    modifier = Modifier.weight(1f)
                )
                EventCounterChip(
                    icon = Icons.Filled.TurnSharpRight,
                    label = "Turns",
                    count = telemetry.sharpTurnCount,
                    tint = CyanTelemetry,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Primary Start / End Drive Action Button
            val btnColor by animateColorAsState(
                targetValue = if (telemetry.tracking) CoralAlert else EmeraldEco,
                label = "drive_btn_color"
            )
            val btnTextColor = if (telemetry.tracking) Color.White else MaterialTheme.colorScheme.onPrimary

            Button(
                onClick = {
                    if (telemetry.tracking) {
                        onEndDrive()
                    } else if (!hasLocationPermission) {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    } else {
                        onStartDrive()
                    }
                },
                enabled = !savingDrive,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = btnColor,
                    contentColor = btnTextColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .testTag(if (telemetry.tracking) "end_drive_button" else "start_drive_button")
            ) {
                if (savingDrive) {
                    CircularProgressIndicator(
                        color = btnTextColor,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Saving trip & getting tips...",
                        style = MaterialTheme.typography.titleMedium
                    )
                } else {
                    Icon(
                        imageVector = if (telemetry.tracking) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (telemetry.tracking) "End Drive & Get Eco Tips" else "Start Drive",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (telemetry.tracking) {
                    "Screen stays awake while tracking. Beep alerts are ${if (preferences.beepEnabled) "ON" else "MUTED"}."
                } else {
                    "Mount your phone securely before starting. Alerts use live motion sensors and optional GPS."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Recent live event feed when driving
            if (telemetry.recentEvents.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Recent Alerts",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    telemetry.recentEvents.take(4).forEach { ev ->
                        val color = when (ev.eventType) {
                            RashEventType.HARSH_ACCEL -> AmberCaution
                            RashEventType.HARSH_BRAKE -> CoralAlert
                            RashEventType.SHARP_TURN -> CyanTelemetry
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = ev.eventType.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = String.format(Locale.US, "%.2fG • %s", ev.intensityG, formatDuration(ev.offsetSec)),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = color
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StatusDotPill(
    icon: ImageVector,
    text: String,
    tint: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint
        )
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleLarge,
            color = valueColor,
            maxLines = 1
        )
    }
}

@Composable
private fun EventCounterChip(
    icon: ImageVector,
    label: String,
    count: Int,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val active = count > 0
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (active) tint.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) tint else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "$count",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = if (active) tint else MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

fun formatDuration(totalSec: Long): String {
    val mins = totalSec / 60
    val secs = totalSec % 60
    return if (mins >= 60) {
        val hrs = mins / 60
        val remMins = mins % 60
        String.format(Locale.US, "%d:%02d:%02d", hrs, remMins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
