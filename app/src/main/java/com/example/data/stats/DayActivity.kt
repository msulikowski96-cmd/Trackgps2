package com.example.data.stats

import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity

/** Odcinek osi dnia: przejazd (z rodzajem ruchu) albo pobyt w miejscu. */
data class TimelineSegment(val start: Long, val end: Long, val kind: Kind, val mode: String? = null) {
    enum class Kind { TRIP, PLACE }
}

/** Udział jednego rodzaju ruchu (dystans, czas, liczba przejazdów). */
data class ModeShare(val mode: String, val km: Double, val millis: Long, val trips: Int)

/** Przedział prędkości i czas w nim spędzony. */
data class SpeedBand(val label: String, val fromKmh: Int, val toKmh: Int?, val millis: Long)

/** Podsumowanie ruchu jednego dnia. */
data class DayActivity(
    val dayStart: Long,
    val dayEnd: Long,
    val segments: List<TimelineSegment>,
    val firstMove: Long?,
    val lastMove: Long?,
    val longestTrip: TripEntity?,
    val longestStop: PlaceEntity?,
    val modes: List<ModeShare>,
    /** Pieszo + rower: aktywność fizyczna. */
    val activeKm: Double,
    val activeMillis: Long,
    val movingKm: Double,
    val movingMillis: Long,
    val speedBands: List<SpeedBand>,
) {
    /**
     * Średnia prędkość z dystansu i czasu (nie średnia średnich): samochodem, gdy dzień miał
     * takie przejazdy, w przeciwnym razie wszystkich.
     */
    val avgMovingKmh: Double
        get() {
            val car = modes.firstOrNull { it.mode == "CAR" }
            val km = car?.km ?: movingKm
            val ms = car?.millis ?: movingMillis
            return if (ms < 60_000) 0.0 else km / (ms / 3_600_000.0)
        }
}

object DayActivityCalculator {

    /** Progi przedziałów prędkości w km/h (od – do). */
    private val BANDS = listOf(
        Triple("Do 30", 3, 30),
        Triple("30–60", 30, 60),
        Triple("60–90", 60, 90),
        Triple("Ponad 90", 90, null),
    )

    /** Przerwa między punktami dłuższa niż to nie liczy się do czasu w przedziale prędkości. */
    private const val MAX_GAP_MS = 60_000L

    /** Prędkości powyżej tej wartości traktujemy jako błąd GPS. */
    const val MAX_PLAUSIBLE_KMH = 250.0

    fun compute(
        trips: List<TripEntity>,
        places: List<PlaceEntity>,
        points: List<LocationPointEntity> = emptyList(),
        sessionStart: Long? = null,
        sessionEnd: Long? = null,
    ): DayActivity {
        val moving = trips.filter { it.transportMode != "STATIONARY" && it.endTime > it.startTime }
            .sortedBy { it.startTime }
        val stays = places.filter { it.durationMinutes > 0 && it.departureTimestamp > it.arrivalTimestamp }
            .sortedBy { it.arrivalTimestamp }

        val segments = (
            moving.map { TimelineSegment(it.startTime, it.endTime, TimelineSegment.Kind.TRIP, it.transportMode) } +
                stays.map { TimelineSegment(it.arrivalTimestamp, it.departureTimestamp, TimelineSegment.Kind.PLACE) }
            ).sortedBy { it.start }

        val starts = listOfNotNull(sessionStart, segments.minOfOrNull { it.start }, points.minOfOrNull { it.timestamp })
        val ends = listOfNotNull(sessionEnd, segments.maxOfOrNull { it.end }, points.maxOfOrNull { it.timestamp })
        val dayStart = starts.minOrNull() ?: 0L
        val dayEnd = (ends.maxOrNull() ?: dayStart).coerceAtLeast(dayStart)

        val modes = moving.groupBy { it.transportMode }
            .map { (mode, list) ->
                ModeShare(
                    mode = mode,
                    km = list.sumOf { it.distanceMeters } / 1000.0,
                    millis = list.sumOf { it.endTime - it.startTime },
                    trips = list.size,
                )
            }
            .sortedByDescending { it.km }

        val active = moving.filter { it.transportMode == "WALK" || it.transportMode == "BICYCLE" }

        return DayActivity(
            dayStart = dayStart,
            dayEnd = dayEnd,
            segments = segments,
            firstMove = moving.firstOrNull()?.startTime,
            lastMove = moving.maxOfOrNull { it.endTime },
            longestTrip = moving.maxByOrNull { it.distanceMeters },
            longestStop = stays.maxByOrNull { it.durationMinutes },
            modes = modes,
            activeKm = active.sumOf { it.distanceMeters } / 1000.0,
            activeMillis = active.sumOf { it.endTime - it.startTime },
            movingKm = moving.sumOf { it.distanceMeters } / 1000.0,
            movingMillis = moving.sumOf { it.endTime - it.startTime },
            speedBands = speedBands(points),
        )
    }

    /**
     * Czas w przedziałach prędkości z kolejnych punktów GPS. Odcinek między dwoma punktami
     * liczy się do przedziału prędkości pierwszego z nich. Postój (poniżej 3 km/h) pomijamy.
     */
    fun speedBands(points: List<LocationPointEntity>): List<SpeedBand> {
        val totals = LongArray(BANDS.size)
        val sorted = points.sortedBy { it.timestamp }
        for (i in 0 until sorted.size - 1) {
            val dt = sorted[i + 1].timestamp - sorted[i].timestamp
            if (dt <= 0 || dt > MAX_GAP_MS) continue
            val kmh = sorted[i].speed * 3.6
            if (kmh > MAX_PLAUSIBLE_KMH) continue
            val idx = BANDS.indexOfFirst { (_, from, to) -> kmh >= from && (to == null || kmh < to) }
            if (idx >= 0) totals[idx] += dt
        }
        if (totals.sum() < 60_000) return emptyList()
        return BANDS.mapIndexed { i, (label, from, to) -> SpeedBand(label, from, to, totals[i]) }
    }
}
