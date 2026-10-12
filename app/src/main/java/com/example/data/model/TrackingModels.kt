package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "day_sessions")
data class DaySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateString: String, // e.g. "2026-10-06"
    val formattedDate: String, // e.g. "6 października 2026"
    val startTime: Long,
    val endTime: Long? = null,
    val totalDistanceMeters: Double = 0.0,
    val isActive: Boolean = false,
    val tripCount: Int = 0,
    val placeCount: Int = 0,
    val startOdometerKm: Double? = null,
    val endOdometerKm: Double? = null,
    val routeName: String = "Moja Trasa GPS"
) {
    val odometerDistanceKm: Double?
        get() = if (startOdometerKm != null && endOdometerKm != null && endOdometerKm >= startOdometerKm) {
            endOdometerKm - startOdometerKm
        } else null
}

@Entity(
    tableName = "location_points",
    foreignKeys = [
        ForeignKey(
            entity = DaySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class LocationPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val speed: Float,
    val bearing: Float,
    val altitude: Double? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "places",
    foreignKeys = [
        ForeignKey(
            entity = DaySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class PlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val arrivalTime: Long,
    val departureTime: Long? = null,
    val isCheckpoint: Boolean = false,
    val category: String = "Inne",
    val notes: String = "",
    val photoUri: String? = null,
    val sequenceOrder: Int = 0,
    val isCompleted: Boolean = false
) {
    val placeName: String get() = name
    val addressDetails: String? get() = address.ifBlank { null }
    val arrivalTimestamp: Long get() = arrivalTime
    val departureTimestamp: Long get() = departureTime ?: arrivalTime
    val durationMinutes: Long get() = ((departureTime ?: System.currentTimeMillis()) - arrivalTime).coerceAtLeast(0) / (60 * 1000L)
}

@Entity(
    tableName = "trips",
    foreignKeys = [
        ForeignKey(
            entity = DaySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startPlaceName: String,
    val endPlaceName: String,
    val startTime: Long,
    val endTime: Long,
    val distanceMeters: Double,
    val durationSeconds: Long,
    val averageSpeedKmh: Double,
    val maxSpeedKmh: Double
)

data class LiveTrackingState(
    val isTrackingActive: Boolean = false,
    val isPaused: Boolean = false,
    val activeSessionId: Long? = null,
    val currentLatitude: Double? = null,
    val currentLongitude: Double? = null,
    val currentAccuracy: Float = 0f,
    val currentSpeedKmh: Double = 0.0,
    val currentBearing: Float = 0f,
    val currentAltitude: Double? = null,
    val totalDistanceMeters: Double = 0.0,
    val currentAddress: String? = null,
    val pointsCount: Int = 0,
    val lastUpdateMillis: Long = System.currentTimeMillis()
)

data class ParsedAddress(
    val name: String,
    val address: String,
    val latitude: Double? = null,
    val longitude: Double? = null
)
