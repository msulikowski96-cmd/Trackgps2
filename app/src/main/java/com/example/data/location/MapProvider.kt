package com.example.data.location

import com.example.BuildConfig

/**
 * Źródło map i adresów. Dane zawsze pochodzą z OpenStreetMap.
 *
 * - Z kluczem MAPTILER_KEY (wersja do Sklepu Play): kafelki i wyszukiwanie adresów z serwerów
 *   MapTiler, które pozwalają na użycie w aplikacjach.
 * - Bez klucza: publiczne serwery OSM (tile.openstreetmap.org, Nominatim) – tylko do
 *   prywatnego użytku, zgodnie z ich zasadami.
 */
object MapProvider {

    /** STREETS – szczegółowa, CALM – jasna i spokojna (mapa grupy), TERRAIN – terenowa. */
    enum class Style { STREETS, CALM, TERRAIN }

    private val mapTilerKey: String get() = BuildConfig.MAPTILER_KEY

    val usesMapTiler: Boolean get() = mapTilerKey.isNotBlank()

    fun tileUrl(style: Style, zoom: Int, x: Int, y: Int): String = if (usesMapTiler) {
        val map = when (style) {
            Style.STREETS -> "streets-v2"
            Style.CALM -> "streets-v2-light"
            Style.TERRAIN -> "outdoor-v2"
        }
        "https://api.maptiler.com/maps/$map/256/$zoom/$x/$y.png?key=$mapTilerKey"
    } else {
        when (style) {
            // CALM bez klucza = zwykłe kafelki OSM przygaszone filtrem w aplikacji
            Style.STREETS, Style.CALM -> "https://tile.openstreetmap.org/$zoom/$x/$y.png"
            Style.TERRAIN -> "https://a.tile.opentopomap.org/$zoom/$x/$y.png"
        }
    }

    fun attribution(style: Style): String = when {
        usesMapTiler -> "© MapTiler © OpenStreetMap"
        style == Style.TERRAIN -> "© OpenStreetMap, SRTM | © OpenTopoMap"
        else -> "© OpenStreetMap"
    }

    val attributionUrl: String
        get() = if (usesMapTiler) "https://www.maptiler.com/copyright/" else "https://www.openstreetmap.org/copyright"

    // --- Geokodowanie MapTiler ---

    fun reverseGeocodeUrl(lat: Double, lon: Double): String =
        "https://api.maptiler.com/geocoding/" +
            String.format(java.util.Locale.US, "%.6f,%.6f", lon, lat) +
            ".json?key=$mapTilerKey&language=pl&limit=1"

    fun searchUrl(query: String): String =
        "https://api.maptiler.com/geocoding/" + android.net.Uri.encode(query) +
            ".json?key=$mapTilerKey&language=pl&limit=1"
}
