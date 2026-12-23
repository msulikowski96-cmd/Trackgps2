package com.example.data.location

import com.example.data.traffic.TrafficConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Podkład mapy TomTom zamiast kafelków OpenStreetMap, na kluczu wklejonym przez użytkownika.
 *
 * Gdy serwer odmówi (klucz bez dostępu, wyczerpany limit), aplikacja przechodzi na starszą mapę TomTom,
 * a potem na OpenStreetMap, i po [RETRY_MS] próbuje od nowa. Mapa nigdy nie zostaje pusta z powodu klucza.
 */
object TomTomMap {

    enum class Source(val attribution: String, val attributionUrl: String) {
        /** Obecna mapa TomTom, zbudowana na danych OpenStreetMap – stąd oba podpisy. */
        ORBIS("©TomTom, ©OpenStreetMap", "https://www.openstreetmap.org/copyright"),
        CLASSIC("©TomTom", "https://www.tomtom.com/legal/en_gb/product-attributions/")
    }

    /** Źródło używane do [retryAt]; null = TomTom odmówił w obu wersjach. */
    data class State(val source: Source? = Source.ORBIS, val retryAt: Long = 0L)

    const val RETRY_MS = 30 * 60_000L
    private const val MAX_ZOOM = 17
    private val REFUSED = setOf(400, 401, 403, 429)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Mapa do pokazania teraz albo null, gdy ma zostać OpenStreetMap. */
    fun source(config: TrafficConfig, now: Long = System.currentTimeMillis()): Source? =
        if (config.mapEnabled) current(now) else null

    private fun current(now: Long): Source? = _state.value.let { if (now >= it.retryAt) Source.ORBIS else it.source }

    /** Odpowiedź serwera inna niż obraz; liczy się tylko odmowa dla właśnie używanej mapy. */
    @Synchronized
    fun report(source: Source, code: Int, now: Long = System.currentTimeMillis()) {
        // Otwarta mapa może jeszcze używać źródła sprzed upływu przerwy, stąd drugie porównanie
        if (code !in REFUSED || (current(now) != source && _state.value.source != source)) return
        _state.value = State(Source.entries.getOrNull(source.ordinal + 1), now + RETRY_MS)
    }

    @Synchronized
    fun reset() { _state.value = State() }

    /** Kafelek 512 px przykrywa cztery kafelki mapy: mniejsze zużycie limitu i czytelniejsze napisy. */
    fun zoomFor(mapZoom: Int): Int = (mapZoom - 1).coerceIn(0, MAX_ZOOM)

    fun url(source: Source, key: String, zoom: Int, x: Int, y: Int): String = when (source) {
        Source.ORBIS ->
            "https://api.tomtom.com/maps/orbis/display/raster/tile/$zoom/$x/$y?apiVersion=2&key=$key&style=street-light&tileSize=512"
        Source.CLASSIC ->
            "https://api.tomtom.com/map/1/tile/basic/main/$zoom/$x/$y.png?key=$key&tileSize=512"
    }

    /** Klucz pamięci podręcznej bez klucza TomTom. */
    fun cacheKey(source: Source, zoom: Int, x: Int, y: Int): String = "tomtom/${source.name}/$zoom/$x/$y"
}
