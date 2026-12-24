package com.example.data.traffic

import android.content.Context
import android.util.Log
import com.example.data.model.LiveTrackingState
import com.example.data.navigation.RouteOptimizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Czas dojazdu z korkami do najbliższego punktu i przez wszystkie pozostałe punkty trasy. */
data class TrafficEta(
    val secondsToNext: Int,
    /** O ile ruch wydłuża ten przejazd względem pustej drogi. */
    val delayToNext: Int,
    /** Sama jazda przez wszystkie punkty, bez postojów; null, gdy został jeden punkt. */
    val secondsToEnd: Int?,
    val delayToEnd: Int,
    /** Chwila, od której liczone są czasy. */
    val at: Long
) {
    val arrivalAt: Long get() = at + secondsToNext * 1000L
    fun minutesToNext(now: Long = System.currentTimeMillis()): Int = minutes(arrivalAt - now)
    fun minutesToEnd(now: Long = System.currentTimeMillis()): Int? = secondsToEnd?.let { minutes(at + it * 1000L - now) }
    val delayToNextMinutes: Int get() = (delayToNext / 60.0).roundToInt()
    val delayToEndMinutes: Int get() = (delayToEnd / 60.0).roundToInt()
    val level: Level get() = when {
        delayToNextMinutes < 3 -> Level.CLEAR
        delayToNextMinutes < 10 -> Level.SLOW
        else -> Level.HEAVY
    }

    enum class Level { CLEAR, SLOW, HEAVY }

    private fun minutes(millis: Long) = (millis / 60_000.0).roundToInt().coerceAtLeast(1)
}

/**
 * Czas przejazdu z bieżącym ruchem (TomTom Routing). Wysyłane są same współrzędne, bez nazw i adresów.
 *
 * Darmowy limit to 20 tys. zapytań na miesiąc, dlatego wynik jest ważny [FRESH_MS], a gdy auto stoi – [STANDING_MS].
 * Telefon i Android Auto korzystają z tej samej pamięci.
 */
object TrafficTravelTimes {
    private const val TAG = "TrafficTravelTimes"
    private const val FRESH_MS = 3 * 60_000L
    private const val STANDING_MS = 10 * 60_000L
    private const val STANDING_METERS = 150.0
    private const val GAP_MS = 10_000L
    /** Przerwa po braku internetu i po odmowie (zły klucz albo wyczerpany limit). */
    private const val RETRY_MS = 2 * 60_000L
    private const val REFUSED_MS = 30 * 60_000L
    /** TomTom przyjmuje do 150 punktów razem z pozycją. */
    private const val MAX_STOPS = 149

    class Reply(val code: Int, val body: String)

    private class Entry(val stops: List<Pair<Double, Double>>, val position: Pair<Double, Double>, val eta: TrafficEta)

    private val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    private val lock = Mutex()
    private val entries = ArrayDeque<Entry>()
    private var lastKey = ""
    private var nextRequestAt = 0L

    /** Pobranie strony; podmieniane w testach, żeby nie łączyły się z internetem. */
    @Volatile internal var fetch: (String) -> Reply = ::download

    /** Czas dojazdu od [position] przez [stops] albo null, gdy nie da się go teraz ustalić. */
    suspend fun estimate(
        key: String,
        position: Pair<Double, Double>,
        stops: List<Pair<Double, Double>>,
        now: Long = System.currentTimeMillis()
    ): TrafficEta? {
        if (key.isBlank() || stops.isEmpty()) return null
        lock.lock()
        try {
            if (key != lastKey) reset(key)
            val known = entries.firstOrNull { it.stops == stops }
            if (known != null) {
                val age = now - known.eta.at
                if (age < FRESH_MS) return known.eta
                if (age < STANDING_MS && meters(known.position, position) < STANDING_METERS) return known.eta.copy(at = now)
            }
            if (now >= nextRequestAt) {
                nextRequestAt = now + GAP_MS
                val eta = withContext(Dispatchers.IO) { request(key, position, stops, now) }
                if (eta != null) {
                    if (known != null) entries.remove(known)
                    entries.addFirst(Entry(stops, position, eta))
                    while (entries.size > 4) entries.removeLast()
                    return eta
                }
            }
            // Bez internetu poprzedni wynik jest jeszcze przez chwilę dobry
            return known?.eta?.takeIf { now - it.at < STANDING_MS }
        } finally {
            lock.unlock()
        }
    }

    internal fun reset(key: String = "") {
        lastKey = key
        entries.clear()
        nextRequestAt = 0L
    }

    private fun request(key: String, position: Pair<Double, Double>, stops: List<Pair<Double, Double>>, now: Long): TrafficEta? = try {
        val reply = fetch(routeUrl(key, listOf(position) + stops.take(MAX_STOPS)))
        if (reply.code == 200) {
            parse(reply.body, whole = stops.size in 2..MAX_STOPS, now = now)
        } else {
            Log.w(TAG, "TomTom odpowiedział ${reply.code}")
            nextRequestAt = now + if (reply.code in listOf(401, 403, 429)) REFUSED_MS else RETRY_MS
            null
        }
    } catch (e: IOException) {
        Log.d(TAG, "Brak czasu dojazdu: ${e.javaClass.simpleName}")
        nextRequestAt = now + RETRY_MS
        null
    } catch (e: JSONException) {
        Log.w(TAG, "Nieczytelna odpowiedź TomTom")
        nextRequestAt = now + RETRY_MS
        null
    }

