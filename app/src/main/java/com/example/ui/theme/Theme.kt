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

// Białe panele na mapie, granatowe nagłówki, zielone przyciski i zaznaczenia.
private val LightColorScheme = lightColorScheme(
    primary = Brand600,
    onPrimary = Color.White,
    primaryContainer = Brand50,
    onPrimaryContainer = Brand700,
    inversePrimary = Brand400,
    secondary = Slate600,
    onSecondary = Color.White,
    secondaryContainer = Mist100,
    onSecondaryContainer = Navy900,
    tertiary = Blue600,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE5EEF9),
    onTertiaryContainer = Navy900,
    error = Red600,
    onError = Color.White,
    errorContainer = Color(0xFFFBE6E6),
    onErrorContainer = Color(0xFF6E1014),
    background = Mist,
    onBackground = Navy900,
    surface = Color.White,
    onSurface = Navy900,
    surfaceVariant = Mist100,
    onSurfaceVariant = Slate600,
    surfaceTint = Color.Transparent,
    inverseSurface = Navy850,
    inverseOnSurface = Mist,
    outline = Mist300,
    outlineVariant = Mist200,
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Mist100,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFB),
    surfaceContainer = Mist,
    surfaceContainerHigh = Mist100,
    surfaceContainerHighest = Mist200,
)

private val DarkColorScheme = darkColorScheme(
    primary = Brand400,
    onPrimary = Navy950,
    primaryContainer = Brand950,
    onPrimaryContainer = Brand300,
    inversePrimary = Brand600,
    secondary = Slate400,
    onSecondary = Navy900,
    secondaryContainer = Navy750,
    onSecondaryContainer = Mist,
    tertiary = Blue300,
    onTertiary = Navy950,
    tertiaryContainer = Navy750,
    onTertiaryContainer = Blue300,
    error = Red300,
    onError = Color(0xFF3A0A0E),
    errorContainer = Color(0xFF551A22),
    onErrorContainer = Color(0xFFFFDAD8),
    background = Navy950,
    onBackground = Mist,
    surface = Navy900,
    onSurface = Mist,
    surfaceVariant = Navy800,
    onSurfaceVariant = Slate400,
    surfaceTint = Color.Transparent,
    inverseSurface = Mist,
    inverseOnSurface = Navy900,
    outline = Navy700,
    outlineVariant = Navy750,
    scrim = Color.Black,
    surfaceBright = Navy800,
    surfaceDim = Navy950,
    surfaceContainerLowest = Navy950,
    surfaceContainerLow = Navy900,
    surfaceContainer = Navy900,
    surfaceContainerHigh = Navy850,
    surfaceContainerHighest = Navy800,
)

// Karty i panele z wyraźnym zaokrągleniem; panel wysuwany z dołu ma 24 dp u góry (MapSheetScaffold).
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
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
