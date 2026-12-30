package com.example.data.location

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.traffic.TrafficSettings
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
 * Geokodowanie na danych OpenStreetMap: przez MapTiler (gdy jest klucz – wersja do Sklepu Play)
 * albo przez publiczny Nominatim (użytek prywatny).
 *
 * Przy Nominatim przestrzega zasad publicznego serwera:
 * - najwyżej 1 zapytanie na sekundę (wspólny limiter dla całej aplikacji),
 * - identyfikujący nagłówek User-Agent,
 * - pamięć podręczna wyników, żeby nie pytać o to samo miejsce kilka razy.
 *
 * Gdy użytkownik wkleił klucz TomTom, adresy bez trafienia w budynek sprawdza jeszcze [TomTomGeocoder].
 */
class ReverseGeocoder(private val context: Context) {

    companion object {
        private const val TAG = "ReverseGeocoder"
        private const val NOMINATIM_BASE = "https://nominatim.openstreetmap.org"
        private const val MIN_REQUEST_INTERVAL_MS = 1100L
        private const val MAPTILER_INTERVAL_MS = 250L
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

        val osmResult = if (MapProvider.usesMapTiler) reverseMapTiler(latitude, longitude)
        else reverseNominatim(latitude, longitude)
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

        val key = TrafficSettings.config(context).value.key
        val cacheKey = cleanQuery.lowercase(Locale.ROOT)
        searchCache[cacheKey]?.let { return@withContext it }

        val known = searchOsm(cleanQuery)
        val wanted = TomTomGeocoder.houseNumber(cleanQuery)
        // Budynek znaleziony, albo w adresie nie było numeru domu
        if (known != null && (wanted == null || TomTomGeocoder.sameNumber(wanted, known.houseNumber))) {
            searchCache[cacheKey] = known.position
            return@withContext known.position
        }
        val second = TomTomGeocoder.find(key, cleanQuery, known?.position)
        val position = second.position ?: known?.position
        // Samej ulicy bez odpowiedzi TomTom nie pamiętamy: następnym razem (np. po wklejeniu klucza) może uda się trafić w budynek
        if (position != null && second.answered) searchCache[cacheKey] = position
        position
    }

    private suspend fun searchOsm(query: String): FoundAddress? {
        if (MapProvider.usesMapTiler) return fetch(MapProvider.searchUrl(query), MAPTILER_INTERVAL_MS)?.let(::parseMapTilerSearch)
        val url = "$NOMINATIM_BASE/search".toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("q", query)
            .addQueryParameter("limit", "1")
            .addQueryParameter("addressdetails", "1")
            .addQueryParameter("accept-language", "pl")
            .build()
        return fetch(url.toString())?.let(::parseNominatimSearch)
    }

    private suspend fun reverseMapTiler(latitude: Double, longitude: Double): String? {
        val body = fetch(MapProvider.reverseGeocodeUrl(latitude, longitude), MAPTILER_INTERVAL_MS) ?: return null
        return try {
            val features = JSONObject(body).optJSONArray("features")
            if (features == null || features.length() == 0) null else formatMapTilerFeature(features.getJSONObject(0))
        } catch (e: Exception) {
            Log.w(TAG, "MapTiler reverse parse failed: ${e.message}")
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

    /** Wysyła zapytanie z zachowaniem limitu (Nominatim: 1 zapytanie / s). */
    private suspend fun fetch(url: String, minIntervalMs: Long = MIN_REQUEST_INTERVAL_MS): String? = rateLimitMutex.withLock {
        val wait = lastRequestAt + minIntervalMs - System.currentTimeMillis()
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

/**
 * Krótka nazwa miejsca z wyniku geokodowania MapTiler (GeoJSON Feature):
 * "Nazwa, Ulica 12, Miasto" albo pierwsze części pełnego adresu.
 */
internal fun formatMapTilerFeature(feature: JSONObject): String? {
    val placeTypes = feature.optJSONArray("place_type")
    val types = (0 until (placeTypes?.length() ?: 0)).map { placeTypes!!.optString(it) }
    val text = feature.optString("text").takeIf { it.isNotBlank() }
    val houseNumber = feature.optString("address").takeIf { it.isNotBlank() }

    val context = feature.optJSONArray("context")
    fun contextText(vararg prefixes: String): String? {
        if (context == null) return null
        for (prefix in prefixes) {
            for (i in 0 until context.length()) {
                val c = context.optJSONObject(i) ?: continue
                if (c.optString("id").startsWith(prefix)) return c.optString("text").takeIf { it.isNotBlank() }
            }
        }
        return null
    }
    val city = contextText("municipality", "place", "locality", "county")
    val street = if (types.contains("poi")) contextText("street", "address") else null

    val parts = mutableListOf<String>()
    if (text != null) parts.add(if (houseNumber != null && !types.contains("poi")) "$text $houseNumber" else text)
    if (street != null && street !in parts) parts.add(street)
    if (city != null && city !in parts) parts.add(city)
    if (parts.isNotEmpty()) return parts.joinToString(", ")

    val placeName = feature.optString("place_name")
    return placeName.takeIf { it.isNotBlank() }?.split(",")?.take(3)?.joinToString(", ") { it.trim() }
}

/** Pierwszy wynik wyszukiwania MapTiler. */
internal fun parseMapTilerSearch(body: String): FoundAddress? = try {
    val f = JSONObject(body).optJSONArray("features")?.optJSONObject(0)
    val c = f?.optJSONArray("center")
    if (c == null || c.length() < 2) null
    else FoundAddress(c.getDouble(1) to c.getDouble(0), f.optString("address").takeIf { it.isNotBlank() })
} catch (_: Exception) {
    null
}

/** Pierwszy wynik wyszukiwania Nominatim. */
internal fun parseNominatimSearch(body: String): FoundAddress? = try {
    val f = JSONArray(body).optJSONObject(0)
    val lat = f?.optString("lat")?.toDoubleOrNull()
    val lon = f?.optString("lon")?.toDoubleOrNull()
    if (lat == null || lon == null) null
    else FoundAddress(lat to lon, f.optJSONObject("address")?.optString("house_number")?.takeIf { it.isNotBlank() })
} catch (_: Exception) {
    null
}
