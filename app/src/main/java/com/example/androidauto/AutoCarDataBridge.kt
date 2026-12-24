package com.example.androidauto

import android.content.Context
import android.location.Location
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.navigation.model.Maneuver
import com.example.data.drivers.DriverRatingsRepository
import com.example.data.drivers.RankEntry
import com.example.data.model.DaySessionEntity
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.RoadHazardEntity
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.data.model.TripEntity
import com.example.data.model.VehicleEntity
import com.example.data.navigation.RouteOptimizer
import com.example.data.parking.ParkedCar
import com.example.data.parking.ParkingStore
import com.example.data.repository.FuelConsumptionStats
import com.example.data.repository.GarageAndSafetyRepository
import com.example.data.repository.TrackingRepository
import com.example.data.routes.RoutePlan
import com.example.data.routes.RoutePlanStore
import com.example.data.routes.RouteRepository
import com.example.data.safety.ActiveCameraAlert
import com.example.data.safety.AlertLevel
import com.example.data.safety.RadarAudioAlerter
import com.example.data.safety.SpeedCameraDatabase
import com.example.data.share.GroupSnapshot
import com.example.data.share.GroupShareRepository
import com.example.data.stats.DrivingScore
import com.example.data.stats.DrivingScoreCalculator
import com.example.data.traffic.TrafficEta
import com.example.data.traffic.TrafficWatch
import com.example.data.traffic.startingFrom
import com.example.service.LocationTrackingService
import com.example.service.TrackingServiceController
import androidx.car.app.model.CarIcon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone
import kotlin.math.roundToInt

/** Cel aktywnej nawigacji na ekranie Android Auto. */
data class AutoNavTarget(
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val stopId: Long? = null,
    val groupId: Long? = null
)

/** Zbiorczy stan danych dla ekranów Android Auto i renderera mapy. */
data class AutoCarSnapshot(
    val live: LiveTrackingState = LiveTrackingState(),
    val recentPoints: List<LocationPointEntity> = emptyList(),
    val activeSession: DaySessionEntity? = null,
    val latestSession: DaySessionEntity? = null,
    val allSessions: List<DaySessionEntity> = emptyList(),
    val plan: RoutePlan = RoutePlan(),
    val groups: List<RouteGroupEntity> = emptyList(),
    val allStops: List<RouteStopEntity> = emptyList(),
    val todayVisits: List<StopVisitEntity> = emptyList(),
    val defaultVehicle: VehicleEntity? = null,
    val allVehicles: List<VehicleEntity> = emptyList(),
    val fuelStats: FuelConsumptionStats? = null,
    val allHazards: List<RoadHazardEntity> = emptyList(),
    val activeCameraAlert: ActiveCameraAlert? = null,
    val parkedCar: ParkedCar? = null,
    val navTarget: AutoNavTarget? = null,
    val distanceToTargetMeters: Double? = null,
    val bearingToTarget: Float? = null,
    val etaMinutes: Int? = null,
    /** Czas dojazdu z ruchem na żywo; null bez klucza TomTom albo internetu. */
    val trafficEta: TrafficEta? = null,
    /** Wypadki, roboty i zamknięte drogi w okolicy oraz najbliższe na naszej trasie. */
    val incidents: List<com.example.data.traffic.RoadIncident> = emptyList(),
    val incidentAhead: com.example.data.traffic.IncidentAhead? = null,
    val todayScore: DrivingScore? = null,
    val groupSnapshot: GroupSnapshot? = null,
    val groupSharingEnabled: Boolean = true,
    val groupSosActive: Boolean = false,
    val driverLoggedIn: Boolean = false,
    val driverRanking: List<RankEntry> = emptyList(),
    val radarAudioEnabled: Boolean = true
)

