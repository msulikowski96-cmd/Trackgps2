package com.example.data.routes

import android.content.Context
import com.example.data.navigation.OptimizedRoute
import com.example.data.navigation.RouteOptimizer
import com.example.data.db.AppDatabase
import com.example.data.db.RouteDao
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.data.repository.TrackingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Baza adresów: trasy, ich punkty i zaliczenia punktów w kolejnych dniach. */
class RouteRepository(context: Context) {

    private val appContext = context.applicationContext
    val dao: RouteDao = AppDatabase.getDatabase(appContext).routeDao()
    private val tracking by lazy { TrackingRepository(appContext) }

    companion object {
        /** Kategoria punktu zapisanego w historii dnia po zaliczeniu punktu trasy. */
        const val VISIT_CATEGORY = "Punkt trasy"

        /** Ustawia wybraną godzinę i minutę w obrębie dnia wyznaczonego przez [baseMillis]. */
        fun mergeHourMinuteIntoDay(
            baseMillis: Long,
            hour: Int,
            minute: Int,
            timeZone: TimeZone = TimeZone.getDefault()
        ): Long {
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = baseMillis
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }
    }

    fun observeGroups() = dao.observeGroups()
    fun observeAllStops() = dao.observeAllStops()
    fun observeVisits(sessionId: Long) = dao.observeVisitsForSession(sessionId)

    suspend fun createGroup(name: String): Long = withContext(Dispatchers.IO) {
        dao.insertGroup(RouteGroupEntity(name = name.trim().ifBlank { nextGroupName(dao.getGroups()) }))
    }

    suspend fun renameGroup(groupId: Long, name: String) = withContext(Dispatchers.IO) {
        val g = dao.getGroup(groupId) ?: return@withContext
        if (name.isNotBlank()) dao.updateGroup(g.copy(name = name.trim()))
    }

    suspend fun deleteGroup(groupId: Long) = withContext(Dispatchers.IO) {
        dao.deleteVisitsOfGroup(groupId)
        dao.deleteStopsOfGroup(groupId)
        dao.deleteGroup(groupId)
        if (RoutePlanStore.current(appContext).activeGroupId == groupId) {
            RoutePlanStore.setActiveGroup(appContext, null)
        }
    }

    /**
     * Zapisuje zaimportowane adresy. Wiersze z nazwą trasy (kolumna „Trasa” albo sekcja w tekście)
     * trafiają do trasy o tej nazwie (istniejącej lub nowej), pozostałe – do [defaultGroupId]
     * albo do nowej trasy [newGroupName].
     *
     * @return trasy, do których coś dodano, i trasa dla wierszy bez podanej trasy
     */
    suspend fun importStops(
        items: List<ImportedStop>,
        defaultGroupId: Long?,
        newGroupName: String?
    ): ImportResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext ImportResult(emptyList(), null)
        val groups = dao.getGroups().toMutableList()
        val byName = groups.associateBy { it.name.lowercase(Locale.ROOT) }.toMutableMap()

        suspend fun groupFor(name: String): Long {
            byName[name.lowercase(Locale.ROOT)]?.let { return it.id }
            val id = dao.insertGroup(RouteGroupEntity(name = name))
            val g = RouteGroupEntity(id = id, name = name)
            groups += g
            byName[name.lowercase(Locale.ROOT)] = g
            return id
        }

