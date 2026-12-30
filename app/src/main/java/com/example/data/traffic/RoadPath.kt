package com.example.data.traffic

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin

/** Odcinek z ograniczeniem prędkości; numery punktów jak w [RoadPath.points]. */
data class SpeedLimitSection(val from: Int, val to: Int, val kmh: Int)

/** Miejsce na trasie najbliższe danej pozycji. */
data class RoadMatch(val segment: Int, val offMeters: Double, val alongMeters: Double)

/** Przebieg trasy prawdziwymi drogami: od pozycji auta przez wszystkie pozostałe punkty. */
class RoadPath(
    val points: List<Pair<Double, Double>>,
    /** Numer punktu, w którym kończy się dojazd do najbliższego przystanku. */
    val nextStopIndex: Int,
    val limits: List<SpeedLimitSection> = emptyList()
) {
    /** Odległość od początku trasy do każdego punktu, w metrach. */
    val along = DoubleArray(points.size)
    /** Położenie na mapie świata (0..1) policzone raz, bo mapa rysuje się wiele razy na sekundę. */
    val mapX = DoubleArray(points.size) { (points[it].second + 180.0) / 360.0 }
    val mapY = DoubleArray(points.size) {
        val s = sin(points[it].first * PI / 180.0)
        0.5 - ln((1 + s) / (1 - s)) / (4 * PI)
    }

    init {
        for (i in 1 until points.size) {
            val (lat, lon) = points[i]
            val (pLat, pLon) = points[i - 1]
            along[i] = along[i - 1] + hypot((lat - pLat) * METERS, (lon - pLon) * METERS * cos(lat * PI / 180.0))
        }
    }

    /** Najpierw szuka na dojeździe do najbliższego punktu: dalej trasa może wracać tą samą ulicą. */
    fun match(lat: Double, lon: Double): RoadMatch? =
        nearest(lat, lon, 0, nextStopIndex)?.takeIf { it.offMeters <= ON_ROAD_METERS } ?: nearest(lat, lon, 0, points.lastIndex)

    /** Szuka tylko w pobliżu [aroundMeters], bo trasa może biec tą samą ulicą dwa razy. */
    fun matchNear(lat: Double, lon: Double, aroundMeters: Double, back: Double = 60.0, ahead: Double = 600.0): RoadMatch? {
        val first = (segmentAt(aroundMeters - back)).coerceAtLeast(0)
        val last = (segmentAt(aroundMeters + ahead) + 1).coerceAtMost(points.lastIndex)
        return nearest(lat, lon, first, last)
    }

    /** Odcinek, na którym leży miejsce oddalone o [meters] od początku trasy. */
    private fun segmentAt(meters: Double): Int {
        val found = along.binarySearch(meters)
        return (if (found >= 0) found else -found - 2).coerceIn(0, points.size - 2)
    }

    /** Ograniczenie prędkości w tym miejscu albo null, gdy auto nie jedzie trasą lub TomTom go nie zna. */
    fun limitAt(match: RoadMatch?): Int? {
        if (match == null || match.offMeters > ON_ROAD_METERS) return null
        return limits.firstOrNull { match.segment >= it.from && match.segment < it.to }?.kmh
    }

    fun speedLimitAt(lat: Double?, lon: Double?): Int? = if (lat == null || lon == null) null else limitAt(match(lat, lon))

    private fun nearest(lat: Double, lon: Double, first: Int, last: Int): RoadMatch? {
        val kx = METERS * cos(lat * PI / 180.0)
        var best: RoadMatch? = null
        var bestOff = Double.MAX_VALUE
        for (i in first until last) {
            val ax = (points[i].second - lon) * kx
            val ay = (points[i].first - lat) * METERS
            val dx = (points[i + 1].second - lon) * kx - ax
            val dy = (points[i + 1].first - lat) * METERS - ay
            val length2 = dx * dx + dy * dy
            val t = if (length2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / length2).coerceIn(0.0, 1.0)
            val off = hypot(ax + t * dx, ay + t * dy)
            if (off < bestOff) {
                bestOff = off
                best = RoadMatch(i, off, along[i] + t * (along[i + 1] - along[i]))
            }
        }
        return best
    }

    companion object {
        /** Dokładność GPS w mieście plus szerokość drogi. */
        const val ON_ROAD_METERS = 35.0
        private const val METERS = 111_195.0

        /** Zapas na niedokładność licznika, taki sam jak przy fotoradarach. */
        fun isTooFast(speedKmh: Double, limit: Int?): Boolean = limit != null && speedKmh > limit + 3.0
    }
}
