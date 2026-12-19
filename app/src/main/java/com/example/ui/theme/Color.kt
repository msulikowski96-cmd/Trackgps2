package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

// Paleta „Dziennik Tras”: grafit i ciepła biel jak w desce rozdzielczej i papierowym dzienniku,
// jeden akcent – pomarańczowy „sygnał” (nagrywanie trasy, wskazówka licznika).
// Kolorów znaczeniowych używamy oszczędnie: tylko tam, gdzie niosą informację.

// Ciepła biel / kamień (jasne neutralne)
val Paper = Color(0xFFF4F3EF)
val Paper100 = Color(0xFFEBE9E4)
val Paper200 = Color(0xFFDFDCD5)
val Paper300 = Color(0xFFCAC6BD)
val Stone400 = Color(0xFF9C988F)
val Stone500 = Color(0xFF7A766E)
val Stone600 = Color(0xFF5C5952)

// Grafit (ciemne neutralne)
val Graphite700 = Color(0xFF3C3B38)
val Graphite750 = Color(0xFF302F2E)
val Graphite800 = Color(0xFF262628)
val Graphite850 = Color(0xFF1E1E20)
val Graphite900 = Color(0xFF18181A)
val Graphite950 = Color(0xFF111112)

// Sygnał (akcent)
val Signal50 = Color(0xFFFFF0E8)
val Signal300 = Color(0xFFFF9C70)
val Signal400 = Color(0xFFFF7A45)
val Signal500 = Color(0xFFF25C1E)
val Signal600 = Color(0xFFD24B12)
val Signal700 = Color(0xFFA63B0E)
val Signal950 = Color(0xFF2E1408)

// Znaczeniowe – przygaszone, nie „cukierkowe”
val Green600 = Color(0xFF247A4C)
val Green300 = Color(0xFF6FCB97)
val Amber600 = Color(0xFF9E6210)
val Amber300 = Color(0xFFE9B455)
val Red600 = Color(0xFFBF342A)
val Red300 = Color(0xFFF07B71)
val Blue600 = Color(0xFF2B5CA8)
val Blue300 = Color(0xFF8DB4EC)
val Teal600 = Color(0xFF1D6F6C)
val Teal300 = Color(0xFF68C1BC)

// Mapa: trasa w nasyconym niebieskim (odróżnia się od pomarańczowych dróg na kafelkach OSM)
val RouteBlue = Color(0xFF1F5AD6)
val Plum600 = Color(0xFF8A3B6E)

/**
 * Dodatkowe kolory, których nie ma w Material 3.
 * Każdy znaczeniowy ma wersję główną (ikona, tekst) oraz delikatne tło (container).
 */
@Immutable
data class AppColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val place: Color,
    val placeContainer: Color,
    /** Akcent marki: nagrywanie, START, wskazówka licznika. */
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    /** Ciemny panel „deski rozdzielczej” z najważniejszymi liczbami. */
    val hero: Color,
    val heroGradient: Brush,
    val heroContent: Color,
    val heroContentMuted: Color,
    /** Cienkie linie i tła przycisków na panelu. */
    val heroLine: Color,
    val heroControl: Color,
    /** Kolory znaczeniowe czytelne na ciemnym panelu (w obu motywach). */
    val heroAccent: Color,
    val heroSuccess: Color,
    val heroWarning: Color,
    val heroDanger: Color,
    val cardBorder: Color,
    /** Linia trasy na mapie i jej obrys. */
    val route: Color,
    val routeCasing: Color,
    /** Stała, neutralna szarość (np. nieaktywne elementy na mapie, oś wykresu). */
    val neutral: Color,
)

private val LightHero = Graphite900
private val DarkHero = Graphite800

val LightAppColors = AppColors(
    success = Green600,
    successContainer = Color(0xFFE6F2EA),
    warning = Amber600,
    warningContainer = Color(0xFFF8EEDC),
    danger = Red600,
    dangerContainer = Color(0xFFF8E6E4),
    info = Blue600,
    infoContainer = Color(0xFFE7EEF8),
    place = Teal600,
    placeContainer = Color(0xFFE2F0EF),
    accent = Signal500,
    onAccent = Color.White,
    accentContainer = Signal50,
    onAccentContainer = Signal700,
    hero = LightHero,
    heroGradient = SolidColor(LightHero),
    heroContent = Paper,
    heroContentMuted = Stone400,
    heroLine = Color.White.copy(alpha = 0.12f),
    heroControl = Color.White.copy(alpha = 0.08f),
    heroAccent = Signal400,
    heroSuccess = Green300,
    heroWarning = Amber300,
    heroDanger = Red300,
    cardBorder = Paper200,
    route = RouteBlue,
    routeCasing = Color.White,
    neutral = Stone500,
)