        var fallbackId = defaultGroupId
        val touched = linkedSetOf<Long>()
        val pending = mutableMapOf<Long, MutableList<RouteStopEntity>>()
        for (item in items) {
            val groupId = when {
                !item.group.isNullOrBlank() -> groupFor(item.group.trim())
                fallbackId != null -> fallbackId
                else -> groupFor(newGroupName?.takeIf { it.isNotBlank() } ?: nextGroupName(groups)).also { fallbackId = it }
            }
            touched += groupId
            pending.getOrPut(groupId) { mutableListOf() } += RouteStopEntity(
                groupId = groupId,
                name = item.name.take(120),
                address = item.address.take(300),
                latitude = item.latitude,
                longitude = item.longitude,
                note = item.note?.take(300)
            )
        }
        for ((groupId, stops) in pending) {
            val start = dao.maxOrderIndex(groupId) + 1
            dao.insertStops(stops.mapIndexed { i, s -> s.copy(orderIndex = start + i) })
        }
        ImportResult(touched.toList(), if (items.any { it.group.isNullOrBlank() }) fallbackId else null)
    }

    data class ImportResult(val groupIds: List<Long>, val fallbackGroupId: Long?)

    suspend fun pendingGeocodeCount(): Int = withContext(Dispatchers.IO) { dao.getStopsToGeocode().size }

    /**
     * Zamienia adresy bez współrzędnych na pozycje na mapie (najwyżej 1 zapytanie/s do OSM).
     * Adres nieznaleziony jest oznaczany, żeby nie pytać o niego ponownie.
     */
    suspend fun geocodePending(onProgress: (done: Int, total: Int, found: Int) -> Unit = { _, _, _ -> }) =
        withContext(Dispatchers.IO) {
            val todo = dao.getStopsToGeocode()
            var found = 0
            todo.forEachIndexed { index, stop ->
                val pos = try {
                    tracking.geocoder.searchAddress(stop.address)
                        ?: simplifiedAddress(stop.address)?.let { tracking.geocoder.searchAddress(it) }
                } catch (_: Exception) {
                    null
                }
                // Punkt mógł zostać usunięty w trakcie
                val current = dao.getStop(stop.id)
                if (current != null) {
                    if (pos != null) {
                        found++
                        dao.updateStop(current.copy(latitude = pos.first, longitude = pos.second, geocodeFailed = false))
                    } else {
                        dao.updateStop(current.copy(geocodeFailed = true))
                    }
                }
                onProgress(index + 1, todo.size, found)
            }
        }

    /** Szuka adresu na mapie (adres początkowy lub końcowy trasy); null, gdy nie znaleziono. */
    suspend fun findAddress(query: String): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        try {
            tracking.geocoder.searchAddress(query) ?: simplifiedAddress(query)?.let { tracking.geocoder.searchAddress(it) }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun retryFailedGeocodes() = withContext(Dispatchers.IO) { dao.resetFailedGeocodes() }

    suspend fun updateStop(stop: RouteStopEntity) = withContext(Dispatchers.IO) { dao.updateStop(stop) }

    suspend fun setStopPosition(stopId: Long, latitude: Double, longitude: Double) = withContext(Dispatchers.IO) {
        val s = dao.getStop(stopId) ?: return@withContext
        dao.updateStop(s.copy(latitude = latitude, longitude = longitude, geocodeFailed = false))
    }

    /** Ręcznie dodany punkt z gotową pozycją (wskazany na mapie) – nie wymaga geokodowania. */
    suspend fun addStopAt(groupId: Long, name: String, latitude: Double, longitude: Double): Long = withContext(Dispatchers.IO) {
        val address = String.format(Locale.US, "%.5f, %.5f", latitude, longitude)
        dao.insertStops(
            listOf(
                RouteStopEntity(
                    groupId = groupId,
                    name = name.trim().ifBlank { "Punkt ręczny" },
                    address = address,
                    latitude = latitude,
                    longitude = longitude,
                    orderIndex = dao.maxOrderIndex(groupId) + 1
                )
            )
        ).first()
    }

    suspend fun moveStop(stopId: Long, groupId: Long) = withContext(Dispatchers.IO) {
        dao.moveStop(stopId, groupId, dao.maxOrderIndex(groupId) + 1)
    }

    suspend fun deleteStop(stopId: Long) = withContext(Dispatchers.IO) {
        dao.deleteVisitsOfStop(stopId)
        dao.deleteStop(stopId)
    }

    /**
     * Dzieli punkty trasy na [parts] tras według położenia. Pierwsza część zostaje w tej trasie,
     * dla pozostałych powstają nowe („<nazwa> – część 2” …). Punkty bez pozycji zostają na miejscu.
     */
    suspend fun splitGroup(groupId: Long, parts: Int): List<Long> = withContext(Dispatchers.IO) {
        val group = dao.getGroup(groupId) ?: return@withContext emptyList()
        val stops = dao.getStops(groupId).filter { it.hasPosition }
        if (stops.size < 2 || parts < 2) return@withContext listOf(groupId)
        val assign = RouteClustering.split(stops.map { it.latitude!! to it.longitude!! }, parts)
        val count = (assign.maxOrNull() ?: 0) + 1
        val ids = mutableListOf(groupId)
        for (part in 1 until count) {
            ids += dao.insertGroup(RouteGroupEntity(name = "${group.name} – część ${part + 1}"))
        }
        stops.forEachIndexed { i, s ->
            val target = ids[assign[i]]
            if (target != groupId) dao.moveStop(s.id, target, i)
        }
        ids
    }

    /**
     * Układa kolejność punktów trasy: od adresu początkowego (albo pozycji GPS) do najbliższego nieodwiedzonego,
     * a gdy podano adres końcowy, tak żeby trasa kończyła się blisko niego. Liczy się czas przejazdu po drogach.
     */
    suspend fun optimizeOrder(
        groupId: Long,
        startLat: Double?,
        startLon: Double?,
        endLat: Double? = null,
        endLon: Double? = null
    ): OptimizedRoute<RouteStopEntity> = withContext(Dispatchers.IO) {
        fun point(lat: Double?, lon: Double?) = if (lat != null && lon != null) lat to lon else null
        val route = RouteOptimizer.optimize(
            dao.getStops(groupId).filter { it.hasPosition }, point(startLat, startLon), point(endLat, endLon),
            trafficKey = com.example.data.traffic.TrafficSettings.config(appContext).value.key
        ) { it.latitude!! to it.longitude!! }
        // Lista czytana od nowa: w czasie pobierania dróg ktoś mógł poprawić, dodać albo usunąć punkt
        val rank = route.ordered.withIndex().associate { (i, s) -> s.id to i }
        dao.getStops(groupId).sortedBy { rank[it.id] ?: Int.MAX_VALUE }
            .forEachIndexed { i, s -> if (s.orderIndex != i) dao.updateStop(s.copy(orderIndex = i)) }
        route
    }

    /**
     * Zalicza punkt trasy w danym dniu i dopisuje go do historii dnia (oś czasu, mapa, raport).
     * @return true, jeśli to nowe zaliczenie (a nie powtórny przejazd obok tego samego punktu)
     */
    suspend fun recordVisit(
        stop: RouteStopEntity,
        sessionId: Long,
        latitude: Double,
        longitude: Double,
        distanceMeters: Double,
        automatic: Boolean,
        timestamp: Long = System.currentTimeMillis()
    ): Boolean = withContext(Dispatchers.IO) {
        val id = dao.insertVisit(
            StopVisitEntity(
                stopId = stop.id,
                groupId = stop.groupId,
                sessionId = sessionId,
                timestamp = timestamp,
                latitude = latitude,
                longitude = longitude,
                distanceMeters = distanceMeters,
                automatic = automatic
            )
        )
        if (id == -1L) return@withContext false
        val groupName = dao.getGroup(stop.groupId)?.name
        val note = listOfNotNull(groupName, stop.address.takeIf { it != stop.name }, if (automatic) "zapisano automatycznie" else null)
            .joinToString(" · ")
        tracking.addCustomWaypoint(
            sessionId = sessionId,
            name = stop.name,
            category = VISIT_CATEGORY,
            note = note,
            latitude = stop.latitude ?: latitude,
            longitude = stop.longitude ?: longitude,
            timestampMillis = timestamp
        )
        true
    }

    /**
     * Ręcznie ustawia lub zmienia godzinę przyjazdu do punktu w trwającym dniu.
     * Aktualizuje także odpowiadający punkt w historii dnia.
     */
    suspend fun updateVisitArrivalTime(
        stop: RouteStopEntity,
        sessionId: Long,
        newTimestamp: Long,
        fallbackLatitude: Double? = null,
        fallbackLongitude: Double? = null
    ): Boolean = withContext(Dispatchers.IO) {
        var existing = dao.getVisit(stop.id, sessionId)
        if (existing?.missed == true) {
            dao.deleteVisit(stop.id, sessionId)
            existing = null
        }
        if (existing != null) {
            dao.updateVisitTimestamp(stop.id, sessionId, newTimestamp)
            tracking.updateWaypointArrivalTime(sessionId, existing.timestamp, newTimestamp)
            return@withContext true
        }
        val lat = stop.latitude ?: fallbackLatitude ?: return@withContext false
        val lon = stop.longitude ?: fallbackLongitude ?: return@withContext false
        recordVisit(
            stop = stop,
            sessionId = sessionId,
            latitude = lat,
            longitude = lon,
            distanceMeters = 0.0,
            automatic = false,
            timestamp = newTimestamp
        )
    }

    /** Oznacza punkt jako „dziś go nie było” (zastępuje ewentualne zaliczenie). */
    suspend fun markMissed(stop: RouteStopEntity, sessionId: Long, latitude: Double, longitude: Double) =
        withContext(Dispatchers.IO) {
            dao.deleteVisit(stop.id, sessionId)
            dao.insertVisit(
                StopVisitEntity(
                    stopId = stop.id,
                    groupId = stop.groupId,
                    sessionId = sessionId,
                    timestamp = System.currentTimeMillis(),
                    latitude = latitude,
                    longitude = longitude,
                    distanceMeters = 0.0,
                    automatic = false,
                    missed = true
                )
            )
        }

    suspend fun removeVisit(stopId: Long, sessionId: Long) = withContext(Dispatchers.IO) {
        dao.deleteVisit(stopId, sessionId)
    }

    private fun nextGroupName(existing: List<RouteGroupEntity>): String {
        val names = existing.map { it.name.lowercase(Locale.ROOT) }.toSet()
        var n = existing.size + 1
        while ("trasa nr $n" in names) n++
        return "Trasa nr $n"
    }

    /** Druga próba z krótszym adresem: bez lokalu („/3”, „m. 4”) i bez dopisków po myślniku. */
    private fun simplifiedAddress(address: String): String? {
        val simple = address
            .replace(Regex("(?i)\\s*(m\\.|lok\\.|lokal)\\s*\\d+\\w*"), "")
            .replace(Regex("(\\d+\\w?)/\\d+\\w*"), "$1")
            .substringBefore(" – ")
            .trim()
        return simple.takeIf { it.isNotBlank() && it != address }
    }
}
