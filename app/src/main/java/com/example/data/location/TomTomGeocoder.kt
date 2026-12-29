package com.example.data.location

import android.util.Log
import com.example.data.navigation.RouteOptimizer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Miejsce znalezione po adresie; [houseNumber] tylko wtedy, gdy trafiono w konkretny budynek. */
internal data class FoundAddress(val position: Pair<Double, Double>, val houseNumber: String? = null)

/**
 * Drugie źródło adresów (TomTom Geocoding), na kluczu wklejonym przez użytkownika. Pytane tylko wtedy, gdy mapa OSM
 * adresu nie zna albo trafiła w samą ulicę zamiast w budynek. Darmowy limit to 20 tys. zapytań na miesiąc.
 */
internal object TomTomGeocoder {
    private const val TAG = "TomTomGeocoder"
    private const val MIN_CONFIDENCE = 0.7
    /** Dalej od ulicy znalezionej w OSM to już pewnie inna miejscowość. */
    private const val MAX_FROM_STREET_METERS = 5_000.0
    /** Przerwa po odmowie (klucz bez dostępu, wyczerpany limit). */
    private const val REFUSED_MS = 30 * 60_000L

    class Reply(val code: Int, val body: String)

    private val client = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()
    @Volatile private var refusedKey = ""
    @Volatile private var refusedUntil = 0L

    /** Pobranie strony; podmieniane w testach, żeby nie łączyły się z internetem. */
    @Volatile internal var fetch: (String) -> Reply = ::download

    /** Wynik pytania; [answered] = false, gdy serwer nie odpowiedział i warto zapytać ponownie. */
    class Result(val position: Pair<Double, Double>?, val answered: Boolean)

    /** Szuka [query]; [street] to ulica znaleziona wcześniej w OSM (gdy brakło tam budynku). */
    fun find(key: String, query: String, street: Pair<Double, Double>?, now: Long = System.currentTimeMillis()): Result {
        if (key.isBlank() || (key == refusedKey && now < refusedUntil)) return Result(null, false)
        return try {
            val reply = fetch(url(key, query))
            if (reply.code == 200) return Result(choose(reply.body, query, street), true)
            Log.w(TAG, "TomTom odpowiedział ${reply.code}")
            if (reply.code in listOf(401, 403, 429)) {
                refusedKey = key
                refusedUntil = now + REFUSED_MS
            }
            Result(null, false)
        } catch (e: IOException) {
            Log.d(TAG, "Brak odpowiedzi: ${e.javaClass.simpleName}")
            Result(null, false)
        } catch (e: JSONException) {
            Log.w(TAG, "Nieczytelna odpowiedź TomTom")
            Result(null, false)
        }
    }

    internal fun reset() {
        refusedKey = ""
        refusedUntil = 0L
    }

    private fun url(key: String, query: String): String {
        // Adres jest częścią ścieżki, więc ukośnik (np. 12/4) musi być zakodowany
        val text = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        return "https://api.tomtom.com/search/2/geocode/$text.json?key=$key&limit=5&language=pl-PL"
    }

    /** Pierwszy wynik, któremu można zaufać: właściwy numer domu (albo ulica) we właściwej miejscowości. */
    private fun choose(body: String, query: String, street: Pair<Double, Double>?): Pair<Double, Double>? {
        val results = JSONObject(body).getJSONArray("results")
        val wanted = houseNumber(query)
        val words = " ${plain(query)} "
        for (i in 0 until results.length()) {
            val r = results.getJSONObject(i)
            val address = r.optJSONObject("address") ?: continue
            if ((r.optJSONObject("matchConfidence")?.optDouble("score") ?: 0.0) < MIN_CONFIDENCE) continue
            val town = listOf("municipality", "municipalitySubdivision", "localName", "postalCode").any { field ->
                address.optString(field).split(",").any { plain(it).let { p -> p.isNotEmpty() && " $p " in words } }
            }
            if (!town) continue
            val building = when (r.optString("type")) {
                "Point Address", "Address Range" -> true
                "Street" -> false
                else -> continue
            }
            if (building && wanted != null && !sameNumber(wanted, address.optString("streetNumber"))) continue
            // Samą ulicę zna już OSM
            if (!building && street != null) continue
            val position = r.getJSONObject("position").let { it.getDouble("lat") to it.getDouble("lon") }
            if (street != null &&
                RouteOptimizer.calculateDistanceMeters(street.first, street.second, position.first, position.second) > MAX_FROM_STREET_METERS
            ) continue
            return position
        }
        return null
    }

    /** Numer domu z adresu wpisanego przez człowieka, bez mieszkania i kodu pocztowego; null, gdy go nie ma. */
    fun houseNumber(query: String): String? = query
        .replace(Regex("\\b\\d{2}-\\d{3}\\b"), " ")
        .replace(Regex("(?i)\\b(m|lok|lokal|mieszkanie)\\b\\.?\\s*\\d+\\w*"), " ")
        .let { Regex("(?<![\\w/])(\\d+)\\p{L}?(?:/\\d+\\p{L}?)?(?![\\w])").findAll(it).lastOrNull()?.groupValues?.get(1) }

    /** 12, 12A i 12/4 to ten sam budynek albo jego sąsiad. */
    fun sameNumber(wanted: String, found: String?): Boolean = found?.trim()?.takeWhile(Char::isDigit) == wanted

    private fun plain(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").replace('ł', 'l').replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun download(url: String): Reply =
        client.newCall(Request.Builder().url(url).build()).execute().use { Reply(it.code, it.body?.string().orEmpty()) }
}
