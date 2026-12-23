package com.example.data.traffic

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ruch na żywo: klucz TomTom użytkownika i to, czy korki są widoczne na mapie. */
data class TrafficConfig(val key: String = "", val showOnMap: Boolean = true) {
    val hasKey: Boolean get() = key.isNotBlank()
    val layerVisible: Boolean get() = hasKey && showOnMap
}

/**
 * Klucz wkleja użytkownik w aplikacji i zostaje on w telefonie: nie ma go w kodzie ani w pliku APK.
 * Bez klucza aplikacja nie łączy się z TomTom.
 */
object TrafficSettings {
    private const val PREFS = "live_traffic"
    private const val KEY = "tomtom_key"
    private const val SHOW = "show_on_map"

    private val _config = MutableStateFlow(TrafficConfig())
    private var loaded = false

    fun config(context: Context): StateFlow<TrafficConfig> {
        ensureLoaded(context)
        return _config.asStateFlow()
    }

    fun setKey(context: Context, key: String) = update(context) { TrafficConfig(key.trim(), showOnMap = true) }

    fun setShowOnMap(context: Context, show: Boolean) = update(context) { it.copy(showOnMap = show) }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (loaded) return
        val p = prefs(context)
        _config.value = TrafficConfig(p.getString(KEY, "").orEmpty(), p.getBoolean(SHOW, true))
        loaded = true
    }

    @Synchronized
    private fun update(context: Context, change: (TrafficConfig) -> TrafficConfig) {
        ensureLoaded(context)
        val next = change(_config.value)
        _config.value = next
        prefs(context).edit().putString(KEY, next.key).putBoolean(SHOW, next.showOnMap).apply()
    }
}
