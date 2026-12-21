package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.LiveTrackingState
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.data.routes.AddressFileReader
import com.example.data.routes.AddressImport
import com.example.data.routes.ImportedStop
import com.example.data.routes.RouteEndpoint
import com.example.data.routes.RoutePlan
import com.example.data.routes.RoutePlanStore
import com.example.data.routes.RouteRepository
import com.example.service.LocationTrackingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Trasa do wyboru (np. przed startem dnia). */
data class RouteChoice(val id: Long, val name: String, val stopCount: Int)

/** Postęp trasy wybranej na dziś. */
data class RouteTodayState(
    val groupId: Long,
    val groupName: String,
    val total: Int,
    val visited: Int,
    /** Punkty bez pozycji na mapie – nie zaliczą się same. */
    val withoutPosition: Int,
    val radiusMeters: Int,
    val isTracking: Boolean,
    val nextStopName: String? = null,
    val nextStopDistanceMeters: Double? = null,
    val lastVisitName: String? = null,
    val lastVisitTime: Long? = null
)

/** Postęp wyszukiwania adresów na mapie. */
data class GeocodeProgress(val done: Int, val total: Int, val found: Int)

/** Podgląd importu przed zapisaniem. */
data class ImportPreview(
    val items: List<ImportedStop>,
    /** Trasy podane w pliku → liczba adresów. */
    val groupsInFile: Map<String, Int>,
    val withCoordinates: Int
) {
    val withoutGroup: Int get() = items.count { it.group.isNullOrBlank() }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RoutesViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val repo = RouteRepository(application)

    val liveState: StateFlow<LiveTrackingState> = LocationTrackingService.liveState

    val groups: StateFlow<List<RouteGroupEntity>> =
        repo.observeGroups().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val stops: StateFlow<List<RouteStopEntity>> =
        repo.observeAllStops().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val plan: StateFlow<RoutePlan> = RoutePlanStore.plan(application)

    private val trackingSessionId = liveState
        .map { if (it.isTrackingActive) it.currentSessionId else null }
        .distinctUntilChanged()

    /** Punkty zaliczone w trwającym dniu. */
    val todayVisits: StateFlow<List<StopVisitEntity>> = trackingSessionId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeVisits(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val choices: StateFlow<List<RouteChoice>> = combine(groups, stops) { g, s ->
        g.map { group -> RouteChoice(group.id, group.name, s.count { it.groupId == group.id }) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val today: StateFlow<RouteTodayState?> = combine(plan, groups, stops, todayVisits, liveState) { p, g, s, visits, live ->
        val group = g.firstOrNull { it.id == p.activeGroupId } ?: return@combine null
        val groupStops = s.filter { it.groupId == group.id }
        val handledIds = visits.filter { it.groupId == group.id }.map { it.stopId }.toSet()
        val visitedIds = visits.filter { it.groupId == group.id && !it.missed }.map { it.stopId }.toSet()
        val remaining = groupStops.filter { it.id !in handledIds && it.hasPosition }
        val lat = live.currentLatitude
        val lon = live.currentLongitude
        val next = if (lat != null && lon != null && live.isTrackingActive) {
            remaining.minByOrNull { TripAndPlaceDetector.calculateDistance(lat, lon, it.latitude!!, it.longitude!!) }
        } else remaining.firstOrNull()
        val lastVisit = visits.filter { it.groupId == group.id && !it.missed }.maxByOrNull { it.timestamp }
        RouteTodayState(
            groupId = group.id,
            groupName = group.name,
            total = groupStops.size,
            visited = groupStops.count { it.id in visitedIds },
            withoutPosition = groupStops.count { !it.hasPosition },
            radiusMeters = p.radiusMeters,
            isTracking = live.isTrackingActive,
            nextStopName = next?.name,
            nextStopDistanceMeters = if (next != null && lat != null && lon != null && live.isTrackingActive) {
                TripAndPlaceDetector.calculateDistance(lat, lon, next.latitude!!, next.longitude!!)
            } else null,
            lastVisitName = lastVisit?.let { v -> groupStops.firstOrNull { it.id == v.stopId }?.name },
            lastVisitTime = lastVisit?.timestamp
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // --- Prowadzenie punkt po punkcie po trasie wybranej na dziś ---

    private val guidanceSelection = MutableStateFlow<GuidanceSelection?>(null)
    /** Trasa, dla której kierowca zamknął kartę prowadzenia („Zakończ”); automatyczny zapis działa dalej. */
    private val hiddenGuidanceGroup = MutableStateFlow<Long?>(null)

    private val _routeSelected = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    /** Kierowca wybrał trasę na dziś – ekran główny pokazuje prowadzenie. */
    val routeSelected: SharedFlow<Long> = _routeSelected.asSharedFlow()

    val guidance: StateFlow<NavigationGuidanceState> =
        combine(plan, stops, todayVisits, liveState, combine(guidanceSelection, hiddenGuidanceGroup, ::Pair)) { p, s, visits, live, (selection, hidden) ->
            val groupId = p.activeGroupId
            if (groupId == null || groupId == hidden) NavigationGuidanceState()
            else RouteGuidance.build(
                stops = s.filter { it.groupId == groupId },
                visits = visits.filter { it.groupId == groupId },
                selection = selection,
                latitude = live.currentLatitude,
                longitude = live.currentLongitude
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, NavigationGuidanceState())

    fun guidanceSelect(index: Int) {
        val stop = guidance.value.allStops.getOrNull(index) ?: return
        guidanceSelection.value = GuidanceSelection(stop.id, todayVisits.value.any { it.stopId == stop.id })
    }

    fun guidancePrevious() = guidanceSelect(guidance.value.currentStopIndex - 1)

    /** „Odwiedzono / dalej”: zalicza bieżący punkt i przechodzi do następnego niezałatwionego. */
    fun guidanceVisited() {
        val target = guidance.value.currentTargetPlace ?: return
        val stop = stops.value.firstOrNull { it.id == target.id } ?: return
        val live = liveState.value
        val sessionId = live.currentSessionId
        if (!live.isTrackingActive || sessionId == null) {
            _messages.tryEmit("Najpierw rozpocznij dzień")
            return
        }
        viewModelScope.launch {
            val existing = todayVisits.value.firstOrNull { it.stopId == stop.id }
            if (existing?.missed == true) repo.removeVisit(stop.id, sessionId)
            if (existing == null || existing.missed) {
                repo.recordVisit(stop, sessionId, target.latitude, target.longitude, 0.0, automatic = false)
            }
            guidanceSelection.value = null
        }
    }

    fun guidanceClose() {
        hiddenGuidanceGroup.value = plan.value.activeGroupId
        guidanceSelection.value = null
        _messages.tryEmit("Zamknięto prowadzenie. Trasa zostaje na dziś, punkty nadal zapisują się same.")
    }

    /** Układa kolejność aktywnej trasy; gdy część punktów jest już załatwiona, liczy od bieżącej pozycji. */
    fun guidanceReoptimize() {
        val groupId = plan.value.activeGroupId ?: return
        guidanceSelection.value = null
        optimizeOrder(groupId, fromCurrentPosition = todayVisits.value.any { it.groupId == groupId })
    }

    fun renameStop(stopId: Long, name: String) {
        val stop = stops.value.firstOrNull { it.id == stopId } ?: return
        updateStop(stop, name, stop.address, stop.note)
    }

    private val _geocode = MutableStateFlow<GeocodeProgress?>(null)
    val geocode: StateFlow<GeocodeProgress?> = _geocode.asStateFlow()
    private var geocodeJob: Job? = null

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        // Dokończenie wyszukiwania przerwanego zamknięciem aplikacji
        viewModelScope.launch {
            if (repo.pendingGeocodeCount() > 0) geocodeNow()
        }
    }

    // --- Plan dnia ---

    fun selectForToday(groupId: Long?) {
        guidanceSelection.value = null
        hiddenGuidanceGroup.value = null
        RoutePlanStore.setActiveGroup(app, groupId)
        if (groupId != null) _routeSelected.tryEmit(groupId)
    }
    fun setRadius(meters: Int) = RoutePlanStore.setRadius(app, meters)
    fun setRequireStop(value: Boolean) = RoutePlanStore.setRequireStop(app, value)

    // --- Adres początkowy i końcowy trasy ---

    /** Ustawia adres początkowy ([isStart]) albo końcowy po wpisanym adresie; [onDone] dostaje true, gdy go znaleziono. */
    fun setEndpointFromAddress(isStart: Boolean, query: String, onDone: (Boolean) -> Unit = {}) {
        val text = query.trim()
        if (text.isBlank()) { onDone(false); return }
        viewModelScope.launch {
            val pos = repo.findAddress(text)
            if (pos == null) {
                _messages.tryEmit("Nie znaleziono adresu na mapie. Spróbuj dodać miasto.")
                onDone(false)
            } else {
                saveEndpoint(isStart, RouteEndpoint(text, pos.first, pos.second))
                onDone(true)
            }
        }
    }

    /** Ustawia adres początkowy lub końcowy na obecną pozycję GPS. */
    fun setEndpointFromCurrentLocation(isStart: Boolean) {
        val live = liveState.value
        val lat = live.currentLatitude
        val lon = live.currentLongitude
        if (lat == null || lon == null) {
            _messages.tryEmit("Brak pozycji GPS. Włącz lokalizację i spróbuj za chwilę.")
            return
        }
        viewModelScope.launch {
            val label = live.currentAddress?.takeIf { it.isNotBlank() }
                ?: String.format(java.util.Locale.US, "%.5f, %.5f", lat, lon)
            saveEndpoint(isStart, RouteEndpoint(label, lat, lon))
        }
    }

    /** Koniec trasy w tym samym miejscu co początek (powrót do bazy). */
    fun setEndSameAsStart() {
        val start = plan.value.start
        if (start == null) {
            _messages.tryEmit("Najpierw ustaw adres początkowy.")
            return
        }
        RoutePlanStore.setEnd(app, start)
    }

    fun clearEndpoint(isStart: Boolean) = saveEndpoint(isStart, null)

    private fun saveEndpoint(isStart: Boolean, endpoint: RouteEndpoint?) {
        if (isStart) RoutePlanStore.setStart(app, endpoint) else RoutePlanStore.setEnd(app, endpoint)
    }

    // --- Import ---

    fun preview(text: String): ImportPreview {
        val items = AddressImport.parse(text)
        return ImportPreview(
            items = items,
            groupsInFile = items.mapNotNull { it.group?.trim()?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount(),
            withCoordinates = items.count { it.latitude != null && it.longitude != null }
        )
    }

    /** Odczyt pliku (CSV, TXT, XLSX) wybranego w telefonie. */
    fun readFile(uri: Uri, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Nie można otworzyć pliku")
                    require(bytes.size <= 10 * 1024 * 1024) { "Plik jest za duży (maks. 10 MB)" }
                    AddressFileReader.toText(bytes)
                }
            }
            onResult(result)
        }
    }

    /**
     * Zapisuje adresy. Wiersze bez trasy idą do [targetGroupId] albo do nowej trasy [newGroupName];
     * przy [splitInto] ≥ 2 nowa trasa jest po znalezieniu adresów dzielona według położenia.
     */
    fun import(preview: ImportPreview, targetGroupId: Long?, newGroupName: String?, splitInto: Int, onDone: (Long?) -> Unit = {}) {
        viewModelScope.launch {
            val result = repo.importStops(preview.items, targetGroupId, newGroupName)
            val touched = result.groupIds
            val fallbackGroup = result.fallbackGroupId
            _messages.tryEmit("Dodano ${preview.items.size} ${plural(preview.items.size, "adres", "adresy", "adresów")}")
            val split = if (splitInto >= 2 && fallbackGroup != null) fallbackGroup to splitInto else null
            geocodeNow(split)
            onDone(touched.singleOrNull() ?: fallbackGroup)
        }
    }

    /** Szuka na mapie adresów bez współrzędnych (najwyżej 1 adres na sekundę). */
    fun geocodeNow(splitAfter: Pair<Long, Int>? = null) {
        if (geocodeJob?.isActive == true) return
        geocodeJob = viewModelScope.launch {
            val total = repo.pendingGeocodeCount()
            if (total > 0) {
                _geocode.value = GeocodeProgress(0, total, 0)
                repo.geocodePending { done, all, found -> _geocode.value = GeocodeProgress(done, all, found) }
                val result = _geocode.value
                _geocode.value = null
                if (result != null) {
                    val missing = result.total - result.found
                    _messages.tryEmit(
                        if (missing == 0) "Wszystkie adresy są na mapie"
                        else "Nie znaleziono $missing ${plural(missing, "adresu", "adresów", "adresów")} – popraw je na liście"
                    )
                }
            }
            if (splitAfter != null) {
                val ids = repo.splitGroup(splitAfter.first, splitAfter.second)
                if (ids.size > 1) _messages.tryEmit("Podzielono na ${ids.size} trasy")
            }
        }
    }

    fun retryNotFound() {
        viewModelScope.launch {
            repo.retryFailedGeocodes()
            geocodeNow()
        }
    }

    // --- Trasy ---

    fun createGroup(name: String, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch { onCreated(repo.createGroup(name)) }
    }

    fun renameGroup(groupId: Long, name: String) {
        viewModelScope.launch { repo.renameGroup(groupId, name) }
    }

    fun deleteGroup(groupId: Long) {
        viewModelScope.launch { repo.deleteGroup(groupId) }
    }

    fun splitGroup(groupId: Long, parts: Int) {
        viewModelScope.launch {
            val ids = repo.splitGroup(groupId, parts)
            _messages.tryEmit(if (ids.size > 1) "Podzielono na ${ids.size} trasy" else "Za mało punktów na mapie, żeby podzielić")
        }
    }

    fun optimizeOrder(groupId: Long, fromCurrentPosition: Boolean = false) {
        viewModelScope.launch {
            val live = liveState.value
            val gps = fromCurrentPosition && live.currentLatitude != null && live.currentLongitude != null
            val p = plan.value.let { if (gps) it.copy(start = null) else it }
            // Start z adresu początkowego, a gdy go nie ma, z pozycji GPS; koniec opcjonalnie z adresu końcowego.
            repo.optimizeOrder(
                groupId,
                p.start?.latitude ?: live.currentLatitude,
                p.start?.longitude ?: live.currentLongitude,
                p.end?.latitude,
                p.end?.longitude
            )
            _messages.tryEmit(
                when {
                    p.start != null && p.end != null -> "Ułożono kolejność: od adresu początkowego do końcowego"
                    p.end != null -> "Ułożono kolejność tak, by trasa kończyła się przy adresie końcowym"
                    p.start != null -> "Ułożono kolejność od adresu początkowego"
                    else -> "Ułożono kolejność od najbliższego punktu"
                }
            )
        }
    }

    // --- Punkty ---

    fun updateStop(stop: RouteStopEntity, name: String, address: String, note: String?) {
        viewModelScope.launch {
            val addressChanged = address.trim() != stop.address
            repo.updateStop(
                stop.copy(
                    name = name.trim().ifBlank { stop.name },
                    address = address.trim().ifBlank { stop.address },
                    note = note?.trim()?.ifBlank { null },
                    latitude = if (addressChanged) null else stop.latitude,
                    longitude = if (addressChanged) null else stop.longitude,
                    geocodeFailed = false
                )
            )
            if (addressChanged) geocodeNow()
        }
    }

    /** Pozycja punktu = miejsce, w którym teraz stoi kierowca (np. wjazd na posesję). */
    fun setStopToCurrentLocation(stopId: Long) {
        val live = liveState.value
        val lat = live.currentLatitude
        val lon = live.currentLongitude
        if (lat == null || lon == null || live.lastUpdateMillis == null) {
            _messages.tryEmit("Brak pozycji GPS – włącz śledzenie i poczekaj na sygnał")
            return
        }
        viewModelScope.launch {
            repo.setStopPosition(stopId, lat, lon)
            _messages.tryEmit("Zapisano pozycję punktu")
        }
    }

    /** Ustawia pozycję istniejącego punktu na miejsce wskazane na mapie. */
    fun setStopPosition(stopId: Long, latitude: Double, longitude: Double) {
        viewModelScope.launch {
            repo.setStopPosition(stopId, latitude, longitude)
            _messages.tryEmit("Zapisano pozycję punktu")
        }
    }

    /** Dodaje nowy punkt w miejscu wskazanym na mapie. */
    fun addStopAt(groupId: Long, name: String, latitude: Double, longitude: Double) {
        viewModelScope.launch {
            repo.addStopAt(groupId, name, latitude, longitude)
            _messages.tryEmit("Dodano punkt")
        }
    }

    fun moveStop(stopId: Long, groupId: Long) {
        viewModelScope.launch { repo.moveStop(stopId, groupId) }
    }

    fun deleteStop(stopId: Long) {
        viewModelScope.launch { repo.deleteStop(stopId) }
    }

    fun addStop(groupId: Long, name: String, address: String) {
        viewModelScope.launch {
            repo.importStops(listOf(ImportedStop(name.ifBlank { address.substringBefore(',') }, address)), groupId, null)
            geocodeNow()
        }
    }

    /** Ręczne zaliczenie (albo cofnięcie) punktu w trwającym dniu. */
    fun toggleVisit(stop: RouteStopEntity) {
        val live = liveState.value
        val sessionId = live.currentSessionId
        if (!live.isTrackingActive || sessionId == null) {
            _messages.tryEmit("Najpierw rozpocznij dzień")
            return
        }
        viewModelScope.launch {
            val existing = todayVisits.value.firstOrNull { it.stopId == stop.id }
            if (existing != null && !existing.missed) {
                repo.removeVisit(stop.id, sessionId)
            } else {
                if (existing != null) repo.removeVisit(stop.id, sessionId)
                val lat = stop.latitude ?: live.currentLatitude ?: return@launch
                val lon = stop.longitude ?: live.currentLongitude ?: return@launch
                repo.recordVisit(stop, sessionId, lat, lon, 0.0, automatic = false)
            }
        }
    }

    /** „Dziś go nie było”: oznacza punkt na czerwono albo cofa to oznaczenie. */
    fun toggleMissed(stop: RouteStopEntity) {
        val live = liveState.value
        val sessionId = live.currentSessionId
        if (!live.isTrackingActive || sessionId == null) {
            _messages.tryEmit("Najpierw rozpocznij dzień")
            return
        }
        viewModelScope.launch {
            val existing = todayVisits.value.firstOrNull { it.stopId == stop.id }
            if (existing?.missed == true) {
                repo.removeVisit(stop.id, sessionId)
            } else {
                val lat = stop.latitude ?: live.currentLatitude ?: 0.0
                val lon = stop.longitude ?: live.currentLongitude ?: 0.0
                repo.markMissed(stop, sessionId, lat, lon)
            }
        }
    }

    /** Ręczna edycja godziny przyjazdu do punktu, gdy trasa jest aktywna na dziś i dzień jest rozpoczęty. */
    fun updateVisitArrivalTime(stop: RouteStopEntity, hour: Int, minute: Int) {
        val live = liveState.value
        val sessionId = live.currentSessionId
        if (!live.isTrackingActive || sessionId == null) {
            _messages.tryEmit("Najpierw rozpocznij dzień")
            return
        }
        if (plan.value.activeGroupId != stop.groupId) {
            _messages.tryEmit("Edycja godziny przyjazdu jest dostępna dla aktywnej trasy na dziś")
            return
        }
        val existing = todayVisits.value.firstOrNull { it.stopId == stop.id && !it.missed }
        val lat = stop.latitude ?: live.currentLatitude
        val lon = stop.longitude ?: live.currentLongitude
        if (existing == null && (lat == null || lon == null)) {
            _messages.tryEmit("Brak pozycji punktu lub GPS – ustaw pozycję albo poczekaj na sygnał")
            return
        }
        val baseMillis = existing?.timestamp ?: live.startTimeMillis ?: System.currentTimeMillis()
        val newTimestamp = RouteRepository.mergeHourMinuteIntoDay(baseMillis, hour, minute)
        viewModelScope.launch {
            val saved = repo.updateVisitArrivalTime(stop, sessionId, newTimestamp, lat, lon)
            if (saved) {
                _messages.tryEmit(
                    String.format(java.util.Locale.getDefault(), "Zapisano godzinę przyjazdu: %02d:%02d", hour, minute)
                )
            } else {
                _messages.tryEmit("Nie udało się zapisać godziny przyjazdu")
            }
        }
    }

    private fun plural(n: Int, one: String, few: String, many: String): String {
        val mod10 = n % 10
        val mod100 = n % 100
        return when {
            n == 1 -> one
            mod10 in 2..4 && mod100 !in 12..14 -> few
            else -> many
        }
    }
}
