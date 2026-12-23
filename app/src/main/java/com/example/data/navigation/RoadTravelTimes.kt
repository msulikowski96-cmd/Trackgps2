package com.example.data.navigation

import android.util.Log
import com.example.data.location.ReverseGeocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Czasy przejazdu samochodem między punktami, po prawdziwych drogach (OSRM Table, dane OpenStreetMap, bez korków).
 * Wysyłane są same współrzędne, bez nazw i adresów.
 */
object RoadTravelTimes {

    private const val TAG = "RoadTravelTimes"

    /** Publiczne serwery OSRM; drugi jest zapasowy. Oba przyjmują do 100 punktów (100 × 100 czasów) naraz. */
    private const val MAIN = "https://router.project-osrm.org/table/v1/driving/"
    private const val BACKUP = "https://routing.openstreetmap.de/routed-car/table/v1/driving/"
    private const val MAX_TIMES = 10_000
    const val MAX_POINTS = 200

    /** Zasady serwerów: najwyżej jedno zapytanie na sekundę. */
    private const val PAUSE_MS = 1_100L

    /** Gdy pierwszy serwer milczał tak długo, winny jest raczej zasięg i nie ma co czekać na drugi. */
    private const val SLOW_MS = 5_000L

    /** Dla punktu bez dojazdu: zgrubny czas w linii prostej, ok. 30 km/h. */
    private const val FALLBACK_METERS_PER_SECOND = 8.0

    private val client = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()

    /** Pobranie strony; podmieniane w testach, żeby nie łączyły się z internetem. */
    @Volatile internal var fetch: (String) -> String? = ::download

    /** Sekundy z punktu [wiersz] do punktu [kolumna] albo null, gdy nie ma internetu lub punktów jest za dużo. */
    suspend fun between(points: List<Pair<Double, Double>>): Array<DoubleArray>? = withContext(Dispatchers.IO) {
        if (points.size !in 2..MAX_POINTS) return@withContext null
        val coordinates = points.joinToString(";") { String.format(Locale.US, "%.5f,%.5f", it.second, it.first) }
        val query = "$coordinates?annotations=duration&generate_hints=false&skip_waypoints=true"
        if (points.size * points.size <= MAX_TIMES) {
            val began = System.nanoTime()
            val rows = request(MAIN + query, points, points.indices)
                ?: if ((System.nanoTime() - began) / 1_000_000 < SLOW_MS) request(BACKUP + query, points, points.indices) else null
            return@withContext rows?.toTypedArray()
        }
        // Dużo punktów: czasy pobierane partiami wierszy
        val rows = mutableListOf<DoubleArray>()
        for (part in points.indices.chunked(MAX_TIMES / points.size)) {
            if (rows.isNotEmpty()) delay(PAUSE_MS)
            rows += request("$MAIN$query&sources=${part.joinToString(";")}", points, part.first()..part.last()) ?: return@withContext null
        }
        rows.toTypedArray()
    }

    private fun request(url: String, points: List<Pair<Double, Double>>, sources: IntRange): List<DoubleArray>? = try {
        fetch(url)?.let { parse(it, points, sources) }
    } catch (e: IOException) {
        Log.d(TAG, "Brak czasów przejazdu: ${e.message}")
        null
    } catch (e: JSONException) {
        Log.w(TAG, "Nieczytelna odpowiedź OSRM: ${e.message}")
        null
    }

    private fun parse(body: String, points: List<Pair<Double, Double>>, sources: IntRange): List<DoubleArray>? {
        val json = JSONObject(body)
        if (json.optString("code") != "Ok") return null
        val rows = json.getJSONArray("durations")
        if (rows.length() != sources.count()) return null
        return sources.mapIndexed { r, from ->
            val row = rows.getJSONArray(r)
            if (row.length() != points.size) return null
            DoubleArray(points.size) { to ->
                if (row.isNull(to)) {
                    val (a, b) = points[from] to points[to]
                    RouteOptimizer.calculateDistanceMeters(a.first, a.second, b.first, b.second) / FALLBACK_METERS_PER_SECOND
                } else row.getDouble(to)
            }
        }
    }

    private fun download(url: String): String? {
        val request = Request.Builder().url(url).header("User-Agent", ReverseGeocoder.USER_AGENT).build()
        return client.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }
    }
}
