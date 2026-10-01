package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TimelineEvent
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import com.example.data.repository.TrackingRepository
import com.example.service.FloatingBarService
import com.example.service.LocationTrackingService
import com.example.service.TrackingServiceController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ParsedAddress(
    val name: String,
    val address: String
)

class TrackerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TrackingRepository(application)

    // Live Tracking State from Foreground Service
    val liveState: StateFlow<LiveTrackingState> = LocationTrackingService.liveState
    val recentPoints: StateFlow<List<LocationPointEntity>> = LocationTrackingService.recentPoints

    // History Sessions from DB
    val allSessions: StateFlow<List<DaySessionEntity>> = repository.allSessions
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val activeSession: StateFlow<DaySessionEntity?> = repository.activeSessionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val latestSession: StateFlow<DaySessionEntity?> = repository.latestSessionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    // Selected Session for Detail Screen
    private val _selectedSession = MutableStateFlow<DaySessionEntity?>(null)
    val selectedSession: StateFlow<DaySessionEntity?> = _selectedSession.asStateFlow()

    private val _selectedPoints = MutableStateFlow<List<LocationPointEntity>>(emptyList())
    val selectedPoints: StateFlow<List<LocationPointEntity>> = _selectedPoints.asStateFlow()

    private val _selectedTrips = MutableStateFlow<List<TripEntity>>(emptyList())
    val selectedTrips: StateFlow<List<TripEntity>> = _selectedTrips.asStateFlow()

    private val _selectedPlaces = MutableStateFlow<List<PlaceEntity>>(emptyList())
    val selectedPlaces: StateFlow<List<PlaceEntity>> = _selectedPlaces.asStateFlow()

    private val _timelineEvents = MutableStateFlow<List<TimelineEvent>>(emptyList())
    val timelineEvents: StateFlow<List<TimelineEvent>> = _timelineEvents.asStateFlow()

    private val _todayPlaces = MutableStateFlow<List<PlaceEntity>>(emptyList())
    val todayPlaces: StateFlow<List<PlaceEntity>> = _todayPlaces.asStateFlow()

    // Floating Overlay Bar State
    val isFloatingBarRunning: StateFlow<Boolean> = FloatingBarService.isRunning

    private val _todayTrips = MutableStateFlow<List<TripEntity>>(emptyList())
    val todayTrips: StateFlow<List<TripEntity>> = _todayTrips.asStateFlow()

    init {
        // Auto-seed sample day if history is empty so user can immediately evaluate timeline and map
        viewModelScope.launch {
            repository.allSessions.collect { list ->
                if (list.isEmpty()) {
                    repository.seedSampleDay()
                }
            }
        }

        // Keep todayPlaces and todayTrips updated for the active or latest session
        viewModelScope.launch {
            activeSession.collect { session ->
                val targetId = session?.id ?: latestSession.value?.id
                if (targetId != null) {
                    repository.getPlacesForSession(targetId).collect { places ->
                        _todayPlaces.value = places
                    }
                }
            }
        }

        viewModelScope.launch {
            activeSession.collect { session ->
                val targetId = session?.id ?: latestSession.value?.id
                if (targetId != null) {
                    repository.getTripsForSession(targetId).collect { trips ->
                        _todayTrips.value = trips
                    }
                }
            }
        }
    }

    fun updatePlaceName(placeId: Long, newName: String) {
        viewModelScope.launch {
            repository.updatePlaceName(placeId, newName)
            val selectedId = _selectedSession.value?.id
            if (selectedId != null) {
                _selectedPlaces.value = repository.dao.getPlacesForSessionSync(selectedId)
                updateTimeline()
            }
            val targetId = activeSession.value?.id ?: latestSession.value?.id
            if (targetId != null) {
                _todayPlaces.value = repository.dao.getPlacesForSessionSync(targetId)
            }
        }
    }

    fun startTracking() {
        TrackingServiceController.startService(getApplication())
    }

    fun stopTracking() {
        TrackingServiceController.stopService(getApplication())
    }

    fun pauseTracking() {
        TrackingServiceController.pauseService(getApplication())
    }

    fun resumeTracking() {
        TrackingServiceController.resumeService(getApplication())
    }

    fun togglePauseTracking() {
        if (liveState.value.isPaused) {
            resumeTracking()
        } else {
            pauseTracking()
        }
    }

    fun startFloatingBar() {
        FloatingBarService.start(getApplication())
    }

    fun stopFloatingBar() {
        FloatingBarService.stop(getApplication())
    }

    fun toggleFloatingBar() {
        val app = getApplication<Application>()
        if (FloatingBarService.isRunning.value) {
            FloatingBarService.stop(app)
        } else {
            FloatingBarService.start(app)
        }
    }

    fun markCurrentPoint(
        name: String,
        category: String = "Punkt na trasie",
        note: String = "",
        pauseAfterSaving: Boolean = false
    ) {
        viewModelScope.launch {
            val curState = liveState.value
            val lat = curState.currentLatitude ?: 52.2297
            val lon = curState.currentLongitude ?: 21.0122

            val session = repository.getActiveSession() ?: repository.getOrCreateTodaySession()
            repository.markPointOnRoute(
                sessionId = session.id,
                name = name,
                category = category,
                note = note,
                latitude = lat,
                longitude = lon,
                isPausedStop = pauseAfterSaving || curState.isPaused
            )

            val updatedPlaces = repository.dao.getPlacesForSessionSync(session.id)
            _todayPlaces.value = updatedPlaces

            if (_selectedSession.value?.id == session.id) {
                _selectedPlaces.value = updatedPlaces
                updateTimeline()
            }

            if (pauseAfterSaving && !curState.isPaused && curState.isTrackingActive) {
                pauseTracking()
            }
        }
    }

    fun simulateMovementStep() {
        TrackingServiceController.simulateStep(getApplication())
    }

    fun toggleAutoSimulation() {
        TrackingServiceController.toggleAutoSimulation(getApplication())
    }

    fun seedSampleDay() {
        viewModelScope.launch {
            repository.seedSampleDay()
        }
    }

    fun addLiveWaypoint(name: String, category: String, note: String) {
        viewModelScope.launch {
            val curState = liveState.value
            val lat = curState.currentLatitude ?: 52.2297
            val lon = curState.currentLongitude ?: 21.0122
            val activeSession = repository.getActiveSession()
            if (activeSession != null) {
                repository.addCustomWaypoint(activeSession.id, name, category, note, lat, lon)
                if (_selectedSession.value?.id == activeSession.id) {
                    selectSession(activeSession.id)
                }
            }
        }
    }

    fun addWaypointToSession(
        sessionId: Long,
        name: String,
        category: String,
        note: String,
        lat: Double,
        lon: Double
    ) {
        viewModelScope.launch {
            repository.addCustomWaypoint(sessionId, name, category, note, lat, lon)
            selectSession(sessionId)
        }
    }

    fun updateSessionOdometers(sessionId: Long, startKm: Double?, endKm: Double?) {
        viewModelScope.launch {
            repository.updateSessionOdometers(sessionId, startKm, endKm)
            val updated = repository.getSessionById(sessionId)
            if (_selectedSession.value?.id == sessionId) {
                _selectedSession.value = updated
            }
        }
    }

    fun updateTodayOdometers(startKm: Double?, endKm: Double?) {
        viewModelScope.launch {
            val session = repository.getOrCreateTodaySession(startOdometerKm = startKm)
            repository.updateSessionOdometers(session.id, startKm, endKm)
            if (_selectedSession.value?.id == session.id) {
                _selectedSession.value = repository.getSessionById(session.id)
            }
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            if (_selectedSession.value?.id == sessionId) {
                _selectedSession.value = null
            }
        }
    }

    fun selectSession(sessionId: Long?) {
        if (sessionId == null) {
            _selectedSession.value = null
            _selectedPoints.value = emptyList()
            _selectedTrips.value = emptyList()
            _selectedPlaces.value = emptyList()
            _timelineEvents.value = emptyList()
            return
        }

        viewModelScope.launch {
            val session = repository.getSessionById(sessionId)
            _selectedSession.value = session

            val points = repository.getPointsForSessionSync(sessionId)
            _selectedPoints.value = points

            repository.getTripsForSession(sessionId).collect { trips ->
                _selectedTrips.value = trips
                updateTimeline()
            }
        }

        viewModelScope.launch {
            repository.getPlacesForSession(sessionId).collect { places ->
                _selectedPlaces.value = places
                updateTimeline()
            }
        }
    }

    private fun updateTimeline() {
        val session = _selectedSession.value ?: return
        val trips = _selectedTrips.value
        val places = _selectedPlaces.value

        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val events = mutableListOf<TimelineEvent>()

        // Start event
        events.add(
            TimelineEvent.DayStart(
                timestamp = session.startTime,
                timeFormatted = timeFormat.format(Date(session.startTime))
            )
        )

        // Add Trips
        for (trip in trips) {
            val durationMin = ((trip.endTime - trip.startTime) / (60 * 1000L)).coerceAtLeast(1)
            val distKm = trip.distanceMeters / 1000.0
            val mode = TransportMode.fromString(trip.transportMode)

            events.add(
                TimelineEvent.TripEvent(
                    trip = trip,
                    timestamp = trip.startTime,
                    startFormatted = timeFormat.format(Date(trip.startTime)),
                    endFormatted = timeFormat.format(Date(trip.endTime)),
                    durationFormatted = formatMinutes(durationMin),
                    distanceFormatted = String.format(Locale.getDefault(), "%.1f km", distKm),
                    avgSpeedFormatted = String.format(Locale.getDefault(), "%.1f km/h", trip.avgSpeedKmh),
                    maxSpeedFormatted = String.format(Locale.getDefault(), "%.1f km/h", trip.maxSpeedKmh),
                    mode = mode
                )
            )
        }

        // Add Places
        for (place in places) {
            events.add(
                TimelineEvent.PlaceEvent(
                    place = place,
                    timestamp = place.arrivalTimestamp,
                    arrivalFormatted = timeFormat.format(Date(place.arrivalTimestamp)),
                    departureFormatted = timeFormat.format(Date(place.departureTimestamp)),
                    durationFormatted = formatMinutes(place.durationMinutes)
                )
            )
        }

        // End event if session is ended
        if (session.endTime != null) {
            events.add(
                TimelineEvent.DayEnd(
                    timestamp = session.endTime,
                    timeFormatted = timeFormat.format(Date(session.endTime))
                )
            )
        }

        // Sort chronologically
        _timelineEvents.value = events.sortedBy { it.timestamp }
    }

    private fun formatMinutes(minutes: Long): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m} min"
        }
    }

    suspend fun searchAddress(query: String): Pair<Double, Double>? {
        return repository.geocoder.searchAddress(query)
    }

    suspend fun getAddressFromLatLng(latitude: Double, longitude: Double): String {
        return repository.geocoder.getPlaceName(latitude, longitude)
    }

    fun createRouteFromPhotos(
        dateLabel: String,
        photos: List<com.example.data.repository.PhotoLocationData>,
        onComplete: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val sessionId = repository.createSessionFromPhotos(dateLabel, photos)
            selectSession(sessionId)
            onComplete(sessionId)
        }
    }

    suspend fun parseAddressesFromImage(base64Image: String): List<ParsedAddress> = withContext(Dispatchers.IO) {
        val apiKey = com.example.BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) {
            return@withContext emptyList()
        }

        val prompt = "Extract all physical addresses and their descriptive titles from this image. " +
                "Return a JSON array of objects. Each object must have a 'name' field " +
                "(descriptive name of the location/client, e.g., 'Magazyn A', 'Klient 1') and an 'address' field (full physical address with street name, number and city, e.g., 'ul. Floriańska 12, Kraków'). " +
                "Do not include markdown format backticks, format response strictly as a JSON array."

        val requestJson = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", prompt)
                        })
                        put(JSONObject().apply {
                            put("inlineData", JSONObject().apply {
                                put("mimeType", "image/jpeg")
                                put("data", base64Image)
                            })
                        })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
            })
        }

        val requestBody = RequestBody.create(
            "application/json".toMediaTypeOrNull(),
            requestJson.toString()
        )

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            .post(requestBody)
            .build()

        val list = mutableListOf<ParsedAddress>()
        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string()
                    if (!body.isNullOrBlank()) {
                        val jsonResponse = JSONObject(body)
                        val candidates = jsonResponse.optJSONArray("candidates")
                        val firstCandidate = candidates?.optJSONObject(0)
                        val content = firstCandidate?.optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        val firstPart = parts?.optJSONObject(0)
                        val text = firstPart?.optString("text")

                        if (!text.isNullOrBlank()) {
                            val array = JSONArray(text)
                            for (i in 0 until array.length()) {
                                val obj = array.getJSONObject(i)
                                val name = obj.optString("name", "Punkt ${i + 1}")
                                val address = obj.optString("address", "")
                                if (address.isNotBlank()) {
                                    list.add(ParsedAddress(name, address))
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("TrackerViewModel", "Gemini OCR address parse failed: ${e.message}")
        }
        list
    }

    fun activateRoute(sessionId: Long) {
        viewModelScope.launch {
            val todaySession = repository.getActiveSession() ?: repository.getOrCreateTodaySession()
            val sourcePlaces = repository.getPlacesForSessionSync(sessionId)
            
            // Extract helper directly from view model context or standard logic
            fun cleanAddressDetailsLocal(addressDetails: String?): String {
                if (addressDetails == null) return ""
                if (addressDetails.startsWith("[Zdjęcie: ")) {
                    val endIndex = addressDetails.indexOf("]")
                    if (endIndex != -1) {
                        return addressDetails.substring(endIndex + 1).trim()
                    }
                }
                return addressDetails
            }

            sourcePlaces.forEach { place ->
                repository.addCustomWaypoint(
                    sessionId = todaySession.id,
                    name = place.placeName,
                    category = "Punkt z trasy",
                    note = cleanAddressDetailsLocal(place.addressDetails),
                    latitude = place.latitude,
                    longitude = place.longitude
                )
            }
            
            val updatedPlaces = repository.dao.getPlacesForSessionSync(todaySession.id)
            _todayPlaces.value = updatedPlaces
            
            // Start the location tracking service!
            startTracking()
        }
    }
}
