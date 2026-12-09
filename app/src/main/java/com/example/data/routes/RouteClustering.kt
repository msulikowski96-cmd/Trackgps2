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
}
