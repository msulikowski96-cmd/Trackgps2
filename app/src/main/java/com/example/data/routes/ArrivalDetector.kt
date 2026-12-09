package com.example.data.routes

import kotlin.math.cos
import kotlin.math.hypot

/**
 * Sprawdza, czy kierowca podjechał pod punkt trasy (w promieniu np. 20 m).
 *
 * Przy jeździe odczyty GPS przychodzą co kilka sekund (przy 50 km/h to ok. 55 m), więc
 * liczymy odległość punktu od całego odcinka między poprzednim a bieżącym odczytem –
 * inaczej punkt leżący między dwoma odczytami zostałby pominięty.
 */
object ArrivalDetector {

    data class Target(val id: Long, val latitude: Double, val longitude: Double)

    data class Hit(val id: Long, val distanceMeters: Double)

    /** Dłuższy odcinek to przerwa w sygnale GPS – wtedy sprawdzamy tylko bieżący odczyt. */
    const val MAX_SEGMENT_METERS = 400.0

    /** Gdy trzeba się zatrzymać: najwyższa prędkość, przy której punkt się zalicza. */
    const val STOPPED_MAX_KMH = 10.0

    private const val METERS_PER_DEG_LAT = 111_320.0

    fun detect(
        prevLatitude: Double?,
        prevLongitude: Double?,
        latitude: Double,
        longitude: Double,
        targets: Collection<Target>,
        radiusMeters: Double,
        requireStop: Boolean = false,
        speedKmh: Double = 0.0
    ): List<Hit> {
        if (targets.isEmpty()) return emptyList()
        if (requireStop && speedKmh > STOPPED_MAX_KMH) return emptyList()

        // Lokalny układ w metrach wokół bieżącej pozycji (na odległościach kilkuset metrów wystarczy)
        val mPerDegLon = METERS_PER_DEG_LAT * cos(Math.toRadians(latitude))
        fun toXY(lat: Double, lon: Double) = Pair((lon - longitude) * mPerDegLon, (lat - latitude) * METERS_PER_DEG_LAT)

        val segmentStart = if (!requireStop && prevLatitude != null && prevLongitude != null) {
            toXY(prevLatitude, prevLongitude).takeIf { (x, y) -> hypot(x, y) <= MAX_SEGMENT_METERS }
        } else null

        return targets.mapNotNull { t ->
            val (px, py) = toXY(t.latitude, t.longitude)
            val d = if (segmentStart != null) {
                distanceToSegment(px, py, segmentStart.first, segmentStart.second, 0.0, 0.0)
            } else {
                hypot(px, py)
            }
            if (d <= radiusMeters) Hit(t.id, d) else null
        }.sortedBy { it.distanceMeters }
    }

    /** Odległość punktu (px, py) od odcinka A–B w płaskim układzie. */
    internal fun distanceToSegment(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 == 0.0) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }
}
