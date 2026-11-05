package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import java.util.Locale
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.TabularNumbers
import com.example.ui.theme.appColors

/**
 * Wspólne elementy wyglądu aplikacji. Ekrany składają się z tych klocków,
 * dzięki czemu odstępy, zaokrąglenia i kolory są wszędzie takie same.
 */

/** Podstawowa karta: białe (lub ciemne) tło, delikatna ramka, bez ciężkiego cienia. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder.copy(alpha = 0.7f))
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, color = color, border = border) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = color, border = border) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

/** Ikona w zaokrąglonym kwadracie w kolorze akcentu. */
@Composable
fun IconBadge(
    icon: ImageVector,
    tint: Color,
    container: Color = tint.copy(alpha = 0.12f),
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .background(container, RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Nagłówek karty: ikona, tytuł, opcjonalny podtytuł i akcja po prawej. */
@Composable
fun CardHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) IconBadge(icon = icon, tint = iconTint)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke(this)
    }
}

/** Nagłówek sekcji na ekranie (poza kartą). */
@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke(this)
    }
}

/** Mała plakietka z tekstem (np. "Na żywo", "12 punktów"). */
@Composable
fun Pill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    container: Color = color.copy(alpha = 0.12f),
    leadingDot: Boolean = false,
    pulsing: Boolean = false,
) {
    Surface(modifier = modifier, shape = CircleShape, color = container) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingDot) PulsingDot(color = color, pulsing = pulsing)
            Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
        }
    }
}

/** Kropka statusu, opcjonalnie "oddychająca". */
@Composable
fun PulsingDot(color: Color, pulsing: Boolean, size: Dp = 8.dp) {
    val transition = rememberInfiniteTransition(label = "dot")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (pulsing) 0.35f else 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dotAlpha",
    )
    Box(contentAlignment = Alignment.Center) {
        if (pulsing) {
            Box(
                Modifier
                    .size(size * 2)
                    .scale(1.6f - pulse * 0.6f)
                    .alpha(pulse * 0.35f)
                    .background(color, CircleShape)
            )
        }
        Box(
            Modifier
                .size(size)
                .background(color, CircleShape)
        )
    }
}

/** Kafelek ze statystyką: etykieta, duża wartość, opcjonalny opis. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    caption: String? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = container) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (icon != null) Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = TabularNumbers),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (caption != null) {
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Liczba z jednostką (np. "38,2" + "km"), z cyframi o stałej szerokości. */
@Composable
fun ValueWithUnit(
    value: String,
    unit: String,
    color: Color,
    unitColor: Color,
    modifier: Modifier = Modifier,
    valueStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleLarge,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(value, style = valueStyle.copy(fontFeatureSettings = TabularNumbers), color = color, maxLines = 1)
        Text(
            " $unit",
            style = MaterialTheme.typography.labelMedium,
            color = unitColor,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 3.dp),
        )
    }
}

@Composable
fun HeroStat(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.appColors
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ValueWithUnit(
            value = value,
            unit = unit,
            color = c.heroContent,
            unitColor = c.heroContentMuted,
            valueStyle = MaterialTheme.typography.titleLarge
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.heroContentMuted)
    }
}

@Composable
fun HeroDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(32.dp)
            .background(Color.White.copy(alpha = 0.16f))
    )
}

@Composable
fun OdometerValue(label: String, value: Double?, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            if (value != null) {
                ValueWithUnit(
                    value = String.format(Locale.getDefault(), "%.1f", value),
                    unit = "km",
                    color = MaterialTheme.colorScheme.onSurface,
                    unitColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    valueStyle = MaterialTheme.typography.titleMedium
                )
            } else {
                Text(
                    text = "Brak wpisu",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

/** Karta licznika kilometrów (start, koniec, różnica) – wspólna dla ekranu głównego i szczegółów dnia. */
@Composable
fun OdometerSummaryCard(
    startKm: Double?,
    endKm: Double?,
    diffKm: Double?,
    subtitle: String,
    editLabel: String,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    editButtonModifier: Modifier = Modifier,
) {
    val appColors = MaterialTheme.appColors
    AppCard(modifier = modifier, onClick = onEdit) {
        CardHeader(
            title = "Licznik kilometrów",
            subtitle = subtitle,
            icon = Icons.Default.DirectionsCar,
            iconTint = MaterialTheme.colorScheme.primary,
            trailing = {
                FilledTonalButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = editButtonModifier.height(34.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(editLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OdometerValue(label = "Start", value = startKm, modifier = Modifier.weight(1f))
            OdometerValue(label = "Koniec", value = endKm, modifier = Modifier.weight(1f))
        }
        if (diffKm != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = appColors.successContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Przejechano wg licznika", style = MaterialTheme.typography.labelLarge, color = appColors.success)
                    Text(
                        String.format(java.util.Locale.getDefault(), "%.1f km", diffKm),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TabularNumbers),
                        color = appColors.success
                    )
                }
            }
        }
    }
}

/** Karta z gradientem marki (tło dla najważniejszych informacji na ekranie). */
@Composable
fun HeroSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.appColors.heroGradient)
            .heroDecoration()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp), content = content)
    }
}

/** Ozdobne, półprzezroczyste koła w tle karty z gradientem (nie wpływają na jej rozmiar). */
fun Modifier.heroDecoration(): Modifier = this.drawBehind {
    val big = 120.dp.toPx()
    drawCircle(Color.White.copy(alpha = 0.06f), radius = big, center = androidx.compose.ui.geometry.Offset(size.width + 80.dp.toPx() - big, -90.dp.toPx() + big))
    val small = 75.dp.toPx()
    drawCircle(Color.White.copy(alpha = 0.04f), radius = small, center = androidx.compose.ui.geometry.Offset(size.width + 40.dp.toPx() - small, size.height + 60.dp.toPx() - small))
}
