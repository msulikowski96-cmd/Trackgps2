package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

// Przyciski i zaznaczenia w kolorze grafitu (jak w profesjonalnych narzędziach),
// pomarańczowy akcent tylko tam, gdzie coś „nagrywa” lub wymaga uwagi.
private val LightColorScheme = lightColorScheme(
    primary = Graphite900,
    onPrimary = Paper,
    primaryContainer = Paper100,
    onPrimaryContainer = Graphite900,
    inversePrimary = Paper200,
    secondary = Stone600,
    onSecondary = Color.White,
    secondaryContainer = Paper200,
    onSecondaryContainer = Graphite900,
    tertiary = Signal600,
    onTertiary = Color.White,
    tertiaryContainer = Signal50,
    onTertiaryContainer = Signal700,
    error = Red600,
    onError = Color.White,
    errorContainer = Color(0xFFF8E6E4),
    onErrorContainer = Color(0xFF6E1A14),
    background = Paper,
    onBackground = Graphite900,
    surface = Color.White,
    onSurface = Graphite900,
    surfaceVariant = Paper100,
    onSurfaceVariant = Stone600,
    surfaceTint = Color.Transparent,
    inverseSurface = Graphite850,
    inverseOnSurface = Paper,
    outline = Paper300,
    outlineVariant = Paper200,
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Paper100,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAF9F6),
    surfaceContainer = Paper,
    surfaceContainerHigh = Paper100,
    surfaceContainerHighest = Paper200,
)

private val DarkColorScheme = darkColorScheme(
    primary = Paper,
    onPrimary = Graphite900,
    primaryContainer = Graphite750,
    onPrimaryContainer = Paper,
    inversePrimary = Graphite900,
    secondary = Stone400,
    onSecondary = Graphite900,
    secondaryContainer = Graphite750,
    onSecondaryContainer = Paper,
    tertiary = Signal400,
    onTertiary = Graphite950,
    tertiaryContainer = Signal950,
    onTertiaryContainer = Signal300,
    error = Red300,
    onError = Color(0xFF3A0D09),
    errorContainer = Color(0xFF4A1E19),
    onErrorContainer = Color(0xFFFCD9D5),
    background = Graphite950,
    onBackground = Paper,
    surface = Graphite900,
    onSurface = Paper,
    surfaceVariant = Graphite800,
    onSurfaceVariant = Stone400,
    surfaceTint = Color.Transparent,
    inverseSurface = Paper,
    inverseOnSurface = Graphite900,
    outline = Graphite700,
    outlineVariant = Graphite750,
    scrim = Color.Black,
    surfaceBright = Graphite800,
    surfaceDim = Graphite950,
    surfaceContainerLowest = Graphite950,
    surfaceContainerLow = Graphite900,
    surfaceContainer = Graphite900,
    surfaceContainerHigh = Graphite850,
    surfaceContainerHighest = Graphite800,
)

// Umiarkowane zaokrąglenia – bez „bąbelkowego” wyglądu.
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp),
)

/** Dostęp do dodatkowych kolorów: `MaterialTheme.appColors.success` itd. */
val MaterialTheme.appColors: AppColors
    @Composable get() = LocalAppColors.current

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val appColors = if (darkTheme) DarkAppColors else LightAppColors

    // Ikony paska stanu: ciemne na jasnym tle, jasne na ciemnym.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalAppColors provides appColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content,
        )
    }
}
