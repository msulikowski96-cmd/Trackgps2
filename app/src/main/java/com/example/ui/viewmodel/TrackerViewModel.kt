package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.location.CurrentPosition
import com.example.data.navigation.RouteOptimizer
import com.example.data.routes.PasteOrder
import com.example.data.routes.PastedGuidance
import com.example.data.traffic.TrafficWatch
import com.example.data.routes.RouteEndpoint
import com.example.data.routes.PastedProgress
import com.example.data.routes.RoutePlanStore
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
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
    val allStops: List<PlaceEntity> = emptyList(),
    /** Wybrany punkt początkowy i końcowy wklejonej trasy (nie są przystankami). */
    val start: com.example.data.routes.RouteEndpoint? = null,
    val end: com.example.data.routes.RouteEndpoint? = null,
    /** Czas dojazdu z ruchem na żywo; null bez klucza TomTom, internetu albo poza trasą. */
    val trafficEta: com.example.data.traffic.TrafficEta? = null
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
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

    /** Trwające prowadzenie po wklejonych adresach (zadeklarowane przed `init`, który je odtwarza). */
    private var guidance: PastedGuidance? = null
    private val _pastedProgress = MutableStateFlow(PastedProgress())
    /** Wklejone adresy doliczane do trasy na dziś. */
    val pastedProgress: StateFlow<PastedProgress> = _pastedProgress.asStateFlow()
    private val _navigationState = MutableStateFlow(NavigationGuidanceState())
    val navigationState: StateFlow<NavigationGuidanceState> = _navigationState.asStateFlow()
    private val trafficWatch = TrafficWatch(application, viewModelScope)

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

    private val incidentWatch = com.example.data.traffic.IncidentWatch(application, viewModelScope)
    /** Wypadki, roboty i zamknięte drogi w okolicy. */
    val incidents: StateFlow<List<com.example.data.traffic.RoadIncident>> = incidentWatch.incidents
    private val hiddenIncidents = MutableStateFlow<Set<String>>(emptySet())
    /** Najbliższe zdarzenie na naszej trasie, chyba że użytkownik ukrył ostrzeżenie. */
    val incidentAhead: StateFlow<com.example.data.traffic.IncidentAhead?> =
        combine(incidentWatch.ahead, hiddenIncidents) { ahead, hidden -> ahead?.takeIf { it.incident.id !in hidden } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun hideIncident(id: String) { hiddenIncidents.value += id }

    /** [path]: droga przed nami, z trasy na dziś albo z prowadzenia po wklejonych adresach. */
    fun updateIncidents(live: LiveTrackingState, path: com.example.data.traffic.RoadPath?) = incidentWatch.update(live, path)

    private val shownSessionId = combine(repository.activeSessionFlow, repository.latestSessionFlow) { active, latest ->
        (active ?: latest)?.id
    }.distinctUntilChanged()

    /** Łączy wpisy z tego samego dnia w jeden. */
    fun mergeSameDaySessions() {
        viewModelScope.launch {
            val removed = repository.mergeSameDaySessions()
            toast(if (removed > 0) "Połączono wpisy z tych samych dni" else "Nie ma wpisów do połączenia")
        }
    }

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

        // Jeden sygnał na zdarzenie na trasie
        viewModelScope.launch {
            incidentAhead.map { it?.incident }.distinctUntilChanged { a, b -> a?.id == b?.id }
                .collect { if (it != null) radarAudioAlerter.playWarningBeep(false) }
        }

        // Prowadzenie po wklejonych adresach: dystans, kierunek i automatyczne zaliczenie po dojeździe
        PastedGuidance.restore(getApplication())?.let { updateGuidance(it) }
        viewModelScope.launch {
            liveState.collect { state ->
                val dayId = state.currentSessionId
                if (state.isTrackingActive && dayId != null) {
                    guidance?.let { g -> if (g.dayId != dayId) updateGuidance(g.forDay(dayId)) }
                }
                val g = guidance
                trafficWatch.update(state, if (g?.current == null) emptyList() else g.pointsAhead())
                val current = guidance?.current ?: return@collect
                publishGuidance()
                val distance = _navigationState.value.distanceToTargetMeters
                if (state.isTrackingActive && distance != null && distance < 45.0 && current.id !in guidance!!.visitedIds) {
                    nextStop()
                }
            }
        }
        viewModelScope.launch { trafficWatch.eta.collect { if (guidance != null) publishGuidance() } }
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


        // Miejsca i przejazdy trwającego dnia, a gdy śledzenie nie działa – ostatniego
        viewModelScope.launch {
            shownSessionId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.getPlacesForSession(id) }
                .collect { _todayPlaces.value = it }
        }
        viewModelScope.launch {
            shownSessionId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.getTripsForSession(id) }
                .collect { _todayTrips.value = it }
        }
        viewModelScope.launch {
            try { repository.finishInterruptedDay() } catch (_: Exception) {}
        }
    }

    fun updatePlaceName(placeId: Long, newName: String) {
        viewModelScope.launch {
            if (placeId < 0) {
                // Wklejony adres – nie ma go jeszcze w bazie
                guidance?.let { g -> updateGuidance(g.copy(stops = g.stops.map { if (it.id == placeId) it.copy(placeName = newName) else it })) }
                return@launch
            }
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
        lon: Double,
        timestamp: Long
    ) {
        viewModelScope.launch {
            repository.addCustomWaypoint(sessionId, name, category, note, lat, lon, timestamp)
        }
    }

    fun updatePlace(place: PlaceEntity) {
        viewModelScope.launch {
            repository.updatePlace(place)
            toast("Zapisano zmiany")
        }
    }

    fun deletePlace(placeId: Long) {
        viewModelScope.launch {
            repository.deletePlace(placeId)
            toast("Usunięto punkt")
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

    private var selectionJob: kotlinx.coroutines.Job? = null

    fun selectSession(sessionId: Long?) {
        // Bez tego poprzednio oglądany dzień podmieniałby punkty po każdej zmianie w bazie
        selectionJob?.cancel()
        if (sessionId == null || sessionId != _selectedSession.value?.id) {
            _selectedSession.value = null
            _selectedPoints.value = emptyList()
            _selectedTrips.value = emptyList()
            _selectedPlaces.value = emptyList()
            _timelineEvents.value = emptyList()
        }
        if (sessionId == null) return

        selectionJob = viewModelScope.launch {
            _selectedSession.value = repository.getSessionById(sessionId)
            _selectedPoints.value = repository.getPointsForSessionSync(sessionId)
            launch {
                repository.getTripsForSession(sessionId).collect { trips ->
                    _selectedTrips.value = trips
                    updateTimeline()
                }
            }
            launch {
                repository.getPlacesForSession(sessionId).collect { places ->
                    _selectedPlaces.value = places
                    updateTimeline()
                }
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
        optimize: Boolean = false,
        onComplete: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val sessionId = repository.createSessionFromPhotos(dateLabel, arrange(photos, defaultOrder().copy(optimize = optimize)))
            selectSession(sessionId)
            onComplete(sessionId)
        }
    }

    /** Dopisuje wklejone adresy do dzisiejszej trasy i włącza prowadzenie po nich. Nie tworzy osobnego wpisu w Historii. */
    fun startPastedRoute(
        points: List<com.example.data.repository.PhotoLocationData>,
        order: PasteOrder = defaultOrder(),
        onComplete: () -> Unit = {}
    ) {
        if (points.isEmpty()) return
        viewModelScope.launch {
            val before = guidance ?: PastedGuidance.EMPTY
            val from = if (order.optimize) startPosition(order.start, preferGps = before.underway) else null
            val route = if (order.optimize) fastestRoute((guidance ?: PastedGuidance.EMPTY).plus(points).waiting, from, order.end) else null
            // Od nowa ze stanu karty: w czasie pobierania dróg kierowca mógł coś odhaczyć
            var next = (guidance ?: PastedGuidance.EMPTY).plus(points)
            if (route != null) next = next.copy(start = order.start, end = order.end).withOrder(route.ordered.map { it.id })
            updateGuidance(next)
            if (!liveState.value.isTrackingActive) startTracking()
            if (route != null && route.ordered.size > 1) toast(route.basis)
            onComplete()
        }
    }

    /** Klucz TomTom użytkownika albo pusty tekst: wtedy kolejność nie uwzględnia korków. */
    private fun trafficKey() = com.example.data.traffic.TrafficSettings.config(getApplication()).value.key

    private suspend fun fastestRoute(stops: List<PlaceEntity>, from: Pair<Double, Double>?, end: RouteEndpoint?) =
        RouteOptimizer.optimize(stops, from, end?.let { it.latitude to it.longitude }, trafficKey()) { it.latitude to it.longitude }

    /** Zapisuje wklejone adresy jako nową trasę w zakładce Trasy (do użycia także w inne dni). */
    fun saveToRoutes(name: String, points: List<com.example.data.repository.PhotoLocationData>, order: PasteOrder) {
        viewModelScope.launch {
            val ordered = arrange(points, order)
            com.example.data.routes.RouteRepository(getApplication()).importStops(
                ordered.map { com.example.data.routes.ImportedStop(it.name, it.address, it.latitude, it.longitude) },
                defaultGroupId = null,
                newGroupName = name
            )
            toast("Zapisano w zakładce Trasy. Punkty: ${points.size}")
        }
    }

    /** Gdy trasa nie pochodzi z okna wklejania: od pozycji GPS do adresu końcowego z zakładki Trasy. */
    private fun defaultOrder() = PasteOrder(end = RoutePlanStore.current(getApplication()).end)

    /** Układa punkty od wybranego początku (albo pozycji GPS) do wybranego końca. */
    private suspend fun arrange(
        points: List<com.example.data.repository.PhotoLocationData>,
        order: PasteOrder
    ): List<com.example.data.repository.PhotoLocationData> {
        if (!order.optimize) return points
        val from = startPosition(order.start)
        val end = order.end?.let { it.latitude to it.longitude }
        val route = RouteOptimizer.optimize(points, from, end, trafficKey()) { it.latitude to it.longitude }
        if (points.size > 1) toast(route.basis)
        return route.ordered
    }

    /**
     * Skąd liczyć kolejność: od wybranego punktu początkowego, a bez niego od pozycji GPS.
     * [preferGps] = kierowca jest już w trasie, więc liczy się to, gdzie jest teraz.
     */
    private suspend fun startPosition(chosen: RouteEndpoint?, preferGps: Boolean = false): Pair<Double, Double>? {
        if (chosen != null && !preferGps) return chosen.latitude to chosen.longitude
        CurrentPosition.get(getApplication())?.let { return it }
        val start = chosen ?: RoutePlanStore.current(getApplication()).start
        toast(
            if (start != null) "Brak sygnału GPS – kolejność liczona od adresu początkowego"
            else "Brak sygnału GPS – ułóż trasę ponownie, gdy pojawi się pozycja"
        )
        return start?.let { it.latitude to it.longitude }
    }

    private fun toast(message: String) =
        android.widget.Toast.makeText(getApplication(), message, android.widget.Toast.LENGTH_LONG).show()

    fun addBatchWaypoints(
        sessionId: Long,
        points: List<com.example.data.repository.PhotoLocationData>,
        order: PasteOrder = PasteOrder(optimize = false),
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.addBatchWaypoints(sessionId, arrange(points, order))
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

    // --- Prowadzenie punkt po punkcie (wklejone adresy) ---

    /** Dopisuje miejsca zapisanego dnia z Historii do dzisiejszej trasy i prowadzi po nich. Zapisu nie zmienia. */
    fun activateRoute(sessionId: Long) {
        viewModelScope.launch {
            startPastedRoute(
                repository.dao.getPlacesForSessionSync(sessionId).map {
                    com.example.data.repository.PhotoLocationData(
                        photoUri = "",
                        // bez technicznych przedrostków typu „[Punkt trasy]” i „[Zdjęcie: …]”
                        address = it.addressDetails.orEmpty().replace(Regex("^\\[[^\\]]*\\]\\s*"), "").ifBlank { it.placeName },
                        name = it.placeName,
                        latitude = it.latitude,
                        longitude = it.longitude
                    )
                }
            )
        }
    }

    private fun updateGuidance(value: PastedGuidance?) {
        guidance = value
        PastedGuidance.save(getApplication(), value)
        // Od razu, żeby czas dojazdu do poprzedniego punktu nie został przy nowym
        trafficWatch.update(liveState.value, if (value?.current == null) emptyList() else value.pointsAhead())
        _pastedProgress.value = value?.progress ?: PastedProgress()
        publishGuidance()
    }

    /** Przelicza stan karty dla bieżącego celu i pozycji. */
    private fun publishGuidance() {
        val g = guidance
        val target = g?.current
        if (g == null || target == null) {
            _navigationState.value = NavigationGuidanceState()
            return
        }
        val lat = liveState.value.currentLatitude
        val lon = liveState.value.currentLongitude
        val distance = if (lat != null && lon != null) {
            RouteOptimizer.calculateDistanceMeters(lat, lon, target.latitude, target.longitude)
        } else null
        _navigationState.value = NavigationGuidanceState(
            isNavigating = true,
            currentStopIndex = g.currentIndex,
            totalStops = g.stops.size,
            currentTargetPlace = target,
            distanceToTargetMeters = distance,
            bearingToTarget = if (lat != null && lon != null) {
                RouteOptimizer.calculateBearing(lat, lon, target.latitude, target.longitude)
            } else 0f,
            estimatedTimeMinutes = distance?.let { (it / 1000.0 / 40.0 * 60.0).toInt().coerceAtLeast(1) } ?: 0,
            completedStopIds = g.visitedIds,
            allStops = g.stops,
            start = g.start,
            end = g.end,
            trafficEta = trafficWatch.eta.value
        )
    }

    /** Zalicza bieżący punkt, dopisuje go do historii dnia i przechodzi dalej. Po ostatnim zamyka kartę. */
    fun nextStop() {
        val g = guidance ?: return
        val target = g.current ?: return
        if (target.id !in g.visitedIds) saveVisitToToday(target)
        val next = g.visitCurrent()
        updateGuidance(next)
        if (!next.active) toast("Wszystkie wklejone adresy odwiedzone")
    }

    private fun saveVisitToToday(place: PlaceEntity) {
        val live = liveState.value
        val sessionId = live.currentSessionId
        if (!live.isTrackingActive || sessionId == null) return
        viewModelScope.launch {
            // Ten sam adres mógł się już zapisać z trasy wybranej w zakładce Trasy
            val now = System.currentTimeMillis()
            val alreadySaved = repository.dao.getPlacesForSessionSync(sessionId).any {
                now - it.arrivalTimestamp < 15 * 60_000L &&
                    RouteOptimizer.calculateDistanceMeters(it.latitude, it.longitude, place.latitude, place.longitude) < 40.0
            }
            if (!alreadySaved) {
                // Zapis taki sam jak punktu z trasy wybranej na dziś – w Historii to jedna trasa
                val routes = com.example.data.routes.RouteRepository(getApplication())
                val routeName = RoutePlanStore.current(getApplication()).activeGroupId?.let { routes.dao.getGroup(it)?.name }
                val address = place.addressDetails?.takeIf { it.isNotBlank() && it != place.placeName }
                repository.addCustomWaypoint(
                    sessionId, place.placeName, com.example.data.routes.RouteRepository.VISIT_CATEGORY,
                    listOfNotNull(routeName, address).joinToString(" · "), place.latitude, place.longitude
                )
            }
        }
    }

    fun prevStop() {
        guidance?.let { if (it.currentIndex > 0) updateGuidance(it.select(it.currentIndex - 1)) }
    }

    fun selectStop(index: Int) {
        guidance?.let { updateGuidance(it.select(index)) }
    }

    /** Zamyka kartę; nieodwiedzone wklejone adresy wypadają z dzisiejszej trasy, odwiedzone zostają. */
    fun stopRouteGuidance() {
        guidance?.let { updateGuidance(it.copy(active = false)) }
    }

    /** Układa pozostałe punkty od aktualnej pozycji GPS. */
    fun reoptimizeRemainingStops() {
        viewModelScope.launch {
            val position = CurrentPosition.get(getApplication())
            val g = guidance?.takeIf { it.active } ?: return@launch
            if (position == null) {
                toast("Brak sygnału GPS – nie można ułożyć trasy od Twojej pozycji")
                return@launch
            }
            val route = fastestRoute(g.waiting, position, g.end)
            val now = guidance?.takeIf { it.active } ?: return@launch
            updateGuidance(now.withOrder(route.ordered.map { it.id }))
            toast("Ułożono trasę od Twojej pozycji. Pozostałe punkty: ${now.waiting.size}. ${route.basis}")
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
