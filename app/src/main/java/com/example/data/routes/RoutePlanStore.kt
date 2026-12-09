package com.example.data.routes

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Trasa wybrana na dziś i ustawienia automatycznego zaliczania punktów. */
data class RoutePlan(
    val activeGroupId: Long? = null,
    val radiusMeters: Int = RoutePlanStore.DEFAULT_RADIUS_M,
    /** Zaliczaj punkt dopiero po zatrzymaniu (a nie przy przejeździe obok). */
    val requireStop: Boolean = false
)

/** Ustawienia planu dnia zapisane w telefonie; wspólne dla ekranu i usługi śledzenia. */
object RoutePlanStore {
    const val DEFAULT_RADIUS_M = 20
    val RADIUS_OPTIONS = listOf(15, 20, 30, 50)

    private const val PREFS = "route_plan"
    private const val KEY_GROUP = "active_group_id"
    private const val KEY_RADIUS = "radius_m"
    private const val KEY_REQUIRE_STOP = "require_stop"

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

    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _plan.value = RoutePlan(
            activeGroupId = p.getLong(KEY_GROUP, -1L).takeIf { it > 0 },
            radiusMeters = p.getInt(KEY_RADIUS, DEFAULT_RADIUS_M),
            requireStop = p.getBoolean(KEY_REQUIRE_STOP, false)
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
            .apply()
    }
}
