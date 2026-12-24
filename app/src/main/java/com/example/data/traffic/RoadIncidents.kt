package com.example.data.traffic

import android.content.Context
import android.util.Log
import com.example.data.model.LiveTrackingState
import com.example.data.navigation.RouteOptimizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

/** Zdarzenie na drodze zgłoszone przez TomTom. */
data class RoadIncident(
    val id: String,
    val kind: Kind,
    /** Przebieg w kierunku jazdy; jeden punkt, gdy zdarzenie nie ma długości. */
    val line: List<Pair<Double, Double>>,
    val description: String = "",
    val from: String = "",
    val to: String = "",
    val delaySeconds: Int = 0
) {
    enum class Kind(val code: Int, val label: String) {
        ACCIDENT(1, "Wypadek"),
        DANGER(3, "Niebezpieczne warunki"),
        LANE_CLOSED(7, "Zamknięty pas"),
        ROAD_CLOSED(8, "Droga zamknięta"),
        ROAD_WORKS(9, "Roboty drogowe"),
        FLOODING(11, "Zalana droga"),
        BROKEN_VEHICLE(14, "Zepsuty pojazd");

        /** Najważniejsze zdarzenia widać także na oddalonej mapie. */
        val major: Boolean get() = this == ACCIDENT || this == ROAD_CLOSED
    }

    val latitude: Double get() = line.first().first
    val longitude: Double get() = line.first().second

    /** Gdzie i co się dzieje, np. „Września – Poznań · opóźnienie 5 min”. */
    val details: String get() = listOfNotNull(
        listOf(from, to).filter { it.isNotBlank() }.distinct().joinToString(" – ").ifBlank { null },
        description.takeIf { it.isNotBlank() && !it.equals(kind.label, ignoreCase = true) },
        (delaySeconds / 60.0).roundToInt().takeIf { it > 0 }?.let { "opóźnienie $it min" }
    ).joinToString(" · ")
}

/** Zdarzenie na naszej trasie; 0 m oznacza, że właśnie przez nie jedziemy. */
data class IncidentAhead(val incident: RoadIncident, val meters: Double)

/**
 * Wypadki, roboty i zamknięte drogi w okolicy (TomTom Traffic Incidents).
 *
 * Darmowy limit to tylko 2,5 tys. zapytań na miesiąc, dlatego pytamy co [FRESH_MS] w ruchu i co [STANDING_MS] na postoju.
 * Telefon i Android Auto korzystają z tej samej pamięci.
 */
object RoadIncidents {
    private const val TAG = "RoadIncidents"
    private const val FRESH_MS = 5 * 60_000L
    private const val STANDING_MS = 20 * 60_000L
    private const val STANDING_METERS = 300.0
    private const val RETRY_MS = 2 * 60_000L
    private const val REFUSED_MS = 30 * 60_000L
    /** Prostokąt ok. 44 × 44 km wokół auta (TomTom przyjmuje do 10 000 km²). */
    private const val HALF_LAT = 0.2
    private const val HALF_LON = 0.32
    private const val FIELDS =
        "{incidents{type,geometry{type,coordinates},properties{id,iconCategory,events{description},from,to,delay}}}"

    private val lock = Mutex()
    private var known: List<RoadIncident> = emptyList()
    private var knownAt: Pair<Double, Double>? = null
    private var knownTime = 0L
    private var nextRequestAt = 0L
    private var lastKey = ""

    suspend fun around(key: String, position: Pair<Double, Double>, now: Long = System.currentTimeMillis()): List<RoadIncident> {
        if (key.isBlank()) return emptyList()
        lock.lock()
        try {
            if (key != lastKey) reset(key)
            val at = knownAt
            if (at != null) {
                val age = now - knownTime
                val moved = RouteOptimizer.calculateDistanceMeters(at.first, at.second, position.first, position.second)
                if (age < FRESH_MS || (age < STANDING_MS && moved < STANDING_METERS)) return known
            }
            if (now >= nextRequestAt) {
                withContext(Dispatchers.IO) { request(key, position, now) }?.let {
                    known = it
                    knownAt = position
                    knownTime = now
                }
            }
            // Stare zdarzenia mogły się już skończyć
            return if (now - knownTime < STANDING_MS) known else emptyList()
        } finally {
            lock.unlock()
        }
    }

    internal fun reset(key: String = "") {
        lastKey = key
        known = emptyList()
        knownAt = null
        knownTime = 0L
        nextRequestAt = 0L
    }

    private fun request(key: String, position: Pair<Double, Double>, now: Long): List<RoadIncident>? = try {
        val reply = TrafficTravelTimes.fetch(url(key, position))
        if (reply.code == 200) parse(reply.body) else {
            Log.w(TAG, "TomTom odpowiedział ${reply.code}")
            nextRequestAt = now + if (reply.code in listOf(401, 403, 429)) REFUSED_MS else RETRY_MS
            null
        }
    } catch (e: IOException) {
        Log.d(TAG, "Brak zdarzeń: ${e.javaClass.simpleName}")
        nextRequestAt = now + RETRY_MS
        null
    } catch (e: JSONException) {
        Log.w(TAG, "Nieczytelna odpowiedź TomTom")
        nextRequestAt = now + RETRY_MS
        null
    }

