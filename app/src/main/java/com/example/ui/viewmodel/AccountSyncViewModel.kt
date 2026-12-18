package com.example.ui.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cloud.CloudSyncRepository
import com.example.data.cloud.LocalDataSummary
import com.example.data.cloud.UserProfile
import com.example.data.export.FullBackupManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface CloudProfileUiState {
    data object Loading : CloudProfileUiState
    data class Success(val profile: UserProfile?) : CloudProfileUiState
    data class Error(val message: String) : CloudProfileUiState
}

class AccountSyncViewModel(
    private val repository: CloudSyncRepository,
    private val backupManager: FullBackupManager,
    private val currentUserId: String
) : ViewModel() {

    val profileState: StateFlow<CloudProfileUiState> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, CloudProfileUiState> { CloudProfileUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Błąd odczytu profilu chmury", rootError)
            emit(
                CloudProfileUiState.Error(
                    rootError.localizedMessage ?: "Nie udało się połączyć z chmurą"
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = CloudProfileUiState.Loading
        )

    val localSummary: StateFlow<LocalDataSummary> = repository.observeLocalSummary()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Błąd odczytu lokalnego podsumowania", error)
            emit(LocalDataSummary())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = LocalDataSummary()
        )

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isErrorStatus = MutableStateFlow(false)
    val isErrorStatus: StateFlow<Boolean> = _isErrorStatus.asStateFlow()

    fun uploadLocalToCloud() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _statusMessage.value = null
            _isErrorStatus.value = false
            val res = repository.uploadLocalToCloud()
            res.onSuccess { stats ->
                _statusMessage.value =
                    "Wysłano na konto: ${stats.routeGroups} tras, ${stats.routeStops} pkt, " +
                        "${stats.daySessions} dni, ${stats.vehicles} poj."
            }.onFailure { err ->
                _isErrorStatus.value = true
                _statusMessage.value = "Błąd wysyłania: ${err.localizedMessage ?: "brak połączenia"}"
            }
            _isBusy.value = false
        }
    }

    fun restoreCloudToLocal() {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _statusMessage.value = null
            _isErrorStatus.value = false
            val res = repository.restoreCloudToLocal()
            res.onSuccess { stats ->
                val totalNew = stats.routeGroups + stats.routeStops + stats.daySessions +
                    stats.vehicles + stats.fuelRefills + stats.serviceEntries
                _statusMessage.value = if (totalNew == 0) {
                    "Wszystkie dane z konta są już zapisane na tym telefonie."
                } else {
                    "Pobrano z konta: +${stats.routeGroups} tras, +${stats.routeStops} pkt, " +
                        "+${stats.daySessions} dni, +${stats.vehicles} poj."
                }
            }.onFailure { err ->
                _isErrorStatus.value = true
                _statusMessage.value = "Błąd pobierania: ${err.localizedMessage ?: "brak połączenia"}"
            }
            _isBusy.value = false
        }
    }

    fun exportFullBackup(onReady: (fileName: String, content: String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _statusMessage.value = null
            _isErrorStatus.value = false
            try {
                val json = backupManager.exportFullBackupJson()
                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                val fileName = "gps4_kopia_$stamp.json"
                onReady(fileName, json)
                _statusMessage.value = "Przygotowano pełną kopię zapasową ($fileName)."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isErrorStatus.value = true
                _statusMessage.value = "Nie udało się wyeksportować kopii: ${e.localizedMessage}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun importBackupUri(uri: Uri, syncToCloudAfter: Boolean = true) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _statusMessage.value = null
            _isErrorStatus.value = false
            val importRes = backupManager.importFromUri(uri)
            importRes.onSuccess { imported ->
                val baseMsg = "Zaimportowano (${imported.sourceFormat}): +${imported.routeGroupsAdded} tras, " +
                    "+${imported.routeStopsAdded} pkt, +${imported.daySessionsAdded} dni, +${imported.vehiclesAdded} poj."
                if (syncToCloudAfter) {
                    val cloudRes = repository.uploadLocalToCloud()
                    cloudRes.onSuccess {
                        _statusMessage.value = "$baseMsg i zapisano na koncie w chmurze."
                    }.onFailure {
                        _statusMessage.value = "$baseMsg (nie udało się wysłać do chmury — użyj przycisku Wyślij)."
                    }
                } else {
                    _statusMessage.value = baseMsg
                }
            }.onFailure { err ->
                _isErrorStatus.value = true
                _statusMessage.value = err.localizedMessage ?: "Nie udało się zaimportować pliku."
            }
            _isBusy.value = false
        }
    }

    fun clearStatus() {
        _statusMessage.value = null
        _isErrorStatus.value = false
    }

    private companion object {
        const val TAG = "AccountSyncVM"
    }
}
