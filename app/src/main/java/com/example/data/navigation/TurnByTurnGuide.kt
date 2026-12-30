package com.example.data.navigation

import com.example.data.traffic.RoadPath
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt

/** Odczyt GPS; [bearing] tylko w ruchu, bo na postoju jest przypadkowy. */
data class NavFix(val lat: Double, val lon: Double, val speedKmh: Double = 0.0, val bearing: Float? = null, val accuracy: Float = 10f)

data class NavState(
    val target: NavTarget,
    val phase: Phase = Phase.WAITING_FOR_GPS,
    val route: GuidedRoute? = null,
    /** Pozycja przyciągnięta do drogi, gdy auto nią jedzie. */
    val fix: NavFix? = null,
    val segment: Int = 0,
    val next: Maneuver? = null,
    val metersToNext: Double = 0.0,
    /** Manewr zaraz po najbliższym. */
    val afterNext: Maneuver? = null,
    val metersLeft: Double = 0.0,
    val secondsLeft: Int = 0,
    val speedLimit: Int? = null,
    /** Kłopot do pokazania; gdy [route] jest znana, prowadzenie trwa dalej. */
    val problem: String? = null
) {
    enum class Phase { WAITING_FOR_GPS, SEARCHING, DRIVING, ARRIVED, FAILED }
}

/**
 * Prowadzenie skręt po skręcie do jednego celu. Dostaje kolejne odczyty GPS i sam decyduje, co powiedzieć,
 * kiedy policzyć nową trasę po zjechaniu z drogi i kiedy odświeżyć korki.
 */
