package com.example.data.traffic

/**
 * Przezroczyste kafelki TomTom z drogami pokolorowanymi według ruchu, nakładane na mapę OpenStreetMap.
 *
 * Darmowy limit to 200 tys. kafelków na miesiąc, dlatego jeden kafelek 512 px przykrywa cztery kafelki mapy,
 * a obraz odświeża się co [REFRESH_MS].
 */
object TrafficTiles {
    const val REFRESH_MS = 5 * 60_000L
    const val ATTRIBUTION = "Ruch © TomTom"
    private const val MAX_ZOOM = 15

    /** Przybliżenie kafelka z ruchem dla danego przybliżenia mapy. */
    fun zoomFor(mapZoom: Int): Int = (mapZoom - 1).coerceIn(0, MAX_ZOOM)

    /** Numer okresu; gdy się zmienia, kafelki pobierają się od nowa. */
    fun period(now: Long = System.currentTimeMillis()): Long = now / REFRESH_MS

    fun url(key: String, zoom: Int, x: Int, y: Int): String =
        "https://api.tomtom.com/traffic/map/4/tile/flow/relative0/$zoom/$x/$y.png?key=$key&tileSize=512"

    /** Klucz pamięci podręcznej: bez klucza TomTom, za to z okresem, żeby stary ruch nie został na mapie. */
    fun cacheKey(zoom: Int, x: Int, y: Int, period: Long): String = "traffic/$zoom/$x/$y/$period"
}
