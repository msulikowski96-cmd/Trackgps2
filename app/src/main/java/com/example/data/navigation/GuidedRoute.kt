package com.example.data.navigation

import com.example.data.traffic.RoadPath
import com.example.data.traffic.TrafficTravelTimes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

/** Cel wybrany przyciskiem „Nawiguj”; do auta na parkingu idzie się pieszo. */
data class NavTarget(val lat: Double, val lon: Double, val label: String, val walking: Boolean = false)

/** Jedna wskazówka na trasie, np. skręt. */
data class Maneuver(
    /** Kod TomTom, np. TURN_LEFT; lista może się rozszerzać, więc nieznane kody trzeba znosić. */
    val code: String,
    /** Gotowe zdanie po polsku. */
    val message: String,
    /** Zdanie razem z następnym manewrem, gdy leżą blisko siebie. */
    val combined: String?,
    val roundaboutExit: Int?,
    val lat: Double,
    val lon: Double,
    val alongMeters: Double
) {
    val isArrival: Boolean get() = code.startsWith("ARRIVE")
}

/** Zator na trasie; numery punktów jak w [RoadPath.points]. */
data class JamSection(val from: Int, val to: Int, val heavy: Boolean)

/** Trasa do jednego celu ze wskazówkami, korkami i ograniczeniami prędkości. */
class GuidedRoute(
    val path: RoadPath,
    val maneuvers: List<Maneuver>,
    val jams: List<JamSection>,
    val totalSeconds: Int,
    val delaySeconds: Int,
    /** Czas od startu do kolejnych miejsc trasy: metry i sekundy, rosnąco. */
    private val timeline: List<Pair<Double, Double>>
) {
    val lengthMeters: Double get() = path.along.last()

    fun secondsLeft(alongMeters: Double): Int {
        var before = 0.0 to 0.0
        for (point in timeline + (lengthMeters to totalSeconds.toDouble())) {
            if (alongMeters <= point.first) {
                val span = point.first - before.first
                val t = if (span <= 0) 1.0 else ((alongMeters - before.first) / span).coerceIn(0.0, 1.0)
                return (totalSeconds - before.second - t * (point.second - before.second)).toInt().coerceAtLeast(0)
            }
            before = point
        }
        return 0
    }

    sealed interface Result {
        class Found(val route: GuidedRoute) : Result
        /** [retry]: chwilowy kłopot (np. brak internetu), warto spróbować jeszcze raz. */
        class Failed(val reason: String, val retry: Boolean) : Result
    }

    companion object {
        /**
         * Jedno zapytanie TomTom Routing (limit 20 tys. miesięcznie) daje wszystko: drogę, wskazówki, korki i znaki.
         * Wysyłane są same współrzędne, bez nazwy i adresu celu.
         */
        suspend fun find(
            key: String, from: Pair<Double, Double>, target: NavTarget, heading: Int?, io: CoroutineDispatcher = Dispatchers.IO
        ): Result = withContext(io) {
            try {
                val reply = TrafficTravelTimes.fetch(url(key, from, target, heading))
                when (reply.code) {
                    200 -> parse(reply.body)?.let { Result.Found(it) } ?: Result.Failed("TomTom nie podał wskazówek na tej trasie.", false)
                    400 -> Result.Failed("TomTom nie znalazł drogi do tego miejsca.", false)
                    401, 403 -> Result.Failed("TomTom nie przyjął klucza. Sprawdź go w ustawieniach TomTom na mapie.", false)
                    429 -> Result.Failed("Limit zapytań TomTom jest wyczerpany.", false)
                    else -> Result.Failed("Serwer TomTom teraz nie odpowiada (kod ${reply.code}).", true)
                }
            } catch (_: IOException) {
                Result.Failed("Brak połączenia z internetem.", true)
            } catch (_: JSONException) {
                Result.Failed("Nieczytelna odpowiedź TomTom.", true)
            }
        }

        internal fun url(key: String, from: Pair<Double, Double>, target: NavTarget, heading: Int?): String {
            val points = String.format(Locale.US, "%.5f,%.5f:%.5f,%.5f", from.first, from.second, target.lat, target.lon)
            val base = "https://api.tomtom.com/routing/1/calculateRoute/$points/json?key=$key" +
                "&instructionsType=text&language=pl-PL&computeTravelTimeFor=all"
            if (target.walking) return "$base&travelMode=pedestrian"
            return "$base&travelMode=car&traffic=true&sectionType=speedLimit&sectionType=traffic" +
                if (heading != null) "&vehicleHeading=$heading" else ""
        }

        internal fun parse(body: String): GuidedRoute? {
            val route = JSONObject(body).getJSONArray("routes").getJSONObject(0)
            val path = TrafficTravelTimes.path(route) ?: return null
            val list = route.optJSONObject("guidance")?.optJSONArray("instructions") ?: return null
            val timeline = ArrayList<Pair<Double, Double>>()
            val maneuvers = ArrayList<Maneuver>()
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                val along = path.along[item.optInt("pointIndex").coerceIn(0, path.points.lastIndex)]
                if (item.has("travelTimeInSeconds")) timeline += along to item.getDouble("travelTimeInSeconds")
                val code = item.optString("maneuver")
                // „Jedź dalej” i początek trasy to nie manewry; zasłaniałyby najbliższy skręt
                if (code == "DEPART" || code == "FOLLOW") continue
                val point = item.getJSONObject("point")
                maneuvers += Maneuver(
                    code = code,
                    message = item.optString("message").ifBlank { "Jedź dalej" },
                    combined = item.optString("combinedMessage").takeIf { it.isNotBlank() && item.optBoolean("possibleCombineWithNext") },
                    roundaboutExit = item.optInt("roundaboutExitNumber").takeIf { it > 0 },
                    lat = point.getDouble("latitude"),
                    lon = point.getDouble("longitude"),
                    alongMeters = along
                )
            }
            val sections = route.optJSONArray("sections")
            val jams = (0 until (sections?.length() ?: 0)).map { sections!!.getJSONObject(it) }
                // 1 = drobne spowolnienie, 2 = umiarkowane, 3 = duże, 4 = nieznane lub zamknięcie
                .filter { it.optString("sectionType") == "TRAFFIC" && it.optInt("magnitudeOfDelay") >= 2 }
                .map { JamSection(it.optInt("startPointIndex"), it.optInt("endPointIndex").coerceAtMost(path.points.lastIndex), it.optInt("magnitudeOfDelay") >= 3) }
                .filter { it.from < it.to }
            val summary = route.getJSONObject("summary")
            return GuidedRoute(
                path, maneuvers.sortedBy { it.alongMeters }, jams,
                summary.getInt("travelTimeInSeconds"), TrafficTravelTimes.delay(summary), timeline.sortedBy { it.first }
            )
        }
    }
}
