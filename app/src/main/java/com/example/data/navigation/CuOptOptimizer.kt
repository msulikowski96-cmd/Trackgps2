package com.example.data.navigation

import android.util.Log
import com.example.BuildConfig
import com.example.data.repository.PhotoLocationData
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Optymalizator tras z wykorzystaniem NVIDIA cuOpt Cloud REST API
 * (Geokodowanie -> Macierz odległości/czasu -> NVIDIA cuOpt -> Zoptymalizowana kolejność -> nawigacja OSM).
 * W przypadku braku klucza NVIDIA_API_KEY lub błędu sieci, automatycznie wykonuje fallback do algorytmu lokalnego (TSP 2-Opt).
 */
object CuOptOptimizer {

    private const val TAG = "CuOptOptimizer"
    private const val CUOPT_API_URL = "https://integrate.api.nvidia.com/v1/cuopt/vrp"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun optimizeWithCuOpt(
        points: List<PhotoLocationData>,
        startLat: Double? = null,
        startLon: Double? = null,
        /** Ustawiony koniec trasy: wtedy kolejność liczona lokalnie, z ostatnim punktem najbliżej końca. */
        endLat: Double? = null,
        endLon: Double? = null
    ): OptimizationResult {
        if (endLat != null && endLon != null && points.size > 1) {
            val original = RouteOptimizer.totalRouteDistance(points, startLat, startLon)
            val order = com.example.data.routes.RouteClustering.orderWithEndpoints(
                points.map { it.latitude to it.longitude }, startLat, startLon, endLat, endLon
            )
            val ordered = order.map { points[it] }
            val optimized = RouteOptimizer.totalRouteDistance(ordered, startLat, startLon)
            val saved = (original - optimized).coerceAtLeast(0.0)
            return OptimizationResult(ordered, original, optimized, saved, if (original > 0) saved / original * 100.0 else 0.0)
        }
        if (points.size <= 2) {
            val dist = RouteOptimizer.totalRouteDistance(points, startLat, startLon)
            return OptimizationResult(points, dist, dist, 0.0, 0.0)
        }

        val apiKey = BuildConfig.NVIDIA_API_KEY.ifBlank { "" }

        if (apiKey.isBlank()) {
            Log.i(TAG, "Brak klucza NVIDIA_API_KEY - użyto lokalnego algorytmu optymalizacji tras (TSP 2-Opt).")
            return RouteOptimizer.optimizeRoute(points, startLat, startLon)
        }

        try {
            // Krok 1 & 2: Macierz odległości / kosztów (Cost Matrix) między punktami
            val allLocations = mutableListOf<Pair<Double, Double>>()
            if (startLat != null && startLon != null) {
                allLocations.add(Pair(startLat, startLon))
            }
            points.forEach { allLocations.add(Pair(it.latitude, it.longitude)) }

            val n = allLocations.size
            val costMatrix = Array(n) { DoubleArray(n) }
            for (i in 0 until n) {
                for (j in 0 until n) {
                    if (i == j) {
                        costMatrix[i][j] = 0.0
                    } else {
                        costMatrix[i][j] = RouteOptimizer.calculateDistanceMeters(
                            allLocations[i].first, allLocations[i].second,
                            allLocations[j].first, allLocations[j].second
                        )
                    }
                }
            }

            // Krok 3: Budowanie payloadu JSON dla NVIDIA cuOpt REST API
            val jsonPayload = JSONObject().apply {
                val costMatrixJson = JSONArray()
                for (row in costMatrix) {
                    val rJson = JSONArray()
                    for (v in row) rJson.put(v)
                    costMatrixJson.put(rJson)
                }
                put("cost_matrix", JSONArray().put(costMatrixJson))

                // Definicja floty pojazdów i zadań (VRP)
                val fleetJson = JSONObject().apply {
                    put("vehicle_types", JSONArray().put(JSONObject().apply {
                        put("type_id", 0)
                        put("capacity", JSONArray().put(100))
                        put("depot_start", 0)
                        put("depot_end", 0)
                    }))
                }
                put("fleet", fleetJson)

                val tasksJson = JSONObject().apply {
                    val locArray = JSONArray()
                    val startIndex = if (startLat != null) 1 else 0
                    for (idx in startIndex until n) {
                        locArray.put(idx)
                    }
                    put("task_locations", locArray)
                }
                put("task_data", tasksJson)
            }

            val requestBody = jsonPayload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(CUOPT_API_URL)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(requestBody)
                .build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful && response.body != null) {
                val responseStr = response.body!!.string()
                val jsonResponse = JSONObject(responseStr)
                
                // Parsowanie odpowiedzi z NVIDIA cuOpt
                val responseData = jsonResponse.optJSONObject("response")
                val routeData = responseData?.optJSONArray("route")
                if (routeData != null && routeData.length() > 0) {
                    val vehicleRoute = routeData.getJSONObject(0)
                    val stopSeq = vehicleRoute.optJSONArray("sequence")
                    if (stopSeq != null) {
                        val optimizedPoints = mutableListOf<PhotoLocationData>()
                        val startIndex = if (startLat != null) 1 else 0
                        for (s in 0 until stopSeq.length()) {
                            val locIndex = stopSeq.getInt(s)
                            val originalPointIndex = if (startLat != null) locIndex - 1 else locIndex
                            if (originalPointIndex in points.indices) {
                                optimizedPoints.add(points[originalPointIndex])
                            }
                        }
                        points.forEach { p ->
                            if (!optimizedPoints.contains(p)) optimizedPoints.add(p)
                        }

                        val originalDist = RouteOptimizer.totalRouteDistance(points, startLat, startLon)
                        val optimizedDist = RouteOptimizer.totalRouteDistance(optimizedPoints, startLat, startLon)
                        val saved = (originalDist - optimizedDist).coerceAtLeast(0.0)
                        val percent = if (originalDist > 0) (saved / originalDist) * 100.0 else 0.0

                        Log.i(TAG, "NVIDIA cuOpt pomyślnie zoptymalizował trasę! Zaoszczędzono ${saved}m")
                        return OptimizationResult(
                            orderedPoints = optimizedPoints,
                            originalDistanceMeters = originalDist,
                            optimizedDistanceMeters = optimizedDist,
                            distanceSavedMeters = saved,
                            percentageSaved = percent
                        )
                    }
                }
            }
            Log.w(TAG, "NVIDIA cuOpt zwrócił nieoczekiwany format lub błąd HTTP ${response.code}. Użyto lokalnego algorytmu.")
        } catch (e: Exception) {
            Log.e(TAG, "Błąd wywołania NVIDIA cuOpt API (${e.javaClass.simpleName}): ${e.message}. Fallback do algorytmu lokalnego.")
        }

        return RouteOptimizer.optimizeRoute(points, startLat, startLon)
    }
}
