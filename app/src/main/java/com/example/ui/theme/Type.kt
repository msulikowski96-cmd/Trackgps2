package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

/** Inter (licencja SIL OFL 1.1) – czytelny krój z równymi cyframi, dobry do liczników i statystyk. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
    Font(R.font.inter_extrabold, FontWeight.Black),
)

/**
 * Barlow (licencja SIL OFL 1.1) – krój inspirowany oznakowaniem drogowym. Nagłówki, liczby i etykiety;
 * tekst ciągły zostaje w Inter.
 */
val Barlow = FontFamily(
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
    Font(R.font.barlow_bold, FontWeight.ExtraBold),
    Font(R.font.barlow_bold, FontWeight.Black),
)

/** Cyfry o stałej szerokości – liczby (czas, km) nie "skaczą" przy zmianie wartości. */
const val TabularNumbers = "tnum"

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0, family: FontFamily = Inter) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = if (family == Barlow) TabularNumbers else null,
)

val Typography = Typography(
    displayLarge = style(56, 60, FontWeight.SemiBold, -1.0, Barlow),
    displayMedium = style(48, 52, FontWeight.SemiBold, -0.8, Barlow),
    displaySmall = style(38, 44, FontWeight.SemiBold, -0.5, Barlow),
    headlineLarge = style(32, 38, FontWeight.SemiBold, -0.4, Barlow),
    headlineMedium = style(28, 34, FontWeight.SemiBold, -0.3, Barlow),
    headlineSmall = style(24, 30, FontWeight.SemiBold, -0.2, Barlow),
    titleLarge = style(20, 26, FontWeight.SemiBold, 0.0, Barlow),
    titleMedium = style(16, 22, FontWeight.SemiBold, -0.1),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 17, FontWeight.Normal, 0.1),
    labelLarge = style(14, 20, FontWeight.SemiBold, 0.1),
    labelMedium = style(12, 16, FontWeight.Medium, 0.2),
    labelSmall = style(11, 14, FontWeight.SemiBold, 0.8, Barlow),
)
