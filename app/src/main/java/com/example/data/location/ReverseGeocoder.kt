package com.example.data.location

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Geokodowanie oparte wyłącznie na OpenStreetMap (Nominatim).
 *
 * Przestrzega zasad publicznego serwera Nominatim:
 * - najwyżej 1 zapytanie na sekundę (wspólny limiter dla całej aplikacji),
 * - identyfikujący nagłówek User-Agent,
 * - pamięć podręczna wyników, żeby nie pytać o to samo miejsce kilka razy.
 */
class ReverseGeocoder(@Suppress("unused") private val context: Context) {

    companion object {
        private const val TAG = "ReverseGeocoder"
        private const val NOMINATIM_BASE = "https://nominatim.openstreetmap.org"
        private const val MIN_REQUEST_INTERVAL_MS = 1100L
        private const val CACHE_SIZE = 500

        val USER_AGENT = "DziennikTras/${BuildConfig.VERSION_NAME} (Android; +https://github.com/msulikowski96-cmd/Trackgps2)"

        // Wspólne dla wszystkich instancji, bo limit dotyczy całej aplikacji.
        private val rateLimitMutex = Mutex()
        private var lastRequestAt = 0L

        private val httpClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        private val reverseCache = lruCache<String>()
        private val searchCache = lruCache<Pair<Double, Double>>()

        private fun <V> lruCache(): MutableMap<String, V> =
            java.util.Collections.synchronizedMap(object : LinkedHashMap<String, V>(64, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean =
                    size > CACHE_SIZE
            })
    }

    /** Zwraca czytelną nazwę miejsca (np. "Biedronka, ul. Długa 5, Kraków") albo współrzędne. */
    suspend fun getPlaceName(latitude: Double, longitude: Double): String = withContext(Dispatchers.IO) {
        val cacheKey = String.format(Locale.US, "%.4f,%.4f", latitude, longitude)
        reverseCache[cacheKey]?.let { return@withContext it }

        val osmResult = reverseNominatim(latitude, longitude)
        if (!osmResult.isNullOrBlank()) {
            reverseCache[cacheKey] = osmResult
            return@withContext osmResult
        }

        // Nie zapisujemy w pamięci - przy następnej próbie (np. po powrocie sieci) spróbujemy ponownie.
        String.format(Locale.getDefault(), "Współrzędne: %.4f, %.4f", latitude, longitude)
    }

    /** Zamienia adres tekstowy na współrzędne (lat, lon) lub zwraca null. */
    suspend fun searchAddress(query: String): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext null

        val cacheKey = cleanQuery.lowercase(Locale.ROOT)
        searchCache[cacheKey]?.let { return@withContext it }

        val url = "$NOMINATIM_BASE/search".toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("q", cleanQuery)
            .addQueryParameter("limit", "1")
            .addQueryParameter("accept-language", "pl")
            .build()

        val body = fetch(url.toString()) ?: return@withContext null
        try {
            val array = JSONArray(body)
            if (array.length() == 0) return@withContext null
            val obj = array.getJSONObject(0)
            val lat = obj.optString("lat").toDoubleOrNull()
            val lon = obj.optString("lon").toDoubleOrNull()
            if (lat == null || lon == null) return@withContext null
            val result = Pair(lat, lon)
            searchCache[cacheKey] = result
            result
        } catch (e: Exception) {
            Log.w(TAG, "Nominatim search parse failed: ${e.message}")
            null
        }
    }

    private suspend fun reverseNominatim(latitude: Double, longitude: Double): String? {
        val url = "$NOMINATIM_BASE/reverse".toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("lat", String.format(Locale.US, "%.6f", latitude))
            .addQueryParameter("lon", String.format(Locale.US, "%.6f", longitude))
            .addQueryParameter("zoom", "18")
            .addQueryParameter("addressdetails", "1")
            .addQueryParameter("accept-language", "pl")
            .build()

        val body = fetch(url.toString()) ?: return null
        return try {
            formatReverseResult(JSONObject(body))
        } catch (e: Exception) {
            Log.w(TAG, "Nominatim reverse parse failed: ${e.message}")
            null
        }
    }

    /** Wysyła zapytanie z zachowaniem limitu 1 zapytanie / s. */
    private suspend fun fetch(url: String): String? = rateLimitMutex.withLock {
        val wait = lastRequestAt + MIN_REQUEST_INTERVAL_MS - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else {
                    Log.w(TAG, "Nominatim HTTP ${response.code}")
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Nominatim request failed: ${e.message}")
            null
        } finally {
            lastRequestAt = System.currentTimeMillis()
        }
    }
}

/** Buduje krótką nazwę miejsca z odpowiedzi Nominatim /reverse. */
internal fun formatReverseResult(json: JSONObject): String? {
    val address = json.optJSONObject("address")
    fun field(vararg keys: String): String? =
        keys.asSequence().mapNotNull { address?.optString(it)?.takeIf { v -> v.isNotBlank() } }.firstOrNull()

    val name = json.optString("name").takeIf { it.isNotBlank() }
    val road = field("road", "pedestrian", "footway", "path", "square")
    val houseNumber = field("house_number")
    val city = field("city", "town", "village", "municipality", "suburb", "county")

    val parts = mutableListOf<String>()
    if (name != null && name != road) parts.add(name)
    if (road != null) parts.add(if (houseNumber != null) "$road $houseNumber" else road)
    if (city != null && city !in parts) parts.add(city)
    if (parts.isNotEmpty()) return parts.joinToString(", ")

    val displayName = json.optString("display_name")
    if (displayName.isNotBlank()) {
        return displayName.split(",").take(3).joinToString(", ") { it.trim() }
    }
    return null
}
