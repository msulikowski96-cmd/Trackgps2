package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "day_sessions")
data class DaySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateString: String, // e.g. "2026-09-07"
    val formattedDate: String, // e.g. "7 września 2026"
    val startTime: Long,
    val endTime: Long? = null,
    val totalDistanceMeters: Double = 0.0,
    val isActive: Boolean = false,
    val tripCount: Int = 0,
    val placeCount: Int = 0,
    val startOdometerKm: Double? = null,
    val endOdometerKm: Double? = null
) {
    val odometerDistanceKm: Double?
        get() = if (startOdometerKm != null && endOdometerKm != null && endOdometerKm >= startOdometerKm) {
            endOdometerKm - startOdometerKm
        } else null
}

@Entity(
    tableName = "location_points",
    indices = [Index(value = ["sessionId"])]
)
data class LocationPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val latitude: Double,
    val longitude: Double,
    val timestamp: Long,
    val accuracy: Float,
    val speed: Float = 0f, // in m/s
    val bearing: Float = 0f, // degrees
    val altitude: Double? = null
)

@Entity(
    tableName = "trips",
    indices = [Index(value = ["sessionId"])]
)
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startTime: Long,
    val endTime: Long,
    val distanceMeters: Double,
    val avgSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val transportMode: String, // "WALK", "BICYCLE", "CAR", "STATIONARY"
    val startLatitude: Double,
    val startLongitude: Double,
    val endLatitude: Double,
    val endLongitude: Double
)

@Entity(
    tableName = "places",
    indices = [Index(value = ["sessionId"])]
)
data class PlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val latitude: Double,
    val longitude: Double,
    val arrivalTimestamp: Long,
    val departureTimestamp: Long,
    val durationMinutes: Long,
    val placeName: String,
    val addressDetails: String? = null
)

enum class TransportMode(val labelPl: String, val iconName: String) {
    WALK("Spacer", "directions_walk"),
    BICYCLE("Rower", "directions_bike"),
    CAR("Samochód", "directions_car"),
    STATIONARY("Postój", "pause_circle");

    companion object {
        fun fromString(value: String): TransportMode {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: WALK
        }
    }
}

sealed interface TimelineEvent {
    val timestamp: Long

    data class DayStart(
        override val timestamp: Long,
        val timeFormatted: String
    ) : TimelineEvent

    data class TripEvent(
        val trip: TripEntity,
        override val timestamp: Long = trip.startTime,
        val startFormatted: String,
        val endFormatted: String,
        val durationFormatted: String,
        val distanceFormatted: String,
        val avgSpeedFormatted: String,
        val maxSpeedFormatted: String,
        val mode: TransportMode
    ) : TimelineEvent

    data class PlaceEvent(
        val place: PlaceEntity,
        override val timestamp: Long = place.arrivalTimestamp,
        val arrivalFormatted: String,
        val departureFormatted: String,
        val durationFormatted: String
    ) : TimelineEvent

    data class DayEnd(
        override val timestamp: Long,
        val timeFormatted: String
    ) : TimelineEvent
}

data class LiveTrackingState(
    val isTrackingActive: Boolean = false,
    val isPaused: Boolean = false,
    val pauseStartTimeMillis: Long? = null,
    val currentSessionId: Long? = null,
    val currentLatitude: Double? = null,
    val currentLongitude: Double? = null,
    val currentAccuracy: Float? = null,
    val currentSpeedKmh: Double = 0.0,
    val currentBearing: Float = 0f,
    val currentAltitude: Double? = null,
    val currentAddress: String? = null,
    val trackingDurationMillis: Long = 0L,
    val totalDistanceMeters: Double = 0.0,
    val visitedPlacesCount: Int = 0,
    val startTimeMillis: Long? = null,
    val lastUpdateMillis: Long? = null,
    val pointsCount: Int = 0,
    val isAutoSimulating: Boolean = false
)
