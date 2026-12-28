package com.example.data.navigation

import com.example.data.routes.RouteClustering
import com.example.data.traffic.TrafficTravelTimes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Punkty w kolejności jazdy. */
data class OptimizedRoute<T>(
    val ordered: List<T>,
    /** Czas jazdy całą trasą po drogach, bez postojów; null = nie było czasów z mapy dróg (np. brak internetu) i liczono w linii prostej. */
    val drivingSeconds: Double?,
    /** Ile z tego zabierają korki; null = kolejność liczona bez ruchu na żywo. */
    val trafficDelaySeconds: Int? = null
) {
    /** Dopisek do komunikatu: skąd wzięła się kolejność. */
    val basis: String
        get() {
            val time = duration(drivingSeconds ?: return "Mapa dróg nie odpowiada – policzono w linii prostej.")
            if (trafficDelaySeconds == null) return "Według czasu przejazdu po drogach: ok. $time jazdy bez korków."
            return "Z uwzględnieniem ruchu w tej chwili: ok. $time jazdy" +
                (if (trafficDelaySeconds >= 60) ", w tym ${duration(trafficDelaySeconds.toDouble())} przez ruch." else ".")
        }

    private fun duration(seconds: Double): String {
        val minutes = (seconds / 60).roundToInt().coerceAtLeast(1)
        return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
    }
}

/**
 * Układa kolejność punktów: według czasu przejazdu po drogach ([RoadTravelTimes]), a bez internetu według
 * odległości w linii prostej. Najbliższy sąsiad plus poprawki, patrz [RouteClustering].
 * Z kluczem TomTom kolejność jest jeszcze sprawdzana i poprawiana według korków ([withTraffic]).
 */
object RouteOptimizer {

    private const val EARTH_RADIUS_METERS = 6371000.0

    /** Ile razy najwyżej pytamy o korki przy jednym układaniu i jak długo użytkownik może na to czekać. */
    private const val TRAFFIC_ROUNDS = 6
    private const val TRAFFIC_BUDGET_MS = 10_000L
    /** Dla mniejszego zysku nie warto sprawdzać kolejnej kolejności. */
    private const val WORTH_SECONDS = 30.0
    /** Zgrubna prędkość w linii prostej, gdy serwer map drogowych nie odpowiada (ok. 30 km/h). */
    private const val STRAIGHT_METERS_PER_SECOND = 8.0

    /**
     * Oblicza odległość w metrach między dwoma punktami GPS (wzór Haversine).
     */
    fun calculateDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Oblicza azymut (kąt w stopniach 0-360) z punktu 1 do punktu 2.
     */
    fun calculateBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val lat1Rad = Math.toRadians(lat1)
        val lat2Rad = Math.toRadians(lat2)
        val dLonRad = Math.toRadians(lon2 - lon1)

