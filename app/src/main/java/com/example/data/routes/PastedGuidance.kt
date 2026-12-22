package com.example.data.routes

import android.content.Context
import com.example.data.model.PlaceEntity
import com.example.data.navigation.RouteOptimizer

/**
 * Prowadzenie po adresach wklejonych przez kierowcę (karta „Prowadzenie punkt po punkcie”). Działa obok
 * trasy wybranej w zakładce Trasy i nie zmienia historii dnia: kolejność i postęp są tylko tutaj,
 * a do historii trafiają wyłącznie punkty faktycznie odwiedzone.
 */
data class PastedGuidance(
    /** Zapisana trasa (w Historii), z której pochodzą punkty. */
    val routeId: Long,
    val stops: List<PlaceEntity>,
    val visitedIds: Set<Long> = emptySet(),
    val currentId: Long? = stops.firstOrNull()?.id
) {
    val currentIndex: Int get() = stops.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    val current: PlaceEntity? get() = stops.getOrNull(currentIndex)
    val isFinished: Boolean get() = stops.all { it.id in visitedIds }

    fun select(index: Int): PastedGuidance = stops.getOrNull(index)?.let { copy(currentId = it.id) } ?: this

    /** Zalicza bieżący punkt i przechodzi do następnego nieodwiedzonego (po ostatnim wraca do pominiętych). */
    fun visitCurrent(): PastedGuidance {
        val done = current?.let { visitedIds + it.id } ?: visitedIds
        val next = (stops.drop(currentIndex + 1) + stops).firstOrNull { it.id !in done }
        return copy(visitedIds = done, currentId = next?.id ?: currentId)
    }

    /** Układa pozostałe punkty od podanej pozycji; odwiedzone zostają na początku. */
    fun reorderFrom(latitude: Double, longitude: Double, end: RouteEndpoint? = null): PastedGuidance {
        val (done, left) = stops.partition { it.id in visitedIds }
        val ordered = RouteOptimizer.optimizePlaces(left, latitude, longitude, end?.latitude, end?.longitude).orderedPlaces
        return copy(stops = done + ordered, currentId = ordered.firstOrNull()?.id ?: currentId)
    }

    companion object {
        private const val PREFS = "pasted_guidance"
        private const val MAX_AGE_MS = 18 * 3_600_000L

        /** Zapamiętuje postęp, żeby zamknięcie aplikacji w trasie go nie skasowało. */
        fun save(context: Context, guidance: PastedGuidance?) {
            val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
            if (guidance != null) {
                editor.putLong("route", guidance.routeId)
                    .putString("order", guidance.stops.joinToString(",") { it.id.toString() })
                    .putString("visited", guidance.visitedIds.joinToString(","))
                    .putLong("current", guidance.currentId ?: -1L)
                    .putLong("saved", System.currentTimeMillis())
            }
            editor.apply()
        }

        /** Odtwarza trwające prowadzenie albo zwraca null, gdy go nie było, jest stare lub trasę usunięto. */
        suspend fun restore(context: Context, loadStops: suspend (Long) -> List<PlaceEntity>): PastedGuidance? {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val routeId = prefs.getLong("route", -1L)
            if (routeId < 0 || System.currentTimeMillis() - prefs.getLong("saved", 0L) > MAX_AGE_MS) return null
            fun ids(key: String) = prefs.getString(key, "").orEmpty().split(",").mapNotNull { it.toLongOrNull() }
            val byId = loadStops(routeId).associateBy { it.id }
            val stops = ids("order").mapNotNull { byId[it] }
            val guidance = PastedGuidance(routeId, stops, ids("visited").toSet(), prefs.getLong("current", -1L))
            return guidance.takeIf { stops.isNotEmpty() && !it.isFinished }
        }
    }
}
