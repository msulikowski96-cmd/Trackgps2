package com.example.data.routes

import kotlin.math.cos

/**
 * Podział punktów na kilka tras według położenia (k-średnich), np. 60 adresów na 3 trasy.
 * Wynik jest powtarzalny: te same punkty dają te same trasy.
 */
object RouteClustering {

    /**
     * Zwraca numer trasy (0 until k) dla każdego punktu. Trasy są ponumerowane z zachodu na wschód,
     * żeby „Trasa 1” była zawsze po tej samej stronie.
     */
    fun split(points: List<Pair<Double, Double>>, k: Int): IntArray {
        val n = points.size
        if (n == 0) return IntArray(0)
        val groups = k.coerceIn(1, n)
        if (groups == 1) return IntArray(n)

        // Płaski układ w km (wystarczy na obszar miasta/województwa)
        val lat0 = points.map { it.first }.average()
        val kx = 111.32 * cos(Math.toRadians(lat0))
        val xs = DoubleArray(n) { points[it].second * kx }
        val ys = DoubleArray(n) { points[it].first * 111.32 }

        fun dist2(i: Int, cx: Double, cy: Double): Double {
            val dx = xs[i] - cx
            val dy = ys[i] - cy
            return dx * dx + dy * dy
        }

        // Start: punkt najdalszy od środka, potem kolejno najdalsze od już wybranych
        val meanX = xs.average()
        val meanY = ys.average()
        val cx = DoubleArray(groups)
        val cy = DoubleArray(groups)
        var first = (0 until n).maxBy { dist2(it, meanX, meanY) }
        cx[0] = xs[first]; cy[0] = ys[first]
        for (c in 1 until groups) {
            first = (0 until n).maxBy { i -> (0 until c).minOf { dist2(i, cx[it], cy[it]) } }
            cx[c] = xs[first]; cy[c] = ys[first]
        }

        val assign = IntArray(n)
        for (iteration in 0 until 50) {
            var changed = false
            for (i in 0 until n) {
                val best = (0 until groups).minBy { dist2(i, cx[it], cy[it]) }
                if (best != assign[i]) { assign[i] = best; changed = true }
            }
            for (c in 0 until groups) {
                val members = (0 until n).filter { assign[it] == c }
                if (members.isNotEmpty()) {
                    cx[c] = members.sumOf { xs[it] } / members.size
                    cy[c] = members.sumOf { ys[it] } / members.size
                }
            }
            if (!changed && iteration > 0) break
        }

        // Numeracja z zachodu na wschód; puste grupy wypadają
        val used = assign.distinct().sortedBy { cx[it] }
        val renumber = used.withIndex().associate { (newIdx, old) -> old to newIdx }
        return IntArray(n) { renumber.getValue(assign[it]) }
    }

    /** Kolejność objazdu: najbliższy sąsiad od pozycji startowej (albo od pierwszego punktu). */
    fun nearestNeighbourOrder(points: List<Pair<Double, Double>>, startLat: Double? = null, startLon: Double? = null): List<Int> {
        if (points.size <= 1) return points.indices.toList()
        val lat0 = points.map { it.first }.average()
        val kx = cos(Math.toRadians(lat0))
        fun d2(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
            val dx = (aLon - bLon) * kx
            val dy = aLat - bLat
            return dx * dx + dy * dy
        }
        val left = points.indices.toMutableList()
        val order = mutableListOf<Int>()
        var curLat = startLat ?: points[0].first
        var curLon = startLon ?: points[0].second
        while (left.isNotEmpty()) {
            val next = left.minBy { d2(curLat, curLon, points[it].first, points[it].second) }
            order += next
            left.remove(next)
            curLat = points[next].first
            curLon = points[next].second
        }
        return order
    }

    /**
     * Kolejność objazdu z ustalonym początkiem i końcem: najbliższy sąsiad od startu, a potem poprawki 2-opt,
     * które liczą też dojazd do punktu końcowego (trasa ma się skończyć w [endLat], [endLon], nie byle gdzie).
     * Bez adresu końcowego i bez startu zwraca to samo co [nearestNeighbourOrder].
     */
    fun orderWithEndpoints(
        points: List<Pair<Double, Double>>,
        startLat: Double? = null,
        startLon: Double? = null,
        endLat: Double? = null,
        endLon: Double? = null
    ): List<Int> {
        val order = nearestNeighbourOrder(points, startLat, startLon)
        val hasStart = startLat != null && startLon != null
        val hasEnd = endLat != null && endLon != null
        if (order.size < 2 || (!hasStart && !hasEnd)) return order

        val kx = cos(Math.toRadians(points.map { it.first }.average()))
        fun dist(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
            val dx = (aLon - bLon) * kx
            val dy = aLat - bLat
            return Math.sqrt(dx * dx + dy * dy)
        }
        // Odległość między punktem listy a krawędzią trasy; null = brak adresu po tej stronie.
        fun edge(from: Int?, to: Int?): Double {
            val a = from?.let { points[it] } ?: if (hasStart) startLat!! to startLon!! else return 0.0
            val b = to?.let { points[it] } ?: if (hasEnd) endLat!! to endLon!! else return 0.0
            return dist(a.first, a.second, b.first, b.second)
        }

        return improve(order, ::edge)
    }

