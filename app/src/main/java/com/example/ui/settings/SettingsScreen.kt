package com.example.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BeepStyle
import com.example.data.DrivePreferences
import com.example.data.RashEventType
import com.example.data.SensitivityPreset
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.EmeraldEco
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    preferences: DrivePreferences,
    savedDriveCount: Int,
    dbTransferBusy: Boolean,
    onUpdatePreferences: ((DrivePreferences) -> DrivePreferences) -> Unit,
    onTestBeep: (RashEventType) -> Unit,
    onExportJson: (Uri) -> Unit,
    onExportSqlite: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onClearAllDrives: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }

    val jsonExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let(onExportJson)
    }

    val sqliteExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let(onExportSqlite)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onImportBackup)
    }

    val dateStamp = remember {
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(
                    text = "Alerts & Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Customize beep alerts, thresholds, and local database backups.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Audio & Haptics Section
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SectionHeader(Icons.AutoMirrored.Filled.VolumeUp, "Beep Alerts", EmeraldEco)

                    ToggleRow(
                        title = "Audio Beep Warnings",
                        subtitle = "Sound a beep on harsh acceleration, braking, or sharp turns",
                        checked = preferences.beepEnabled,
                        onCheckedChange = { enabled ->
                            onUpdatePreferences { it.copy(beepEnabled = enabled) }
                        },
                        testTag = "switch_beep_enabled"
                    )

                    ToggleRow(
                        title = "Vibration Feedback",
                        subtitle = "Add a haptic pulse when mounted in a cradle",
                        checked = preferences.hapticEnabled,
                        onCheckedChange = { enabled ->
                            onUpdatePreferences { it.copy(hapticEnabled = enabled) }
                        },
                        testTag = "switch_haptic_enabled"
                    )

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Beep Volume",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${(preferences.beepVolume * 100).toInt()}%",
                                fontFamily = JetBrainsMonoFamily,
                                color = EmeraldEco
                            )
                        }
                        Slider(
                            value = preferences.beepVolume,
                            onValueChange = { v -> onUpdatePreferences { it.copy(beepVolume = v) } },
                            valueRange = 0.2f..1.0f,
                            enabled = preferences.beepEnabled,
                            colors = SliderDefaults.colors(
                                thumbColor = EmeraldEco,
                                activeTrackColor = EmeraldEco
                            ),
                            modifier = Modifier.testTag("slider_beep_volume")
                        )
                    }

                    Column {
                        Text(
                            text = "Alert Tone Style",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BeepStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = preferences.beepStyle == style,
                                    onClick = { onUpdatePreferences { it.copy(beepStyle = style) } },
                                    label = { Text(style.label, maxLines = 1) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = EmeraldEco
                                    ),
                                    modifier = Modifier.testTag("beep_style_${style.name.lowercase(Locale.US)}")
                                )
                            }
                        }
                    }

                    Column {
                        Text(
                            text = "Test Alert Beeps",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TestBeepButton(
                                label = "Accel",
                                icon = Icons.Filled.Bolt,
                                tint = AmberCaution,
                                onClick = { onTestBeep(RashEventType.HARSH_ACCEL) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("test_beep_accel")
                            )
                            TestBeepButton(
                                label = "Brake",
                                icon = Icons.Filled.Warning,
                                tint = CoralAlert,
                                onClick = { onTestBeep(RashEventType.HARSH_BRAKE) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("test_beep_brake")
                            )
                            TestBeepButton(
                                label = "Turn",
                                icon = Icons.Filled.TurnSharpRight,
                                tint = CyanTelemetry,
                                onClick = { onTestBeep(RashEventType.SHARP_TURN) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("test_beep_turn")
                            )
                        }
                    }
                }
            }

            // Sensitivity Thresholds Section
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SectionHeader(Icons.Filled.Speed, "Sensitivity & Units", CyanTelemetry)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SensitivityPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = preferences.activePreset == preset,
                                onClick = {
                                    onUpdatePreferences {
                                        it.copy(
                                            accelThresholdMs2 = preset.accelThresholdMs2,
                                            brakeThresholdMs2 = preset.brakeThresholdMs2,
                                            turnThresholdG = preset.turnThresholdG
                                        )
                                    }
                                },
                                label = { Text(preset.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = CyanTelemetry
                                ),
                                modifier = Modifier.testTag("preset_${preset.name.lowercase(Locale.US)}")
                            )
                        }
                    }

                    ThresholdSlider(
                        label = "Harsh Acceleration",
                        valueText = String.format(Locale.US, "%.1f m/s²", preferences.accelThresholdMs2),
                        value = preferences.accelThresholdMs2,
                        range = 1.8f..5.5f,
                        tint = AmberCaution,
                        onValueChange = { v -> onUpdatePreferences { it.copy(accelThresholdMs2 = v) } }
                    )

                    ThresholdSlider(
                        label = "Hard Braking",
                        valueText = String.format(Locale.US, "%.1f m/s²", preferences.brakeThresholdMs2),
                        value = preferences.brakeThresholdMs2,
                        range = 2.2f..6.5f,
                        tint = CoralAlert,
                        onValueChange = { v -> onUpdatePreferences { it.copy(brakeThresholdMs2 = v) } }
                    )

                    ThresholdSlider(
                        label = "Sharp Cornering",
                        valueText = String.format(Locale.US, "%.2f G", preferences.turnThresholdG),
                        value = preferences.turnThresholdG,
                        range = 0.20f..0.60f,
                        tint = CyanTelemetry,
                        onValueChange = { v -> onUpdatePreferences { it.copy(turnThresholdG = v) } }
                    )

                    ToggleRow(
                        title = "Ignore Road Bumps",
                        subtitle = "Filters potholes, speed bumps, and vertical jolts from triggering turn alerts",
                        checked = preferences.bumpFilterEnabled,
                        onCheckedChange = { enabled ->
                            onUpdatePreferences { it.copy(bumpFilterEnabled = enabled) }
                        },
                        testTag = "switch_bump_filter"
                    )

                    ToggleRow(
                        title = "Use Imperial Units (mph / mi)",
                        subtitle = if (preferences.useMph) "Showing mph and miles" else "Showing km/h and kilometers",
                        checked = preferences.useMph,
                        onCheckedChange = { mph -> onUpdatePreferences { it.copy(useMph = mph) } },
                        testTag = "switch_use_mph"
                    )
                }
            }

            // Local SQL Database Export / Import Section
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeader(Icons.Filled.Storage, "Local SQL Database", EmeraldEco)

                    Text(
                        text = "$savedDriveCount trip${if (savedDriveCount == 1) "" else "s"} stored strictly on this device (ecodrive.db). No account or cloud sync.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (dbTransferBusy) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                color = EmeraldEco,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Working with backup file...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EmeraldEco
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { jsonExportLauncher.launch("ecodrive_backup_$dateStamp.json") },
                            enabled = !dbTransferBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldEco,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_json_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Upload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export JSON", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { sqliteExportLauncher.launch("ecodrive_$dateStamp.db") },
                            enabled = !dbTransferBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanTelemetry),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_sqlite_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storage,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export .db", maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            importLauncher.launch(
                                arrayOf(
                                    "application/json",
                                    "application/octet-stream",
                                    "application/x-sqlite3",
                                    "application/vnd.sqlite3",
                                    "*/*"
                                )
                            )
                        },
                        enabled = !dbTransferBusy,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("import_backup_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Import Backup (.json or .db)")
                    }

                    if (savedDriveCount > 0) {
                        OutlinedButton(
                            onClick = { showClearDialog = true },
                            enabled = !dbTransferBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralAlert),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("clear_all_drives_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteForever,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Clear All Local Drives")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear all local drives?") },
            text = {
                Text("This permanently deletes all $savedDriveCount trips stored on this device. Export a backup first if you want to keep them.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAllDrives()
                    }
                ) {
                    Text("Delete All", color = CoralAlert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = EmeraldEco
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun ThresholdSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tint: Color,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueText,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                color = tint
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = tint,
                activeTrackColor = tint
            )
        )
    }
}

@Composable
private fun TestBeepButton(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = tint),
        modifier = modifier.height(48.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "Test $label beep",
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, maxLines = 1)
    }
}
