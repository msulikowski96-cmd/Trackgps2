package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.share.GroupInfo
import com.example.data.share.GroupMember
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
    val sharingEnabled: Boolean = true,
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
        _state.update { it.copy(group = null, members = emptyList()) }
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
        _state.update {
            it.copy(group = snap.info, members = snap.members, lastRefreshMillis = System.currentTimeMillis(), error = null)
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
