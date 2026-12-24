package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

// Paleta „Dziennik Tras”: granat i biel jak w nawigacji samochodowej, zielony dla trasy i głównych przycisków.
// Kolorów znaczeniowych (bursztyn, czerwień, niebieski) używamy oszczędnie: tylko tam, gdzie niosą informację.

// Chłodna biel (jasne neutralne)
val Mist = Color(0xFFF1F5F7)
val Mist100 = Color(0xFFE9EFF2)
val Mist200 = Color(0xFFDFE6EB)
val Mist300 = Color(0xFFC3CED6)
val Slate400 = Color(0xFF9FB2BE)
val Slate500 = Color(0xFF6B808F)
val Slate600 = Color(0xFF526775)

// Granat (ciemne neutralne, panele na mapie)
val Navy700 = Color(0xFF2F4F65)
val Navy750 = Color(0xFF234055)
val Navy800 = Color(0xFF1A3447)
val Navy850 = Color(0xFF132B3D)
val Navy900 = Color(0xFF0D2233)
val Navy950 = Color(0xFF081824)

// Zieleń trasy: główny przycisk, zaznaczenie, trasa na mapie, zaliczone punkty
val Brand50 = Color(0xFFE2F3ED)
val Brand300 = Color(0xFF8FD8C3)
val Brand400 = Color(0xFF19D3A2)
val Brand500 = Color(0xFF00A878)
val Brand600 = Color(0xFF00835F)
val Brand700 = Color(0xFF00614A)
val Brand950 = Color(0xFF0C3B37)

// Pomarańczowy tylko na mapie: dłuższe postoje, wypadki
val Orange50 = Color(0xFFFFF1E6)
val Orange300 = Color(0xFFFFB27A)
val Orange500 = Color(0xFFEE6C14)
val Orange600 = Color(0xFFC4530A)
val Orange700 = Color(0xFF943E08)

// Znaczeniowe
val Green600 = Brand600
val Green300 = Color(0xFF5FDDB8)
val Amber600 = Color(0xFF8F5B00)
val Amber500 = Color(0xFFF0A020)
val Amber300 = Color(0xFFFFC45E)
val Red600 = Color(0xFFC9252D)
val Red300 = Color(0xFFFF8F89)
val Blue600 = Color(0xFF1F62B0)
val Blue500 = Color(0xFF1F6FEB)
val Blue300 = Color(0xFF8DBBF2)
val Steel600 = Color(0xFF3B6F94)
val Steel300 = Color(0xFF9CC3DE)

// Trasa na mapie. Własna pozycja jest niebieska, żeby odróżniała się od trasy.
val RouteGreen = Color(0xFF009B6E)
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
    /** Akcent marki: nagrywanie, START, główne przyciski. */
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

private val LightHero = Navy900
private val DarkHero = Navy850

val LightAppColors = AppColors(
    success = Green600,
    successContainer = Color(0xFFE2F3ED),
    warning = Amber600,
    warningContainer = Color(0xFFFDF1DA),
    danger = Red600,
    dangerContainer = Color(0xFFFBE6E6),
    info = Blue600,
    infoContainer = Color(0xFFE5EEF9),
    place = Steel600,
    placeContainer = Color(0xFFE4EEF5),
    accent = Brand600,
    onAccent = Color.White,
    accentContainer = Brand50,
    onAccentContainer = Brand700,
    hero = LightHero,
    heroGradient = SolidColor(LightHero),
    heroContent = Color.White,
    heroContentMuted = Slate400,
    heroLine = Color.White.copy(alpha = 0.12f),
    heroControl = Color.White.copy(alpha = 0.08f),
    heroAccent = Brand400,
    heroSuccess = Green300,
    heroWarning = Amber300,
    heroDanger = Red300,
    cardBorder = Mist200,
    route = RouteGreen,
    routeCasing = Color.White,
    neutral = Slate500,
)

