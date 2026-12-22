package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.EcoCoachRepository
import com.example.data.DrivePreferences
import com.example.data.DrivePreferencesRepository
import com.example.data.DriveSession
import com.example.data.EcoCoachingResult
import com.example.data.LiveTelemetryState
import com.example.data.RashEventType
import com.example.data.UiState
import com.example.data.local.LocalDriveRepository
import com.example.driving.BeepAlertPlayer
import com.example.driving.DriveTelemetryEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class EcoDriveViewModel(
    application: Application,
    private val driveRepository: LocalDriveRepository,
    private val ecoCoachRepository: EcoCoachRepository,
    private val preferencesRepository: DrivePreferencesRepository
) : ViewModel() {

    private val beepAlertPlayer = BeepAlertPlayer(application)
    private val telemetryEngine = DriveTelemetryEngine(
        context = application,
        beepAlertPlayer = beepAlertPlayer,
        preferencesProvider = { preferencesRepository.preferences.value }
    )

    val preferences: StateFlow<DrivePreferences> = preferencesRepository.preferences
    val liveTelemetry: StateFlow<LiveTelemetryState> = telemetryEngine.state

    val drivesState: StateFlow<UiState<List<DriveSession>>> =
        driveRepository.observeDrives()
            .map<List<DriveSession>, UiState<List<DriveSession>>> { UiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(UiState.Error(error.message ?: "Unable to read local driving database."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    private val _selectedDrive = MutableStateFlow<DriveSession?>(null)
    val selectedDrive: StateFlow<DriveSession?> = _selectedDrive.asStateFlow()

    private val _coachingState = MutableStateFlow<UiState<EcoCoachingResult>>(UiState.Idle)
    val coachingState: StateFlow<UiState<EcoCoachingResult>> = _coachingState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _saveInProgress = MutableStateFlow(false)
    val saveInProgress: StateFlow<Boolean> = _saveInProgress.asStateFlow()

    private val _dbTransferBusy = MutableStateFlow(false)
    val dbTransferBusy: StateFlow<Boolean> = _dbTransferBusy.asStateFlow()

    fun hasLocationPermission(): Boolean = telemetryEngine.hasLocationPermission()

    fun refreshSensorAvailability() {
        telemetryEngine.refreshSensorAvailability()
    }

    fun startDrive() {
        _statusMessage.value = null
        telemetryEngine.startDrive()
    }

    fun endDriveAndCoach() {
        if (!liveTelemetry.value.tracking) return
        val completed = telemetryEngine.stopDrive()
        _selectedDrive.value = completed
        _coachingState.value = UiState.Idle
        _saveInProgress.value = true

        viewModelScope.launch {
            val saveResult = driveRepository.saveDrive(completed)
            val savedDrive = saveResult.fold(
                onSuccess = { rowId -> completed.copy(id = rowId) },
                onFailure = { error ->
                    _statusMessage.value = error.localizedMessage
                        ?: "Could not save drive to local database."
                    completed
                }
            )
            _selectedDrive.value = savedDrive
            _saveInProgress.value = false
            requestCoaching(savedDrive, persistToDb = savedDrive.id > 0L)
        }
    }

    fun openDriveDetail(session: DriveSession) {
        _selectedDrive.value = session
        if (!session.coachingSummary.isNullOrBlank() && session.coachingTips.isNotEmpty()) {
            _coachingState.value = UiState.Success(
                EcoCoachingResult(
                    summary = session.coachingSummary,
                    highlight = session.coachingHighlight.orEmpty(),
                    tips = session.coachingTips,
                    estimatedFuelSavedPct = session.estimatedFuelSavedPct ?: 5.0
                )
            )
        } else {
            _coachingState.value = UiState.Idle
            requestCoaching(session, persistToDb = session.id > 0L)
        }
    }

    fun closeDriveDetail() {
        _selectedDrive.value = null
        _coachingState.value = UiState.Idle
    }

    fun regenerateCoaching() {
        val drive = _selectedDrive.value ?: return
        requestCoaching(drive, persistToDb = drive.id > 0L)
    }

    private fun requestCoaching(session: DriveSession, persistToDb: Boolean) {
        viewModelScope.launch {
            _coachingState.value = UiState.Loading
            val result = ecoCoachRepository.generateEcoCoaching(session)
            result.fold(
                onSuccess = { coaching ->
                    _coachingState.value = UiState.Success(coaching)
                    _selectedDrive.value = _selectedDrive.value?.copy(
                        coachingSummary = coaching.summary,
                        coachingHighlight = coaching.highlight,
                        coachingTips = coaching.tips,
                        estimatedFuelSavedPct = coaching.estimatedFuelSavedPct
                    )
                    if (persistToDb && session.id > 0L) {
                        driveRepository.updateCoaching(session.id, coaching)
                            .onFailure { err ->
                                _statusMessage.value = err.localizedMessage
                                    ?: "Tips generated, but local save failed."
                            }
                    }
                },
                onFailure = { error ->
                    _coachingState.value = UiState.Error(
                        error.localizedMessage ?: "Failed to generate eco driving tips."
                    )
                }
            )
        }
    }

    fun deleteDrive(driveId: Long) {
        if (driveId <= 0L) {
            closeDriveDetail()
            return
        }
        viewModelScope.launch {
            driveRepository.deleteDrive(driveId)
                .onSuccess {
                    if (_selectedDrive.value?.id == driveId) {
                        closeDriveDetail()
                    }
                    _statusMessage.value = "Drive deleted."
                }
                .onFailure { error ->
                    _statusMessage.value = error.localizedMessage ?: "Failed to delete drive."
                }
        }
    }

    fun clearAllDrives() {
        viewModelScope.launch {
            driveRepository.clearAllDrives()
                .onSuccess {
                    closeDriveDetail()
                    _statusMessage.value = "All local drives cleared."
                }
                .onFailure { error ->
                    _statusMessage.value = error.localizedMessage ?: "Failed to clear database."
                }
        }
    }

    fun exportJsonBackup(destinationUri: Uri) {
        viewModelScope.launch {
            _dbTransferBusy.value = true
            driveRepository.exportJsonBackup(destinationUri)
                .onSuccess { count ->
                    _statusMessage.value = "Exported $count drive${if (count == 1) "" else "s"} to JSON backup."
                }
                .onFailure { error ->
                    _statusMessage.value = error.localizedMessage ?: "JSON export failed."
                }
            _dbTransferBusy.value = false
        }
    }

    fun exportSqliteDatabase(destinationUri: Uri) {
        viewModelScope.launch {
            _dbTransferBusy.value = true
            driveRepository.exportSqliteDatabase(destinationUri)
                .onSuccess { count ->
                    _statusMessage.value = "Exported SQLite database ($count drive${if (count == 1) "" else "s"})."
                }
                .onFailure { error ->
                    _statusMessage.value = error.localizedMessage ?: "SQLite export failed."
                }
            _dbTransferBusy.value = false
        }
    }

    fun importBackup(sourceUri: Uri) {
        viewModelScope.launch {
            _dbTransferBusy.value = true
            driveRepository.importBackup(sourceUri)
                .onSuccess { summary ->
                    _statusMessage.value = buildString {
                        append("Imported ${summary.importedCount} drive")
                        if (summary.importedCount != 1) append("s")
                        if (summary.skippedCount > 0) {
                            append(" (${summary.skippedCount} duplicate")
                            if (summary.skippedCount != 1) append("s")
                            append(" skipped)")
                        }
                        append(".")
                    }
                }
                .onFailure { error ->
                    _statusMessage.value = error.localizedMessage
                        ?: "Import failed. Choose a valid EcoDrive .json or .db file."
                }
            _dbTransferBusy.value = false
        }
    }

    fun updatePreferences(transform: (DrivePreferences) -> DrivePreferences) {
        preferencesRepository.update(transform)
    }

    fun testBeep(type: RashEventType) {
        telemetryEngine.testAlert(type)
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        telemetryEngine.destroy()
    }
}
