package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.appColors
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PlaceEntity
import com.example.data.navigation.InAppNavigation
import com.example.data.navigation.NavTarget
import java.util.Locale

/** Aplikacje nawigacyjne oparte na OpenStreetMap, w kolejności preferencji. */
private val OSM_NAVIGATION_PACKAGES = listOf(
    "net.osmand.plus",      // OsmAnd+
    "net.osmand",           // OsmAnd
    "app.organicmaps",      // Organic Maps
    "app.comaps.fdroid",    // CoMaps (F-Droid)
    "app.comaps",           // CoMaps
    "com.mapswithme.maps.pro" // MAPS.ME
)

/**
 * Przycisk „Nawiguj”: z kluczem TomTom prowadzi w naszej aplikacji ([InAppNavigation]), bez klucza otwiera
 * inną aplikację z mapami.
 */
fun openNavigation(context: Context, lat: Double, lon: Double, label: String, walking: Boolean = false) {
    if (!InAppNavigation.open(context, NavTarget(lat, lon, label, walking))) openNavigationInExternalApp(context, lat, lon, label, walking)
}

/**
 * Otwiera punkt docelowy w aplikacji nawigacyjnej opartej na OpenStreetMap
 * (OsmAnd, Organic Maps, CoMaps). Gdy żadna nie jest zainstalowana,
 * otwiera wyznaczanie trasy na openstreetmap.org w przeglądarce.
 */
