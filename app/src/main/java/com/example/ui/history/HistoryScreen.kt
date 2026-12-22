package com.example.ui.history

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DrivePreferences
import com.example.data.DriveSession
import com.example.data.UiState
import com.example.ui.cockpit.formatDuration
import com.example.ui.components.EcoScoreRing
import com.example.ui.components.EcoTrendSparkline
import com.example.ui.components.ecoScoreColor
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.EmeraldEco
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DriveFilter(val label: String) {
    ALL("All"),
    ECO("Eco 80+"),
    NEEDS_FOCUS("Needs Focus")
}

@Composable
fun HistoryScreen(
    drivesState: UiState<List<DriveSession>>,
    preferences: DrivePreferences,
    onDriveClick: (DriveSession) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf(DriveFilter.ALL) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (drivesState) {
            UiState.Idle, UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = EmeraldEco)
                }
            }
            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.widthIn(max = 460.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = CoralAlert,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Could not load driving history",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = drivesState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
            is UiState.Success -> {
                val allDrives = drivesState.data
                val filteredDrives = remember(allDrives, selectedFilter) {
                    when (selectedFilter) {
                        DriveFilter.ALL -> allDrives
                        DriveFilter.ECO -> allDrives.filter { it.ecoScore >= 80L }
                        DriveFilter.NEEDS_FOCUS -> allDrives.filter { it.ecoScore < 80L }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 620.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(
                            text = "Trip History",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Review past drives, eco scores, and coaching advice.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (allDrives.isEmpty()) {
                        item {
                            EmptyDrivesCard()
                        }
                    } else {
                        item {
                            SummaryOverviewCard(drives = allDrives, useMph = preferences.useMph)
                        }

                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                DriveFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = selectedFilter == filter,
                                        onClick = { selectedFilter = filter },
                                        label = { Text(filter.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = EmeraldEco
                                        ),
                                        modifier = Modifier.testTag("filter_chip_${filter.name.lowercase(Locale.US)}")
                                    )
                                }
                            }
                        }

                        if (filteredDrives.isEmpty()) {
                            item {
                                Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No trips match this filter yet.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(28.dp)
                                    )
                                }
                            }
                        } else {
                            items(
                                items = filteredDrives,
                                key = { if (it.id > 0L) it.id else it.startedAtMs }
                            ) { drive ->
                                DriveHistoryCard(
                                    drive = drive,
                                    useMph = preferences.useMph,
                                    onClick = { onDriveClick(drive) }
                                )
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SummaryOverviewCard(
    drives: List<DriveSession>,
    useMph: Boolean
) {
    val avgScore = remember(drives) {
        if (drives.isEmpty()) 100 else drives.map { it.ecoScore.toInt() }.average().toInt()
    }
    val totalDistKm = remember(drives) { drives.sumOf { it.distanceKm } }
    val totalRash = remember(drives) { drives.sumOf { it.totalRashEvents } }
    val distDisplay = if (useMph) totalDistKm * 0.621371 else totalDistKm
    val distUnit = if (useMph) "mi" else "km"
    val recentTrend = remember(drives) {
        drives.take(10).reversed().map { it.ecoScore.toInt() }
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatPill(label = "AVG ECO", value = "$avgScore", color = ecoScoreColor(avgScore))
                StatPill(
                    label = "DISTANCE",
                    value = String.format(Locale.US, "%.1f %s", distDisplay, distUnit),
                    color = CyanTelemetry
                )
                StatPill(
                    label = "TRIPS",
                    value = "${drives.size}",
                    color = MaterialTheme.colorScheme.onBackground
                )
                StatPill(
                    label = "ALERTS",
                    value = "$totalRash",
                    color = if (totalRash == 0L) EmeraldEco else CoralAlert
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "RECENT ECO SCORE TREND",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            EcoTrendSparkline(
                scores = recentTrend,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
            )
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleLarge,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DriveHistoryCard(
    drive: DriveSession,
    useMph: Boolean,
    onClick: () -> Unit
) {
    val dateStr = remember(drive.startedAtMs) {
        SimpleDateFormat("MMM d • h:mm a", Locale.getDefault()).format(Date(drive.startedAtMs))
    }
    val distValue = if (useMph) drive.distanceKm * 0.621371 else drive.distanceKm
    val distUnit = if (useMph) "mi" else "km"

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("drive_history_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EcoScoreRing(score = drive.ecoScore.toInt(), size = 54.dp, strokeWidth = 5.dp)
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${formatDuration(drive.durationSec)} • " +
                            String.format(Locale.US, "%.2f %s", distValue, distUnit),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MiniEventCount(Icons.Filled.Bolt, drive.harshAccelCount.toInt(), AmberCaution)
                        MiniEventCount(Icons.Filled.Warning, drive.harshBrakeCount.toInt(), CoralAlert)
                        MiniEventCount(Icons.Filled.TurnSharpRight, drive.sharpTurnCount.toInt(), CyanTelemetry)
                    }
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "View drive details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!drive.coachingHighlight.isNullOrBlank() || drive.coachingTips.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Eco,
                            contentDescription = null,
                            tint = EmeraldEco,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = drive.coachingTips.firstOrNull()
                                ?: drive.coachingHighlight.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniEventCount(icon: ImageVector, count: Int, tint: Color) {
    val color = if (count > 0) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
private fun EmptyDrivesCard() {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        Column(
            modifier = Modifier.padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_drives),
                contentDescription = "Scenic empty road illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "No trips recorded yet",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Head to the Drive tab and tap Start Drive to track smoothness, get beep alerts, and unlock post-drive eco tips.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}
