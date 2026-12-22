package com.example.data.model

import androidx.room.ColumnInfo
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
    val endOdometerKm: Double? = null,
    /** Przerwy między STOP a ponownym START tego samego dnia (nie wliczają się do czasu trasy). */
    @ColumnInfo(defaultValue = "0") val breakMillis: Long = 0L
) {
    /** Trasa ułożona z adresów lub zdjęć, a nie przejechany dzień (ma dopisek po dacie, np. „2026-12-21_1766…”). */
    val isPlannedRoute: Boolean get() = dateString.contains('_')

    /** Czy wpis z kopii (data i start) jest już w tym dniu – także jako część połączonego dnia. */
    fun containsStart(otherDate: String, otherStart: Long): Boolean =
        dateString == otherDate && otherStart >= startTime && otherStart <= (endTime ?: Long.MAX_VALUE)

    /** Czas trasy bez przerw; dla trwającego dnia liczony do teraz. */
    fun durationMillis(now: Long = System.currentTimeMillis()): Long = ((endTime ?: now) - startTime - breakMillis).coerceAtLeast(0L)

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
) {
    /** Kategoria zapisana na początku opisu w nawiasie, np. „[Punkt trasy] Kraków” → „Punkt trasy”. */
    val tag: String? get() = addressDetails?.takeIf { it.startsWith("[") && it.contains(']') }?.substring(1)?.substringBefore(']')

    /** Opis bez kategorii. */
    val note: String get() = addressDetails.orEmpty().let { if (tag != null) it.substringAfter(']') else it }.trim()

    /** Postój wykryty ze śladu GPS (ma czas trwania), a nie pojedynczy punkt. */
    val isStay: Boolean get() = durationMinutes > 0

    companion object {
        const val STAY_TAG = "Postój"
        fun details(tag: String?, note: String): String? =
            listOfNotNull(tag?.let { "[$it]" }, note.trim().ifBlank { null }).joinToString(" ").ifBlank { null }
    }
}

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
    /** Przerwy odliczane od czasu trasy (STOP i ponowny START tego samego dnia). */
    val breakMillis: Long = 0L,
    val lastUpdateMillis: Long? = null,
    val pointsCount: Int = 0,
    val isAutoSimulating: Boolean = false
)
