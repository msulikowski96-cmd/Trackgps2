package com.example.data.location

import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class DetectionResult(
    val trips: List<TripEntity>,
    val places: List<PlaceEntity>
)

object TripAndPlaceDetector {

    private const val PLACE_MAX_RADIUS_METERS = 70.0
    private const val PLACE_MIN_DURATION_MILLIS = 15 * 60 * 1000L // 15 minut (wymóg wykrywania postojów)
    private const val TRIP_MIN_DISTANCE_METERS = 50.0
    private const val TRIP_MIN_DURATION_MILLIS = 30 * 1000L // 30 seconds

    private const val GAP_MIN_MILLIS = 15 * 60 * 1000L
    private const val GAP_MIN_METERS = 300.0

    /**
     * Przerwa bez śledzenia: kolejny odczyt po co najmniej 15 min i w innym miejscu (np. STOP, przejazd bez
     * aplikacji i ponowny START). Takiego skoku nie wolno liczyć jako przejechanej trasy.
     */
    fun isUntrackedGap(from: LocationPointEntity, latitude: Double, longitude: Double, timestamp: Long): Boolean =
        timestamp - from.timestamp >= GAP_MIN_MILLIS &&
            calculateDistance(from.latitude, from.longitude, latitude, longitude) >= GAP_MIN_METERS

    /** Dzieli dzień na odcinki między przerwami bez śledzenia i każdy analizuje osobno. */
    suspend fun analyze(
        sessionId: Long,
        points: List<LocationPointEntity>,
        geocoder: ReverseGeocoder
    ): DetectionResult {
        val segments = mutableListOf<MutableList<LocationPointEntity>>()
        points.sortedBy { it.timestamp }.forEach { p ->
            val last = segments.lastOrNull()?.lastOrNull()
            if (last == null || isUntrackedGap(last, p.latitude, p.longitude, p.timestamp)) segments += mutableListOf(p)
            else segments.last() += p
        }
        val results = segments.map { analyzeSegment(sessionId, it, geocoder) }
        return DetectionResult(results.flatMap { it.trips }, results.flatMap { it.places })
    }

    /**
     * Analyzes raw GPS location points for a session and segments them into
     * stationary places and movement trips using movement & time heuristics.
     */
    private suspend fun analyzeSegment(
        sessionId: Long,
        points: List<LocationPointEntity>,
        geocoder: ReverseGeocoder
    ): DetectionResult {
        if (points.size < 2) {
            return DetectionResult(emptyList(), emptyList())
        }

        val sorted = points.sortedBy { it.timestamp }
        val places = mutableListOf<PlaceEntity>()
        val trips = mutableListOf<TripEntity>()

        var clusterStartIdx = 0
        var currentIdx = 1

        val tripPointsAccumulator = mutableListOf<LocationPointEntity>()

        while (currentIdx < sorted.size) {
            val startPt = sorted[clusterStartIdx]
            val curPt = sorted[currentIdx]

            val distFromClusterStart = calculateDistance(
                startPt.latitude, startPt.longitude,
                curPt.latitude, curPt.longitude
            )

            if (distFromClusterStart <= PLACE_MAX_RADIUS_METERS) {
                // Moving inside potential place cluster
                currentIdx++
            } else {
                // Point moved outside the cluster radius
                val clusterDuration = sorted[currentIdx - 1].timestamp - startPt.timestamp
                if (clusterDuration >= PLACE_MIN_DURATION_MILLIS) {
                    // We found a stationary place!
                    // If we accumulated trip points before this place, close and build that trip
                    if (tripPointsAccumulator.size >= 2) {
                        buildTrip(sessionId, tripPointsAccumulator)?.let { trips.add(it) }
                        tripPointsAccumulator.clear()
                    }

                    // Build Place
                    val clusterPoints = sorted.subList(clusterStartIdx, currentIdx)
                    val avgLat = clusterPoints.map { it.latitude }.average()
                    val avgLon = clusterPoints.map { it.longitude }.average()
                    val arrival = clusterPoints.first().timestamp
                    val departure = clusterPoints.last().timestamp
                    val durationMin = ((departure - arrival) / (60 * 1000L)).coerceAtLeast(1)

                    val placeName = geocoder.getPlaceName(avgLat, avgLon)

                    places.add(
                        PlaceEntity(
                            sessionId = sessionId,
                            latitude = avgLat,
                            longitude = avgLon,
                            arrivalTimestamp = arrival,
                            departureTimestamp = departure,
                            durationMinutes = durationMin,
                            placeName = placeName
                        )
                    )

                    clusterStartIdx = currentIdx
                    currentIdx++
                } else {
                    // Not a place, so it was part of a trip/movement
                    for (i in clusterStartIdx until currentIdx) {
                        tripPointsAccumulator.add(sorted[i])
                    }
                    clusterStartIdx = currentIdx
                    currentIdx++
                }
            }
        }

        // Check if the remaining trail at the end is a stationary place or a trip
        val remainingDuration = sorted.last().timestamp - sorted[clusterStartIdx].timestamp
        if (remainingDuration >= PLACE_MIN_DURATION_MILLIS && clusterStartIdx < sorted.size) {
            if (tripPointsAccumulator.size >= 2) {
                buildTrip(sessionId, tripPointsAccumulator)?.let { trips.add(it) }
                tripPointsAccumulator.clear()
            }
            val clusterPoints = sorted.subList(clusterStartIdx, sorted.size)
            val avgLat = clusterPoints.map { it.latitude }.average()
            val avgLon = clusterPoints.map { it.longitude }.average()
            val arrival = clusterPoints.first().timestamp
            val departure = clusterPoints.last().timestamp
            val durationMin = ((departure - arrival) / (60 * 1000L)).coerceAtLeast(1)

            val placeName = geocoder.getPlaceName(avgLat, avgLon)

            places.add(
                PlaceEntity(
                    sessionId = sessionId,
                    latitude = avgLat,
                    longitude = avgLon,
                    arrivalTimestamp = arrival,
                    departureTimestamp = departure,
                    durationMinutes = durationMin,
                    placeName = placeName
                )
            )
        } else {
            for (i in clusterStartIdx until sorted.size) {
                tripPointsAccumulator.add(sorted[i])
            }
            if (tripPointsAccumulator.size >= 2) {
                buildTrip(sessionId, tripPointsAccumulator)?.let { trips.add(it) }
            }
        }

        return DetectionResult(trips = trips, places = places)
    }

