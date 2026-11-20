package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.share.GroupEvent
import com.example.data.share.GroupInfo
import com.example.data.share.GroupMember
import com.example.data.share.GroupNotifier
import com.example.data.share.GroupPlace
import com.example.data.share.GroupShareException
import com.example.data.share.GroupShareRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupUiState(
    val displayName: String = "",
    val group: GroupInfo? = null,
    val members: List<GroupMember> = emptyList(),
    /** Miejsca grupy (Dom, Praca…). */
    val places: List<GroupPlace> = emptyList(),
    /** Ostatnie zdarzenia (24 h), najnowsze pierwsze. */
    val events: List<GroupEvent> = emptyList(),
    val sharingEnabled: Boolean = true,
    /** Ten telefon ma włączony alarm SOS. */
    val sosActive: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val lastRefreshMillis: Long? = null,
)

class GroupViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = GroupShareRepository.get(application)

    private val _state = MutableStateFlow(
        GroupUiState(
            displayName = repo.displayName,
            group = repo.currentGroup,
            sharingEnabled = repo.sharingEnabled,
            sosActive = repo.sosActive,
        )
    )
    val state: StateFlow<GroupUiState> = _state.asStateFlow()

    fun saveName(name: String) {
        repo.displayName = name
        _state.update { it.copy(displayName = repo.displayName, error = null) }
    }

    fun createGroup(groupName: String) = runAction {
        val info = repo.createGroup(groupName)
        _state.update { it.copy(group = info) }
        refreshNow()
    }

    fun joinGroup(code: String) = runAction {
        if (code.trim().length < 6) throw GroupShareException("bad_code", "Kod grupy ma 6 znaków.")
        val info = repo.joinGroup(code)
        _state.update { it.copy(group = info) }
        refreshNow()
    }

    fun leaveGroup() = runAction {
        repo.leaveGroup()
        _state.update { it.copy(group = null, members = emptyList(), places = emptyList(), events = emptyList()) }
    }

    /** Wysyła SOS do grupy – znacznik tej osoby zaczyna migać u wszystkich. */
    fun sendSos() = runAction {
        repo.setSos(true)
        _state.update { it.copy(sosActive = true, sharingEnabled = true) }
        refreshNow()
    }

    fun cancelSos() = runAction {
        repo.setSos(false)
        _state.update { it.copy(sosActive = false) }
        refreshNow()
    }

    /** Dodaje miejsce grupy w podanym punkcie (zwykle Twoja obecna pozycja). */
    fun addPlace(name: String, latitude: Double, longitude: Double, radiusMeters: Int) = runAction {
        repo.addPlace(name, latitude, longitude, radiusMeters)
        refreshNow()
    }

    fun deletePlace(placeId: String) = runAction {
        repo.deletePlace(placeId)
        _state.update { st -> st.copy(places = st.places.filterNot { it.id == placeId }) }
        refreshNow()
    }

    fun deleteMyData() = runAction {
        repo.deleteMyData()
        _state.value = GroupUiState(displayName = "", group = null, sharingEnabled = repo.sharingEnabled)
    }

    fun setSharing(enabled: Boolean) = runAction {
        repo.setSharing(enabled)
        _state.update { it.copy(sharingEnabled = enabled) }
        refreshNow()
    }

    fun clearError() = _state.update { it.copy(error = null) }

    /** Odświeżanie pozycji grupy co 10 s, dopóki ekran jest widoczny. */
    suspend fun autoRefresh() {
        while (true) {
            if (repo.currentGroup != null) {
                try {
                    refreshNow()
                } catch (e: GroupShareException) {
                    _state.update { it.copy(error = e.message, group = repo.currentGroup) }
                } catch (_: Exception) {
                }
            }
            delay(10_000)
        }
    }

    private suspend fun refreshNow() {
        val snap = repo.fetchGroup() ?: return
        GroupNotifier.process(getApplication(), snap)
        // Serwer jest źródłem prawdy (SOS wygasa po 2 h)
        val mySos = snap.members.firstOrNull { it.isMe }?.sos ?: repo.sosActive
        _state.update {
            it.copy(
                group = snap.info, members = snap.members, sosActive = mySos,
                places = snap.places, events = snap.events,
                lastRefreshMillis = System.currentTimeMillis(), error = null
            )
        }
    }

    private fun runAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                block()
            } catch (e: GroupShareException) {
                _state.update { it.copy(error = e.message, group = repo.currentGroup) }
            } catch (e: Exception) {
                _state.update { it.copy(error = "Coś poszło nie tak. Spróbuj ponownie.") }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
