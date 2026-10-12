package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.ParsedAddress
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.navigation.CuOptOptimizer
import com.example.data.navigation.PlaceOptimizationResult
import com.example.data.repository.PhotoLocationData
import com.example.data.repository.TrackingRepository
import com.example.service.LocationTrackingService
import com.example.service.TrackingServiceController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class NavigationGuidanceState(
    val isNavigating: Boolean = false,
    val activeSessionId: Long? = null,
    val currentTargetPlace: PlaceEntity? = null,
    val currentTargetIndex: Int = 0,
    val allStops: List<PlaceEntity> = emptyList(),
    val distanceToTargetMeters: Double = 0.0,
    val bearingToTarget: Float = 0f
)

class TrackerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TrackingRepository(application)

    val liveState: StateFlow<LiveTrackingState> = LocationTrackingService.liveState
    val recentPoints: StateFlow<List<LocationPointEntity>> = LocationTrackingService.recentPoints

    val allSessions: StateFlow<List<DaySessionEntity>> = repository.getAllSessionsFlow()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _todayPlaces = MutableStateFlow<List<PlaceEntity>>(emptyList())
    val todayPlaces: StateFlow<List<PlaceEntity>> = _todayPlaces.asStateFlow()

    private val _todayTrips = MutableStateFlow<List<TripEntity>>(emptyList())
    val todayTrips: StateFlow<List<TripEntity>> = _todayTrips.asStateFlow()

    private val _currentTodaySession = MutableStateFlow<DaySessionEntity?>(null)
    val currentTodaySession: StateFlow<DaySessionEntity?> = _currentTodaySession.asStateFlow()

    private val _selectedSessionId = MutableStateFlow<Long?>(null)
    val selectedSessionId: StateFlow<Long?> = _selectedSessionId.asStateFlow()

    private val _navigationState = MutableStateFlow(NavigationGuidanceState())
    val navigationState: StateFlow<NavigationGuidanceState> = _navigationState.asStateFlow()

    private val _isFloatingBarActive = MutableStateFlow(false)
    val isFloatingBarActive: StateFlow<Boolean> = _isFloatingBarActive.asStateFlow()

    init {
        viewModelScope.launch {
            val session = repository.getTodaySession()
            _currentTodaySession.value = session
            loadSessionData(session.id)
        }
    }

    private fun loadSessionData(sessionId: Long) {
        viewModelScope.launch {
            repository.getPlacesForSessionFlow(sessionId).collect { places ->
                _todayPlaces.value = places
                updateNavigationGuidance(places)
            }
        }
        viewModelScope.launch {
            repository.getTripsForSessionFlow(sessionId).collect {
                _todayTrips.value = it
            }
        }
    }

    fun startTracking() {
        TrackingServiceController.startTracking(getApplication())
    }

    fun stopTracking() {
        TrackingServiceController.stopTracking(getApplication())
    }

    fun pauseTracking() {
        TrackingServiceController.pauseTracking(getApplication())
    }

    fun resumeTracking() {
        TrackingServiceController.resumeTracking(getApplication())
    }

    fun toggleFloatingBar() {
        _isFloatingBarActive.value = !_isFloatingBarActive.value
    }

    fun simulateMovementStep() {}
    fun toggleAutoSimulation() {}

    fun markCurrentPoint(
        name: String = "",
        category: String = "Punkt",
        notes: String = "",
        pauseAfterSaving: Boolean = false
    ) {
        val lat = liveState.value.currentLatitude ?: 52.2297
        val lon = liveState.value.currentLongitude ?: 21.0122
        viewModelScope.launch {
            val session = _currentTodaySession.value ?: repository.getTodaySession()
            repository.addWaypoint(
                sessionId = session.id,
                latitude = lat,
                longitude = lon,
                name = name,
                category = category,
                notes = notes
            )
            if (pauseAfterSaving) {
                pauseTracking()
            }
        }
    }

    fun updateTodayOdometers(startKm: Double?, endKm: Double?) {
        val session = _currentTodaySession.value ?: return
        viewModelScope.launch {
            repository.updateSessionOdometers(session.id, startKm, endKm)
            _currentTodaySession.value = repository.getSessionById(session.id)
        }
    }

    fun updatePlaceName(placeId: Long, newName: String) {
        viewModelScope.launch {
            repository.updatePlaceName(placeId, newName)
        }
    }

    fun selectSession(sessionId: Long?) {
        _selectedSessionId.value = sessionId
        if (sessionId != null) {
            loadSessionData(sessionId)
        }
    }

    fun createAndStartOptimizedRoute(
        routeName: String,
        points: List<PhotoLocationData>,
        onComplete: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val currentLat = liveState.value.currentLatitude
            val currentLon = liveState.value.currentLongitude

            val optimized = if (points.size > 2) {
                CuOptOptimizer.optimizeWithCuOpt(points, currentLat, currentLon).orderedPoints
            } else points

            val sessionId = repository.createSessionFromPhotos(routeName, optimized)
            selectSession(sessionId)
            activateRoute(sessionId)
            onComplete(sessionId)
        }
    }

    fun activateRoute(sessionId: Long) {
        startRouteGuidance(sessionId, optimizeFirst = true)
    }

    fun startRouteGuidance(sessionId: Long, optimizeFirst: Boolean = true) {
        viewModelScope.launch {
            val currentLat = liveState.value.currentLatitude
            val currentLon = liveState.value.currentLongitude

            val places = if (optimizeFirst) {
                repository.optimizeSessionRoute(sessionId, currentLat, currentLon).orderedPlaces
            } else {
                repository.getPlacesForSessionFlow(sessionId).first()
            }

            if (places.isNotEmpty()) {
                _navigationState.value = NavigationGuidanceState(
                    isNavigating = true,
                    activeSessionId = sessionId,
                    currentTargetPlace = places.firstOrNull(),
                    currentTargetIndex = 0,
                    allStops = places
                )
            }
        }
    }

    fun stopRouteGuidance() {
        _navigationState.value = NavigationGuidanceState(isNavigating = false)
    }

    fun nextStop() {
        val nav = _navigationState.value
        if (!nav.isNavigating || nav.allStops.isEmpty()) return
        val nextIdx = nav.currentTargetIndex + 1
        if (nextIdx in nav.allStops.indices) {
            _navigationState.update {
                it.copy(
                    currentTargetIndex = nextIdx,
                    currentTargetPlace = nav.allStops[nextIdx]
                )
            }
        } else {
            stopRouteGuidance()
        }
    }

    fun prevStop() {
        val nav = _navigationState.value
        if (!nav.isNavigating || nav.allStops.isEmpty()) return
        val prevIdx = (nav.currentTargetIndex - 1).coerceAtLeast(0)
        _navigationState.update {
            it.copy(
                currentTargetIndex = prevIdx,
                currentTargetPlace = nav.allStops[prevIdx]
            )
        }
    }

    fun selectStop(index: Int) {
        val nav = _navigationState.value
        if (!nav.isNavigating || index !in nav.allStops.indices) return
        _navigationState.update {
            it.copy(
                currentTargetIndex = index,
                currentTargetPlace = nav.allStops[index]
            )
        }
    }

    fun reoptimizeRemainingStops(
        onComplete: (PlaceOptimizationResult?) -> Unit = {}
    ) {
        val session = _currentTodaySession.value ?: return
        val currentLat = liveState.value.currentLatitude
        val currentLon = liveState.value.currentLongitude

        viewModelScope.launch {
            val result = repository.optimizeSessionRoute(session.id, currentLat, currentLon)
            loadSessionData(session.id)
            onComplete(result)
        }
    }

    private fun updateNavigationGuidance(places: List<PlaceEntity>) {
        val nav = _navigationState.value
        if (!nav.isNavigating || places.isEmpty()) return
        val target = nav.currentTargetPlace ?: places.firstOrNull()
        val currentLat = liveState.value.currentLatitude ?: return
        val currentLon = liveState.value.currentLongitude ?: return

        if (target != null) {
            val dist = com.example.data.location.TripAndPlaceDetector.calculateDistance(
                currentLat, currentLon,
                target.latitude, target.longitude
            )
            val bearing = com.example.data.navigation.RouteOptimizer.calculateBearing(
                currentLat, currentLon,
                target.latitude, target.longitude
            )
            _navigationState.update {
                it.copy(
                    allStops = places,
                    currentTargetPlace = target,
                    distanceToTargetMeters = dist,
                    bearingToTarget = bearing
                )
            }
        }
    }

    suspend fun parseAddressesFromImage(base64Image: String): List<ParsedAddress> = withContext(Dispatchers.IO) {
        val apiKey = com.example.BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) return@withContext emptyList()

        try {
            val prompt = "Extract all physical addresses and their titles from this image. Return JSON array [{ \"name\": \"...\", \"address\": \"...\" }]"
            val jsonBody = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", prompt) })
                        put(JSONObject().apply {
                            put("inline_data", JSONObject().apply {
                                put("mime_type", "image/jpeg")
                                put("data", base64Image)
                            })
                        })
                    })
                }))
            }

            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true

            conn.outputStream.write(jsonBody.toString().toByteArray())

            if (conn.responseCode == 200) {
                val resp = conn.inputStream.bufferedReader().readText()
                val jsonResp = JSONObject(resp)
                val text = jsonResp.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text") ?: ""

                val cleanJson = text.replace("```json", "").replace("```", "").trim()
                val jsonArray = JSONArray(cleanJson)
                val results = mutableListOf<ParsedAddress>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    results.add(
                        ParsedAddress(
                            name = obj.optString("name", "Punkt ${i + 1}"),
                            address = obj.optString("address", "")
                        )
                    )
                }
                return@withContext results
            }
        } catch (_: Exception) {}

        return@withContext emptyList()
    }
}
