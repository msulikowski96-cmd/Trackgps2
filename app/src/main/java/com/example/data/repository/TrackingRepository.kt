package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.db.AppDatabase
import com.example.data.db.TrackingDao
import com.example.data.location.ReverseGeocoder
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.DaySessionEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PhotoLocationData(
    val photoUri: String,
    val address: String,
    val name: String,
    val latitude: Double,
    val longitude: Double
)

class TrackingRepository(private val context: Context) {

    private val db = AppDatabase.getDatabase(context)
    val dao: TrackingDao = db.trackingDao()
    val geocoder = ReverseGeocoder(context)
    private val editedStays = EditedStays(context)

    suspend fun createSessionFromPhotos(
        dateLabel: String,
        photos: List<PhotoLocationData>
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val displayDateFormat = SimpleDateFormat("d MMMM yyyy", Locale("pl", "PL"))
        val date = Date(now)
        val dateStr = dateFormat.format(date) + "_" + now // unique suffix
        val sessionName = "Trasa ze zdjęć - ${displayDateFormat.format(date)}"

        val newSession = DaySessionEntity(
            dateString = dateStr,
            formattedDate = dateLabel.ifBlank { sessionName },
            startTime = now - (60 * 60000L * photos.size),
            endTime = now,
            totalDistanceMeters = 0.0,
            isActive = false,
            tripCount = 0,
            placeCount = photos.size,
            startOdometerKm = 0.0,
            endOdometerKm = 0.0
        )
        val sessionId = dao.insertSession(newSession)

        val places = mutableListOf<PlaceEntity>()
        val points = mutableListOf<LocationPointEntity>()

        var t = now - (60 * 60000L * photos.size)
        var prevLat: Double? = null
        var prevLon: Double? = null
        var totalDist = 0.0

        photos.forEachIndexed { index, photo ->
            val details = if (photo.photoUri.isNotBlank()) {
                "[Zdjęcie: ${photo.photoUri}] ${photo.address}"
            } else {
                photo.address
            }

            val place = PlaceEntity(
                sessionId = sessionId,
                latitude = photo.latitude,
                longitude = photo.longitude,
                arrivalTimestamp = t,
                departureTimestamp = t + 10 * 60000L,
                durationMinutes = 10,
                placeName = photo.name.ifBlank { "Miejsce ${index + 1}" },
                addressDetails = details
            )
            places.add(place)

            if (prevLat != null && prevLon != null) {
                val steps = 15
                val startLat = prevLat!!
                val startLon = prevLon!!
                val dLat = (photo.latitude - startLat) / steps
                val dLon = (photo.longitude - startLon) / steps
                for (step in 1..steps) {
                    val stepLat = startLat + dLat * step
                    val stepLon = startLon + dLon * step
                    val stepTime = t - 10 * 60000L + (step * (10 * 60000L / steps))
                    points.add(
                        LocationPointEntity(
                            sessionId = sessionId,
                            latitude = stepLat,
                            longitude = stepLon,
                            timestamp = stepTime,
                            accuracy = 5f,
                            speed = 10f
                        )
                    )
                }
                totalDist += TripAndPlaceDetector.calculateDistance(startLat, startLon, photo.latitude, photo.longitude)
            } else {
                points.add(
                    LocationPointEntity(
                        sessionId = sessionId,
                        latitude = photo.latitude,
                        longitude = photo.longitude,
                        timestamp = t,
                        accuracy = 5f,
                        speed = 0f
                    )
                )
            }

            prevLat = photo.latitude
            prevLon = photo.longitude
            t += 30 * 60000L
        }

        dao.insertPlaces(places)
        dao.insertPoints(points)

        val finalSession = dao.getSessionById(sessionId)
        if (finalSession != null) {
            dao.updateSession(
                finalSession.copy(
                    totalDistanceMeters = totalDist,
                    tripCount = if (photos.size > 1) photos.size - 1 else 0
                )
            )
        }

        sessionId
    }