    private fun routeUrl(key: String, points: List<Pair<Double, Double>>): String {
        val path = points.joinToString(":") { String.format(Locale.US, "%.5f,%.5f", it.first, it.second) }
        return "https://api.tomtom.com/routing/1/calculateRoute/$path/json" +
            "?key=$key&traffic=true&travelMode=car&routeRepresentation=summaryOnly&computeTravelTimeFor=all"
    }

    private fun parse(body: String, whole: Boolean, now: Long): TrafficEta {
        val route = JSONObject(body).getJSONArray("routes").getJSONObject(0)
        val total = route.getJSONObject("summary")
        val next = route.getJSONArray("legs").getJSONObject(0).getJSONObject("summary")
        return TrafficEta(
            secondsToNext = next.getInt("travelTimeInSeconds"),
            delayToNext = delay(next),
            secondsToEnd = if (whole) total.getInt("travelTimeInSeconds") else null,
            delayToEnd = if (whole) delay(total) else 0,
            at = now
        )
    }

    /**
     * O ile ruch wydłuża przejazd względem pustej drogi. Samo `trafficDelayInSeconds` liczy tylko zgłoszone
     * zatory i bywa zerem mimo wolniejszej jazdy.
     */
    private fun delay(summary: JSONObject): Int {
        val free = summary.optInt("noTrafficTravelTimeInSeconds")
        return if (free > 0) (summary.getInt("travelTimeInSeconds") - free).coerceAtLeast(0) else summary.optInt("trafficDelayInSeconds")
    }

    /** Wynik sprawdzenia klucza: null = działa, inaczej powód zrozumiały dla użytkownika. */
    suspend fun checkKey(key: String): String? = withContext(Dispatchers.IO) {
        if (!key.matches(Regex("[A-Za-z0-9_-]{16,128}"))) return@withContext "To nie wygląda na klucz TomTom. Skopiuj go jeszcze raz w całości."
        try {
            // Krótki odcinek w centrum Poznania – nie wysyła pozycji użytkownika
            val tile = fetch(TrafficTiles.url(key, 10, 559, 336)).code
            val route = fetch(routeUrl(key, listOf(52.40800 to 16.93400, 52.40200 to 16.91200))).code
            when {
                tile == 200 && route == 200 -> null
                tile == 429 || route == 429 -> "Limit zapytań dla tego klucza jest wyczerpany."
                tile == 200 -> "Klucz nie ma dostępu do czasów przejazdu (Routing API). Kod $route."
                route == 200 -> "Klucz nie ma dostępu do korków na mapie (Traffic API). Kod $tile."
                tile in listOf(400, 401, 403) -> "TomTom nie przyjął klucza. Sprawdź, czy jest cały i aktywny."
                else -> "Serwer TomTom teraz nie odpowiada (kod $tile). Spróbuj później."
            }
        } catch (e: IOException) {
            "Brak połączenia z TomTom. Sprawdź internet i spróbuj jeszcze raz."
        }
    }

    private fun meters(a: Pair<Double, Double>, b: Pair<Double, Double>) =
        RouteOptimizer.calculateDistanceMeters(a.first, a.second, b.first, b.second)

    private fun download(url: String): Reply =
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            // Treść kafelka (obraz) nie jest potrzebna, liczy się sam kod
            val text = response.body?.takeIf { it.contentType()?.subtype == "json" }?.string().orEmpty()
            Reply(response.code, text)
        }
}

/** Śledzi czas dojazdu dla zmieniającej się pozycji i listy punktów. */
class TrafficWatch(context: Context, private val scope: CoroutineScope) {
    private val config = TrafficSettings.config(context)
    private var wanted: List<Pair<Double, Double>> = emptyList()
    private val _eta = MutableStateFlow<TrafficEta?>(null)
    val eta: StateFlow<TrafficEta?> = _eta.asStateFlow()

    /** [stops]: najbliższy punkt i kolejne, na końcu ewentualny koniec trasy. */
    fun update(live: LiveTrackingState, stops: List<Pair<Double, Double>>) {
        val lat = live.currentLatitude
        val lon = live.currentLongitude
        val key = config.value.key
        val possible = live.isTrackingActive && !live.isPaused && lat != null && lon != null && key.isNotBlank()
        val next = if (possible) stops else emptyList()
        if (next != wanted) _eta.value = null
        wanted = next
        if (next.isEmpty()) return
        scope.launch {
            val result = TrafficTravelTimes.estimate(key, lat!! to lon!!, next)
            if (wanted == next) _eta.value = result
        }
    }
}

/** Ta sama kolejność, ale zaczynając od [first]; pominięte wcześniej punkty trafiają na koniec. */
fun <T> List<T>.startingFrom(first: T): List<T> {
    val index = indexOf(first)
    return if (index <= 0) this else drop(index) + take(index)
}
