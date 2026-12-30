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
    val at: Long,
    /** Przebieg trasy drogami i ograniczenia prędkości. */
    val path: RoadPath? = null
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
    /** Po zjechaniu z wyznaczonej drogi liczymy nową, ale nie częściej niż co [OFF_ROUTE_MS]. */
    private const val OFF_ROUTE_MS = 45_000L
    private const val OFF_ROUTE_METERS = 100.0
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
        now: Long = System.currentTimeMillis(),
        /** Kierunek jazdy w stopniach, żeby trasa nie zaczynała się od zawracania. */
        heading: Int? = null
    ): TrafficEta? {
        if (key.isBlank() || stops.isEmpty()) return null
        lock.lock()
        try {
            if (key != lastKey) reset(key)
            val known = entries.firstOrNull { it.stops == stops }
            if (known != null) {
                val age = now - known.eta.at
                if (age < FRESH_MS && !(age >= OFF_ROUTE_MS && leftTheRoad(known, position))) return known.eta
                if (age < STANDING_MS && meters(known.position, position) < STANDING_METERS) return known.eta.copy(at = now)
            }
            if (now >= nextRequestAt) {
                nextRequestAt = now + GAP_MS
                val eta = withContext(Dispatchers.IO) { request(key, position, stops, now, heading) }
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

    /** Czasy kolejnych odcinków trasy z bieżącym ruchem. */
    class LegTimes(val seconds: List<Int>, val delaySeconds: Int) {
        val total: Int get() = seconds.sum()
    }

    /** Czasy przejazdu przez [points] w podanej kolejności (jedno zapytanie) albo null. Służy do układania trasy. */
    suspend fun legs(key: String, points: List<Pair<Double, Double>>): LegTimes? = withContext(Dispatchers.IO) {
        if (key.isBlank() || points.size !in 2..MAX_STOPS + 1) return@withContext null
        try {
            val reply = fetch(legsUrl(key, points))
            if (reply.code != 200) {
                Log.w(TAG, "TomTom odpowiedział ${reply.code}")
                return@withContext null
            }
            val legs = JSONObject(reply.body).getJSONArray("routes").getJSONObject(0).getJSONArray("legs")
            if (legs.length() != points.size - 1) return@withContext null
            val summaries = List(legs.length()) { legs.getJSONObject(it).getJSONObject("summary") }
            LegTimes(summaries.map { it.getInt("travelTimeInSeconds") }, summaries.sumOf(::delay))
        } catch (e: IOException) {
            Log.d(TAG, "Brak czasów odcinków: ${e.javaClass.simpleName}")
            null
        } catch (e: JSONException) {
            Log.w(TAG, "Nieczytelna odpowiedź TomTom")
            null
        }
    }

    internal fun reset(key: String = "") {
        lastKey = key
        entries.clear()
        nextRequestAt = 0L
    }

    /** Auto odjechało od wyznaczonej drogi (samo stanie na podwórku obok niej się nie liczy). */
    private fun leftTheRoad(known: Entry, position: Pair<Double, Double>): Boolean {
        val match = known.eta.path?.match(position.first, position.second) ?: return false
        return match.offMeters > OFF_ROUTE_METERS && meters(known.position, position) > STANDING_METERS
    }

    private fun request(key: String, position: Pair<Double, Double>, stops: List<Pair<Double, Double>>, now: Long, heading: Int?): TrafficEta? = try {
        val reply = fetch(routeUrl(key, listOf(position) + stops.take(MAX_STOPS), heading))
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

    private fun routeUrl(key: String, points: List<Pair<Double, Double>>, heading: Int? = null): String =
        baseUrl(key, points) + "&sectionType=speedLimit" + if (heading != null) "&vehicleHeading=$heading" else ""

    /** Same czasy, bez przebiegu drogi. */
    private fun legsUrl(key: String, points: List<Pair<Double, Double>>) = baseUrl(key, points) + "&routeRepresentation=summaryOnly"

    private fun baseUrl(key: String, points: List<Pair<Double, Double>>): String {
        val path = points.joinToString(":") { String.format(Locale.US, "%.5f,%.5f", it.first, it.second) }
        return "https://api.tomtom.com/routing/1/calculateRoute/$path/json?key=$key&traffic=true&travelMode=car&computeTravelTimeFor=all"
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
            at = now,
            path = path(route)
        )
    }

    /** Punkty wszystkich odcinków w jednej liście; numery w `sections` liczą się od początku całej trasy. */
    internal fun path(route: JSONObject): RoadPath? {
        val legs = route.getJSONArray("legs")
        val points = ArrayList<Pair<Double, Double>>()
        var nextStop = 0
        for (i in 0 until legs.length()) {
            val leg = legs.getJSONObject(i).optJSONArray("points") ?: return null
            for (j in 0 until leg.length()) leg.getJSONObject(j).let { points += it.getDouble("latitude") to it.getDouble("longitude") }
            if (i == 0) nextStop = points.lastIndex
        }
        if (nextStop < 1) return null
        val sections = route.optJSONArray("sections")
        val limits = (0 until (sections?.length() ?: 0)).mapNotNull { i ->
            val s = sections!!.getJSONObject(i)
            // Bez liczby (brak danych albo brak ograniczenia) nie pokazujemy znaku
            val kmh = s.optDouble("maxSpeedLimitInKmh")
            if (s.optString("sectionType") != "SPEED_LIMIT" || kmh.isNaN() || kmh !in 5.0..200.0) null
            else SpeedLimitSection(s.optInt("startPointIndex"), s.optInt("endPointIndex"), kmh.roundToInt())
        }
        return RoadPath(points, nextStop, limits)
    }

    /**
     * O ile ruch wydłuża przejazd względem pustej drogi. Samo `trafficDelayInSeconds` liczy tylko zgłoszone
     * zatory i bywa zerem mimo wolniejszej jazdy.
     */
    internal fun delay(summary: JSONObject): Int {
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
            val result = TrafficTravelTimes.estimate(key, lat!! to lon!!, next, heading = heading(live))
            if (wanted == next) _eta.value = result
        }
    }
}

/** Kierunek jest wiarygodny dopiero w ruchu. */
private fun heading(live: LiveTrackingState): Int? =
    if (live.currentSpeedKmh > 10 && live.currentBearing != 0f) Math.floorMod(live.currentBearing.roundToInt(), 360) else null

/** Ta sama kolejność, ale zaczynając od [first]; pominięte wcześniej punkty trafiają na koniec. */
fun <T> List<T>.startingFrom(first: T): List<T> {
    val index = indexOf(first)
    return if (index <= 0) this else drop(index) + take(index)
}