    /**
     * Łączna ocena stylu jazdy z podanych dni. Wyniki zakończonych dni są zapamiętywane
     * (prefs „driving_scores”), żeby statystyki nie liczyły wszystkiego od nowa.
     */
    suspend fun drivingScoreForSessions(sessionIds: List<Long>): com.example.data.stats.DrivingScore? =
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("driving_scores", Context.MODE_PRIVATE)
            val scores = sessionIds.mapNotNull { id ->
                val session = dao.getSessionById(id) ?: return@mapNotNull null
                val count = dao.getPointCountForSession(id)
                val cached = prefs.getString("s$id", null)?.split('|')
                if (!session.isActive && cached != null && cached.size == 10 && cached[0].toIntOrNull() == count) {
                    if (cached[1] == "-") null else com.example.data.stats.DrivingScore(
                        score = cached[1].toInt(), drivenKm = cached[2].toDouble(), harshBrakings = cached[3].toInt(),
                        harshAccelerations = cached[4].toInt(), highSpeedSeconds = cached[5].toLong(),
                        drivingSeconds = cached[6].toLong(), nightSeconds = cached[7].toLong(), maxSpeedKmh = cached[8].toDouble()
                    )
                } else {
                    val s = com.example.data.stats.DrivingScoreCalculator.calculate(dao.getPointsForSessionSync(id))
                    if (!session.isActive) {
                        val v = if (s == null) "$count|-|0|0|0|0|0|0|0|0" else
                            "$count|${s.score}|${s.drivenKm}|${s.harshBrakings}|${s.harshAccelerations}|${s.highSpeedSeconds}|${s.drivingSeconds}|${s.nightSeconds}|${s.maxSpeedKmh}|1"
                        prefs.edit().putString("s$id", v).apply()
                    }
                    s
                }
            }
            com.example.data.stats.DrivingScoreCalculator.combine(scores)
        }

    /** Przejazdy i miejsca z wielu dni naraz (do statystyk). */
    suspend fun getTripsAndPlacesForSessions(sessionIds: List<Long>): Pair<List<TripEntity>, List<PlaceEntity>> =
        withContext(Dispatchers.IO) {
            // SQLite przyjmuje ograniczoną liczbę parametrów, więc przy wielu dniach pytamy partiami
            val chunks = sessionIds.distinct().chunked(500)
            chunks.flatMap { dao.getTripsForSessions(it) } to chunks.flatMap { dao.getPlacesForSessions(it) }
        }

    suspend fun getPlacesForSessionSync(sessionId: Long): List<PlaceEntity> = withContext(Dispatchers.IO) {
        dao.getPlacesForSessionSync(sessionId)
    }

    val allSessions: Flow<List<DaySessionEntity>> = dao.getAllSessions()
    val activeSessionFlow: Flow<DaySessionEntity?> = dao.getActiveSessionFlow()
    val latestSessionFlow: Flow<DaySessionEntity?> = dao.getLatestSessionFlow()

    suspend fun getActiveSession(): DaySessionEntity? = withContext(Dispatchers.IO) {
        dao.getActiveSession()
    }

    suspend fun getLatestSessionSync(): DaySessionEntity? = withContext(Dispatchers.IO) {
        dao.getLatestSessionSync()
    }

    suspend fun getSessionById(id: Long): DaySessionEntity? = withContext(Dispatchers.IO) {
        dao.getSessionById(id)
    }

    suspend fun getOrCreateTodaySession(startOdometerKm: Double? = null): DaySessionEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayString = dateFormat.format(Date(now))

        val existingToday = dao.getSessionByDate(todayString)
        if (existingToday != null) {
            if (startOdometerKm != null && existingToday.startOdometerKm == null) {
                dao.updateStartOdometer(existingToday.id, startOdometerKm)
                return@withContext existingToday.copy(startOdometerKm = startOdometerKm)
            }
            return@withContext existingToday
        }

        val displayDateFormat = SimpleDateFormat("d MMMM yyyy", Locale("pl", "PL"))
        val date = Date(now)
        val newSession = DaySessionEntity(
            dateString = todayString,
            formattedDate = displayDateFormat.format(date),
            startTime = now,
            endTime = null,
            totalDistanceMeters = 0.0,
            isActive = false,
            tripCount = 0,
            placeCount = 0,
            startOdometerKm = startOdometerKm,
            endOdometerKm = null
        )
        val id = dao.insertSession(newSession)
        newSession.copy(id = id)
    }

    suspend fun updateSessionOdometers(
        sessionId: Long,
        startKm: Double?,
        endKm: Double?
    ) = withContext(Dispatchers.IO) {
        dao.updateSessionOdometers(sessionId, startKm, endKm)
    }

    suspend fun updateStartOdometer(
        sessionId: Long,
        startKm: Double?
    ) = withContext(Dispatchers.IO) {
        dao.updateStartOdometer(sessionId, startKm)
    }

    suspend fun updateEndOdometer(
        sessionId: Long,
        endKm: Double?
    ) = withContext(Dispatchers.IO) {
        dao.updateEndOdometer(sessionId, endKm)
    }

    /**
     * START: kontynuuje dzisiejszy dzień, jeśli już jest (przerwa trafia do [DaySessionEntity.breakMillis]),
     * a w nowym dniu zakłada kolejny. Jeden dzień kalendarzowy to jeden wpis w Historii.
     */
    suspend fun startNewDaySession(startOdometerKm: Double? = null): DaySessionEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

        // Dzień niezamknięty wcześniej (np. zabrakło STOP): z innej daty kończymy, dzisiejszy trwa dalej
        dao.getActiveSession()?.let { active ->
            if (active.dateString == today) return@withContext active
            closeDaySession(active.id) // przejazdy wyliczy usługa po starcie, żeby START nie czekał
        }

        val existing = dao.getSessionByDate(today)
        if (existing != null) {
            val reopened = existing.copy(
                isActive = true,
                endTime = null,
                // Wpis założony samym dodaniem punktu nie ma jeszcze końca – dzień zaczyna się teraz
                startTime = if (existing.endTime == null) now else existing.startTime,
                breakMillis = existing.breakMillis + (existing.endTime?.let { (now - it).coerceAtLeast(0L) } ?: 0L),
                startOdometerKm = existing.startOdometerKm ?: startOdometerKm
            )
            dao.updateSession(reopened)
            return@withContext reopened
        }

        val newSession = DaySessionEntity(
            dateString = today,
            formattedDate = SimpleDateFormat("d MMMM yyyy", Locale("pl", "PL")).format(Date(now)),
            startTime = now,
            isActive = true,
            startOdometerKm = startOdometerKm
        )
        newSession.copy(id = dao.insertSession(newSession))
    }

    /** STOP: od razu zamyka dzień, a potem wylicza przejazdy i postoje (to może potrwać przez szukanie adresów). */
    suspend fun stopDaySession(sessionId: Long): DaySessionEntity? {
        closeDaySession(sessionId) ?: return null
        recalculateSession(sessionId)
        return withContext(Dispatchers.IO) { dao.getSessionById(sessionId) }
    }

    suspend fun closeDaySession(sessionId: Long): DaySessionEntity? = withContext(Dispatchers.IO) {
        val session = dao.getSessionById(sessionId) ?: return@withContext null
        if (!session.isActive) return@withContext session
        val now = System.currentTimeMillis()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        // Zapomniany dzień z wcześniejszej daty kończy się na ostatnim odczycie GPS, a nie dopiero teraz
        val lastPoint = if (session.dateString != today) dao.getLatestPointForSession(sessionId)?.timestamp else null
        val closed = session.copy(isActive = false, endTime = (lastPoint ?: now).coerceAtLeast(session.startTime))
        dao.updateSession(closed)
        closed
    }

    /** Łączy wpisy z tego samego dnia w jeden (najwcześniejszy). Zwraca liczbę usuniętych, zbędnych wpisów. */
    suspend fun mergeSameDaySessions(): Int = withContext(Dispatchers.IO) {
        db.withTransaction {
            var removed = 0
            dao.getAllSessionsSync().filter { !it.isPlannedRoute }.groupBy { it.dateString }.values
                .filter { it.size > 1 && it.none { s -> s.isActive } }
                .forEach { sameDay ->
                    val sorted = sameDay.sortedBy { it.startTime }
                    val target = sorted.first()
                    // Czas trasy po połączeniu = suma czasów wpisów
                    val start = target.startTime
                    val end = sorted.maxOf { it.endTime ?: it.startTime }
                    val driven = sorted.sumOf { if (it.endTime == null) 0L else it.durationMillis() }
                    sorted.drop(1).forEach { extra ->
                        dao.movePoints(extra.id, target.id)
                        dao.moveTrips(extra.id, target.id)
                        dao.movePlaces(extra.id, target.id)
                        db.routeDao().moveVisits(extra.id, target.id)
                        db.routeDao().deleteVisitsOfSession(extra.id)
                        editedStays.move(extra.id, target.id)
                        dao.deleteSessionById(extra.id)
                        removed++
                    }
                    dao.updateSession(
                        target.copy(
                            endTime = end,
                            breakMillis = (end - start - driven).coerceAtLeast(0L),
                            totalDistanceMeters = sorted.sumOf { it.totalDistanceMeters },
                            tripCount = sorted.sumOf { it.tripCount },
                            placeCount = sorted.sumOf { it.placeCount },
                            startOdometerKm = sorted.firstNotNullOfOrNull { it.startOdometerKm },
                            endOdometerKm = sorted.asReversed().firstNotNullOfOrNull { it.endOdometerKm }
                        )
                    )
                }
            removed
        }
    }

    suspend fun markPointOnRoute(
        sessionId: Long,
        name: String,
        category: String,
        note: String,
        latitude: Double,
        longitude: Double,
        isPausedStop: Boolean = false
    ): PlaceEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val catTag = if (isPausedStop && category.isBlank()) "Pauza / Postój" else category
        val details = when {
            note.isNotBlank() -> "[$catTag] $note"
            else -> "[$catTag]"
        }
        val place = PlaceEntity(
            sessionId = sessionId,
            latitude = latitude,
            longitude = longitude,
            arrivalTimestamp = now,
            departureTimestamp = now,
            durationMinutes = 0,
            placeName = name.ifBlank { "Punkt trasy" },
            addressDetails = details
        )
        val id = dao.insertPlace(place)
        val session = dao.getSessionById(sessionId)
        if (session != null) {
            dao.updateSession(session.copy(placeCount = session.placeCount + 1))
        }
        place.copy(id = id)
    }

    suspend fun addCustomWaypoint(
        sessionId: Long,
        name: String,
        category: String,
        note: String,
        latitude: Double,
        longitude: Double,
        timestampMillis: Long = System.currentTimeMillis()
    ): PlaceEntity = withContext(Dispatchers.IO) {
        val details = if (note.isNotBlank()) "[$category] $note" else "[$category]"
        val place = PlaceEntity(
            sessionId = sessionId,
            latitude = latitude,
            longitude = longitude,
            arrivalTimestamp = timestampMillis,
            departureTimestamp = timestampMillis,
            durationMinutes = 0,
            placeName = name,
            addressDetails = details
        )
        val id = dao.insertPlace(place)
        val session = dao.getSessionById(sessionId)
        if (session != null) {
            dao.updateSession(session.copy(placeCount = session.placeCount + 1))
        }
        place.copy(id = id)
    }

    suspend fun updateWaypointArrivalTime(
        sessionId: Long,
        oldTimestamp: Long,
        newTimestamp: Long
    ) = withContext(Dispatchers.IO) {
        dao.updatePlaceArrivalTimestamp(sessionId, oldTimestamp, newTimestamp)
    }

    suspend fun addBatchWaypoints(
        sessionId: Long,
        points: List<PhotoLocationData>
    ): List<PlaceEntity> = withContext(Dispatchers.IO) {
        // W zakończonym dniu punkty trafiają na jego koniec, a nie na dzisiejszą datę
        val day = dao.getSessionById(sessionId)
        val now = day?.endTime?.takeIf { !day.isActive } ?: System.currentTimeMillis()
        val places = points.mapIndexed { idx, p ->
            PlaceEntity(
                sessionId = sessionId,
                latitude = p.latitude,
                longitude = p.longitude,
                arrivalTimestamp = now + (idx * 60000L),
                departureTimestamp = now + (idx * 60000L),
                durationMinutes = 0,
                placeName = p.name.ifBlank { "Punkt ${idx + 1}" },
                addressDetails = p.address
            )
        }
        dao.insertPlaces(places)
        val session = dao.getSessionById(sessionId)
        if (session != null) {
            dao.updateSession(session.copy(placeCount = session.placeCount + places.size))
        }
        places
    }

    suspend fun recordLocationPoint(
        sessionId: Long,
        latitude: Double,
        longitude: Double,
        accuracy: Float,
        speed: Float,
        bearing: Float,
        altitude: Double?
    ): LocationPointEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val latest = dao.getLatestPointForSession(sessionId)

        var addedDistance = 0.0
        if (latest != null && speed * 3.6f >= 2.0f) {
            val dist = TripAndPlaceDetector.calculateDistance(
                latest.latitude, latest.longitude,
                latitude, longitude
            )
            if (dist >= 4.0 && !TripAndPlaceDetector.isUntrackedGap(latest, latitude, longitude, now)) {
                addedDistance = dist
            }
        }

        val point = LocationPointEntity(
            sessionId = sessionId,
            latitude = latitude,
            longitude = longitude,
            timestamp = now,
            accuracy = accuracy,
            speed = speed,
            bearing = bearing,
            altitude = altitude
        )
        dao.insertPoint(point)

        // Update session distance
        val session = dao.getSessionById(sessionId)
        if (session != null && addedDistance > 0) {
            dao.updateSession(
                session.copy(totalDistanceMeters = session.totalDistanceMeters + addedDistance)
            )
        }

        point
    }

    fun getPointsForSession(sessionId: Long): Flow<List<LocationPointEntity>> {
        return dao.getPointsForSession(sessionId)
    }

    suspend fun getPointsForSessionSync(sessionId: Long): List<LocationPointEntity> = withContext(Dispatchers.IO) {
        dao.getPointsForSessionSync(sessionId)
    }

    fun getTripsForSession(sessionId: Long): Flow<List<TripEntity>> {
        return dao.getTripsForSession(sessionId)
    }

    fun getPlacesForSession(sessionId: Long): Flow<List<PlaceEntity>> {
        return dao.getPlacesForSession(sessionId)
    }

    /** Wylicza przejazdy i postoje dnia ze śladu GPS; ręcznie zapisane punkty zostają. */
    suspend fun recalculateSession(sessionId: Long) = withContext(Dispatchers.IO) {
        val points = dao.getPointsForSessionSync(sessionId)
        if (points.isEmpty()) return@withContext
        val detection = TripAndPlaceDetector.analyze(sessionId, points, geocoder)
        // Analiza trwa, więc miejsca i dzień czytamy dopiero teraz – w tym czasie mogło coś dojść
        db.withTransaction {
            val session = dao.getSessionById(sessionId) ?: return@withTransaction
            val customPlaces = dao.getPlacesForSessionSync(sessionId).filter {
                it.durationMinutes == 0L || (it.addressDetails?.startsWith("[") == true)
            }
            val places = detection.places.filterNot { editedStays.covers(it) } + customPlaces
            dao.deleteTripsForSession(sessionId)
            dao.deletePlacesForSession(sessionId)
            dao.insertTrips(detection.trips)
            dao.insertPlaces(places)
            dao.updateSession(
                session.copy(
                    totalDistanceMeters = detection.trips.sumOf { it.distanceMeters },
                    tripCount = detection.trips.size,
                    placeCount = places.size
                )
            )
        }
    }

    /** Dokańcza wyliczenie dnia, gdy aplikacja została zamknięta zaraz po STOP. */
    suspend fun finishInterruptedDay() = withContext(Dispatchers.IO) {
        val last = dao.getLatestSessionSync() ?: return@withContext
        if (!last.isActive && last.endTime != null && last.tripCount == 0 && last.totalDistanceMeters > 500.0 &&
            dao.getTripsForSessionSync(last.id).isEmpty()
        ) recalculateSession(last.id)
    }

    suspend fun updatePlaceName(placeId: Long, newName: String) {
        val place = withContext(Dispatchers.IO) { dao.getPlaceById(placeId) } ?: return
        updatePlace(place.copy(placeName = newName))
    }

    /** Zapisuje poprawiony punkt dnia. Postój ze śladu GPS dostaje kategorię, żeby zmiana przetrwała ponowne liczenie dnia. */
    suspend fun updatePlace(edited: PlaceEntity) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val old = dao.getPlaceById(edited.id) ?: return@withTransaction
            if (old.isStay) editedStays.add(old)
            val departure = if (old.isStay) edited.departureTimestamp.coerceAtLeast(edited.arrivalTimestamp) else edited.arrivalTimestamp
            dao.updatePlace(
                edited.copy(
                    sessionId = old.sessionId,
                    departureTimestamp = departure,
                    durationMinutes = if (old.isStay) ((departure - edited.arrivalTimestamp) / 60_000L).coerceAtLeast(1) else 0,
                    addressDetails = if (old.isStay) PlaceEntity.details(edited.tag ?: PlaceEntity.STAY_TAG, edited.note) else edited.addressDetails
                )
            )
            if (!old.isStay && old.arrivalTimestamp != edited.arrivalTimestamp) {
                db.routeDao().shiftVisit(old.sessionId, old.arrivalTimestamp, edited.arrivalTimestamp)
            }
        }
    }

    /** Usuwa punkt z historii dnia. Trasa w bazie adresów i odhaczenie punktu na dziś się nie zmieniają. */
    suspend fun deletePlace(placeId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val place = dao.getPlaceById(placeId) ?: return@withTransaction
            if (place.isStay) editedStays.add(place)
            dao.deletePlaceById(placeId)
            dao.getSessionById(place.sessionId)?.let {
                dao.updateSession(it.copy(placeCount = dao.getPlacesForSessionSync(it.id).size))
            }
        }
    }

    suspend fun deleteSession(sessionId: Long) = withContext(Dispatchers.IO) {
        dao.deletePointsForSession(sessionId)
        dao.deleteTripsForSession(sessionId)
        dao.deletePlacesForSession(sessionId)
        db.routeDao().deleteVisitsOfSession(sessionId)
        dao.deleteSessionById(sessionId)
        editedStays.clear(sessionId)
    }

    /**
     * Seeds a realistic historical day matching the user's prompt specification
     * (e.g. 7 września 2026, 86.4 km, 5 podróży, 4 miejsca: spacer, samochód, pobyt w miejscu...).
     */
    suspend fun seedSampleDay(): Long = withContext(Dispatchers.IO) {
        val baseTime = 1788768300000L // 2026-09-07 08:05:00
        val displayDateFormat = SimpleDateFormat("d MMMM yyyy", Locale("pl", "PL"))
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val date = Date(baseTime)

        val session = DaySessionEntity(
            dateString = dateFormat.format(date),
            formattedDate = displayDateFormat.format(date),
            startTime = baseTime,
            endTime = baseTime + (12 * 3600 + 34 * 60) * 1000L,
            totalDistanceMeters = 86400.0,
            isActive = false,
            tripCount = 5,
            placeCount = 4,
            startOdometerKm = 145200.0,
            endOdometerKm = 145287.5
        )
        val sessionId = dao.insertSession(session)

        // Seed realistic route points in Warsaw / Poland
        val startLat = 52.2297
        val startLon = 21.0122

        val points = mutableListOf<LocationPointEntity>()
        var t = baseTime
        var currentLat = startLat
        var currentLon = startLon

        // 1. Initial Stay: Dom (08:00 - 08:05)
        for (i in 0..5) {
            points.add(LocationPointEntity(sessionId = sessionId, latitude = currentLat + (i * 0.00001), longitude = currentLon, timestamp = t, accuracy = 8f, speed = 0f))
            t += 60000L
        }

        // 2. Trip 1: Spacer (08:05 - 08:15) ~ 800m
        for (i in 1..10) {
            currentLat += 0.0007
            currentLon += 0.0004
            t += 60000L
            points.add(LocationPointEntity(sessionId = sessionId, latitude = currentLat, longitude = currentLon, timestamp = t, accuracy = 6f, speed = 1.4f)) // ~5 km/h
        }

        // 3. Trip 2: Samochód do pracy (08:15 - 08:40) ~ 18 km
        for (i in 1..25) {
            currentLat += 0.0045
            currentLon += 0.0030
            t += 60000L
            points.add(LocationPointEntity(sessionId = sessionId, latitude = currentLat, longitude = currentLon, timestamp = t, accuracy = 5f, speed = 12.5f)) // ~45 km/h
        }

        // 4. Stay 1: Biurowiec / Praca (08:40 - 10:30)
        val workLat = currentLat
        val workLon = currentLon
        for (i in 1..10) {
            t += (11 * 60000L)
            points.add(LocationPointEntity(sessionId = sessionId, latitude = workLat + (i % 3) * 0.00002, longitude = workLon, timestamp = t, accuracy = 9f, speed = 0f))
        }

        // 5. Trip 3: Samochód na spotkanie (10:30 - 10:45) ~ 9 km
        for (i in 1..15) {
            currentLat -= 0.0025
            currentLon += 0.0040
            t += 60000L
            points.add(LocationPointEntity(sessionId = sessionId, latitude = currentLat, longitude = currentLon, timestamp = t, accuracy = 6f, speed = 10.0f))
        }

        // 6. Stay 2: Kawiarnia / Spotkanie biznesowe (10:45 - 11:20)
        val cafeLat = currentLat
        val cafeLon = currentLon
        for (i in 1..5) {
            t += (7 * 60000L)
            points.add(LocationPointEntity(sessionId = sessionId, latitude = cafeLat, longitude = cafeLon, timestamp = t, accuracy = 8f, speed = 0f))
        }

        // 7. Trip 4: Rower / Przejazd (11:20 - 11:45) ~ 6 km
        for (i in 1..15) {
            currentLat -= 0.0015
            currentLon -= 0.0010
            t += 100000L
            points.add(LocationPointEntity(sessionId = sessionId, latitude = currentLat, longitude = currentLon, timestamp = t, accuracy = 5f, speed = 4.2f)) // ~15 km/h
        }

        // 8. Stay 3: Restauracja / Lunch (11:45 - 12:45)
        for (i in 1..6) {
            t += (10 * 60000L)
            points.add(LocationPointEntity(sessionId = sessionId, latitude = currentLat, longitude = currentLon, timestamp = t, accuracy = 8f, speed = 0f))
        }

        // 9. Trip 5: Samochód - Powrót (18:30 - 19:15) ~ 52 km
        for (i in 1..30) {
            currentLat += 0.0010
            currentLon -= 0.0020
            t += 90000L
            points.add(LocationPointEntity(sessionId = sessionId, latitude = currentLat, longitude = currentLon, timestamp = t, accuracy = 5f, speed = 19.0f)) // ~68 km/h
        }

        // 10. Final Stay: Dom (19:15 - 20:39)
        for (i in 1..6) {
            t += (14 * 60000L)
            points.add(LocationPointEntity(sessionId = sessionId, latitude = currentLat, longitude = currentLon, timestamp = t, accuracy = 8f, speed = 0f))
        }

        dao.insertPoints(points)

        // Seed explicit trips & places matching the prompt
        val trips = listOf(
            TripEntity(
                sessionId = sessionId,
                startTime = baseTime,
                endTime = baseTime + 10 * 60 * 1000L,
                distanceMeters = 820.0,
                avgSpeedKmh = 4.9,
                maxSpeedKmh = 5.8,
                transportMode = "WALK",
                startLatitude = startLat,
                startLongitude = startLon,
                endLatitude = startLat + 0.007,
                endLongitude = startLon + 0.004
            ),
            TripEntity(
                sessionId = sessionId,
                startTime = baseTime + 10 * 60 * 1000L,
                endTime = baseTime + 35 * 60 * 1000L,
                distanceMeters = 18400.0,
                avgSpeedKmh = 44.2,
                maxSpeedKmh = 72.5,
                transportMode = "CAR",
                startLatitude = startLat + 0.007,
                startLongitude = startLon + 0.004,
                endLatitude = workLat,
                endLongitude = workLon
            ),
            TripEntity(
                sessionId = sessionId,
                startTime = baseTime + 145 * 60 * 1000L,
                endTime = baseTime + 160 * 60 * 1000L,
                distanceMeters = 9100.0,
                avgSpeedKmh = 36.4,
                maxSpeedKmh = 58.0,
                transportMode = "CAR",
                startLatitude = workLat,
                startLongitude = workLon,
                endLatitude = cafeLat,
                endLongitude = cafeLon
            ),
            TripEntity(
                sessionId = sessionId,
                startTime = baseTime + 195 * 60 * 1000L,
                endTime = baseTime + 220 * 60 * 1000L,
                distanceMeters = 6100.0,
                avgSpeedKmh = 14.6,
                maxSpeedKmh = 21.0,
                transportMode = "BICYCLE",
                startLatitude = cafeLat,
                startLongitude = cafeLon,
                endLatitude = cafeLat - 0.02,
                endLongitude = cafeLon - 0.015
            ),
            TripEntity(
                sessionId = sessionId,
                startTime = baseTime + 625 * 60 * 1000L,
                endTime = baseTime + 670 * 60 * 1000L,
                distanceMeters = 51980.0,
                avgSpeedKmh = 69.3,
                maxSpeedKmh = 98.4,
                transportMode = "CAR",
                startLatitude = cafeLat - 0.02,
                startLongitude = cafeLon - 0.015,
                endLatitude = currentLat,
                endLongitude = currentLon
            )
        )

        val places = listOf(
            PlaceEntity(
                sessionId = sessionId,
                latitude = startLat,
                longitude = startLon,
                arrivalTimestamp = baseTime - 30 * 60 * 1000L,
                departureTimestamp = baseTime,
                durationMinutes = 30,
                placeName = "Miejsce zamieszkania (Start)",
                addressDetails = "ul. Marszałkowska, Warszawa"
            ),
            PlaceEntity(
                sessionId = sessionId,
                latitude = workLat,
                longitude = workLon,
                arrivalTimestamp = baseTime + 35 * 60 * 1000L,
                departureTimestamp = baseTime + 145 * 60 * 1000L,
                durationMinutes = 110,
                placeName = "Warsaw Spire / Biurowiec",
                addressDetails = "Plac Europejski 1, Warszawa"
            ),
            PlaceEntity(
                sessionId = sessionId,
                latitude = cafeLat,
                longitude = cafeLon,
                arrivalTimestamp = baseTime + 160 * 60 * 1000L,
                departureTimestamp = baseTime + 195 * 60 * 1000L,
                durationMinutes = 35,
                placeName = "Green Caffe Nero",
                addressDetails = "ul. Chłodna 25, Warszawa"
            ),
            PlaceEntity(
                sessionId = sessionId,
                latitude = currentLat,
                longitude = currentLon,
                arrivalTimestamp = baseTime + 670 * 60 * 1000L,
                departureTimestamp = baseTime + 754 * 60 * 1000L,
                durationMinutes = 84,
                placeName = "Rezydencja / Dom",
                addressDetails = "Warszawa"
            )
        )

        dao.insertTrips(trips)
        dao.insertPlaces(places)

        sessionId
    }
}