val DarkAppColors = AppColors(
    success = Green300,
    successContainer = Color(0xFF16291E),
    warning = Amber300,
    warningContainer = Color(0xFF2E2414),
    danger = Red300,
    dangerContainer = Color(0xFF331A17),
    info = Blue300,
    infoContainer = Color(0xFF17243A),
    place = Teal300,
    placeContainer = Color(0xFF14292A),
    accent = Signal400,
    onAccent = Graphite950,
    accentContainer = Signal950,
    onAccentContainer = Signal300,
    hero = DarkHero,
    heroGradient = SolidColor(DarkHero),
    heroContent = Paper,
    heroContentMuted = Stone400,
    heroLine = Color.White.copy(alpha = 0.10f),
    heroControl = Color.White.copy(alpha = 0.07f),
    heroAccent = Signal400,
    heroSuccess = Green300,
    heroWarning = Amber300,
    heroDanger = Red300,
    cardBorder = Graphite750,
    route = RouteBlue,
    routeCasing = Color.White,
    neutral = Stone400,
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** Kolory znaczników członków grupy (każda osoba dostaje stały, łatwy do odróżnienia kolor). */
val MemberColors = listOf(
    Color(0xFF2B5CA8), // niebieski
    Color(0xFFD24B12), // pomarańczowy
    Color(0xFF247A4C), // zielony
    Color(0xFF8A3B6E), // śliwkowy
    Color(0xFF1D6F6C), // morski
    Color(0xFF9E6210), // musztardowy
    Color(0xFFBF342A), // czerwony
    Color(0xFF4A4A8C), // granatowy
)

/**
 * Kolory nakładek na mapie. Mapy są zawsze jasne (także w trybie ciemnym aplikacji),
 * więc te kolory nie mają wersji ciemnej.
 */
object MapColors {
    val route = RouteBlue
    val routeGlow = RouteBlue.copy(alpha = 0.4f)
    val routeTerrain = Green600
    val routeTerrainGlow = Green600.copy(alpha = 0.4f)
    /** Zaplanowana trasa (linia przerywana) i kierunek do celu. */
    val planned = Graphite700
    val toTarget = Color(0xFF5B8DEF)
    val start = Green600
    val end = Red600
    val location = RouteBlue
    val locationAccuracy = RouteBlue.copy(alpha = 0.2f)
    val idleLocation = Stone600
    val place = Teal600
    val activeTarget = Signal500
    /** Dłuższy postój (> 15 min) i zwykły postój. */
    val longStop = Signal600
    val longStopText = Signal700
    val longStopContainer = Signal50
    val longStopBorder = Signal300
    val stop = Teal600
    val stopText = Color(0xFF145653)
    val stopContainer = Color(0xFFE2F0EF)
    val stopBorder = Teal300
    val waypoint = Signal600
    val waypointText = Signal700
    val waypointSelected = Red600
    val waypointSelectedText = Color(0xFF7E1F18)
    val scaleBar = Graphite900
    val placeholder = Paper100
    val placeholderTerrain = Color(0xFFE6E2D3)
    val live = Green600
    /** Punkt trasy na dziś już zaliczony; strefa zaliczenia wokół punktu. */
    val routeStopVisited = Green600
    val routeStopMissing = Stone400
}

/** Kategorie punktów na trasie – przygaszone, łatwe do odróżnienia (także na mapie). */
object CategoryColors {
    val rest = Green600
    val client = Blue600
    val checkpoint = Teal600
    val fuel = Red600
    val food = Amber600
    val photo = Color(0xFF8A3B6E)
    val note = Blue600
}

/**
 * Kolory ostrzeżeń drogowych: fotoradary, kontrole, wypadki, korki. Używane na jasnej mapie, na kartach
 * i w oknie zgłoszenia, więc mają jeden zestaw dla trybu jasnego i ciemnego.
 */
object HazardColors {
    val speedCamera = Red600
    val police = Blue600
    val accident = Signal500
    val trafficJam = Amber600
    val roadDanger = Plum600

    /** Tło alarmu na ekranie głównym i w trybie jazdy. Zawsze ciemne, bo tekst na nim jest jasny. */
    val alertNormal = Graphite850
    val alertCritical = Color(0xFF3F2A0B)
    val alertSpeeding = Color(0xFF4A1612)
    val alertNormalBorder = Blue300
    val alertCriticalBorder = Amber300
    val alertSpeedingBorder = Red300
    val alertDistance = Graphite950

    fun forType(type: String): Color = when (type) {
        "POLICE_CHECK", "POLICE" -> police
        "SPEED_CAMERA", "AVERAGE_SPEED_ZONE" -> speedCamera
        "ACCIDENT" -> accident
        "TRAFFIC_JAM" -> trafficJam
        else -> roadDanger
    }
}