fun openNavigationInExternalApp(context: Context, lat: Double, lon: Double, label: String, walking: Boolean = false) {
    val coords = String.format(Locale.US, "%.6f,%.6f", lat, lon)
    val geoUri = Uri.parse("geo:$coords?q=$coords(${Uri.encode(label)})")
    val newTaskFlag = if (context is android.app.Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK

    val pm = context.packageManager
    for (pkg in OSM_NAVIGATION_PACKAGES) {
        val intent = Intent(Intent.ACTION_VIEW, geoUri).setPackage(pkg).addFlags(newTaskFlag)
        if (intent.resolveActivity(pm) != null) {
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                // Spróbuj kolejnej aplikacji
            }
        }
    }

    try {
        val webUri = Uri.parse(
            "https://www.openstreetmap.org/directions?engine=fossgis_osrm_${if (walking) "foot" else "car"}&route=%3B" +
                Uri.encode(coords) + "#map=16/${coords.replace(',', '/')}"
        )
        context.startActivity(Intent(Intent.ACTION_VIEW, webUri).addFlags(newTaskFlag))
        Toast.makeText(
            context,
            "Aby nawigować głosowo w aplikacji, wklej klucz TomTom (ikona świateł na mapie).",
            Toast.LENGTH_LONG
        ).show()
    } catch (_: Exception) {
        Toast.makeText(context, "Brak aplikacji map ani przeglądarki w systemie.", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Karta Aktywnego Prowadzenia Nawigacyjnego Punkt po Punkcie (HUD).
 */
@Composable
fun RouteGuidanceCard(
    modifier: Modifier = Modifier,
    targetPlace: PlaceEntity,
    currentIndex: Int,
    totalStops: Int,
    distanceMeters: Double,
    bearingToTarget: Float,
    currentBearing: Float,
    allStops: List<PlaceEntity>,
    completedIds: Set<Long>,
    onNextStop: () -> Unit,
    onPrevStop: () -> Unit,
    onSelectStop: (Int) -> Unit,
    onFinishGuidance: () -> Unit
) {
    val context = LocalContext.current
    var isListExpanded by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "targetPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    // Odległość w czytelnym formacie
    val distanceFormatted = if (distanceMeters < 1000) {
        String.format(Locale.getDefault(), "%.0f m", distanceMeters)
    } else {
        String.format(Locale.getDefault(), "%.1f km", distanceMeters / 1000.0)
    }

    // Szacowany czas dojazdu (zakładając średnią prędkość 40 km/h w ruchu mieszanym)
    val etaMinutes = ((distanceMeters / 1000.0) / 40.0 * 60.0).toInt().coerceAtLeast(1)

    // Oczyszczony adres
    val cleanAddress = targetPlace.addressDetails?.let {
        if (it.startsWith("[Zdjęcie: ")) {
            val endIdx = it.indexOf("]")
            if (endIdx != -1) it.substring(endIdx + 1).trim() else it
        } else it
    } ?: "Współrzędne docelowe"

    // Kąt strzałki kierunkowej względem kierunku poruszania się
    val relativeAngle = (bearingToTarget - currentBearing + 360) % 360

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("route_guidance_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.appColors.hero
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Nagłówek statusu nawigacji
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(MaterialTheme.appColors.heroAccent.copy(alpha = pulseAlpha), CircleShape)
                    )
                    Text(
                        text = "Nawigacja: punkt ${currentIndex + 1} z $totalStops",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.appColors.heroAccent
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { isListExpanded = !isListExpanded },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (isListExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Lista punktów",
                            tint = MaterialTheme.appColors.heroContentMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = onFinishGuidance,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Zakończ",
                            tint = MaterialTheme.appColors.heroDanger,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Główny panel docelowy: Tytuł, adres i wskaźnik odległości
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = targetPlace.placeName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.heroContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.appColors.heroAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = cleanAddress,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.appColors.heroContent.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Wskaźnik odległości i strzałka azymutu
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.appColors.heroControl
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = distanceFormatted,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.appColors.heroSuccess
                            )
                            Text(
                                text = "ok. $etaMinutes min",
                                fontSize = 11.sp,
                                color = MaterialTheme.appColors.heroContentMuted,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        // Obracająca się strzałka nawigacyjna wskazująca kierunek do punktu
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(MaterialTheme.appColors.heroAccent.copy(alpha = 0.25f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Navigation,
                                contentDescription = "Kierunek",
                                tint = MaterialTheme.appColors.heroAccent,
                                modifier = Modifier
                                    .size(18.dp)
                                    .rotate(relativeAngle)
                            )
                        }
                    }
                }
            }

            // Przyciski akcji: [Nawiguj (OSM)] oraz [Osiągnięto / Następny]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Przycisk poprzedni (jeśli nie pierwszy)
                if (currentIndex > 0) {
                    IconButton(
                        onClick = onPrevStop,
                        modifier = Modifier
                            .size(44.dp)
                            .background(MaterialTheme.appColors.heroControl, RoundedCornerShape(10.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Poprzedni",
                            tint = MaterialTheme.appColors.heroContent
                        )
                    }
                }

                // Otwórz w aplikacji nawigacyjnej OSM (OsmAnd / Organic Maps)
                Button(
                    onClick = {
                        openNavigation(
                            context = context,
                            lat = targetPlace.latitude,
                            lon = targetPlace.longitude,
                            label = targetPlace.placeName
                        )
                    },
                    modifier = Modifier.weight(1.1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.appColors.heroContent,
                        contentColor = MaterialTheme.appColors.hero
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Directions,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Nawiguj", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                // Następny punkt / Dotarłem
                Button(
                    onClick = onNextStop,
                    modifier = Modifier.weight(1.3f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.appColors.heroSuccess,
                        contentColor = MaterialTheme.appColors.hero
                    )
                ) {
                    Icon(
                        imageVector = if (currentIndex == totalStops - 1) Icons.Default.Check else Icons.Default.SkipNext,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (currentIndex == totalStops - 1) "Dotarłem (Koniec)" else "Następny cel",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Rozwijana lista wszystkich punktów z ich stanami (Osiągnięty / W drodze / Oczekuje)
            AnimatedVisibility(visible = isListExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Kolejność trasy (${allStops.size} punktów):",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.heroContentMuted
                    )

                    allStops.forEachIndexed { index, place ->
                        val isCurrent = index == currentIndex
                        val isDone = completedIds.contains(place.id) || index < currentIndex

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectStop(index) },
                            shape = RoundedCornerShape(8.dp),
                            color = when {
                                isCurrent -> MaterialTheme.appColors.heroAccent.copy(alpha = 0.25f)
                                isDone -> MaterialTheme.appColors.heroSuccess.copy(alpha = 0.3f).copy(alpha = 0.25f)
                                else -> MaterialTheme.appColors.heroControl.copy(alpha = 0.6f)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .background(
                                                when {
                                                    isCurrent -> MaterialTheme.appColors.heroAccent
                                                    isDone -> MaterialTheme.appColors.heroSuccess
                                                    else -> MaterialTheme.appColors.heroLine
                                                },
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isDone) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.appColors.heroContent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Text(
                                                text = "${index + 1}",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.appColors.heroContent
                                            )
                                        }
                                    }

                                    Column {
                                        Text(
                                            text = place.placeName,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 12.sp,
                                            color = if (isCurrent) MaterialTheme.appColors.heroAccent else MaterialTheme.appColors.heroContent
                                        )
                                        place.addressDetails?.let {
                                            Text(
                                                text = it.replace(Regex("\\[Zdjęcie:.*?\\]"), "").trim(),
                                                fontSize = 10.sp,
                                                color = MaterialTheme.appColors.heroContentMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                if (isCurrent) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.appColors.heroAccent
                                    ) {
                                        Text(
                                            text = "Teraz",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.appColors.hero,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                } else if (isDone) {
                                    Text(
                                        text = "Zrobione",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.appColors.heroSuccess,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