        val y = sin(dLonRad) * cos(lat2Rad)
        val x = cos(lat1Rad) * sin(lat2Rad) - sin(lat1Rad) * cos(lat2Rad) * cos(dLonRad)
        val bearing = Math.toDegrees(atan2(y, x))
        return ((bearing + 360) % 360).toFloat()
    }

    /**
     * Najszybsza kolejność od [start] (zwykle GPS kierowcy) do [end]. Bez obu zaczyna od pierwszego punktu,
     * bez samego końca kończy się tam, gdzie wyjdzie najkrócej. [trafficKey] to klucz TomTom użytkownika;
     * bez niego kolejność nie uwzględnia korków.
     */
    suspend fun <T> optimize(
        items: List<T>,
        start: Pair<Double, Double>?,
        end: Pair<Double, Double>?,
        trafficKey: String = "",
        position: (T) -> Pair<Double, Double>
    ): OptimizedRoute<T> = withContext(Dispatchers.Default) {
        if (items.isEmpty()) return@withContext OptimizedRoute(items, null)
        if (start == null && end == null) {
            val rest = optimizeBetween(items.drop(1), position(items.first()), null, trafficKey, position)
            return@withContext rest.copy(ordered = items.take(1) + rest.ordered)
        }
        optimizeBetween(items, start, end, trafficKey, position)
    }

    private suspend fun <T> optimizeBetween(
        items: List<T>,
        start: Pair<Double, Double>?,
        end: Pair<Double, Double>?,
        trafficKey: String,
        position: (T) -> Pair<Double, Double>
    ): OptimizedRoute<T> {
        val points = items.map(position)
        val straight = RouteClustering.orderWithEndpoints(points, start?.first, start?.second, end?.first, end?.second)
        val all = points + listOfNotNull(start, end)
        val times = RoadTravelTimes.between(all)
        val startIndex = if (start != null) points.size else null
        val endIndex = if (end != null) points.size + listOfNotNull(start).size else null
        val free = times?.let { RouteClustering.orderByTimes(it, straight, startIndex, endIndex) }
        if (trafficKey.isNotBlank()) {
            withTraffic(trafficKey, all, times ?: straightTimes(all), free?.first ?: straight, startIndex, endIndex)?.let { (order, legs) ->
                return OptimizedRoute(order.map { items[it] }, legs.total.toDouble(), legs.delaySeconds)
            }
        }
        return OptimizedRoute((free?.first ?: straight).map { items[it] }, free?.second)
    }

    /**
     * Poprawia kolejność [first] według korków. Tabela czasów między wszystkimi punktami z ruchem na żywo zużywałaby
     * darmowy limit po kilkudziesięciu trasach, dlatego pytamy tylko o czasy na ułożonej trasie, poprawiamy nimi
     * [times], układamy od nowa i sprawdzamy ponownie. Wygrywa najszybsza ze sprawdzonych kolejności.
     */
    private suspend fun withTraffic(
        key: String,
        points: List<Pair<Double, Double>>,
        times: Array<DoubleArray>,
        first: List<Int>,
        start: Int?,
        end: Int?
    ): Pair<List<Int>, TrafficTravelTimes.LegTimes>? {
        val began = System.nanoTime()
        val measured = HashMap<Pair<Int, Int>, Double>()
        val checked = HashSet<List<Int>>()
        var best: Pair<List<Int>, TrafficTravelTimes.LegTimes>? = null
        var order = first
        for (round in 0 until TRAFFIC_ROUNDS) {
            if (!checked.add(order) || (System.nanoTime() - began) / 1_000_000 > TRAFFIC_BUDGET_MS) break
            val path = listOfNotNull(start) + order + listOfNotNull(end)
            val legs = TrafficTravelTimes.legs(key, path.map { points[it] }) ?: break
            path.zipWithNext().forEachIndexed { i, leg -> measured[leg] = legs.seconds[i].toDouble() }
            if (best == null || legs.total < best.second.total) best = order to legs

            // Oba źródła liczą czas trochę inaczej, więc nieznane odcinki przeliczamy typowym stosunkiem znanych
            val ratios = measured.mapNotNull { (leg, s) -> times[leg.first][leg.second].takeIf { it >= 20 }?.let { s / it } }.sorted()
            val scale = if (ratios.isEmpty()) 1.0 else ratios[ratios.size / 2]
            val estimate = Array(times.size) { a -> DoubleArray(times.size) { b -> measured[a to b] ?: (times[a][b] * scale) } }
            val (next, seconds) = RouteClustering.orderByTimes(estimate, best.first, start, end)
            if (seconds > best.second.total - WORTH_SECONDS) break
            order = next
        }
        return best
    }

    private fun straightTimes(points: List<Pair<Double, Double>>) = Array(points.size) { a ->
        DoubleArray(points.size) { b ->
            calculateDistanceMeters(points[a].first, points[a].second, points[b].first, points[b].second) / STRAIGHT_METERS_PER_SECOND
        }
    }
}