    internal fun url(key: String, position: Pair<Double, Double>): String {
        val (lat, lon) = position
        val bbox = String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f", lon - HALF_LON, lat - HALF_LAT, lon + HALF_LON, lat + HALF_LAT)
        return "https://api.tomtom.com/traffic/services/5/incidentDetails?key=$key&bbox=$bbox" +
            "&fields=${URLEncoder.encode(FIELDS, "UTF-8")}&language=pl-PL" +
            "&categoryFilter=${RoadIncident.Kind.entries.joinToString(",") { it.code.toString() }}&timeValidityFilter=present"
    }

    internal fun parse(body: String): List<RoadIncident> {
        val all = JSONObject(body).getJSONArray("incidents")
        return (0 until all.length()).mapNotNull { i -> all.optJSONObject(i)?.let(::incident) }
    }

    /** Jedno nietypowe zdarzenie nie może ukryć pozostałych. */
    private fun incident(json: JSONObject): RoadIncident? {
        val p = json.optJSONObject("properties") ?: return null
        val kind = RoadIncident.Kind.entries.firstOrNull { it.code == p.optInt("iconCategory", -1) } ?: return null
        val coordinates = json.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return null
        val line = if (coordinates.opt(0) is JSONArray) {
            (0 until coordinates.length()).mapNotNull { coordinates.optJSONArray(it)?.let(::point) }
        } else listOfNotNull(point(coordinates))
        if (line.isEmpty()) return null
        val events = p.optJSONArray("events")
        val description = (0 until (events?.length() ?: 0)).mapNotNull { events?.optJSONObject(it)?.text("description") }
            .distinct().joinToString(", ")
        return RoadIncident(
            id = p.text("id") ?: "${kind.code}/${line.first()}",
            kind = kind, line = line, description = description,
            from = p.text("from").orEmpty(), to = p.text("to").orEmpty(), delaySeconds = p.optInt("delay")
        )
    }

    /** TomTom podaje najpierw długość geograficzną. */
    private fun point(c: JSONArray): Pair<Double, Double>? {
        val lon = c.optDouble(0)
        val lat = c.optDouble(1)
        return if (lat.isNaN() || lon.isNaN()) null else lat to lon
    }

    private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).trim().ifBlank { null }

    /**
     * Zdarzenia leżące na [path] w kierunku jazdy, z odległością początku i końca od startu trasy.
     * Zamknięta boczna ulica dotyka trasy tylko na skrzyżowaniu, a przeciwna jezdnia biegnie w drugą stronę – te pomijamy.
     */
    internal fun onPath(incidents: List<RoadIncident>, path: RoadPath): List<Triple<RoadIncident, Double, Double>> =
        incidents.mapNotNull { incident ->
            val step = ((incident.line.size - 1) / 8).coerceAtLeast(1)
            val sample = incident.line.filterIndexed { i, _ -> i % step == 0 || i == incident.line.lastIndex }
            val on = sample.mapNotNull { (lat, lon) -> path.match(lat, lon)?.takeIf { it.offMeters <= 25.0 }?.alongMeters }
            when {
                on.isEmpty() || on.size < sample.size * 0.7 -> null
                on.last() < on.first() - 5.0 -> null
                else -> Triple(incident, on.first(), on.last())
            }
        }.sortedBy { it.second }

    /** Pierwsze zdarzenie w zasięgu ostrzegania. */
    internal fun ahead(onPath: List<Triple<RoadIncident, Double, Double>>, match: RoadMatch?): IncidentAhead? {
        if (match == null || match.offMeters > RoadPath.ON_ROAD_METERS) return null
        return onPath.firstOrNull { (_, from, to) -> maxOf(from, to) + 20.0 >= match.alongMeters && from - match.alongMeters <= WARN_METERS }
            ?.let { (incident, from, _) -> IncidentAhead(incident, (from - match.alongMeters).coerceAtLeast(0.0)) }
    }

    const val WARN_METERS = 2000.0
}

/** Śledzi zdarzenia w okolicy i to najbliższe na naszej trasie. */
class IncidentWatch(context: Context, private val scope: CoroutineScope) {
    private val config = TrafficSettings.config(context)
    private val _incidents = MutableStateFlow<List<RoadIncident>>(emptyList())
    val incidents: StateFlow<List<RoadIncident>> = _incidents.asStateFlow()
    private val _ahead = MutableStateFlow<IncidentAhead?>(null)
    val ahead: StateFlow<IncidentAhead?> = _ahead.asStateFlow()

    private var job: Job? = null
    private var matchedFor: Pair<List<RoadIncident>, RoadPath>? = null
    private var onPath: List<Triple<RoadIncident, Double, Double>> = emptyList()

    fun update(live: LiveTrackingState, path: RoadPath?) {
        val lat = live.currentLatitude
        val lon = live.currentLongitude
        val c = config.value
        if (!live.isTrackingActive || live.isPaused || lat == null || lon == null || !c.incidentsEnabled) {
            job?.cancel()
            _incidents.value = emptyList()
            _ahead.value = null
            return
        }
        // Poprzednie sprawdzenie jeszcze trwa – kolejna pozycja przyjdzie za chwilę
        if (job?.isActive == true) return
        job = scope.launch {
            val list = RoadIncidents.around(c.key, lat to lon)
            _incidents.value = list
            if (path == null) {
                _ahead.value = null
                return@launch
            }
            if (matchedFor?.first !== list || matchedFor?.second !== path) {
                onPath = withContext(Dispatchers.Default) { RoadIncidents.onPath(list, path) }
                matchedFor = list to path
            }
            _ahead.value = RoadIncidents.ahead(onPath, path.match(lat, lon))
        }
    }
}