    /**
     * Kolejność według czasów przejazdu [times] (sekundy z wiersza do kolumny; tam i z powrotem mogą się różnić).
     * [straight] to kolejność liczona w linii prostej – wynik nigdy nie jest od niej wolniejszy. Zwraca też czas całej trasy.
     */
    fun orderByTimes(times: Array<DoubleArray>, straight: List<Int>, start: Int?, end: Int?): Pair<List<Int>, Double> {
        fun edge(from: Int?, to: Int?): Double {
            val row = times[from ?: start ?: return 0.0]
            return row[to ?: end ?: return 0.0]
        }
        fun total(order: List<Int>): Double =
            (listOf<Int?>(null) + order).zip(order + listOf<Int?>(null)).sumOf { (a, b) -> edge(a, b) }

        val left = straight.toMutableList()
        val nearest = mutableListOf<Int>()
        while (left.isNotEmpty()) {
            val next = if (nearest.isEmpty() && start == null) left.first() else left.minBy { edge(nearest.lastOrNull(), it) }
            nearest += next
            left.remove(next)
        }
        return listOf(improve(straight, ::edge), improve(nearest, ::edge)).map { it to total(it) }.minBy { it.second }
    }

    /**
     * Skraca trasę, odwracając jej fragmenty (2-opt) i przenosząc po 1–3 punkty. [edge] to koszt przejazdu między
     * punktami; null po lewej oznacza początek trasy, po prawej jej koniec. Koszt może zależeć od kierunku.
     */
    private fun improve(seed: List<Int>, edge: (Int?, Int?) -> Double): List<Int> {
        val order = seed.toMutableList()
        var improved = true
        var passes = 0
        while (improved && passes < 60) {
            improved = false
            passes++
            for (i in 0 until order.size - 1) {
                // Koszt fragmentu i..k w obecnym kierunku i po odwróceniu
                var forward = 0.0
                var backward = 0.0
                for (k in i + 1 until order.size) {
                    forward += edge(order[k - 1], order[k])
                    backward += edge(order[k], order[k - 1])
                    val prev = if (i > 0) order[i - 1] else null
                    val next = if (k < order.size - 1) order[k + 1] else null
                    val before = edge(prev, order[i]) + forward + edge(order[k], next)
                    val after = edge(prev, order[k]) + backward + edge(order[i], next)
                    if (after < before - 1e-9) {
                        order.subList(i, k + 1).reverse()
                        forward = backward.also { backward = forward }
                        improved = true
                    }
                }
            }
            // Przeniesienie 1–3 sąsiednich punktów w lepsze miejsce trasy (samo 2-opt tego nie znajdzie)
            for (length in 1..3) {
                var i = 0
                while (i + length <= order.size) {
                    val segment = order.subList(i, i + length).toList()
                    val rest = order.subList(0, i) + order.subList(i + length, order.size)
                    val gain = edge(order.getOrNull(i - 1), segment.first()) + edge(segment.last(), order.getOrNull(i + length)) -
                        (if (rest.isEmpty()) 0.0 else edge(order.getOrNull(i - 1), order.getOrNull(i + length)))
                    var best = 1e-9
                    var bestAt = -1
                    for (at in 0..rest.size) {
                        if (at == i || rest.isEmpty()) continue
                        val before = rest.getOrNull(at - 1)
                        val after = rest.getOrNull(at)
                        val saved = gain + edge(before, after) - edge(before, segment.first()) - edge(segment.last(), after)
                        if (saved > best) {
                            best = saved
                            bestAt = at
                        }
                    }
                    if (bestAt >= 0) {
                        order.clear()
                        order += rest.subList(0, bestAt) + segment + rest.subList(bestAt, rest.size)
                        improved = true
                    }
                    i++
                }
            }
        }
        return order
    }
}
