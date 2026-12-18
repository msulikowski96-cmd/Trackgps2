package com.example.data.cloud

import android.content.Context
import com.example.BuildConfig
import com.example.R
import com.example.data.db.AppDatabase
import com.example.data.model.DaySessionEntity
import com.example.data.model.FuelRefillEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.RoadHazardEntity
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.ServiceEntryEntity
import com.example.data.model.StopVisitEntity
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import com.example.data.model.VehicleEntity
import com.example.data.parking.ParkedCar
import com.example.data.parking.ParkingStore
import com.example.data.routes.RoutePlanStore
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Zoptymalizowane repozytorium synchronizacji i migracji danych użytkownika między lokalną bazą Room
 * a chmurą Cloud Firestore (/users/{uid}/...).
 *
 * Optymalizacje:
 * 1. Zapisy wsadowe (WriteBatch): operacje zapisu są grupowane w transze do 400 dokumentów
 *    i wysyłane jednym wywołaniem batch.commit(), co radykalnie zmniejsza liczbę zapytań sieciowych.
 * 2. Ograniczanie i sortowanie zapytań (limit & orderBy): zapytania pobierające zoptymalizowano
 *    o sortowanie po stronie serwera i bezpieczne limity dokumentów, co zapobiega nadmiarowemu transferowi.
 * 3. Paginacja: dodano metodę fetchCloudSessionsPage() umożliwiającą stronicowanie dużej historii tras.
 */
