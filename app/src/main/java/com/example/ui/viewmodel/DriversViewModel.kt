package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.drivers.DriverProfile
import com.example.data.drivers.DriverRatingsException
import com.example.data.drivers.DriverRatingsRepository
import com.example.data.drivers.PlateInfo
import com.example.data.drivers.RankEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DriversTab { RANKING, RATE, PROFILE }

data class DriversUiState(
    val loggedIn: Boolean = false,
    val tab: DriversTab = DriversTab.RANKING,
    val worst: Boolean = false,
    /** null = jeszcze nie wczytano. */
    val ranking: List<RankEntry>? = null,
    val query: String = "",
    val plate: PlateInfo? = null,
    val profile: DriverProfile? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** Krótki komunikat o powodzeniu, np. „Dziękujemy za ocenę”. */
    val message: String? = null,
)

class DriversViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = DriverRatingsRepository(application)

    private val _state = MutableStateFlow(DriversUiState(loggedIn = repo.isLoggedIn))
    val state: StateFlow<DriversUiState> = _state.asStateFlow()

    init {
        if (repo.isLoggedIn) loadRanking()
    }

    fun login(email: String, password: String) = run {
        repo.login(email, password)
        onLoggedIn()
    }

    fun register(email: String, password: String, nickname: String, plate: String) = run {
        repo.register(email, password, nickname, plate)
        onLoggedIn()
    }

    private suspend fun onLoggedIn() {
        _state.update { it.copy(loggedIn = true, tab = DriversTab.RANKING, ranking = null) }
        _state.update { it.copy(ranking = repo.ranking(it.worst)) }
    }

    fun logout() {
        repo.logout()
        _state.value = DriversUiState(loggedIn = false)
    }

    fun selectTab(tab: DriversTab) {
        _state.update { it.copy(tab = tab, error = null, message = null) }
        when (tab) {
            DriversTab.RANKING -> if (_state.value.ranking == null) loadRanking()
            DriversTab.PROFILE -> loadProfile()
            DriversTab.RATE -> Unit
        }
    }

    fun setWorst(worst: Boolean) {
        _state.update { it.copy(worst = worst, ranking = null) }
        loadRanking()
    }

    fun loadRanking() = run {
        val worst = _state.value.worst
        _state.update { it.copy(ranking = repo.ranking(worst)) }
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q.uppercase().take(10)) }

    /** Otwiera numer z rankingu w zakładce „Oceń”. */
    fun openPlate(plate: String) {
        _state.update { it.copy(tab = DriversTab.RATE, query = plate) }
        search()
    }

    fun search() = run {
        val q = _state.value.query
        if (!DriverRatingsRepository.isValidPlate(q)) {
            throw DriverRatingsException("Wpisz numer rejestracyjny (4–8 liter i cyfr).")
        }
        _state.update { it.copy(plate = repo.plate(q)) }
    }

    fun rate(rating: Int, comment: String) = run {
        val p = _state.value.plate ?: return@run
        repo.rate(p.plate, rating, comment)
        _state.update { it.copy(plate = repo.plate(p.plate), message = "Dziękujemy! Ocena zapisana.", ranking = null) }
    }

    fun report(reviewId: Int) = run {
        repo.report(reviewId)
        _state.update { it.copy(message = "Zgłoszono opinię. Po 3 zgłoszeniach zostanie ukryta.") }
    }

    fun loadProfile() = run {
        _state.update { it.copy(profile = repo.me()) }
    }

    fun deleteAccount() = run {
        repo.deleteAccount()
        _state.value = DriversUiState(loggedIn = false, message = "Konto i Twoje opinie zostały usunięte.")
    }

    fun clearMessages() = _state.update { it.copy(error = null, message = null) }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, message = null) }
            try {
                block()
            } catch (e: DriverRatingsException) {
                _state.update { it.copy(error = e.message, loggedIn = repo.isLoggedIn) }
            } catch (e: Exception) {
                _state.update { it.copy(error = "Coś poszło nie tak. Spróbuj ponownie.") }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