/**
 * Wspólny most łączący Android Auto z wszystkimi modułami aplikacji na telefon:
 * śledzeniem dnia, trasami i punktami, fotoradarami, parkowaniem, garażem, grupą/SOS,
 * historią dni oraz rankingiem kierowców.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AutoCarDataBridge(
    private val carContext: CarContext,
    private val scope: CoroutineScope
) {
    private val appContext: Context = carContext.applicationContext
    val trackingRepo = TrackingRepository(appContext)
    val routeRepo = RouteRepository(appContext)
    val garageRepo = GarageAndSafetyRepository(appContext)
    val groupRepo = GroupShareRepository.get(appContext)
    val driverRepo = DriverRatingsRepository(appContext)
    private val radarAudio = RadarAudioAlerter()
    private val trafficWatch = TrafficWatch(appContext, scope)
    private val incidentWatch = com.example.data.traffic.IncidentWatch(appContext, scope)

    private val navigationManager: NavigationManager? = try {
        carContext.getCarService(NavigationManager::class.java)
    } catch (_: Exception) {
        null
    }

    private val _snapshot = MutableStateFlow(
        AutoCarSnapshot(
            parkedCar = ParkingStore.load(appContext),
            groupSharingEnabled = groupRepo.sharingEnabled,
            groupSosActive = groupRepo.sosActive,
            driverLoggedIn = driverRepo.isLoggedIn
        )
    )
    val snapshot: StateFlow<AutoCarSnapshot> = _snapshot.asStateFlow()

    private val listeners = mutableSetOf<() -> Unit>()
    private var isNavigatingHost = false
    private var autoDriveJob: Job? = null
    private var lastDrivingScoreSessionId: Long? = null
    private var lastDrivingScorePointCount: Int = -1

    init {
        registerNavigationCallback()
        observeCoreData()
    }

    fun addChangeListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeChangeListener(listener: () -> Unit) {
        listeners -= listener
    }

    private fun notifyListeners() {
        listeners.forEach { it() }
    }

    private fun registerNavigationCallback() {
        navigationManager?.setNavigationManagerCallback(object : NavigationManagerCallback {
            override fun onStopNavigation() {
                stopNavigation()
            }

            override fun onAutoDriveEnabled() {
                startAutoDriveSimulation()
            }
        })
    }

    private fun observeCoreData() {
        scope.launch {
            garageRepo.initializeDefaultsIfNeeded()
        }

        // Śledzenie GPS + punkty + sesje
        scope.launch {
            combine(
                LocationTrackingService.liveState,
                LocationTrackingService.recentPoints,
                trackingRepo.activeSessionFlow,
                trackingRepo.latestSessionFlow,
                trackingRepo.allSessions
            ) { live, points, active, latest, all ->
                Tuple5(live, points, active, latest, all)
            }.collect { (live, points, active, latest, all) ->
                _snapshot.value = _snapshot.value.copy(
                    live = live,
                    recentPoints = points,
                    activeSession = active,
                    latestSession = latest,
                    allSessions = all
                )
                watchTraffic()
                incidentWatch.update(live, _snapshot.value.trafficEta?.path)
                refreshTargetMetrics()
                refreshActiveCameraAlert()
                maybeUpdateDrivingScore(active?.id ?: latest?.id, points.size)
                notifyListeners()
            }
        }

        // Trasy, plany na dziś i odwiedzone przystanki
        val trackingSessionId = LocationTrackingService.liveState
            .map { if (it.isTrackingActive) it.currentSessionId else null }
            .distinctUntilChanged()

        val todayVisitsFlow = trackingSessionId.flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else routeRepo.observeVisits(id)
        }

        scope.launch {
            combine(
                RoutePlanStore.plan(appContext),
                routeRepo.observeGroups(),
                routeRepo.observeAllStops(),
                todayVisitsFlow
            ) { plan, groups, stops, visits ->
                Tuple4(plan, groups, stops, visits)
            }.collect { (plan, groups, stops, visits) ->
                _snapshot.value = _snapshot.value.copy(
                    plan = plan,
                    groups = groups,
                    allStops = stops,
                    todayVisits = visits
                )
                autoAdvanceRouteStopIfVisited(visits)
                watchTraffic()
                notifyListeners()
            }
        }

        // Czas dojazdu z ruchem na żywo
        scope.launch {
            trafficWatch.eta.collect { eta ->
                if (eta == _snapshot.value.trafficEta) return@collect
                _snapshot.value = _snapshot.value.copy(trafficEta = eta)
                refreshTargetMetrics()
                notifyListeners()
            }
        }

        // Zdarzenia na drodze; jeden sygnał na każde zdarzenie na trasie
        scope.launch {
            combine(incidentWatch.incidents, incidentWatch.ahead) { all, ahead -> all to ahead }.collect { (all, ahead) ->
                val before = _snapshot.value
                if (all == before.incidents && ahead == before.incidentAhead) return@collect
                _snapshot.value = before.copy(incidents = all, incidentAhead = ahead)
                if (ahead != null && ahead.incident.id != before.incidentAhead?.incident?.id && before.radarAudioEnabled) {
                    radarAudio.playWarningBeep(false)
                }
                notifyListeners()
            }
        }

        // Garaż, fotoradary i parkowanie
        scope.launch {
            combine(
                garageRepo.defaultVehicle,
                garageRepo.allVehicles,
                garageRepo.allHazards,
                ParkingStore.parked
            ) { defV, allV, hazards, parked ->
                Tuple4(defV, allV, hazards, parked)
            }.collect { (defV, allV, hazards, parked) ->
                val stats = defV?.let { garageRepo.calculateFuelStats(it.id) }
                _snapshot.value = _snapshot.value.copy(
                    defaultVehicle = defV,
                    allVehicles = allV,
                    fuelStats = stats,
                    allHazards = hazards,
                    parkedCar = parked ?: ParkingStore.load(appContext)
                )
                refreshActiveCameraAlert()
                notifyListeners()
            }
        }

        // Odświeżanie grupy i rankingu kierowców w tle (jeśli skonfigurowane)
        scope.launch {
            refreshGroupQuietly()
            refreshDriversQuietly()
        }
    }

    /** Cel, a gdy jest punktem trasy na dziś – także kolejne nieodwiedzone punkty i koniec trasy. */
    private fun watchTraffic() {
        val snap = _snapshot.value
        val target = snap.navTarget
        if (target == null) {
            trafficWatch.update(snap.live, emptyList())
            return
        }
        val handled = snap.todayVisits.map { it.stopId }.toSet()
        val route = snap.allStops.filter { it.groupId == target.groupId && it.hasPosition && (it.id !in handled || it.id == target.stopId) }
        val stop = route.firstOrNull { it.id == target.stopId }
        val points = if (stop == null) listOf(target.latitude to target.longitude)
        else route.startingFrom(stop).map { it.latitude!! to it.longitude!! } +
            listOfNotNull(snap.plan.end?.let { it.latitude to it.longitude })
        trafficWatch.update(snap.live, points)
    }

    private fun refreshActiveCameraAlert() {
        val snap = _snapshot.value
        val alert = SpeedCameraDatabase.findNearestHazard(
            currentLat = snap.live.currentLatitude,
            currentLon = snap.live.currentLongitude,
            currentBearing = snap.live.currentBearing,
            currentSpeedKmh = snap.live.currentSpeedKmh,
            allHazards = snap.allHazards,
            maxDistanceMeters = 1000.0
        )
        if (alert != snap.activeCameraAlert) {
            _snapshot.value = snap.copy(activeCameraAlert = alert)
            if (snap.radarAudioEnabled &&
                alert != null &&
                (alert.alertLevel == AlertLevel.WARNING || alert.alertLevel == AlertLevel.CRITICAL)
            ) {
                radarAudio.playWarningBeep(alert.alertLevel == AlertLevel.CRITICAL)
            }
        }
    }

    private fun maybeUpdateDrivingScore(sessionId: Long?, pointsSize: Int) {
        if (sessionId == null) return
        if (sessionId == lastDrivingScoreSessionId && kotlin.math.abs(pointsSize - lastDrivingScorePointCount) < 10) {
            return
        }
        lastDrivingScoreSessionId = sessionId
        lastDrivingScorePointCount = pointsSize
        scope.launch(Dispatchers.IO) {
            val pts = trackingRepo.dao.getPointsForSessionSync(sessionId)
            val score = DrivingScoreCalculator.calculate(pts)
            withContext(Dispatchers.Main) {
                _snapshot.value = _snapshot.value.copy(todayScore = score)
                notifyListeners()
            }
        }
    }

    private fun refreshTargetMetrics() {
        val snap = _snapshot.value
        val target = snap.navTarget ?: return
        val lat = snap.live.currentLatitude
        val lon = snap.live.currentLongitude
        if (lat == null || lon == null) {
            _snapshot.value = snap.copy(distanceToTargetMeters = null, bearingToTarget = null, etaMinutes = null)
            return
        }
        val dist = RouteOptimizer.calculateDistanceMeters(lat, lon, target.latitude, target.longitude)
        val bearing = RouteOptimizer.calculateBearing(lat, lon, target.latitude, target.longitude)
        val speedKmh = snap.live.currentSpeedKmh.takeIf { it > 8.0 } ?: 42.0
        val etaMin = snap.trafficEta?.minutesToNext() ?: ((dist / 1000.0) / speedKmh * 60.0).roundToInt().coerceAtLeast(1)

        _snapshot.value = snap.copy(
            distanceToTargetMeters = dist,
            bearingToTarget = bearing,
            etaMinutes = etaMin
        )
        pushTripUpdate(target, dist, etaMin)
    }

    private fun autoAdvanceRouteStopIfVisited(visits: List<StopVisitEntity>) {
        val target = _snapshot.value.navTarget ?: return
        val stopId = target.stopId ?: return
        if (visits.none { it.stopId == stopId }) return

        // Jeśli właśnie zaliczyliśmy cel z trasy na dziś, przejdź do kolejnego nieodwiedzonego punktu
        val groupId = target.groupId ?: return
        val visitedIds = visits.map { it.stopId }.toSet()
        val remaining = _snapshot.value.allStops.filter {
            it.groupId == groupId && it.id !in visitedIds && it.hasPosition
        }
        if (remaining.isEmpty()) {
            showCarToast("Ukończono wszystkie punkty trasy!")
            stopNavigation()
            return
        }
        val lat = _snapshot.value.live.currentLatitude
        val lon = _snapshot.value.live.currentLongitude
        val next = if (lat != null && lon != null) {
            remaining.minByOrNull { RouteOptimizer.calculateDistanceMeters(lat, lon, it.latitude!!, it.longitude!!) }
        } else {
            remaining.firstOrNull()
        }
        if (next != null) {
            navigateToStop(next)
            showCarToast("Kolejny punkt: ${next.name}")
        }
    }

    private fun pushTripUpdate(target: AutoNavTarget, distanceMeters: Double, etaMinutes: Int) {
        if (!isNavigatingHost) return
        val mgr = navigationManager ?: return
        try {
            val distObj = if (distanceMeters < 1000.0) {
                Distance.create(distanceMeters.coerceAtLeast(1.0), Distance.UNIT_METERS)
            } else {
                Distance.create((distanceMeters / 1000.0).coerceAtLeast(0.1), Distance.UNIT_KILOMETERS)
            }
            val arrivalEpoch = System.currentTimeMillis() + etaMinutes * 60_000L
            val estimate = TravelEstimate.Builder(
                distObj,
                DateTimeWithZone.create(arrivalEpoch, TimeZone.getDefault())
            )
                .setRemainingTimeSeconds(etaMinutes * 60L)
                .build()

            val maneuverType = computeRelativeManeuverType()
            val maneuver = Maneuver.Builder(maneuverType)
                .setIcon(directionIcon())
                .build()
            val step = Step.Builder(buildDirectionCue(target))
                .setManeuver(maneuver)
                .setRoad(target.subtitle.ifBlank { target.title })
                .build()

            val destination = Destination.Builder()
                .setName(target.title)
                .setAddress(target.subtitle.ifBlank { target.title })
                .build()

            val trip = Trip.Builder()
                .addDestination(destination, estimate)
                .addStep(step, estimate)
                .setCurrentRoad(target.title)
                .build()

            mgr.updateTrip(trip)
        } catch (_: Exception) {
            // Host mógł jeszcze nie zainicjować trybu nawigacji albo był w trakcie zamykania
        }
    }

    fun computeRelativeManeuverType(): Int {
        val snap = _snapshot.value
        val targetBearing = snap.bearingToTarget ?: return Maneuver.TYPE_STRAIGHT
        val dist = snap.distanceToTargetMeters ?: return Maneuver.TYPE_STRAIGHT
        if (dist < 60.0) return Maneuver.TYPE_DESTINATION
        val currentBearing = snap.live.currentBearing
        if (currentBearing <= 0f) return Maneuver.TYPE_STRAIGHT
        val diff = ((targetBearing - currentBearing + 540f) % 360f) - 180f
        return when {
            diff in -25f..25f -> Maneuver.TYPE_STRAIGHT
            diff in 25f..60f -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
            diff in 60f..135f -> Maneuver.TYPE_TURN_NORMAL_RIGHT
            diff in -60f..-25f -> Maneuver.TYPE_TURN_SLIGHT_LEFT
            diff in -135f..-60f -> Maneuver.TYPE_TURN_NORMAL_LEFT
            else -> Maneuver.TYPE_U_TURN_LEFT
        }
    }

    fun buildDirectionCue(target: AutoNavTarget): String {
        return target.title
    }

    /** Strzałka do celu względem kierunku jazdy, jak „KIERUNEK” na telefonie. */
    fun directionIcon(): CarIcon {
        val snap = _snapshot.value
        val bearing = snap.bearingToTarget ?: 0f
        return AutoDesign.directionIcon(Icons.Default.Navigation, bearing - snap.live.currentBearing)
    }

    // --- Sterowanie nawigacją z Android Auto ---

    fun startNavigation(target: AutoNavTarget) {
        if (!isNavigatingHost) {
            try {
                navigationManager?.navigationStarted()
                isNavigatingHost = true
            } catch (_: Exception) {
            }
        }
        _snapshot.value = _snapshot.value.copy(navTarget = target, trafficEta = null)
        watchTraffic()
        refreshTargetMetrics()
        notifyListeners()
    }

    fun navigateToStop(stop: RouteStopEntity) {
        val lat = stop.latitude
        val lon = stop.longitude
        if (lat == null || lon == null) {
            showCarToast("Ten punkt nie ma jeszcze współrzędnych na mapie")
            return
        }
        startNavigation(
            AutoNavTarget(
                title = stop.name,
                subtitle = stop.address,
                latitude = lat,
                longitude = lon,
                stopId = stop.id,
                groupId = stop.groupId
            )
        )
    }

    fun navigateToNextActiveRouteStop(routeId: Long? = null): Boolean {
        val snap = _snapshot.value
        val groupId = routeId ?: snap.plan.activeGroupId ?: return false
        val visited = snap.todayVisits.map { it.stopId }.toSet()
        val remaining = snap.allStops.filter { it.groupId == groupId && it.hasPosition && it.id !in visited }
        val lat = snap.live.currentLatitude
        val lon = snap.live.currentLongitude
        val next = if (lat != null && lon != null) {
            remaining.minByOrNull { RouteOptimizer.calculateDistanceMeters(lat, lon, it.latitude!!, it.longitude!!) }
        } else {
            remaining.firstOrNull()
        }
        if (next != null) {
            navigateToStop(next)
            return true
        }
        return false
    }

    fun stopNavigation() {
        autoDriveJob?.cancel()
        autoDriveJob = null
        if (isNavigatingHost) {
            try {
                navigationManager?.navigationEnded()
            } catch (_: Exception) {
            }
            isNavigatingHost = false
        }
        _snapshot.value = _snapshot.value.copy(
            navTarget = null,
            distanceToTargetMeters = null,
            bearingToTarget = null,
            etaMinutes = null,
            trafficEta = null
        )
        watchTraffic()
        notifyListeners()
    }

    private fun startAutoDriveSimulation() {
        if (!snapshot.value.live.isTrackingActive) {
            TrackingServiceController.startService(appContext)
        }
        if (!snapshot.value.live.isAutoSimulating) {
            TrackingServiceController.toggleAutoSimulation(appContext)
        }
        showCarToast("Uruchomiono symulację jazdy (Auto Drive)")
    }

    // --- Akcje śledzenia dnia ---

    fun startTracking() {
        TrackingServiceController.startService(appContext)
        showCarToast("Rozpoczęto dzień")
    }

    fun pauseOrResumeTracking() {
        val live = _snapshot.value.live
        if (!live.isTrackingActive) {
            startTracking()
            return
        }
        if (live.isPaused) {
            TrackingServiceController.resumeService(appContext)
            showCarToast("Wznowiono śledzenie")
        } else {
            TrackingServiceController.pauseService(appContext)
            showCarToast("Wstrzymano śledzenie")
        }
    }

    fun stopTracking() {
        TrackingServiceController.stopService(appContext)
        showCarToast("Zakończono dzień")
    }

    fun toggleAutoSimulation() {
        if (!_snapshot.value.live.isTrackingActive) {
            TrackingServiceController.startService(appContext)
        }
        TrackingServiceController.toggleAutoSimulation(appContext)
        showCarToast("Przełączono symulację GPS")
    }

    fun markQuickCheckpoint(name: String = "Postój z Android Auto", category: String = "Punkt trasy") {
        scope.launch {
            val live = _snapshot.value.live
            val lat = live.currentLatitude
            val lon = live.currentLongitude
            if (lat == null || lon == null) {
                showCarToast("Brak sygnału GPS – nie zapisano punktu")
                return@launch
            }
            val session = trackingRepo.getActiveSession() ?: trackingRepo.getOrCreateTodaySession()
            trackingRepo.markPointOnRoute(
                sessionId = session.id,
                name = name,
                category = category,
                note = "Zapisano z ekranu samochodu",
                latitude = lat,
                longitude = lon,
                isPausedStop = live.isPaused
            )
            showCarToast("Zapisano punkt na trasie")
            notifyListeners()
        }
    }

    // --- Akcje tras i punktów ---

    fun selectRouteForToday(groupId: Long?) {
        RoutePlanStore.setActiveGroup(appContext, groupId)
        val name = _snapshot.value.groups.firstOrNull { it.id == groupId }?.name
        showCarToast(if (name != null) "Wybrano trasę: $name" else "Odznaczono trasę na dziś")
        notifyListeners()
    }

    fun optimizeActiveRouteOrder() {
        val groupId = _snapshot.value.plan.activeGroupId ?: return
        val snap = _snapshot.value
        val live = snap.live
        val start = snap.plan.start
        val end = snap.plan.end
        scope.launch {
            val route = routeRepo.optimizeOrder(
                groupId,
                start?.latitude ?: live.currentLatitude,
                start?.longitude ?: live.currentLongitude,
                end?.latitude,
                end?.longitude
            )
            showCarToast(
                when {
                    start != null && end != null -> "Ułożono trasę: od ustawionego startu do końca"
                    start != null -> "Ułożono trasę od ustawionego startu"
                    end != null -> "Ułożono trasę tak, by kończyła się w ustawionym miejscu"
                    else -> "Ułożono kolejność od najbliższego punktu"
                } + if (route.drivingSeconds == null) " (w linii prostej)" else ""
            )
            notifyListeners()
        }
    }

    fun toggleStopVisit(stop: RouteStopEntity) {
        val live = _snapshot.value.live
        val sessionId = live.currentSessionId
        if (!live.isTrackingActive || sessionId == null) {
            showCarToast("Najpierw rozpocznij dzień")
            return
        }
        scope.launch {
            val existing = _snapshot.value.todayVisits.firstOrNull { it.stopId == stop.id }
            if (existing != null && !existing.missed) {
                routeRepo.removeVisit(stop.id, sessionId)
                showCarToast("Cofnięto zaliczenie: ${stop.name}")
            } else {
                if (existing != null) routeRepo.removeVisit(stop.id, sessionId)
                val lat = stop.latitude ?: live.currentLatitude
                val lon = stop.longitude ?: live.currentLongitude
                if (lat == null || lon == null) {
                    showCarToast("Brak pozycji GPS punktu")
                    return@launch
                }
                routeRepo.recordVisit(stop, sessionId, lat, lon, 0.0, automatic = false)
                showCarToast("Zaliczono: ${stop.name}")
            }
            notifyListeners()
        }
    }

    /** „Dziś go nie było”: oznacza punkt na czerwono albo cofa to oznaczenie. */
    fun toggleStopMissed(stop: RouteStopEntity) {
        val live = _snapshot.value.live
        val sessionId = live.currentSessionId
        if (!live.isTrackingActive || sessionId == null) {
            showCarToast("Najpierw rozpocznij dzień")
            return
        }
        scope.launch {
            val existing = _snapshot.value.todayVisits.firstOrNull { it.stopId == stop.id }
            if (existing?.missed == true) {
                routeRepo.removeVisit(stop.id, sessionId)
                showCarToast("Cofnięto: ${stop.name}")
            } else {
                routeRepo.markMissed(
                    stop, sessionId,
                    stop.latitude ?: live.currentLatitude ?: 0.0,
                    stop.longitude ?: live.currentLongitude ?: 0.0
                )
                showCarToast("Nie było dziś: ${stop.name}")
            }
            notifyListeners()
        }
    }

    // --- Akcje fotoradarów ---

    fun reportHazard(type: String, speedLimit: Int?, description: String) {
        val live = _snapshot.value.live
        val lat = live.currentLatitude
        val lon = live.currentLongitude
        if (lat == null || lon == null) {
            showCarToast("Brak sygnału GPS – nie można zgłosić w tym miejscu")
            return
        }
        scope.launch {
            garageRepo.reportHazard(type, lat, lon, speedLimit, description)
            if (_snapshot.value.radarAudioEnabled) {
                radarAudio.playWarningBeep(false)
            }
            showCarToast("Zgłoszono: $description")
            notifyListeners()
        }
    }

    fun toggleRadarAudio() {
        _snapshot.value = _snapshot.value.copy(radarAudioEnabled = !_snapshot.value.radarAudioEnabled)
        showCarToast(if (_snapshot.value.radarAudioEnabled) "Dźwięk radaru włączony" else "Dźwięk radaru wyciszony")
        notifyListeners()
    }

    // --- Akcje parkowania („Gdzie stoi auto”) ---

    fun saveParkedCarHere() {
        scope.launch {
            val saved = ParkingStore.saveCurrentPosition(appContext, automatic = false)
            if (saved != null) {
                _snapshot.value = _snapshot.value.copy(parkedCar = saved)
                showCarToast("Zapisano miejsce parkowania")
            } else {
                showCarToast("Brak aktualnej pozycji GPS")
            }
            notifyListeners()
        }
    }

    fun clearParkedCar() {
        ParkingStore.clear(appContext)
        _snapshot.value = _snapshot.value.copy(parkedCar = null)
        showCarToast("Usunięto zapis parkowania")
        notifyListeners()
    }

    // --- Akcje garażu ---

    fun switchDefaultVehicle(vehicleId: Long) {
        scope.launch {
            garageRepo.setDefaultVehicle(vehicleId)
            showCarToast("Zmieniono aktywny pojazd")
            notifyListeners()
        }
    }

    // --- Akcje grupy i SOS ---

    fun refreshGroupNow() {
        scope.launch { refreshGroupQuietly() }
    }

    private suspend fun refreshGroupQuietly() {
        if (groupRepo.currentGroup == null) {
            _snapshot.value = _snapshot.value.copy(
                groupSnapshot = null,
                groupSharingEnabled = groupRepo.sharingEnabled,
                groupSosActive = groupRepo.sosActive
            )
            return
        }
        try {
            val snap = groupRepo.fetchGroup()
            _snapshot.value = _snapshot.value.copy(
                groupSnapshot = snap,
                groupSharingEnabled = groupRepo.sharingEnabled,
                groupSosActive = groupRepo.sosActive
            )
            notifyListeners()
        } catch (_: Exception) {
        }
    }

    fun toggleGroupSharing() {
        scope.launch {
            try {
                val next = !groupRepo.sharingEnabled
                groupRepo.setSharing(next)
                _snapshot.value = _snapshot.value.copy(groupSharingEnabled = next)
                refreshGroupQuietly()
                showCarToast(if (next) "Udostępnianie w grupie włączone" else "Udostępnianie wstrzymane")
            } catch (e: Exception) {
                showCarToast(e.message ?: "Błąd zmiany udostępniania")
            }
            notifyListeners()
        }
    }

    fun toggleGroupSos() {
        scope.launch {
            try {
                val next = !groupRepo.sosActive
                groupRepo.setSos(next)
                _snapshot.value = _snapshot.value.copy(
                    groupSosActive = next,
                    groupSharingEnabled = groupRepo.sharingEnabled
                )
                refreshGroupQuietly()
                showCarToast(if (next) "WYSŁANO ALARM SOS DO GRUPY!" else "Odwołano alarm SOS")
            } catch (e: Exception) {
                showCarToast(e.message ?: "Błąd wysyłania SOS")
            }
            notifyListeners()
        }
    }

    // --- Historia i ranking kierowców ---

    suspend fun loadSessionDetails(sessionId: Long): Triple<List<TripEntity>, List<PlaceEntity>, DrivingScore?> =
        withContext(Dispatchers.IO) {
            val trips = trackingRepo.dao.getTripsForSessionSync(sessionId)
            val places = trackingRepo.dao.getPlacesForSessionSync(sessionId)
            val points = trackingRepo.dao.getPointsForSessionSync(sessionId)
            val score = DrivingScoreCalculator.calculate(points)
            Triple(trips, places, score)
        }

    fun refreshDriversNow() {
        scope.launch { refreshDriversQuietly() }
    }

    private suspend fun refreshDriversQuietly() {
        if (!driverRepo.isLoggedIn) {
            _snapshot.value = _snapshot.value.copy(driverLoggedIn = false, driverRanking = emptyList())
            return
        }
        try {
            val ranking = driverRepo.ranking(worst = false)
            _snapshot.value = _snapshot.value.copy(driverLoggedIn = true, driverRanking = ranking)
            notifyListeners()
        } catch (_: Exception) {
        }
    }

    fun showCarToast(message: String) {
        try {
            CarToast.makeText(carContext, message, CarToast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    fun destroy() {
        autoDriveJob?.cancel()
        radarAudio.release()
        listeners.clear()
    }
}

private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