class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val appContext: Context,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        appContext = context.applicationContext
    )

    private val localDb = AppDatabase.getDatabase(appContext.applicationContext)
    private val trackingDao = localDb.trackingDao()
    private val routeDao = localDb.routeDao()
    private val garageDao = localDb.garageAndHazardDao()

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Użytkownik musi być zalogowany kontem Google.")
    }

    /**
     * Obserwuje profil użytkownika w czasie rzeczywistym.
     * Pobiera wyłącznie 1 dokument podsumowujący (/users/{uid}), unikając odczytów całej bazy.
     */
    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeLocalSummary(): Flow<LocalDataSummary> {
        return combine(
            routeDao.observeGroups(),
            routeDao.observeAllStops(),
            trackingDao.getAllSessions(),
            garageDao.getAllVehicles()
        ) { groups, stops, sessions, vehicles ->
            LocalDataSummary(
                routeGroups = groups.size,
                routeStops = stops.size,
                daySessions = sessions.size,
                vehicles = vehicles.size
            )
        }
    }

    private data class QueuedWrite(
        val ref: DocumentReference,
        val isUpdate: Boolean,
        val fields: Map<String, Any>
    )

    /**
     * Wysyła lokalne dane do chmury Firestore za pomocą atomowych zapisów wsadowych (WriteBatch).
     * Zamiast N pojedynczych żądań sieciowych, operacje są grupowane w pakiety po maks. 400
     * dokumentów na commit, co znacząco obniża czas i narzut sieciowy.
     */
    suspend fun uploadLocalToCloud(): Result<CloudSyncStats> = withContext(Dispatchers.IO) {
        var activePath = "users"
        try {
            val user = auth.currentUser
                ?: throw IllegalStateException("Najpierw zaloguj się kontem Google.")
            val uid = user.uid
            val userDoc = db.collection("users").document(uid)
            activePath = userDoc.path

            val groups = routeDao.getGroups()
            val stops = routeDao.observeAllStops().first()
            val sessions = trackingDao.getAllSessions().first()
            val vehicles = garageDao.getAllVehicles().first()
            val userHazards = garageDao.getAllHazardsSync().filter { it.isUserReported }

            val groupKeyByLocalId = groups.associate { g ->
                g.id to buildGroupKey(g)
            }

            // Pobierz istniejące klucze dokumentów, by zachować niezmienne pola createdAt i userId przy aktualizacji
            val existingGroups = fetchExistingIds(userDoc.collection("route_groups").path) {
                userDoc.collection("route_groups").get().await().documents.map { it.id }.toSet()
            }
            val existingStops = fetchExistingIds(userDoc.collection("route_stops").path) {
                userDoc.collection("route_stops").get().await().documents.map { it.id }.toSet()
            }
            val existingSessions = fetchExistingIds(userDoc.collection("day_sessions").path) {
                userDoc.collection("day_sessions").get().await().documents.map { it.id }.toSet()
            }
            val existingVehicles = fetchExistingIds(userDoc.collection("vehicles").path) {
                userDoc.collection("vehicles").get().await().documents.map { it.id }.toSet()
            }
            val existingRefills = fetchExistingIds(userDoc.collection("fuel_refills").path) {
                userDoc.collection("fuel_refills").get().await().documents.map { it.id }.toSet()
            }
            val existingServices = fetchExistingIds(userDoc.collection("service_entries").path) {
                userDoc.collection("service_entries").get().await().documents.map { it.id }.toSet()
            }
            val existingPrefs = fetchExistingIds(userDoc.collection("preferences").path) {
                userDoc.collection("preferences").get().await().documents.map { it.id }.toSet()
            }

            val writeQueue = ArrayList<QueuedWrite>()

            // 1. Grupy tras
            for (g in groups) {
                val key = groupKeyByLocalId[g.id] ?: buildGroupKey(g)
                val ref = userDoc.collection("route_groups").document(key)
                val safeName = g.name.trim().ifBlank { "Trasa" }.take(150)
                val fields = mapOf<String, Any>(
                    "localId" to g.id.coerceAtLeast(0L),
                    "name" to safeName,
                    "groupCreatedAt" to g.createdAt.coerceAtLeast(0L)
                )
                writeQueue.add(QueuedWrite(ref, existingGroups.contains(key), fields))
            }

            // 2. Punkty tras
            var syncedStopsCount = 0
            for (s in stops) {
                val groupKey = groupKeyByLocalId[s.groupId] ?: continue
                val key = buildStopKey(groupKey, s)
                val ref = userDoc.collection("route_stops").document(key)
                val rawFields = mutableMapOf<String, Any?>(
                    "localId" to s.id.coerceAtLeast(0L),
                    "groupKey" to groupKey,
                    "groupLocalId" to s.groupId.coerceAtLeast(0L),
                    "name" to s.name.trim().ifBlank { "Punkt" }.take(200),
                    "address" to s.address.trim().take(400),
                    "latitude" to s.latitude?.takeIf { it in -90.0..90.0 },
                    "longitude" to s.longitude?.takeIf { it in -180.0..180.0 },
                    "orderIndex" to s.orderIndex.coerceIn(0, 50000).toLong(),
                    "note" to s.note?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                    "geocodeFailedFlag" to s.geocodeFailed
                )
                val fields = filterNonNull(rawFields)
                writeQueue.add(QueuedWrite(ref, existingStops.contains(key), fields))
                syncedStopsCount++
            }

            // 3. Sesje dni (podsumowanie, odcinki, postoje, punkty)
            for (sess in sessions) {
                val key = buildSessionKey(sess)
                val ref = userDoc.collection("day_sessions").document(key)

                val trips = trackingDao.getTripsForSessionSync(sess.id).take(250).map { t ->
                    mapOf<String, Any>(
                        "startTime" to t.startTime.coerceAtLeast(0L),
                        "endTime" to t.endTime.coerceAtLeast(0L),
                        "distanceMeters" to t.distanceMeters.coerceAtLeast(0.0),
                        "avgSpeedKmh" to t.avgSpeedKmh.coerceAtLeast(0.0),
                        "maxSpeedKmh" to t.maxSpeedKmh.coerceAtLeast(0.0),
                        "transportMode" to t.transportMode.ifBlank { TransportMode.CAR.name }.take(30),
                        "startLatitude" to t.startLatitude,
                        "startLongitude" to t.startLongitude,
                        "endLatitude" to t.endLatitude,
                        "endLongitude" to t.endLongitude
                    )
                }

                val places = trackingDao.getPlacesForSessionSync(sess.id).take(250).map { p ->
                    filterNonNull(
                        mapOf(
                            "latitude" to p.latitude,
                            "longitude" to p.longitude,
                            "arrivalTimestamp" to p.arrivalTimestamp.coerceAtLeast(0L),
                            "departureTimestamp" to p.departureTimestamp.coerceAtLeast(0L),
                            "durationMinutes" to p.durationMinutes.coerceAtLeast(0L),
                            "placeName" to p.placeName.trim().ifBlank { "Punkt" }.take(200),
                            "addressDetails" to p.addressDetails?.trim()?.takeIf { it.isNotEmpty() }?.take(300)
                        )
                    )
                }

                val visits = routeDao.observeVisitsForSession(sess.id).first().take(300).map { v ->
                    val matchingStop = stops.firstOrNull { it.id == v.stopId }
                    filterNonNull(
                        mapOf(
                            "groupKey" to groupKeyByLocalId[v.groupId],
                            "stopName" to matchingStop?.name?.take(200),
                            "stopAddress" to matchingStop?.address?.take(400),
                            "timestamp" to v.timestamp.coerceAtLeast(0L),
                            "latitude" to v.latitude,
                            "longitude" to v.longitude,
                            "distanceMeters" to v.distanceMeters.coerceAtLeast(0.0),
                            "automatic" to v.automatic,
                            "missed" to v.missed
                        )
                    )
                }

                val rawPoints = trackingDao.getPointsForSessionSync(sess.id)
                val sampledPoints = downsamplePoints(rawPoints, 500).map { pt ->
                    filterNonNull(
                        mapOf(
                            "latitude" to pt.latitude,
                            "longitude" to pt.longitude,
                            "timestamp" to pt.timestamp.coerceAtLeast(0L),
                            "accuracy" to pt.accuracy.toDouble(),
                            "speed" to pt.speed.toDouble(),
                            "bearing" to pt.bearing.toDouble(),
                            "altitude" to pt.altitude
                        )
                    )
                }

                val fields = filterNonNull(
                    mapOf(
                        "localId" to sess.id.coerceAtLeast(0L),
                        "dateString" to sess.dateString.ifBlank { "1970-01-01" }.take(30),
                        "formattedDate" to sess.formattedDate.ifBlank { sess.dateString }.take(80),
                        "startTime" to sess.startTime.coerceAtLeast(0L),
                        "endTime" to sess.endTime?.coerceAtLeast(0L),
                        "totalDistanceMeters" to sess.totalDistanceMeters.coerceAtLeast(0.0),
                        "activeFlag" to sess.isActive,
                        "tripCount" to sess.tripCount.coerceIn(0, 10000).toLong(),
                        "placeCount" to sess.placeCount.coerceIn(0, 10000).toLong(),
                        "startOdometerKm" to sess.startOdometerKm?.takeIf { it >= 0.0 },
                        "endOdometerKm" to sess.endOdometerKm?.takeIf { it >= 0.0 },
                        "trips" to trips,
                        "places" to places,
                        "stopVisits" to visits,
                        "points" to sampledPoints
                    )
                )
                writeQueue.add(QueuedWrite(ref, existingSessions.contains(key), fields))
            }

            // 4. Pojazdy, tankowania i serwis
            var syncedRefillsCount = 0
            var syncedServicesCount = 0
            for (v in vehicles) {
                val vehicleKey = buildVehicleKey(v)
                val vehRef = userDoc.collection("vehicles").document(vehicleKey)
                val vehFields = filterNonNull(
                    mapOf(
                        "localId" to v.id.coerceAtLeast(0L),
                        "name" to v.name.trim().ifBlank { "Pojazd" }.take(120),
                        "licensePlate" to v.licensePlate.trim().take(30),
                        "odometerKm" to v.odometerKm.coerceAtLeast(0.0),
                        "fuelType" to v.fuelType.ifBlank { "PETROL" }.take(30),
                        "inspectionExpiryMillis" to v.inspectionExpiryMillis?.coerceAtLeast(0L),
                        "insuranceExpiryMillis" to v.insuranceExpiryMillis?.coerceAtLeast(0L),
                        "nextOilChangeKm" to v.nextOilChangeKm?.takeIf { it >= 0.0 },
                        "defaultFlag" to v.isDefault
                    )
                )
                writeQueue.add(QueuedWrite(vehRef, existingVehicles.contains(vehicleKey), vehFields))

                val refills = garageDao.getRefillsForVehicleOrderedByKm(v.id)
                for (r in refills) {
                    val refKey = buildRefillKey(vehicleKey, r)
                    val refDoc = userDoc.collection("fuel_refills").document(refKey)
                    val fields = mapOf<String, Any>(
                        "vehicleKey" to vehicleKey,
                        "dateMillis" to r.dateMillis.coerceAtLeast(0L),
                        "liters" to r.liters.coerceAtLeast(0.0),
                        "pricePerLiter" to r.pricePerLiter.coerceAtLeast(0.0),
                        "totalCost" to r.totalCost.coerceAtLeast(0.0),
                        "odometerKm" to r.odometerKm.coerceAtLeast(0.0),
                        "fullTankFlag" to r.isFullTank
                    )
                    writeQueue.add(QueuedWrite(refDoc, existingRefills.contains(refKey), fields))
                    syncedRefillsCount++
                }

                val services = garageDao.getServiceEntriesForVehicleSync(v.id)
                for (s in services) {
                    val srvKey = buildServiceKey(vehicleKey, s)
                    val srvDoc = userDoc.collection("service_entries").document(srvKey)
                    val fields = filterNonNull(
                        mapOf(
                            "vehicleKey" to vehicleKey,
                            "dateMillis" to s.dateMillis.coerceAtLeast(0L),
                            "title" to s.title.trim().ifBlank { "Serwis" }.take(160),
                            "cost" to s.cost.coerceAtLeast(0.0),
                            "odometerKm" to s.odometerKm?.takeIf { it >= 0.0 },
                            "category" to s.category.ifBlank { "SERVICE" }.take(40),
                            "notes" to s.notes?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
                        )
                    )
                    writeQueue.add(QueuedWrite(srvDoc, existingServices.contains(srvKey), fields))
                    syncedServicesCount++
                }
            }

            // 5. Preferencje użytkownika
            ParkingStore.load(appContext)?.let { car ->
                val prefRef = userDoc.collection("preferences").document("parked_car")
                val dataMap = filterNonNull(
                    mapOf(
                        "latitude" to car.latitude,
                        "longitude" to car.longitude,
                        "savedAt" to car.savedAt,
                        "address" to car.address?.take(300),
                        "automatic" to car.automatic
                    )
                )
                writeQueue.add(
                    QueuedWrite(
                        prefRef,
                        existingPrefs.contains("parked_car"),
                        mapOf("prefType" to "parked_car", "data" to dataMap)
                    )
                )
            }

            val plan = RoutePlanStore.current(appContext)
            run {
                val prefRef = userDoc.collection("preferences").document("route_plan")
                val activeGroupKey = plan.activeGroupId?.let { groupKeyByLocalId[it] }
                val dataMap = filterNonNull(
                    mapOf(
                        "radiusMeters" to plan.radiusMeters,
                        "requireStop" to plan.requireStop,
                        "activeGroupKey" to activeGroupKey
                    )
                )
                writeQueue.add(
                    QueuedWrite(
                        prefRef,
                        existingPrefs.contains("route_plan"),
                        mapOf("prefType" to "route_plan", "data" to dataMap)
                    )
                )
            }

            if (userHazards.isNotEmpty()) {
                val prefRef = userDoc.collection("preferences").document("user_hazards")
                val items = userHazards.take(100).map { h ->
                    filterNonNull(
                        mapOf(
                            "type" to h.type.take(40),
                            "latitude" to h.latitude,
                            "longitude" to h.longitude,
                            "speedLimit" to h.speedLimit?.toLong(),
                            "description" to h.description.take(200),
                            "timestampMillis" to h.timestampMillis.coerceAtLeast(0L)
                        )
                    )
                }
                writeQueue.add(
                    QueuedWrite(
                        prefRef,
                        existingPrefs.contains("user_hazards"),
                        mapOf("prefType" to "user_hazards", "data" to mapOf("items" to items))
                    )
                )
            }

            // 6. Dokument główny /users/{uid}
            val profileExists = userDoc.get().await().exists()
            val profileFields = filterNonNull(
                mapOf(
                    "displayName" to user.displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
                    "email" to user.email?.trim()?.takeIf { it.isNotEmpty() }?.take(200),
                    "routeCount" to groups.size.coerceIn(0, 10000).toLong(),
                    "dayCount" to sessions.size.coerceIn(0, 10000).toLong(),
                    "vehicleCount" to vehicles.size.coerceIn(0, 1000).toLong(),
                    "lastSyncAtMillis" to System.currentTimeMillis().coerceAtLeast(0L),
                    "appVersion" to BuildConfig.VERSION_NAME.ifBlank { "1.00" }.take(32)
                )
            )
            writeQueue.add(QueuedWrite(userDoc, profileExists, profileFields))

            // Wykonaj wszystkie zapisy w transzach WriteBatch (maksymalnie 400 operacji na transzę)
            executeBatchedWrites(writeQueue, uid)

            Result.success(
                CloudSyncStats(
                    routeGroups = groups.size,
                    routeStops = syncedStopsCount,
                    daySessions = sessions.size,
                    vehicles = vehicles.size,
                    fuelRefills = syncedRefillsCount,
                    serviceEntries = syncedServicesCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (activePath.count { it == '/' } % 2 == 0) OperationType.LIST else OperationType.WRITE
            handleFirestoreError(e, op, activePath)
            Result.failure(e)
        }
    }

    /**
     * Grupuje operacje zapisu w transze WriteBatch (do 400 dokumentów na commit)
     * redukując liczbę wywołań sieciowych i gwarantując atomowość każdej transzy.
     */
    private suspend fun executeBatchedWrites(queue: List<QueuedWrite>, uid: String) {
        val batchLimit = 400
        for (chunk in queue.chunked(batchLimit)) {
            val batch = db.batch()
            for (item in chunk) {
                if (item.isUpdate) {
                    val updatePayload = HashMap<String, Any>(item.fields.size + 1).apply {
                        putAll(item.fields)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    batch.update(item.ref, updatePayload)
                } else {
                    val createPayload = HashMap<String, Any>(item.fields.size + 3).apply {
                        putAll(item.fields)
                        put("userId", uid)
                        put("createdAt", FieldValue.serverTimestamp())
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    batch.set(item.ref, createPayload)
                }
            }
            batch.commit().await()
        }
    }

    /**
     * Pobiera stronę sesji tras z chmury z użyciem sortowania po stronie serwera i limitu.
     * Zapobiega pobieraniu całej historii na raz.
     */
    suspend fun fetchCloudSessionsPage(
        pageSize: Long = 30,
        startAfterStartTime: Long? = null
    ): List<CloudDaySession> = withContext(Dispatchers.IO) {
        val uid = requireUserId()
        var query = db.collection("users").document(uid).collection("day_sessions")
            .orderBy("startTime", Query.Direction.DESCENDING)
            .limit(pageSize)

        if (startAfterStartTime != null) {
            query = query.startAfter(startAfterStartTime)
        }

        query.get().await().toObjects(
            CloudDaySession::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )
    }

    /**
     * Odtwarza dane z chmury na telefon zoptymalizowanymi, ograniczonymi i posortowanymi zapytaniami.
     */
    suspend fun restoreCloudToLocal(): Result<CloudSyncStats> = withContext(Dispatchers.IO) {
        var activePath = "users"
        try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)

            // 1. Grupy tras (posortowane po groupCreatedAt)
            activePath = userDoc.collection("route_groups").path
            val cloudGroups = userDoc.collection("route_groups")
                .orderBy("groupCreatedAt", Query.Direction.ASCENDING)
                .limit(200)
                .get().await()
                .toObjects(CloudRouteGroup::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val localGroups = routeDao.getGroups().toMutableList()
            val cloudKeyToLocalGroupId = mutableMapOf<String, Long>()
            var groupsImported = 0

            for (cg in cloudGroups) {
                if (cg.name.isBlank()) continue
                val existing = localGroups.firstOrNull { it.name.equals(cg.name, ignoreCase = true) }
                val localId = if (existing != null) {
                    existing.id
                } else {
                    val inserted = routeDao.insertGroup(
                        RouteGroupEntity(
                            name = cg.name,
                            createdAt = cg.groupCreatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                        )
                    )
                    localGroups.add(RouteGroupEntity(id = inserted, name = cg.name, createdAt = cg.groupCreatedAt))
                    groupsImported++
                    inserted
                }
                if (cg.id.isNotBlank()) {
                    cloudKeyToLocalGroupId[cg.id] = localId
                }
            }

            // 2. Punkty tras (posortowane po orderIndex, z indeksem)
            activePath = userDoc.collection("route_stops").path
            val cloudStops = userDoc.collection("route_stops")
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .limit(1000)
                .get().await()
                .toObjects(CloudRouteStop::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val existingLocalStops = routeDao.observeAllStops().first().toMutableList()
            val stopsToInsert = mutableListOf<RouteStopEntity>()
            for (cs in cloudStops) {
                val targetGroupId = cloudKeyToLocalGroupId[cs.groupKey] ?: continue
                if (cs.name.isBlank()) continue
                val duplicate = existingLocalStops.any {
                    it.groupId == targetGroupId &&
                        it.name.equals(cs.name, ignoreCase = true) &&
                        it.address == cs.address
                }
                if (duplicate) continue

                val entity = RouteStopEntity(
                    groupId = targetGroupId,
                    name = cs.name,
                    address = cs.address,
                    latitude = cs.latitude,
                    longitude = cs.longitude,
                    orderIndex = cs.orderIndex.toInt(),
                    note = cs.note,
                    geocodeFailed = cs.geocodeFailedFlag
                )
                stopsToInsert.add(entity)
                existingLocalStops.add(entity)
            }
            if (stopsToInsert.isNotEmpty()) {
                routeDao.insertStops(stopsToInsert)
            }
            val refreshedStops = routeDao.observeAllStops().first()

            // 3. Sesje dni (posortowane po startTime malejąco, z limitem ostatnich 100 dni)
            activePath = userDoc.collection("day_sessions").path
            val cloudSessions = userDoc.collection("day_sessions")
                .orderBy("startTime", Query.Direction.DESCENDING)
                .limit(100)
                .get().await()
                .toObjects(CloudDaySession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .reversed() // kolejność chronologiczna do wstawienia lokalnie

            val existingLocalSessions = trackingDao.getAllSessions().first()
            var sessionsImported = 0

            for (cs in cloudSessions) {
                if (cs.dateString.isBlank() || cs.startTime <= 0L) continue
                val exists = existingLocalSessions.any {
                    it.dateString == cs.dateString && it.startTime == cs.startTime
                }
                if (exists) continue

                val newSessionId = trackingDao.insertSession(
                    DaySessionEntity(
                        dateString = cs.dateString,
                        formattedDate = cs.formattedDate.ifBlank { cs.dateString },
                        startTime = cs.startTime,
                        endTime = cs.endTime,
                        totalDistanceMeters = cs.totalDistanceMeters,
                        isActive = false,
                        tripCount = cs.tripCount.toInt(),
                        placeCount = cs.placeCount.toInt(),
                        startOdometerKm = cs.startOdometerKm,
                        endOdometerKm = cs.endOdometerKm
                    )
                )
                sessionsImported++

                val trips = cs.trips.mapNotNull { m ->
                    val startT = (m["startTime"] as? Number)?.toLong() ?: return@mapNotNull null
                    val endT = (m["endTime"] as? Number)?.toLong() ?: startT
                    TripEntity(
                        sessionId = newSessionId,
                        startTime = startT,
                        endTime = endT,
                        distanceMeters = (m["distanceMeters"] as? Number)?.toDouble() ?: 0.0,
                        avgSpeedKmh = (m["avgSpeedKmh"] as? Number)?.toDouble() ?: 0.0,
                        maxSpeedKmh = (m["maxSpeedKmh"] as? Number)?.toDouble() ?: 0.0,
                        transportMode = (m["transportMode"] as? String) ?: TransportMode.CAR.name,
                        startLatitude = (m["startLatitude"] as? Number)?.toDouble() ?: 0.0,
                        startLongitude = (m["startLongitude"] as? Number)?.toDouble() ?: 0.0,
                        endLatitude = (m["endLatitude"] as? Number)?.toDouble() ?: 0.0,
                        endLongitude = (m["endLongitude"] as? Number)?.toDouble() ?: 0.0
                    )
                }
                if (trips.isNotEmpty()) trackingDao.insertTrips(trips)

                val places = cs.places.mapNotNull { m ->
                    val arr = (m["arrivalTimestamp"] as? Number)?.toLong() ?: return@mapNotNull null
                    val dep = (m["departureTimestamp"] as? Number)?.toLong() ?: arr
                    PlaceEntity(
                        sessionId = newSessionId,
                        latitude = (m["latitude"] as? Number)?.toDouble() ?: 0.0,
                        longitude = (m["longitude"] as? Number)?.toDouble() ?: 0.0,
                        arrivalTimestamp = arr,
                        departureTimestamp = dep,
                        durationMinutes = (m["durationMinutes"] as? Number)?.toLong() ?: 0L,
                        placeName = (m["placeName"] as? String) ?: "Punkt",
                        addressDetails = m["addressDetails"] as? String
                    )
                }
                if (places.isNotEmpty()) trackingDao.insertPlaces(places)

                val points = cs.points.mapNotNull { m ->
                    val ts = (m["timestamp"] as? Number)?.toLong() ?: return@mapNotNull null
                    LocationPointEntity(
                        sessionId = newSessionId,
                        latitude = (m["latitude"] as? Number)?.toDouble() ?: 0.0,
                        longitude = (m["longitude"] as? Number)?.toDouble() ?: 0.0,
                        timestamp = ts,
                        accuracy = ((m["accuracy"] as? Number)?.toFloat()) ?: 10f,
                        speed = ((m["speed"] as? Number)?.toFloat()) ?: 0f,
                        bearing = ((m["bearing"] as? Number)?.toFloat()) ?: 0f,
                        altitude = (m["altitude"] as? Number)?.toDouble()
                    )
                }
                if (points.isNotEmpty()) trackingDao.insertPoints(points)

                for (vm in cs.stopVisits) {
                    val gKey = vm["groupKey"] as? String ?: continue
                    val targetGroupId = cloudKeyToLocalGroupId[gKey] ?: continue
                    val sName = vm["stopName"] as? String ?: continue
                    val sAddress = vm["stopAddress"] as? String ?: ""
                    val matchedStop = refreshedStops.firstOrNull {
                        it.groupId == targetGroupId && it.name == sName && it.address == sAddress
                    } ?: continue
                    routeDao.insertVisit(
                        StopVisitEntity(
                            stopId = matchedStop.id,
                            groupId = matchedStop.groupId,
                            sessionId = newSessionId,
                            timestamp = (vm["timestamp"] as? Number)?.toLong() ?: cs.startTime,
                            latitude = (vm["latitude"] as? Number)?.toDouble() ?: 0.0,
                            longitude = (vm["longitude"] as? Number)?.toDouble() ?: 0.0,
                            distanceMeters = (vm["distanceMeters"] as? Number)?.toDouble() ?: 0.0,
                            automatic = (vm["automatic"] as? Boolean) ?: true,
                            missed = (vm["missed"] as? Boolean) ?: false
                        )
                    )
                }
            }

            // 4. Pojazdy, tankowania i serwis
            activePath = userDoc.collection("vehicles").path
            val cloudVehicles = userDoc.collection("vehicles").get().await()
                .toObjects(CloudVehicle::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val existingLocalVehicles = garageDao.getAllVehicles().first().toMutableList()
            val cloudVehicleKeyToLocalId = mutableMapOf<String, Long>()
            var vehiclesImported = 0

            for (cv in cloudVehicles) {
                if (cv.name.isBlank()) continue
                val existing = existingLocalVehicles.firstOrNull {
                    it.name.equals(cv.name, ignoreCase = true) &&
                        it.licensePlate.equals(cv.licensePlate, ignoreCase = true)
                }
                val localId = if (existing != null) {
                    existing.id
                } else {
                    val makeDefault = existingLocalVehicles.isEmpty() && cv.defaultFlag
                    val inserted = garageDao.insertVehicle(
                        VehicleEntity(
                            name = cv.name,
                            licensePlate = cv.licensePlate,
                            odometerKm = cv.odometerKm,
                            fuelType = cv.fuelType.ifBlank { "PETROL" },
                            inspectionExpiryMillis = cv.inspectionExpiryMillis,
                            insuranceExpiryMillis = cv.insuranceExpiryMillis,
                            nextOilChangeKm = cv.nextOilChangeKm,
                            isDefault = makeDefault
                        )
                    )
                    existingLocalVehicles.add(
                        VehicleEntity(id = inserted, name = cv.name, licensePlate = cv.licensePlate, odometerKm = cv.odometerKm)
                    )
                    vehiclesImported++
                    inserted
                }
                if (cv.id.isNotBlank()) {
                    cloudVehicleKeyToLocalId[cv.id] = localId
                }
            }

            // Tankowania (posortowane po dacie z indeksem, limit 500)
            activePath = userDoc.collection("fuel_refills").path
            val cloudRefills = userDoc.collection("fuel_refills")
                .orderBy("dateMillis", Query.Direction.DESCENDING)
                .limit(500)
                .get().await()
                .toObjects(CloudFuelRefill::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            var refillsImported = 0
            for (cr in cloudRefills) {
                val localVehId = cloudVehicleKeyToLocalId[cr.vehicleKey] ?: continue
                val existingRefills = garageDao.getRefillsForVehicleOrderedByKm(localVehId)
                if (existingRefills.none { it.dateMillis == cr.dateMillis && it.odometerKm == cr.odometerKm }) {
                    garageDao.insertRefill(
                        FuelRefillEntity(
                            vehicleId = localVehId,
                            dateMillis = cr.dateMillis,
                            liters = cr.liters,
                            pricePerLiter = cr.pricePerLiter,
                            totalCost = cr.totalCost,
                            odometerKm = cr.odometerKm,
                            isFullTank = cr.fullTankFlag
                        )
                    )
                    refillsImported++
                }
            }

            // Wpisy serwisowe (posortowane po dacie, limit 500)
            activePath = userDoc.collection("service_entries").path
            val cloudServices = userDoc.collection("service_entries")
                .orderBy("dateMillis", Query.Direction.DESCENDING)
                .limit(500)
                .get().await()
                .toObjects(CloudServiceEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            var servicesImported = 0
            for (cs in cloudServices) {
                val localVehId = cloudVehicleKeyToLocalId[cs.vehicleKey] ?: continue
                val existingServices = garageDao.getServiceEntriesForVehicleSync(localVehId)
                if (existingServices.none { it.dateMillis == cs.dateMillis && it.title == cs.title }) {
                    garageDao.insertServiceEntry(
                        ServiceEntryEntity(
                            vehicleId = localVehId,
                            dateMillis = cs.dateMillis,
                            title = cs.title,
                            cost = cs.cost,
                            odometerKm = cs.odometerKm,
                            category = cs.category.ifBlank { "SERVICE" },
                            notes = cs.notes
                        )
                    )
                    servicesImported++
                }
            }

            // 5. Preferencje użytkownika
            activePath = userDoc.collection("preferences").path
            val cloudPrefs = userDoc.collection("preferences").limit(50).get().await()
                .toObjects(CloudUserPreference::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            for (pref in cloudPrefs) {
                when (pref.prefType) {
                    "parked_car" -> {
                        if (ParkingStore.load(appContext) == null) {
                            val lat = (pref.data["latitude"] as? Number)?.toDouble()
                            val lon = (pref.data["longitude"] as? Number)?.toDouble()
                            if (lat != null && lon != null) {
                                ParkingStore.save(
                                    appContext,
                                    ParkedCar(
                                        latitude = lat,
                                        longitude = lon,
                                        savedAt = (pref.data["savedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                                        address = pref.data["address"] as? String,
                                        automatic = (pref.data["automatic"] as? Boolean) ?: false
                                    )
                                )
                            }
                        }
                    }
                    "route_plan" -> {
                        val radius = (pref.data["radiusMeters"] as? Number)?.toInt()
                        if (radius != null) RoutePlanStore.setRadius(appContext, radius)
                        val reqStop = pref.data["requireStop"] as? Boolean
                        if (reqStop != null) RoutePlanStore.setRequireStop(appContext, reqStop)
                        val grpKey = pref.data["activeGroupKey"] as? String
                        val localGrpId = grpKey?.let { cloudKeyToLocalGroupId[it] }
                        if (localGrpId != null && RoutePlanStore.current(appContext).activeGroupId == null) {
                            RoutePlanStore.setActiveGroup(appContext, localGrpId)
                        }
                    }
                    "user_hazards" -> {
                        @Suppress("UNCHECKED_CAST")
                        val items = pref.data["items"] as? List<Map<String, Any?>> ?: emptyList()
                        val existingHazards = garageDao.getAllHazardsSync()
                        for (h in items) {
                            val lat = (h["latitude"] as? Number)?.toDouble() ?: continue
                            val lon = (h["longitude"] as? Number)?.toDouble() ?: continue
                            val ts = (h["timestampMillis"] as? Number)?.toLong() ?: 0L
                            if (existingHazards.none { it.latitude == lat && it.longitude == lon && it.timestampMillis == ts }) {
                                garageDao.insertHazard(
                                    RoadHazardEntity(
                                        type = (h["type"] as? String) ?: "SPEED_CAMERA",
                                        latitude = lat,
                                        longitude = lon,
                                        speedLimit = (h["speedLimit"] as? Number)?.toInt(),
                                        description = (h["description"] as? String) ?: "Zgłoszenie z chmury",
                                        timestampMillis = ts,
                                        isUserReported = true
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Result.success(
                CloudSyncStats(
                    routeGroups = groupsImported,
                    routeStops = stopsToInsert.size,
                    daySessions = sessionsImported,
                    vehicles = vehiclesImported,
                    fuelRefills = refillsImported,
                    serviceEntries = servicesImported
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, activePath)
            Result.failure(e)
        }
    }

    private suspend inline fun fetchExistingIds(
        path: String,
        crossinline fetcher: suspend () -> Set<String>
    ): Set<String> {
        return try {
            fetcher()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            throw e
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun filterNonNull(input: Map<String, Any?>): Map<String, Any> {
        return input.filterValues { it != null } as Map<String, Any>
    }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return cleaned.ifBlank { "item" }
    }

    private fun stableHexHash(value: String): String {
        return value.hashCode().toUInt().toString(16)
    }

    private fun buildGroupKey(g: RouteGroupEntity): String {
        val slug = sanitizeId(g.name.lowercase()).take(48)
        return "grp_${g.createdAt.coerceAtLeast(0L)}_${slug}_${stableHexHash(g.name.lowercase())}".take(120)
    }

    private fun buildStopKey(groupKey: String, s: RouteStopEntity): String {
        val hash = stableHexHash("${s.name.lowercase()}|${s.address.lowercase()}")
        return "stp_${groupKey.take(50)}_${s.orderIndex.coerceAtLeast(0)}_$hash".take(120)
    }

    private fun buildSessionKey(s: DaySessionEntity): String {
        val safeDate = sanitizeId(s.dateString.ifBlank { "day" }).take(24)
        return "day_${safeDate}_${s.startTime.coerceAtLeast(0L)}".take(120)
    }

    private fun buildVehicleKey(v: VehicleEntity): String {
        val slug = sanitizeId(v.name.lowercase()).take(36)
        val hash = stableHexHash("${v.name.lowercase()}|${v.licensePlate.lowercase()}")
        return "veh_${slug}_$hash".take(120)
    }

    private fun buildRefillKey(vehicleKey: String, r: FuelRefillEntity): String {
        val odoInt = (r.odometerKm * 10.0).toLong().coerceAtLeast(0L)
        return "ref_${vehicleKey.take(48)}_${r.dateMillis.coerceAtLeast(0L)}_$odoInt".take(120)
    }

    private fun buildServiceKey(vehicleKey: String, s: ServiceEntryEntity): String {
        val hash = stableHexHash(s.title.lowercase())
        return "srv_${vehicleKey.take(48)}_${s.dateMillis.coerceAtLeast(0L)}_$hash".take(120)
    }

    private fun downsamplePoints(
        points: List<LocationPointEntity>,
        maxCount: Int
    ): List<LocationPointEntity> {
        if (points.size <= maxCount) return points
        if (maxCount <= 1) return points.take(1)
        val result = ArrayList<LocationPointEntity>(maxCount)
        val step = (points.size - 1).toDouble() / (maxCount - 1).toDouble()
        for (i in 0 until maxCount - 1) {
            val idx = (i * step).toInt().coerceIn(0, points.lastIndex)
            result.add(points[idx])
        }
        result.add(points.last())
        return result
    }
}