    private fun buildTrip(
        sessionId: Long,
        points: List<LocationPointEntity>
    ): TripEntity? {
        if (points.size < 2) return null

        var totalDistMeters = 0.0
        var maxSpeedKmh = 0.0

        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]
            val segmentDist = calculateDistance(p1.latitude, p1.longitude, p2.latitude, p2.longitude)
            totalDistMeters += segmentDist

            val dtSeconds = ((p2.timestamp - p1.timestamp) / 1000.0).coerceAtLeast(0.1)
            val segmentSpeedKmh = (segmentDist / dtSeconds) * 3.6
            if (segmentSpeedKmh > maxSpeedKmh && segmentSpeedKmh < 220.0) { // filter GPS jump artifacts
                maxSpeedKmh = segmentSpeedKmh
            }

            // Also check raw sensor speed if reported
            val sensorSpeedKmh = p2.speed * 3.6
            if (sensorSpeedKmh > maxSpeedKmh && sensorSpeedKmh < 220.0) {
                maxSpeedKmh = sensorSpeedKmh
            }
        }

        val startTime = points.first().timestamp
        val endTime = points.last().timestamp
        val durationSeconds = ((endTime - startTime) / 1000.0).coerceAtLeast(1.0)

        val netDisplacement = calculateDistance(
            points.first().latitude, points.first().longitude,
            points.last().latitude, points.last().longitude
        )

        // Jeśli przemieszczenie punktu startowego i końcowego jest znikome (< 35m) i nie było realnej prędkości jazdy (> 7 km/h),
        // to był to szum/pływanie GPS na postoju, a nie podróż!
        if (netDisplacement < 35.0 && maxSpeedKmh < 7.0) {
            return null
        }

        if (totalDistMeters < TRIP_MIN_DISTANCE_METERS && durationSeconds < (TRIP_MIN_DURATION_MILLIS / 1000.0)) {
            return null
        }

        val avgSpeedKmh = (totalDistMeters / durationSeconds) * 3.6
        if (avgSpeedKmh < 1.0 && maxSpeedKmh < 5.0) {
            return null
        }

        // Classification heuristics
        val mode = when {
            maxSpeedKmh > 35.0 || avgSpeedKmh > 23.0 -> TransportMode.CAR
            avgSpeedKmh in 7.0..23.0 && maxSpeedKmh <= 35.0 -> TransportMode.BICYCLE
            avgSpeedKmh in 0.8..7.0 -> TransportMode.WALK
            else -> if (maxSpeedKmh > 10.0) TransportMode.BICYCLE else TransportMode.WALK
        }

        return TripEntity(
            sessionId = sessionId,
            startTime = startTime,
            endTime = endTime,
            distanceMeters = totalDistMeters,
            avgSpeedKmh = avgSpeedKmh,
            maxSpeedKmh = maxSpeedKmh,
            transportMode = mode.name,
            startLatitude = points.first().latitude,
            startLongitude = points.first().longitude,
            endLatitude = points.last().latitude,
            endLongitude = points.last().longitude
        )
    }

    fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0 // Earth radius in meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}
