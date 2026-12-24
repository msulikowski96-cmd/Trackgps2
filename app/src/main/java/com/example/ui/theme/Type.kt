package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

/** Red Hat Text (licencja SIL OFL 1.1) – tekst ciągły, przyciski, etykiety. */
val TextFont = FontFamily(
    Font(R.font.redhat_text_regular, FontWeight.Normal),
    Font(R.font.redhat_text_medium, FontWeight.Medium),
    Font(R.font.redhat_text_semibold, FontWeight.SemiBold),
    Font(R.font.redhat_text_bold, FontWeight.Bold),
    Font(R.font.redhat_text_bold, FontWeight.ExtraBold),
    Font(R.font.redhat_text_bold, FontWeight.Black),
)

/** Red Hat Display (licencja SIL OFL 1.1) – nagłówki i liczby, czytelne z daleka na uchwycie w aucie. */
val DisplayFont = FontFamily(
    Font(R.font.redhat_display_medium, FontWeight.Medium),
    Font(R.font.redhat_display_semibold, FontWeight.SemiBold),
    Font(R.font.redhat_display_bold, FontWeight.Bold),
    Font(R.font.redhat_display_extrabold, FontWeight.ExtraBold),
    Font(R.font.redhat_display_extrabold, FontWeight.Black),
)

/** Cyfry o stałej szerokości – liczby (czas, km) nie "skaczą" przy zmianie wartości. */
const val TabularNumbers = "tnum"

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0, family: FontFamily = TextFont) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = TabularNumbers,
)

val Typography = Typography(
    displayLarge = style(56, 60, FontWeight.Bold, -1.0, DisplayFont),
    displayMedium = style(48, 52, FontWeight.Bold, -0.8, DisplayFont),
    displaySmall = style(38, 44, FontWeight.Bold, -0.5, DisplayFont),
    headlineLarge = style(32, 38, FontWeight.Bold, -0.4, DisplayFont),
    headlineMedium = style(28, 34, FontWeight.Bold, -0.3, DisplayFont),
    headlineSmall = style(24, 30, FontWeight.Bold, -0.2, DisplayFont),
    titleLarge = style(20, 26, FontWeight.Bold, 0.0, DisplayFont),
    titleMedium = style(16, 22, FontWeight.Bold, 0.0, DisplayFont),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(15, 20, FontWeight.SemiBold),
    labelMedium = style(12, 16, FontWeight.Medium, 0.1),
    labelSmall = style(11, 15, FontWeight.Medium, 0.1),
)
