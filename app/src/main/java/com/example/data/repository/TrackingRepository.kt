package com.example.data.repository

import android.content.Context
import com.example.data.db.AppDatabase
import com.example.data.location.ReverseGeocoder
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.DaySessionEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.navigation.CuOptOptimizer
import com.example.data.navigation.PlaceOptimizationResult
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TrackingRepository(private val context: Context) {

    private val db = AppDatabase.getInstance(context)
    val geocoder = ReverseGeocoder(context)

    fun getAllSessionsFlow(): Flow<List<DaySessionEntity>> = db.daySessionDao().getAllSessionsFlow()

    suspend fun getTodaySession(): DaySessionEntity {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val existing = db.daySessionDao().getSessionByDate(dateStr)
        if (existing != null) return existing

        val formattedDate = SimpleDateFormat("d MMMM yyyy", Locale("pl", "PL")).format(Date())
        val newSession = DaySessionEntity(
            dateString = dateStr,
            formattedDate = formattedDate,
            startTime = System.currentTimeMillis(),
            isActive = true
        )
        val id = db.daySessionDao().insertSession(newSession)
        return newSession.copy(id = id)
    }

    suspend fun createSessionFromPhotos(
        routeName: String,
        photos: List<PhotoLocationData>
    ): Long {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val formattedDate = SimpleDateFormat("d MMMM yyyy", Locale("pl", "PL")).format(Date())
        val newSession = DaySessionEntity(
            dateString = dateStr,
            formattedDate = formattedDate,
            startTime = System.currentTimeMillis(),
            isActive = true,
            placeCount = photos.size,
            routeName = routeName.ifBlank { "Trasa $formattedDate" }
        )
        val sessionId = db.daySessionDao().insertSession(newSession)

        photos.forEachIndexed { index, p ->
            val placeName = p.title.ifBlank { geocoder.getPlaceName(p.latitude, p.longitude) }
            val place = PlaceEntity(
                sessionId = sessionId,
                name = placeName,
                address = placeName,
                latitude = p.latitude,
                longitude = p.longitude,
                arrivalTime = System.currentTimeMillis(),
                photoUri = p.uriString.ifBlank { null },
                sequenceOrder = index
            )
            db.placeDao().insertPlace(place)
        }
        return sessionId
    }

    suspend fun getSessionById(id: Long): DaySessionEntity? = db.daySessionDao().getSessionById(id)

    fun getPointsForSessionFlow(sessionId: Long): Flow<List<LocationPointEntity>> =
        db.locationPointDao().getPointsForSessionFlow(sessionId)

    fun getPlacesForSessionFlow(sessionId: Long): Flow<List<PlaceEntity>> =
        db.placeDao().getPlacesForSessionFlow(sessionId)

    fun getTripsForSessionFlow(sessionId: Long): Flow<List<TripEntity>> =
        db.tripDao().getTripsForSessionFlow(sessionId)

    suspend fun recordLocationPoint(
        sessionId: Long,
        latitude: Double,
        longitude: Double,
        accuracy: Float,
        speed: Float,
        bearing: Float,
        altitude: Double?
    ): LocationPointEntity {
        val point = LocationPointEntity(
            sessionId = sessionId,
            latitude = latitude,
            longitude = longitude,
            accuracy = accuracy,
            speed = speed,
            bearing = bearing,
            altitude = altitude
        )
        val id = db.locationPointDao().insertPoint(point)
        return point.copy(id = id)
    }

    suspend fun addWaypoint(
        sessionId: Long,
        latitude: Double,
        longitude: Double,
        name: String = "",
        category: String = "Punkt",
        notes: String = "",
        isCheckpoint: Boolean = false
    ): PlaceEntity {
        val addressName = name.ifBlank { geocoder.getPlaceName(latitude, longitude) }
        val place = PlaceEntity(
            sessionId = sessionId,
            name = addressName,
            address = addressName,
            latitude = latitude,
            longitude = longitude,
            arrivalTime = System.currentTimeMillis(),
            isCheckpoint = isCheckpoint,
            category = category,
            notes = notes
        )
        val id = db.placeDao().insertPlace(place)
        val session = db.daySessionDao().getSessionById(sessionId)
        if (session != null) {
            db.daySessionDao().updateSession(session.copy(placeCount = session.placeCount + 1))
        }
        return place.copy(id = id)
    }

    suspend fun addBatchWaypoints(sessionId: Long, points: List<PhotoLocationData>) {
        val existingPlaces = db.placeDao().getPlacesForSession(sessionId)
        var maxSeq = existingPlaces.maxOfOrNull { it.sequenceOrder } ?: -1

        points.forEach { p ->
            maxSeq++
            val placeName = p.title.ifBlank { geocoder.getPlaceName(p.latitude, p.longitude) }
            val place = PlaceEntity(
                sessionId = sessionId,
                name = placeName,
                address = placeName,
                latitude = p.latitude,
                longitude = p.longitude,
                arrivalTime = System.currentTimeMillis(),
                photoUri = p.uriString.ifBlank { null },
                sequenceOrder = maxSeq
            )
            db.placeDao().insertPlace(place)
        }
        val session = db.daySessionDao().getSessionById(sessionId)
        if (session != null) {
            db.daySessionDao().updateSession(session.copy(placeCount = session.placeCount + points.size))
        }
    }

    suspend fun updateSessionOdometers(sessionId: Long, startKm: Double?, endKm: Double?) {
        val session = db.daySessionDao().getSessionById(sessionId) ?: return
        db.daySessionDao().updateSession(
            session.copy(
                startOdometerKm = startKm ?: session.startOdometerKm,
                endOdometerKm = endKm ?: session.endOdometerKm
            )
        )
    }

    suspend fun updatePlaceName(placeId: Long, newName: String) {
        db.placeDao().updatePlaceName(placeId, newName)
    }

    suspend fun optimizeSessionRoute(
        sessionId: Long,
        startLat: Double? = null,
        startLon: Double? = null
    ): PlaceOptimizationResult {
        val places = db.placeDao().getPlacesForSession(sessionId)
        if (places.size <= 2) {
            val dist = if (places.size == 2) {
                TripAndPlaceDetector.calculateDistance(
                    places[0].latitude, places[0].longitude,
                    places[1].latitude, places[1].longitude
                )
            } else 0.0
            return PlaceOptimizationResult(places, dist, dist, 0.0, 0.0)
        }

        val asPhotoData = places.map {
            PhotoLocationData(
                uriString = it.photoUri ?: "",
                latitude = it.latitude,
                longitude = it.longitude,
                title = it.name
            )
        }

        val optResult = CuOptOptimizer.optimizeWithCuOpt(asPhotoData, startLat, startLon)
        val reorderedPlaces = optResult.orderedPoints.mapIndexedNotNull { idx, p ->
            val match = places.firstOrNull { it.latitude == p.latitude && it.longitude == p.longitude }
            match?.copy(sequenceOrder = idx)
        }

        reorderedPlaces.forEach { place ->
            db.placeDao().updatePlace(place)
        }

        return PlaceOptimizationResult(
            orderedPlaces = reorderedPlaces,
            originalDistanceMeters = optResult.originalDistanceMeters,
            optimizedDistanceMeters = optResult.optimizedDistanceMeters,
            distanceSavedMeters = optResult.distanceSavedMeters,
            percentageSaved = optResult.percentageSaved
        )
    }

    suspend fun stopSession(sessionId: Long) {
        val session = db.daySessionDao().getSessionById(sessionId) ?: return
        db.daySessionDao().updateSession(
            session.copy(
                isActive = false,
                endTime = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteSession(sessionId: Long) {
        db.daySessionDao().deleteSessionById(sessionId)
    }
}
