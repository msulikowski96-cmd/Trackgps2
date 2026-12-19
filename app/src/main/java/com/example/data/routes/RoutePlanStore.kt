package com.example.data.routes

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Adres początkowy albo końcowy trasy: podpis dla użytkownika i pozycja na mapie. */
data class RouteEndpoint(val label: String, val latitude: Double, val longitude: Double)

/** Trasa wybrana na dziś i ustawienia automatycznego zaliczania punktów. */
data class RoutePlan(
    val activeGroupId: Long? = null,
    val radiusMeters: Int = RoutePlanStore.DEFAULT_RADIUS_M,
    /** Zaliczaj punkt dopiero po zatrzymaniu (a nie przy przejeździe obok). */
    val requireStop: Boolean = false,
    /** Skąd zaczyna się trasa (np. dom, baza). Bez niego układanie kolejności startuje z pozycji GPS. */
    val start: RouteEndpoint? = null,
    /** Gdzie trasa się kończy. Bez niego kończy się w ostatnim punkcie. */
    val end: RouteEndpoint? = null
)

/** Ustawienia planu dnia zapisane w telefonie; wspólne dla ekranu i usługi śledzenia. */
object RoutePlanStore {
    const val DEFAULT_RADIUS_M = 20
    val RADIUS_OPTIONS = listOf(15, 20, 30, 50)

    private const val PREFS = "route_plan"
    private const val KEY_GROUP = "active_group_id"
    private const val KEY_RADIUS = "radius_m"
    private const val KEY_REQUIRE_STOP = "require_stop"
    private const val KEY_START = "start"
    private const val KEY_END = "end"

    private val _plan = MutableStateFlow(RoutePlan())
    private var loaded = false

    fun plan(context: Context): StateFlow<RoutePlan> {
        ensureLoaded(context)
        return _plan.asStateFlow()
    }

    fun current(context: Context): RoutePlan {
        ensureLoaded(context)
        return _plan.value
    }

    fun setActiveGroup(context: Context, groupId: Long?) = update(context) { it.copy(activeGroupId = groupId) }

    fun setRadius(context: Context, meters: Int) = update(context) { it.copy(radiusMeters = meters.coerceIn(5, 200)) }

    fun setRequireStop(context: Context, value: Boolean) = update(context) { it.copy(requireStop = value) }

    fun setStart(context: Context, endpoint: RouteEndpoint?) = update(context) { it.copy(start = endpoint) }

    fun setEnd(context: Context, endpoint: RouteEndpoint?) = update(context) { it.copy(end = endpoint) }

    private fun SharedPreferences.readEndpoint(key: String): RouteEndpoint? {
        val label = getString("${key}_label", null) ?: return null
        val lat = getString("${key}_lat", null)?.toDoubleOrNull() ?: return null
        val lon = getString("${key}_lon", null)?.toDoubleOrNull() ?: return null
        return RouteEndpoint(label, lat, lon)
    }

    private fun SharedPreferences.Editor.writeEndpoint(key: String, endpoint: RouteEndpoint?): SharedPreferences.Editor {
        if (endpoint == null) {
            return remove("${key}_label").remove("${key}_lat").remove("${key}_lon")
        }
        return putString("${key}_label", endpoint.label)
            .putString("${key}_lat", endpoint.latitude.toString())
            .putString("${key}_lon", endpoint.longitude.toString())
    }

    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _plan.value = RoutePlan(
            activeGroupId = p.getLong(KEY_GROUP, -1L).takeIf { it > 0 },
            radiusMeters = p.getInt(KEY_RADIUS, DEFAULT_RADIUS_M),
            requireStop = p.getBoolean(KEY_REQUIRE_STOP, false),
            start = p.readEndpoint(KEY_START),
            end = p.readEndpoint(KEY_END)
        )
        loaded = true
    }

    @Synchronized
    private fun update(context: Context, change: (RoutePlan) -> RoutePlan) {
        ensureLoaded(context)
        val next = change(_plan.value)
        _plan.value = next
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_GROUP, next.activeGroupId ?: -1L)
            .putInt(KEY_RADIUS, next.radiusMeters)
            .putBoolean(KEY_REQUIRE_STOP, next.requireStop)
            .writeEndpoint(KEY_START, next.start)
            .writeEndpoint(KEY_END, next.end)
            .apply()
    }
}
