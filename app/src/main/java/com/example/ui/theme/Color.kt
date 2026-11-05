package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Paleta marki "Dziennik Tras": głęboki indygo + neutralne, chłodne szarości.

// Indygo (kolor główny)
val Indigo50 = Color(0xFFEEF2FF)
val Indigo100 = Color(0xFFE0E7FF)
val Indigo200 = Color(0xFFC7D2FE)
val Indigo300 = Color(0xFFA5B4FC)
val Indigo400 = Color(0xFF818CF8)
val Indigo500 = Color(0xFF6366F1)
val Indigo600 = Color(0xFF4F46E5)
val Indigo700 = Color(0xFF4338CA)
val Indigo800 = Color(0xFF3730A3)
val Indigo900 = Color(0xFF312E81)
val Indigo950 = Color(0xFF1E1B4B)

// Neutralne (chłodne szarości)
val Ink950 = Color(0xFF0A0E17)
val Ink900 = Color(0xFF111725)
val Ink850 = Color(0xFF161D2D)
val Ink800 = Color(0xFF1E2638)
val Ink700 = Color(0xFF2B3448)
val Ink600 = Color(0xFF475266)
val Ink500 = Color(0xFF64708A)
val Ink400 = Color(0xFF94A0B8)
val Ink300 = Color(0xFFC3CAD9)
val Ink200 = Color(0xFFDDE2EC)
val Ink100 = Color(0xFFEDF0F6)
val Ink50 = Color(0xFFF6F7FB)

// Kolory znaczeniowe (stan trasy i typy zdarzeń)
val Emerald500 = Color(0xFF10B981)
val Emerald600 = Color(0xFF059669)
val Emerald700 = Color(0xFF047857)
val Amber400 = Color(0xFFFBBF24)
val Amber500 = Color(0xFFF59E0B)
val Amber700 = Color(0xFFB45309)
val Red500 = Color(0xFFEF4444)
val Red600 = Color(0xFFDC2626)
val Sky400 = Color(0xFF38BDF8)
val Sky600 = Color(0xFF0284C7)
val Violet500 = Color(0xFF8B5CF6)
val Violet600 = Color(0xFF7C3AED)

/**
 * Dodatkowe kolory znaczeniowe, których nie ma w Material 3.
 * Każdy ma wersję główną (np. ikona, tekst) oraz delikatne tło (container).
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
    val heroGradient: Brush,
    val heroContent: Color,
    val heroContentMuted: Color,
    val cardBorder: Color,
)

val LightAppColors = AppColors(
    success = Emerald600,
    successContainer = Color(0xFFE7F8F1),
    warning = Amber700,
    warningContainer = Color(0xFFFFF4DE),
    danger = Red600,
    dangerContainer = Color(0xFFFDECEC),
    info = Sky600,
    infoContainer = Color(0xFFE6F4FC),
    place = Violet600,
    placeContainer = Color(0xFFF1EBFE),
    heroGradient = Brush.linearGradient(listOf(Indigo950, Indigo800, Indigo600)),
    heroContent = Color.White,
    heroContentMuted = Indigo200,
    cardBorder = Ink200,
)

val DarkAppColors = AppColors(
    success = Color(0xFF34D399),
    successContainer = Color(0xFF0E2A22),
    warning = Amber400,
    warningContainer = Color(0xFF2E2310),
    danger = Color(0xFFF87171),
    dangerContainer = Color(0xFF2E1517),
    info = Sky400,
    infoContainer = Color(0xFF0E2433),
    place = Color(0xFFA78BFA),
    placeContainer = Color(0xFF221A3A),
    heroGradient = Brush.linearGradient(listOf(Color(0xFF14123A), Indigo900, Color(0xFF3B37A8))),
    heroContent = Color.White,
    heroContentMuted = Indigo200,
    cardBorder = Ink700,
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** Kolory znaczników członków grupy (każda osoba dostaje stały kolor). */
val MemberColors = listOf(
    Color(0xFF4F46E5), // indygo
    Color(0xFF059669), // szmaragd
    Color(0xFFDB2777), // róż
    Color(0xFFD97706), // bursztyn
    Color(0xFF0284C7), // błękit
    Color(0xFF7C3AED), // fiolet
    Color(0xFFDC2626), // czerwień
    Color(0xFF0D9488), // morski
)