class TurnByTurnGuide(
    target: NavTarget,
    private val key: String,
    private val scope: CoroutineScope,
    private val say: (String) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _state = MutableStateFlow(NavState(target))
    val state: StateFlow<NavState> = _state.asStateFlow()

    private var raw: NavFix? = null
    private var along = 0.0
    private var offRouteFixes = 0
    private var asking = false
    private var lastRequestAt = 0L
    private var nextRequestAt = 0L
    private var requestedFrom: NavFix? = null
    /** Zapowiedziane już manewry (miejsce i etap) – przeżywają odświeżenie trasy, żeby się nie powtarzać. */
    private val said = HashSet<String>()

    fun onFix(fix: NavFix) {
        val phase = _state.value.phase
        if (phase == NavState.Phase.ARRIVED) return
        raw = fix
        val route = _state.value.route
        if (route == null) {
            _state.value = _state.value.copy(fix = fix)
            if (phase != NavState.Phase.FAILED) request(NavState.Phase.SEARCHING)
            return
        }
        follow(route, fix)
    }

    /** Przycisk „Spróbuj ponownie”. */
    fun retry() {
        nextRequestAt = 0L
        _state.value = _state.value.copy(phase = NavState.Phase.WAITING_FOR_GPS, problem = null)
        if (raw != null) request(NavState.Phase.SEARCHING)
    }

    fun fail(reason: String) {
        if (_state.value.route == null) _state.value = _state.value.copy(phase = NavState.Phase.FAILED, problem = reason)
    }

    private fun follow(route: GuidedRoute, fix: NavFix) {
        val target = _state.value.target
        val tolerance = maxOf(RoadPath.ON_ROAD_METERS, fix.accuracy * 1.5)
        val close = route.path.matchNear(fix.lat, fix.lon, along)
        // Po tunelu GPS wraca daleko przed ostatnim miejscem; drugi taki odczyt z rzędu szuka dalej na trasie
        val near = if ((close == null || close.offMeters > tolerance) && offRouteFixes > 0)
            route.path.matchNear(fix.lat, fix.lon, along, ahead = TUNNEL_METERS)?.takeIf { it.offMeters <= tolerance } ?: close else close
        val onRoad = near != null && near.offMeters <= tolerance
        val wrongWay = onRoad && !target.walking && fix.speedKmh > 15 && fix.bearing != null &&
            abs(turn(bearingOf(route.path, near!!.segment), fix.bearing)) > 120f

        if (onRoad && !wrongWay) {
            offRouteFixes = 0
            along = near!!.alongMeters
        } else {
            offRouteFixes++
        }
        val left = (route.lengthMeters - along).coerceAtLeast(0.0)
        val following = offRouteFixes < OFF_ROUTE_FIXES
        val direct = RouteOptimizer.calculateDistanceMeters(fix.lat, fix.lon, target.lat, target.lon)
        if ((following && left < ARRIVAL_METERS) || direct < ARRIVAL_METERS) {
            val message = route.maneuvers.lastOrNull { it.isArrival }?.message
            _state.value = _state.value.copy(
                phase = NavState.Phase.ARRIVED, fix = fix, metersLeft = 0.0, secondsLeft = 0, next = null, afterNext = null, problem = null
            )
            say(message ?: "Jesteś na miejscu")
            return
        }

        val index = route.maneuvers.indexOfFirst { it.alongMeters > along + PASSED_METERS }
        val next = route.maneuvers.getOrNull(index)
        val meters = if (next != null) next.alongMeters - along else left
        _state.value = _state.value.copy(
            phase = NavState.Phase.DRIVING,
            // Poza trasą pokazujemy prawdziwe położenie
            fix = if (onRoad && !wrongWay) snapped(route.path, fix, near!!.segment) else fix,
            segment = near?.segment?.takeIf { onRoad } ?: _state.value.segment,
            next = next,
            metersToNext = meters,
            afterNext = route.maneuvers.getOrNull(index + 1)?.takeIf { next != null && it.alongMeters - next.alongMeters < CLOSE_METERS },
            metersLeft = left,
            secondsLeft = route.secondsLeft(along),
            speedLimit = if (onRoad && !target.walking) route.path.limitAt(near) else null
        )
        val moved = requestedFrom?.let { RouteOptimizer.calculateDistanceMeters(it.lat, it.lon, fix.lat, fix.lon) } ?: 0.0
        if (!following) {
            // Auto stojące na placu obok drogi nie pyta w kółko o nową trasę
            if (moved > STANDING_METERS) request(NavState.Phase.DRIVING, offRoute = true)
        } else {
            if (next != null && offRouteFixes == 0) announce(next, meters, fix.speedKmh / 3.6)
            if (!target.walking && moved > REFRESH_METERS && clock() - lastRequestAt > REFRESH_MS) request(NavState.Phase.DRIVING)
        }
    }

    /** Zapowiedź z wyprzedzeniem zależnym od prędkości i druga tuż przed manewrem. */
    private fun announce(next: Maneuver, meters: Double, speed: Double) {
        val walking = _state.value.target.walking
        val nowAt = if (walking) 15.0 else (speed * 6).coerceIn(40.0, 180.0)
        val soonAt = if (walking) 60.0 else (speed * 22).coerceIn(200.0, 900.0)
        // Miejsce zaokrąglone do ok. 10 m, bo po odświeżeniu trasy punkt może się minimalnie przesunąć
        val id = "${(next.lat * 10_000).roundToInt()},${(next.lon * 10_000).roundToInt()}"
        when {
            meters <= nowAt -> if (said.add("$id now")) {
                said += listOf("$id soon", "$id far")
                // Przyjazd zapowiada osobny komunikat, gdy auto naprawdę dojedzie
                if (!next.isArrival) say(next.combined ?: next.message)
            }
            meters <= soonAt && meters > nowAt * 1.4 -> if (said.add("$id soon")) {
                said += "$id far"
                say(if (next.isArrival) "${inMeters(meters)} cel podróży" else "${inMeters(meters)} ${lowerFirst(next.message)}")
            }
            speed > 22 && meters in 1500.0..2100.0 -> if (said.add("$id far")) {
                if (!next.isArrival) say("${inMeters(meters)} ${lowerFirst(next.message)}")
            }
        }
    }

    private fun request(phase: NavState.Phase, offRoute: Boolean = false) {
        val from = raw ?: return
        val now = clock()
        if (asking || now < nextRequestAt) return
        asking = true
        lastRequestAt = now
        nextRequestAt = now + GAP_MS
        requestedFrom = from
        _state.value = _state.value.copy(phase = phase)
        val heading = if (from.speedKmh > 10) from.bearing?.let { Math.floorMod(it.roundToInt(), 360) } else null
        scope.launch {
            val result = try {
                GuidedRoute.find(key, from.lat to from.lon, _state.value.target, heading, io)
            } finally {
                asking = false
            }
            when (result) {
                is GuidedRoute.Result.Found -> accept(result.route, offRoute)
                is GuidedRoute.Result.Failed -> {
                    val known = _state.value.route != null
                    if (!result.retry) nextRequestAt = clock() + REFUSED_MS
                    // Bez internetu próbujemy same z siebie, dopóki nie ma trasy; inne kłopoty wymagają decyzji użytkownika
                    val wait = known || result.retry
                    _state.value = _state.value.copy(
                        phase = if (wait) _state.value.phase else NavState.Phase.FAILED,
                        // Nieudane samo odświeżenie korków nie jest warte komunikatu
                        problem = if (known && !offRoute) null else result.reason
                    )
                }
            }
        }
    }

    private fun accept(route: GuidedRoute, offRoute: Boolean) {
        if (_state.value.phase == NavState.Phase.ARRIVED) return
        val first = _state.value.route == null
        along = 0.0
        offRouteFixes = 0
        _state.value = _state.value.copy(phase = NavState.Phase.DRIVING, route = route, segment = 0, problem = null)
        if (first) say("Prowadzę do celu. ${kilometers(route.lengthMeters)}, ${minutes(route.totalSeconds)}")
        else if (offRoute) say("Zmieniam trasę")
        // Auto mogło ujechać kawałek, zanim przyszła odpowiedź
        raw?.let { fix ->
            route.path.match(fix.lat, fix.lon)?.takeIf { it.offMeters <= RoadPath.ON_ROAD_METERS && it.alongMeters < 1_000 }?.let { along = it.alongMeters }
            follow(route, fix)
        }
    }

    private fun snapped(path: RoadPath, fix: NavFix, segment: Int): NavFix {
        val (aLat, aLon) = path.points[segment]
        val (bLat, bLon) = path.points[segment + 1]
        val length = path.along[segment + 1] - path.along[segment]
        val t = if (length <= 0) 0.0 else ((along - path.along[segment]) / length).coerceIn(0.0, 1.0)
        return fix.copy(lat = aLat + t * (bLat - aLat), lon = aLon + t * (bLon - aLon), bearing = bearingOf(path, segment))
    }

    companion object {
        private const val ARRIVAL_METERS = 25.0
        private const val PASSED_METERS = 8.0
        private const val CLOSE_METERS = 300.0
        /** Tyle kolejnych odczytów poza trasą, żeby jeden skok GPS nie zmieniał trasy. */
        private const val OFF_ROUTE_FIXES = 4
        private const val TUNNEL_METERS = 6_000.0
        private const val STANDING_METERS = 30.0
        private const val GAP_MS = 10_000L
        /** Przerwa po odmowie (zły klucz, wyczerpany limit). */
        private const val REFUSED_MS = 5 * 60_000L
        private const val REFRESH_MS = 5 * 60_000L
        private const val REFRESH_METERS = 300.0

        internal fun bearingOf(path: RoadPath, segment: Int): Float {
            val (aLat, aLon) = path.points[segment]
            val (bLat, bLon) = path.points[segment + 1]
            val degrees = Math.toDegrees(atan2((bLon - aLon) * cos(Math.toRadians(aLat)), bLat - aLat))
            return ((degrees + 360) % 360).toFloat()
        }

        /** Najkrótszy obrót z [from] do [to], od -180 do 180 stopni. */
        fun turn(from: Float, to: Float): Float = ((to - from) % 360f + 540f) % 360f - 180f

        internal fun lowerFirst(text: String) = text.replaceFirstChar { it.lowercase() }

        /** „Za 300 metrów”, „Za półtora kilometra” – tak, jak się to mówi. */
        internal fun inMeters(meters: Double): String {
            if (meters < 950) {
                val step = if (meters < 100) 10 else 50
                return "Za ${(meters / step).roundToInt().coerceAtLeast(1) * step} metrów"
            }
            return when (val halves = (meters / 500).roundToInt()) {
                2 -> "Za kilometr"
                3 -> "Za półtora kilometra"
                else -> "Za ${halves / 2}${if (halves % 2 == 1) ",5 kilometra" else " " + plural(halves / 2, "kilometr", "kilometry", "kilometrów")}"
            }
        }

        internal fun kilometers(meters: Double): String {
            if (meters < 950) return "${(meters / 50).roundToInt().coerceAtLeast(1) * 50} metrów"
            val km = (meters / 1000).roundToInt()
            return "$km ${plural(km, "kilometr", "kilometry", "kilometrów")}"
        }

        internal fun minutes(seconds: Int): String {
            val all = (seconds / 60.0).roundToInt().coerceAtLeast(1)
            val hours = all / 60
            val rest = "${all % 60} ${plural(all % 60, "minuta", "minuty", "minut")}"
            if (hours == 0) return rest
            return "$hours ${plural(hours, "godzina", "godziny", "godzin")}" + if (all % 60 > 0) " $rest" else ""
        }

        private fun plural(n: Int, one: String, few: String, many: String) = when {
            n == 1 -> one
            n % 10 in 2..4 && n % 100 !in 12..14 -> few
            else -> many
        }
    }
}
