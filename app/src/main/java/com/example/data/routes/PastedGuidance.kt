package com.example.data.routes

import android.content.Context
import com.example.data.model.PlaceEntity
import com.example.data.repository.PhotoLocationData
import com.example.data.traffic.startingFrom
import org.json.JSONArray
import org.json.JSONObject

/**
 * Adresy wklejone przez kierowcę na dziś. Dopisują się do trwającego dnia i trasy wybranej w zakładce Trasy
 * (wspólny licznik i jeden wpis w Historii), a karta „Prowadzenie punkt po punkcie” prowadzi tylko po nich.
 * Zapisana trasa w bazie adresów się nie zmienia, a do historii dnia trafiają punkty faktycznie odwiedzone.
 */
data class PastedGuidance(
    /** Identyfikatory są ujemne, żeby nie myliły się z miejscami z bazy. */
    val stops: List<PlaceEntity>,
    val visitedIds: Set<Long> = emptySet(),
    val currentId: Long? = stops.firstOrNull()?.id,
    /** false = karta zamknięta („Zakończ” albo wszystko odwiedzone); odwiedzone nadal liczą się do dnia. */
    val active: Boolean = true,
    /** Dzień, do którego należą odwiedzone punkty. */
    val dayId: Long? = null,
    /** Wybrany punkt początkowy; null = trasa układana od pozycji GPS. */
    val start: RouteEndpoint? = null,
    /** Wybrany punkt końcowy; null = koniec w ostatnim punkcie. Nie jest przystankiem do zaliczenia. */
    val end: RouteEndpoint? = null
) {
    val currentIndex: Int get() = stops.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    val current: PlaceEntity? get() = stops.getOrNull(currentIndex).takeIf { active }
    val isFinished: Boolean get() = stops.all { it.id in visitedIds }

    /** Ile wklejonych adresów doliczyć do dzisiejszej trasy: odwiedzone i wszystkie. */
    val progress: PastedProgress get() = PastedProgress(visitedIds.size, if (active) stops.size else visitedIds.size)

    fun select(index: Int): PastedGuidance = stops.getOrNull(index)?.let { copy(currentId = it.id) } ?: this

    /** Zalicza bieżący punkt i przechodzi do następnego nieodwiedzonego (po ostatnim wraca do pominiętych). */
    fun visitCurrent(): PastedGuidance {
        val done = current?.let { visitedIds + it.id } ?: visitedIds
        val next = (stops.drop(currentIndex + 1) + stops).firstOrNull { it.id !in done }
        return copy(visitedIds = done, currentId = next?.id ?: currentId, active = next != null)
    }

    /** Kierowca jest już w trasie, więc kolejne adresy układa się od jego pozycji, a nie od punktu początkowego. */
    val underway: Boolean get() = active && visitedIds.isNotEmpty()

    /** Adresy, które czekają na wizytę. */
    val waiting: List<PlaceEntity> get() = stops.filter { it.id !in visitedIds }

    /** Pozycje, które są jeszcze do przejechania: bieżący cel, kolejne czekające adresy i wybrany koniec. */
    fun pointsAhead(): List<Pair<Double, Double>> {
        val target = current ?: return emptyList()
        val rest = stops.startingFrom(target).filter { it.id != target.id && it.id !in visitedIds }
        return (listOf(target) + rest).map { it.latitude to it.longitude } + listOfNotNull(end?.let { it.latitude to it.longitude })
    }

    /** Ustawia czekające punkty w podanej kolejności (identyfikatory); odwiedzone zostają na początku. */
    fun withOrder(ids: List<Long>): PastedGuidance {
        val rank = ids.withIndex().associate { (i, id) -> id to i }
        val ordered = waiting.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
        return copy(stops = stops.filter { it.id in visitedIds } + ordered, currentId = ordered.firstOrNull()?.id ?: currentId)
    }

    /**
     * Dokłada kolejne adresy. Ten sam adres, który jeszcze czeka na wizytę, nie dodaje się drugi raz.
     * Po zamknięciu karty zostają tylko odwiedzone, więc nowe adresy zaczynają od czystej listy.
     */
    fun plus(points: List<PhotoLocationData>): PastedGuidance {
        val kept = if (active) stops else stops.filter { it.id in visitedIds }
        val waiting = kept.filter { it.id !in visitedIds }
        val fresh = points.distinctBy { Triple(it.address, it.latitude, it.longitude) }.filter { p ->
            waiting.none { it.latitude == p.latitude && it.longitude == p.longitude && it.addressDetails == p.address }
        }
        var nextId = (stops.minOfOrNull { it.id } ?: 0L).coerceAtMost(0L)
        val added = fresh.map { p ->
            PlaceEntity(
                id = --nextId, sessionId = 0, latitude = p.latitude, longitude = p.longitude,
                arrivalTimestamp = 0L, departureTimestamp = 0L, durationMinutes = 0L,
                placeName = p.name.ifBlank { p.address }, addressDetails = p.address
            )
        }
        val all = kept + added
        val current = all.firstOrNull { it.id == currentId && it.id !in visitedIds } ?: all.firstOrNull { it.id !in visitedIds }
        return copy(stops = all, currentId = current?.id, active = current != null)
    }

    /** Nowy dzień: odwiedzone wczoraj już się nie liczą, a nieodwiedzone zostają, dopóki karta jest otwarta. */
    fun forDay(newDayId: Long): PastedGuidance? = when {
        dayId == newDayId -> this
        dayId == null -> copy(dayId = newDayId)
        !active -> null
        else -> copy(stops = stops.filter { it.id !in visitedIds }, visitedIds = emptySet(), dayId = newDayId)
    }

    companion object {
        val EMPTY = PastedGuidance(emptyList(), active = false)
        private const val PREFS = "pasted_guidance"
        private const val KEY = "state"
        private const val MAX_AGE_MS = 18 * 3_600_000L

        /** Zapamiętuje adresy i postęp, żeby zamknięcie aplikacji w trasie ich nie skasowało. */
        fun save(context: Context, guidance: PastedGuidance?) {
            val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
            if (guidance != null) {
                val json = JSONObject()
                    .put("saved", System.currentTimeMillis())
                    .put("active", guidance.active)
                    .put("current", guidance.currentId ?: 0L)
                    .put("day", guidance.dayId ?: -1L)
                    .put("start", guidance.start.toJson())
                    .put("end", guidance.end.toJson())
                    .put("visited", JSONArray(guidance.visitedIds.toList()))
                    .put("stops", JSONArray(guidance.stops.map { s ->
                        JSONObject().put("id", s.id).put("name", s.placeName).put("address", s.addressDetails.orEmpty())
                            .put("lat", s.latitude).put("lon", s.longitude)
                    }))
                editor.putString(KEY, json.toString())
            }
            editor.apply()
        }

        /** Odtwarza dzisiejsze adresy albo zwraca null, gdy ich nie było lub są stare. */
        fun restore(context: Context): PastedGuidance? = try {
            val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.let { JSONObject(it) }
            if (json == null || System.currentTimeMillis() - json.getLong("saved") > MAX_AGE_MS) null
            else {
                val stops = json.getJSONArray("stops")
                val visited = json.getJSONArray("visited")
                PastedGuidance(
                    stops = List(stops.length()) { i ->
                        val s = stops.getJSONObject(i)
                        PlaceEntity(
                            id = s.getLong("id"), sessionId = 0, latitude = s.getDouble("lat"), longitude = s.getDouble("lon"),
                            arrivalTimestamp = 0L, departureTimestamp = 0L, durationMinutes = 0L,
                            placeName = s.getString("name"), addressDetails = s.getString("address")
                        )
                    },
                    visitedIds = List(visited.length()) { visited.getLong(it) }.toSet(),
                    currentId = json.getLong("current"),
                    active = json.getBoolean("active"),
                    dayId = json.getLong("day").takeIf { it >= 0 },
                    start = json.endpoint("start"),
                    end = json.endpoint("end")
                )
            }
        } catch (_: org.json.JSONException) {
            null
        }
    }
}

/** Wklejone adresy doliczane do trasy na dziś. */
data class PastedProgress(val visited: Int = 0, val total: Int = 0)