val DarkAppColors = AppColors(
    success = Green300,
    successContainer = Color(0xFF0C3B37),
    warning = Amber300,
    warningContainer = Color(0xFF3A2E14),
    danger = Red300,
    dangerContainer = Color(0xFF40202A),
    info = Blue300,
    infoContainer = Color(0xFF18345A),
    place = Steel300,
    placeContainer = Color(0xFF1C3C52),
    accent = Brand400,
    onAccent = Navy950,
    accentContainer = Brand950,
    onAccentContainer = Brand300,
    hero = DarkHero,
    heroGradient = SolidColor(DarkHero),
    heroContent = Color.White,
    heroContentMuted = Slate400,
    heroLine = Color.White.copy(alpha = 0.10f),
    heroControl = Color.White.copy(alpha = 0.07f),
    heroAccent = Brand400,
    heroSuccess = Green300,
    heroWarning = Amber300,
    heroDanger = Red300,
    cardBorder = Navy750,
    route = RouteGreen,
    routeCasing = Color.White,
    neutral = Slate400,
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** Kolory znaczników członków grupy (każda osoba dostaje stały, łatwy do odróżnienia kolor). */
val MemberColors = listOf(
    Color(0xFF1F62B0), // niebieski
    Color(0xFFC4530A), // pomarańczowy
    Color(0xFF00835F), // zielony
    Color(0xFF8A3B6E), // śliwkowy
    Color(0xFF3B6F94), // stalowy
    Color(0xFF8F5B00), // musztardowy
    Color(0xFFC9252D), // czerwony
    Color(0xFF5A4FB0), // fioletowy
)

/**
 * Kolory nakładek na mapie. Mapy są zawsze jasne (także w trybie ciemnym aplikacji),
 * więc te kolory nie mają wersji ciemnej.
 */
object MapColors {
    val route = RouteGreen
    val routeGlow = RouteGreen.copy(alpha = 0.4f)
    val routeTerrain = Green600
    val routeTerrainGlow = Green600.copy(alpha = 0.4f)
    /** Zaplanowana trasa (linia przerywana) i kierunek do celu. */
    val planned = Brand500
    val toTarget = Brand300
    /** Droga przed nami wyznaczona ulicami; inna niż zielony ślad już przejechanej trasy. */
    val roadAhead = Navy700
    val roadLater = Navy700.copy(alpha = 0.45f)
    val start = Green600
    val end = Red600
    val location = Blue500
    val locationAccuracy = Blue500.copy(alpha = 0.2f)
    val idleLocation = Slate600
    val place = Steel600
    val activeTarget = Brand600
    /** Dłuższy postój (> 15 min) i zwykły postój. */
    val longStop = Orange600
    val longStopText = Orange700
    val longStopContainer = Orange50
    val longStopBorder = Orange300
    val stop = Steel600
    val stopText = Color(0xFF24506E)
    val stopContainer = Color(0xFFE4EEF5)
    val stopBorder = Steel300
    val waypoint = Orange600
    val waypointText = Orange700
    val waypointSelected = Red600
    val waypointSelectedText = Color(0xFF7E1F18)
    val scaleBar = Navy900
    val placeholder = Mist100
    val placeholderTerrain = Color(0xFFE3E6D8)
    val live = Green600
    /** Punkt trasy na dziś już zaliczony; strefa zaliczenia wokół punktu. */
    val routeStopVisited = Green600
    val routeStopMissing = Slate400
    /** Kółko z numerem punktu, którego jeszcze nie zaliczono. */
    val stopNumber = Navy900
    /** Pasek całej trasy przy krawędzi mapy: przejechane, przed nami, korek. */
    val spineDone = Slate400
    val spineAhead = Brand300
    val spineJam = Amber500
}

/** Kategorie punktów na trasie – przygaszone, łatwe do odróżnienia (także na mapie). */
object CategoryColors {
    val rest = Green600
    val client = Blue600
    val checkpoint = Steel600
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
    val accident = Orange500
    val trafficJam = Amber600
    val roadDanger = Plum600
    val roadClosed = Red600
    val roadWorks = Orange600

    fun forIncident(kind: com.example.data.traffic.RoadIncident.Kind): Color = when (kind) {
        com.example.data.traffic.RoadIncident.Kind.ACCIDENT -> accident
        com.example.data.traffic.RoadIncident.Kind.ROAD_CLOSED -> roadClosed
        com.example.data.traffic.RoadIncident.Kind.LANE_CLOSED, com.example.data.traffic.RoadIncident.Kind.ROAD_WORKS -> roadWorks
        else -> roadDanger
    }

    /** Tło alarmu na ekranie głównym i w trybie jazdy. Zawsze ciemne, bo tekst na nim jest jasny. */
    val alertNormal = Navy850
    val alertCritical = Color(0xFF45310A)
    val alertSpeeding = Color(0xFF551319)
    val alertNormalBorder = Blue300
    val alertCriticalBorder = Amber300
    val alertSpeedingBorder = Red300
    val alertDistance = Navy950

    fun forType(type: String): Color = when (type) {
        "POLICE_CHECK", "POLICE" -> police
        "SPEED_CAMERA", "AVERAGE_SPEED_ZONE" -> speedCamera
        "ACCIDENT" -> accident
        "TRAFFIC_JAM" -> trafficJam
        else -> roadDanger
    }
}
