package com.example.ui

import android.app.Application
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.EcoCoachRepository
import com.example.data.DrivePreferencesRepository
import com.example.data.UiState
import com.example.data.local.EcoDriveDatabase
import com.example.data.local.LocalDriveRepository
import com.example.ui.coaching.DriveCoachingScreen
import com.example.ui.cockpit.DriveCockpitScreen
import com.example.ui.history.HistoryScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.EmeraldEco

private enum class EcoTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DRIVE("Drive", Icons.Filled.Speed, Icons.Outlined.Speed, "nav_drive"),
    HISTORY("History", Icons.Filled.History, Icons.Outlined.History, "nav_history"),
    ALERTS("Alerts", Icons.Filled.Tune, Icons.Outlined.Tune, "nav_alerts")
}

@Composable
fun EcoDriveApp() {
    val context = LocalContext.current
    val application = context.applicationContext as Application

    val viewModel: EcoDriveViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val database = EcoDriveDatabase.getInstance(application)
                EcoDriveViewModel(
                    application = application,
                    driveRepository = LocalDriveRepository(application, database),
                    ecoCoachRepository = EcoCoachRepository(),
                    preferencesRepository = DrivePreferencesRepository(application)
                )
            }
        }
    )

    val telemetry by viewModel.liveTelemetry.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val drivesState by viewModel.drivesState.collectAsStateWithLifecycle()
    val selectedDrive by viewModel.selectedDrive.collectAsStateWithLifecycle()
    val coachingState by viewModel.coachingState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val saveInProgress by viewModel.saveInProgress.collectAsStateWithLifecycle()
    val dbTransferBusy by viewModel.dbTransferBusy.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(EcoTab.DRIVE) }
    var hasLocationPermission by remember { mutableStateOf(viewModel.hasLocationPermission()) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val savedDriveCount = (drivesState as? UiState.Success)?.data?.size ?: 0

    val activeDriveDetail = selectedDrive
    if (activeDriveDetail != null) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            DriveCoachingScreen(
                drive = activeDriveDetail,
                coachingState = coachingState,
                preferences = preferences,
                onBack = { viewModel.closeDriveDetail() },
                onRetryCoaching = { viewModel.regenerateCoaching() },
                onDeleteDrive = { viewModel.deleteDrive(activeDriveDetail.id) },
                modifier = Modifier.padding(innerPadding)
            )
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        EcoTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = EmeraldEco,
                                    selectedTextColor = EmeraldEco,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        EcoTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = EmeraldEco,
                                    selectedTextColor = EmeraldEco,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                when (currentTab) {
                    EcoTab.DRIVE -> DriveCockpitScreen(
                        telemetry = telemetry,
                        preferences = preferences,
                        hasLocationPermission = hasLocationPermission,
                        savingDrive = saveInProgress,
                        onStartDrive = { viewModel.startDrive() },
                        onEndDrive = { viewModel.endDriveAndCoach() },
                        onToggleBeep = {
                            viewModel.updatePreferences { it.copy(beepEnabled = !it.beepEnabled) }
                        },
                        onPermissionResult = {
                            hasLocationPermission = viewModel.hasLocationPermission()
                            viewModel.refreshSensorAvailability()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    EcoTab.HISTORY -> HistoryScreen(
                        drivesState = drivesState,
                        preferences = preferences,
                        onDriveClick = { viewModel.openDriveDetail(it) },
                        modifier = Modifier.weight(1f)
                    )
                    EcoTab.ALERTS -> SettingsScreen(
                        preferences = preferences,
                        savedDriveCount = savedDriveCount,
                        dbTransferBusy = dbTransferBusy,
                        onUpdatePreferences = { viewModel.updatePreferences(it) },
                        onTestBeep = { viewModel.testBeep(it) },
                        onExportJson = { viewModel.exportJsonBackup(it) },
                        onExportSqlite = { viewModel.exportSqliteDatabase(it) },
                        onImportBackup = { viewModel.importBackup(it) },
                        onClearAllDrives = { viewModel.clearAllDrives() },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
