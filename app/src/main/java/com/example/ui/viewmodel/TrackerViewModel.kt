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

data class NavigationGuidanceState(
    val isNavigating: Boolean = false,
    val currentStopIndex: Int = 0,
    val totalStops: Int = 0,
    val currentTargetPlace: PlaceEntity? = null,
    /** null = nie ma jeszcze pozycji GPS. */
    val distanceToTargetMeters: Double? = null,
    val bearingToTarget: Float = 0f,
    val estimatedTimeMinutes: Int = 0,
    val completedStopIds: Set<Long> = emptySet(),
    /** Punkty oznaczone „nie było go dziś” (tylko trasy z bazy adresów). */
    val missedStopIds: Set<Long> = emptySet(),
    val routeSessionId: Long? = null,
    val allStops: List<PlaceEntity> = emptyList()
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

    private val _navigationState = MutableStateFlow(NavigationGuidanceState())
    val navigationState: StateFlow<NavigationGuidanceState> = _navigationState.asStateFlow()

    // --- Garaż, Pojazdy i Asystent Radarowy Fotoradarów ---
    val garageRepository = com.example.data.repository.GarageAndSafetyRepository(application)
    val radarAudioAlerter = com.example.data.safety.RadarAudioAlerter()

    val defaultVehicle: StateFlow<com.example.data.model.VehicleEntity?> = garageRepository.defaultVehicle
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allVehicles: StateFlow<List<com.example.data.model.VehicleEntity>> = garageRepository.allVehicles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allHazards: StateFlow<List<com.example.data.model.RoadHazardEntity>> = garageRepository.allHazards
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeCameraAlert = MutableStateFlow<com.example.data.safety.ActiveCameraAlert?>(null)
    val activeCameraAlert: StateFlow<com.example.data.safety.ActiveCameraAlert?> = _activeCameraAlert.asStateFlow()

    init {
        // Inicjalizacja domyślnego pojazdu i fotoradarów
        viewModelScope.launch {
            garageRepository.initializeDefaultsIfNeeded()
        }

        // Radar ostrzeżeń drogowych: fotoradary, OPP, kontrole
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(liveState, allHazards) { state, hazards ->
                state to hazards
            }.collect { (state, hazards) ->
                val alert = com.example.data.safety.SpeedCameraDatabase.findNearestHazard(
                    currentLat = state.currentLatitude,
                    currentLon = state.currentLongitude,
                    currentBearing = state.currentBearing,
                    currentSpeedKmh = state.currentSpeedKmh,
                    allHazards = hazards,
                    maxDistanceMeters = 1000.0
                )
                _activeCameraAlert.value = alert
                if (alert != null && (alert.alertLevel == com.example.data.safety.AlertLevel.WARNING || alert.alertLevel == com.example.data.safety.AlertLevel.CRITICAL)) {
                    radarAudioAlerter.playWarningBeep(alert.alertLevel == com.example.data.safety.AlertLevel.CRITICAL)
                }
            }
        }

        // Obserwator do obliczania dystansu, azymutu i automatycznego wykrywania dotarcia do celu
        viewModelScope.launch {
            liveState.collect { state ->
                val currentLat = state.currentLatitude
                val currentLon = state.currentLongitude
                val currentBearing = state.currentBearing
                val nav = _navigationState.value
                val target = nav.currentTargetPlace

                if (nav.isNavigating && target != null && currentLat != null && currentLon != null) {
                    val dist = com.example.data.navigation.RouteOptimizer.calculateDistanceMeters(
                        currentLat, currentLon, target.latitude, target.longitude
                    )
                    val bearing = com.example.data.navigation.RouteOptimizer.calculateBearing(
                        currentLat, currentLon, target.latitude, target.longitude
                    )
                    val eta = RouteGuidance.estimateMinutes(dist)

                    _navigationState.value = nav.copy(
                        distanceToTargetMeters = dist,
                        bearingToTarget = bearing,
                        estimatedTimeMinutes = eta
                    )

                    // Automatyczne wykrycie przybycia w promieniu 45 metrów
                    if (dist < 45.0 && !nav.completedStopIds.contains(target.id)) {
                        val newCompleted = nav.completedStopIds + target.id
                        if (nav.currentStopIndex < nav.totalStops - 1) {
                            val nextIdx = nav.currentStopIndex + 1
                            val nextTarget = nav.allStops.getOrNull(nextIdx)
                            _navigationState.value = nav.copy(
                                currentStopIndex = nextIdx,
                                currentTargetPlace = nextTarget,
                                completedStopIds = newCompleted
                            )
                        } else {
                            _navigationState.value = nav.copy(completedStopIds = newCompleted)
                        }
                    }
                }
            }
        }
        // Trwający dzień w bazie, ale usługa nie działa (np. system zamknął aplikację) -> wznów śledzenie
        viewModelScope.launch {
            val active = try { repository.getActiveSession() } catch (_: Exception) { null }
            if (active != null && !LocationTrackingService.liveState.value.isTrackingActive) {
                try {
                    TrackingServiceController.resumeSession(getApplication())
                } catch (e: Exception) {
                    android.util.Log.w("TrackerViewModel", "Nie udało się wznowić śledzenia: ${e.message}")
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
            val lat = curState.currentLatitude
            val lon = curState.currentLongitude
            if (lat == null || lon == null) {
                android.widget.Toast.makeText(getApplication(), "Brak sygnału GPS – poczekaj na pozycję", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }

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
            val lat = curState.currentLatitude
            val lon = curState.currentLongitude
            if (lat == null || lon == null) {
                android.widget.Toast.makeText(getApplication(), "Brak sygnału GPS – poczekaj na pozycję", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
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
            val v = defaultVehicle.value
            val targetKm = endKm ?: startKm
            if (v != null && targetKm != null && targetKm > v.odometerKm) {
                garageRepository.updateOdometer(v.id, targetKm)
            }
        }
    }

    /** Przejazdy i miejsca z podanych dni (statystyki tygodnia/miesiąca). */
    suspend fun loadTripsAndPlaces(sessionIds: List<Long>) = repository.getTripsAndPlacesForSessions(sessionIds)

    /** Łączna ocena stylu jazdy z podanych dni (statystyki tygodnia/miesiąca). */
    suspend fun loadDrivingScore(sessionIds: List<Long>) = repository.drivingScoreForSessions(sessionIds)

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

    fun createAndStartOptimizedRoute(
        routeName: String,
        points: List<com.example.data.repository.PhotoLocationData>,
        onComplete: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val plan = com.example.data.routes.RoutePlanStore.current(getApplication())
            val currentLat = plan.start?.latitude ?: liveState.value.currentLatitude
            val currentLon = plan.start?.longitude ?: liveState.value.currentLongitude
            val optimized = if (points.size > 2 || (plan.end != null && points.size > 1)) {
                com.example.data.navigation.CuOptOptimizer.optimizeWithCuOpt(
                    points, currentLat, currentLon, plan.end?.latitude, plan.end?.longitude
                ).orderedPoints
            } else {
                points
            }
            val sessionId = repository.createSessionFromPhotos(routeName, optimized)
            // Prowadzenie włącza ekran (activateRoute) – drugi start tutaj zapisywał punkty równolegle.
            onComplete(sessionId)
        }
    }

    fun addBatchWaypoints(
        sessionId: Long,
        points: List<com.example.data.repository.PhotoLocationData>,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.addBatchWaypoints(sessionId, points)
            selectSession(sessionId)
            onComplete()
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

        val list = mutableListOf<ParsedAddress>()
        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
                .build()

            // Google wycofuje starsze modele dla nowych kluczy – próbujemy kolejno, aż któryś odpowie.
            val response = GEMINI_VISION_MODELS.asSequence().map { model ->
                val request = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
                    .post(requestBody)
                    .build()
                client.newCall(request).execute()
            }.firstOrNull { r ->
                if (r.code == 404) { r.close(); false } else true
            } ?: return@withContext list

            response.use { response ->
                if (!response.isSuccessful) {
                    android.util.Log.e("TrackerViewModel", "Gemini OCR HTTP ${response.code}")
                }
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
        startRouteGuidance(sessionId, optimizeFirst = true)
    }

    fun startRouteGuidance(sessionId: Long, optimizeFirst: Boolean = true) {
        viewModelScope.launch {
            val todaySession = repository.getActiveSession() ?: repository.getOrCreateTodaySession()
            val plan = com.example.data.routes.RoutePlanStore.current(getApplication())
            val currentLat = plan.start?.latitude ?: liveState.value.currentLatitude
            val currentLon = plan.start?.longitude ?: liveState.value.currentLongitude

            val places = if (optimizeFirst) {
                repository.optimizeSessionRoute(sessionId, currentLat, currentLon, plan.end?.latitude, plan.end?.longitude).orderedPlaces
            } else {
                repository.dao.getPlacesForSessionSync(sessionId)
            }

            if (places.isNotEmpty()) {
                // Skopiuj zoptymalizowane punkty do dzisiejszej sesji
                repository.dao.deletePlacesForSession(todaySession.id)
                val mapped = places.mapIndexed { idx, p ->
                    p.copy(id = 0, sessionId = todaySession.id)
                }
                repository.dao.insertPlaces(mapped)
                val refreshed = repository.dao.getPlacesForSessionSync(todaySession.id)
                _todayPlaces.value = refreshed

                _navigationState.value = NavigationGuidanceState(
                    isNavigating = true,
                    currentStopIndex = 0,
                    totalStops = refreshed.size,
                    currentTargetPlace = refreshed[0],
                    completedStopIds = emptySet(),
                    routeSessionId = sessionId,
                    allStops = refreshed
                )
                startTracking()
            }
        }
    }

    fun nextStop() {
        val nav = _navigationState.value
        if (!nav.isNavigating || nav.allStops.isEmpty()) return
        val currentTarget = nav.currentTargetPlace
        val newCompleted = if (currentTarget != null) nav.completedStopIds + currentTarget.id else nav.completedStopIds

        if (nav.currentStopIndex < nav.totalStops - 1) {
            val nextIdx = nav.currentStopIndex + 1
            _navigationState.value = nav.copy(
                currentStopIndex = nextIdx,
                currentTargetPlace = nav.allStops[nextIdx],
                completedStopIds = newCompleted
            )
        } else {
            _navigationState.value = nav.copy(completedStopIds = newCompleted)
        }
    }

    fun prevStop() {
        val nav = _navigationState.value
        if (!nav.isNavigating || nav.allStops.isEmpty()) return
        if (nav.currentStopIndex > 0) {
            val prevIdx = nav.currentStopIndex - 1
            _navigationState.value = nav.copy(
                currentStopIndex = prevIdx,
                currentTargetPlace = nav.allStops[prevIdx]
            )
        }
    }

    fun selectStop(index: Int) {
        val nav = _navigationState.value
        if (!nav.isNavigating || index !in nav.allStops.indices) return
        _navigationState.value = nav.copy(
            currentStopIndex = index,
            currentTargetPlace = nav.allStops[index]
        )
    }

    fun stopRouteGuidance() {
        _navigationState.value = NavigationGuidanceState()
    }

    fun optimizeTodayRoute() {
        viewModelScope.launch {
            val session = repository.getActiveSession() ?: repository.getOrCreateTodaySession()
            val plan = com.example.data.routes.RoutePlanStore.current(getApplication())
            val currentLat = plan.start?.latitude ?: liveState.value.currentLatitude
            val currentLon = plan.start?.longitude ?: liveState.value.currentLongitude
            val result = repository.optimizeSessionRoute(session.id, currentLat, currentLon, plan.end?.latitude, plan.end?.longitude)
            val updated = repository.dao.getPlacesForSessionSync(session.id)
            _todayPlaces.value = updated
            if (_navigationState.value.isNavigating) {
                _navigationState.value = _navigationState.value.copy(
                    allStops = updated,
                    currentTargetPlace = updated.getOrNull(_navigationState.value.currentStopIndex)
                )
            }
        }
    }

    fun optimizeSession(
        sessionId: Long,
        onComplete: (com.example.data.navigation.PlaceOptimizationResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val plan = com.example.data.routes.RoutePlanStore.current(getApplication())
            val currentLat = plan.start?.latitude ?: liveState.value.currentLatitude
            val currentLon = plan.start?.longitude ?: liveState.value.currentLongitude
            val result = repository.optimizeSessionRoute(sessionId, currentLat, currentLon, plan.end?.latitude, plan.end?.longitude)
            selectSession(sessionId)
            onComplete(result)
        }
    }

    fun addMultipleWaypointsToActive(
        waypoints: List<com.example.data.repository.PhotoLocationData>
    ) {
        viewModelScope.launch {
            val session = repository.getActiveSession() ?: repository.getOrCreateTodaySession()
            waypoints.forEach { wp ->
                repository.addCustomWaypoint(
                    sessionId = session.id,
                    name = wp.name,
                    category = "Wklejony adres",
                    note = wp.address,
                    latitude = wp.latitude,
                    longitude = wp.longitude
                )
            }
            val updated = repository.dao.getPlacesForSessionSync(session.id)
            _todayPlaces.value = updated
            if (_selectedSession.value?.id == session.id) {
                _selectedPlaces.value = updated
                updateTimeline()
            }
        }
    }

    fun addMultipleWaypointsToSession(
        sessionId: Long,
        waypoints: List<com.example.data.repository.PhotoLocationData>
    ) {
        viewModelScope.launch {
            waypoints.forEach { wp ->
                repository.addCustomWaypoint(
                    sessionId = sessionId,
                    name = wp.name,
                    category = "Wklejony adres",
                    note = wp.address,
                    latitude = wp.latitude,
                    longitude = wp.longitude
                )
            }
            val updated = repository.dao.getPlacesForSessionSync(sessionId)
            if (_selectedSession.value?.id == sessionId) {
                _selectedPlaces.value = updated
                updateTimeline()
            }
            val activeId = activeSession.value?.id ?: latestSession.value?.id
            if (activeId == sessionId) {
                _todayPlaces.value = updated
            }
        }
    }

    fun reoptimizeRemainingStops(
        onComplete: (com.example.data.navigation.PlaceOptimizationResult?) -> Unit = {}
    ) {
        viewModelScope.launch {
            val nav = _navigationState.value
            if (!nav.isNavigating || nav.allStops.isEmpty()) {
                onComplete(null)
                return@launch
            }
            val session = repository.getActiveSession() ?: repository.getOrCreateTodaySession()
            val currentLat = liveState.value.currentLatitude
            val currentLon = liveState.value.currentLongitude

            val completed = nav.allStops.filter { nav.completedStopIds.contains(it.id) }
            val uncompleted = nav.allStops.filter { !nav.completedStopIds.contains(it.id) }

            if (uncompleted.size > 1) {
                val routeEnd = com.example.data.routes.RoutePlanStore.current(getApplication()).end
                val optResult = com.example.data.navigation.RouteOptimizer.optimizePlaces(
                    uncompleted,
                    currentLat,
                    currentLon,
                    routeEnd?.latitude,
                    routeEnd?.longitude
                )
                val allNewStops = completed + optResult.orderedPlaces

                repository.dao.deletePlacesForSession(session.id)
                val mapped = allNewStops.mapIndexed { idx, p ->
                    p.copy(id = 0, sessionId = session.id)
                }
                repository.dao.insertPlaces(mapped)
                val refreshed = repository.dao.getPlacesForSessionSync(session.id)
                _todayPlaces.value = refreshed

                val targetIdx = completed.size.coerceAtMost((refreshed.size - 1).coerceAtLeast(0))
                val newTarget = refreshed.getOrNull(targetIdx)
                _navigationState.value = nav.copy(
                    allStops = refreshed,
                    currentStopIndex = targetIdx,
                    currentTargetPlace = newTarget
                )
                onComplete(optResult)
            } else {
                onComplete(null)
            }
        }
    }

    // --- Akcje Radaru i Garażu ---

    fun reportHazard(
        type: String,
        speedLimit: Int?,
        description: String
    ) {
        viewModelScope.launch {
            val lat = liveState.value.currentLatitude
            val lon = liveState.value.currentLongitude
            if (lat == null || lon == null) {
                android.widget.Toast.makeText(getApplication(), "Brak sygnału GPS – poczekaj na pozycję", android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            garageRepository.reportHazard(
                type = type,
                latitude = lat,
                longitude = lon,
                speedLimit = speedLimit,
                description = description
            )
            radarAudioAlerter.playWarningBeep(false)
        }
    }

    fun deleteHazard(id: Long) {
        viewModelScope.launch {
            garageRepository.deleteHazard(id)
        }
    }

    fun addFuelRefill(
        vehicleId: Long,
        liters: Double,
        pricePerLiter: Double,
        totalCost: Double,
        odometerKm: Double,
        isFullTank: Boolean = true
    ) {
        viewModelScope.launch {
            garageRepository.addRefill(
                vehicleId = vehicleId,
                dateMillis = System.currentTimeMillis(),
                liters = liters,
                pricePerLiter = pricePerLiter,
                totalCost = totalCost,
                odometerKm = odometerKm,
                isFullTank = isFullTank
            )
        }
    }

    fun deleteFuelRefill(id: Long) {
        viewModelScope.launch {
            garageRepository.deleteRefill(id)
        }
    }

    fun addServiceEntry(
        vehicleId: Long,
        title: String,
        cost: Double,
        odometerKm: Double?,
        category: String,
        notes: String?
    ) {
        viewModelScope.launch {
            garageRepository.addServiceEntry(
                vehicleId = vehicleId,
                dateMillis = System.currentTimeMillis(),
                title = title,
                cost = cost,
                odometerKm = odometerKm,
                category = category,
                notes = notes
            )
        }
    }

    fun deleteServiceEntry(id: Long) {
        viewModelScope.launch {
            garageRepository.deleteServiceEntry(id)
        }
    }

    fun updateVehicle(vehicle: com.example.data.model.VehicleEntity) {
        viewModelScope.launch {
            garageRepository.updateVehicle(vehicle)
        }
    }

    fun addVehicle(
        name: String,
        licensePlate: String,
        odometerKm: Double,
        fuelType: String,
        inspectionExpiryMillis: Long?,
        insuranceExpiryMillis: Long?,
        nextOilChangeKm: Double?,
        isDefault: Boolean = false
    ) {
        viewModelScope.launch {
            garageRepository.addVehicle(
                name = name,
                licensePlate = licensePlate,
                odometerKm = odometerKm,
                fuelType = fuelType,
                inspectionExpiryMillis = inspectionExpiryMillis,
                insuranceExpiryMillis = insuranceExpiryMillis,
                nextOilChangeKm = nextOilChangeKm,
                isDefault = isDefault
            )
        }
    }

    fun setDefaultVehicle(vehicleId: Long) {
        viewModelScope.launch {
            garageRepository.setDefaultVehicle(vehicleId)
        }
    }

    suspend fun getFuelStats(vehicleId: Long): com.example.data.repository.FuelConsumptionStats {
        return garageRepository.calculateFuelStats(vehicleId)
    }

    override fun onCleared() {
        super.onCleared()
        radarAudioAlerter.release()
    }
}

/** Modele Gemini do odczytu adresów ze zdjęć, od najnowszego. */
internal val GEMINI_VISION_MODELS = listOf("gemini-3.5-flash-lite", "gemini-2.5-flash")
