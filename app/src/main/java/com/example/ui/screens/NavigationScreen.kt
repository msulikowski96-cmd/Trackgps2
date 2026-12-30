package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.ForkLeft
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.RampLeft
import androidx.compose.material.icons.filled.RampRight
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.navigation.InAppNavigation
import com.example.data.navigation.NavState
import com.example.data.navigation.NavTarget
import com.example.data.navigation.NavigationVoice
import com.example.data.safety.ActiveCameraAlert
import com.example.data.traffic.IncidentAhead
import com.example.ui.components.IncidentAheadCard
import com.example.ui.components.MapAttribution
import com.example.ui.components.MapControlButton
import com.example.ui.components.MapVisualTheme
import com.example.ui.components.NavigationMap
import com.example.ui.components.SpeedWithLimit
import com.example.ui.theme.appColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Nawigacja skręt po skręcie do jednego celu. */
@Composable
fun NavigationScreen(
    session: InAppNavigation.Session,
    onClose: () -> Unit,
    onOpenOtherApp: (NavTarget) -> Unit,
    cameraAlert: ActiveCameraAlert? = null,
    incidentAhead: IncidentAhead? = null
) {
    val state by session.guide.state.collectAsState()
    val context = LocalContext.current
    val muted by session.voice.muted.collectAsState()
    val voice by session.voice.status.collectAsState()
    NavigationContent(
        state = state, muted = muted, noVoice = voice == NavigationVoice.Status.NO_POLISH,
        onMute = { session.voice.setMuted(!muted) }, onRetry = { InAppNavigation.retry(context) },
        onClose = onClose, onOpenOtherApp = { onOpenOtherApp(state.target) },
        cameraAlert = cameraAlert, incidentAhead = incidentAhead
    )
}

@Composable
internal fun NavigationContent(
    state: NavState,
    muted: Boolean,
    noVoice: Boolean,
    onMute: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onOpenOtherApp: () -> Unit,
    cameraAlert: ActiveCameraAlert? = null,
    incidentAhead: IncidentAhead? = null,
    now: Long = System.currentTimeMillis()
) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
    BackHandler(onBack = onClose)
    var headingUp by rememberSaveable { mutableStateOf(true) }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize().testTag("navigation_screen")) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            state.fix?.let { fix ->
                NavigationMap(
                    fix, state.route, state.segment, headingUp,
                    // Auto nisko (w poziomie obok paneli), żeby było widać drogę przed nim
                    carX = if (landscape) width * 0.7f else width / 2,
                    carY = if (landscape) height * 0.7f else height * 0.64f
                )
            }
            Column(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(12.dp)
                    .fillMaxHeight()
                    .then(if (landscape) Modifier.fillMaxWidth(0.42f) else Modifier.fillMaxWidth()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ManeuverPanel(state)
                when {
                    cameraAlert != null -> DriveModeRadarAlert(cameraAlert)
                    incidentAhead != null -> IncidentAheadCard(incidentAhead)
                }
                if (state.route != null && state.problem != null) Note(state.problem)
                if (noVoice && !muted) Note("W telefonie brakuje polskiego głosu. Dodasz go w ustawieniach zamiany tekstu na mowę.")
                Spacer(Modifier.weight(1f))
                if (state.phase != NavState.Phase.FAILED) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    if (!state.target.walking && state.fix != null) SpeedWithLimit(state.fix.speedKmh, state.speedLimit, tooFast = false)
                    Spacer(Modifier.weight(1f))
                    if (!landscape) MapButtons(state, headingUp, muted, { headingUp = !headingUp }, onMute)
                }
                BottomPanel(state, now, onRetry, onClose, onOpenOtherApp)
            }
            // W poziomie panele zajmują całą wysokość lewej strony, więc przyciski stoją przy prawej krawędzi
            if (landscape && state.phase != NavState.Phase.FAILED) Box(
                Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)
            ) { MapButtons(state, headingUp, muted, { headingUp = !headingUp }, onMute) }
        }
    }
}

@Composable
private fun MapButtons(state: NavState, headingUp: Boolean, muted: Boolean, onHeading: () -> Unit, onMute: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End) {
        MapControlButton(
            if (headingUp) Icons.Default.Navigation else Icons.Default.Explore,
            if (headingUp) "Ustaw północ u góry" else "Obracaj mapę w kierunku jazdy",
            onClick = onHeading, modifier = Modifier.testTag("nav_heading"), size = 52.dp
        )
        MapControlButton(
            if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
            if (muted) "Włącz głos" else "Wycisz głos",
            onClick = onMute, modifier = Modifier.testTag("nav_mute"), size = 52.dp
        )
        if (state.fix != null) MapAttribution(MapVisualTheme.LIGHT)
    }
}

/** Granatowy panel: co zrobić i za ile metrów. */
@Composable
private fun ManeuverPanel(state: NavState) {
    val colors = MaterialTheme.appColors
    Surface(shape = RoundedCornerShape(20.dp), color = colors.hero, contentColor = colors.heroContent, shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth().testTag("nav_maneuver")) {
        Column(Modifier.padding(16.dp)) {
            val next = state.next
            when {
                state.phase == NavState.Phase.ARRIVED -> Headline(Icons.Default.SportsScore, "Jesteś na miejscu", state.target.label)
                state.phase == NavState.Phase.FAILED -> Text("Nie mogę wyznaczyć trasy", style = MaterialTheme.typography.titleLarge)
                state.route == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(32.dp), color = colors.heroAccent, strokeWidth = 3.dp)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(if (state.phase == NavState.Phase.SEARCHING) "Wyznaczam trasę" else "Szukam sygnału GPS", style = MaterialTheme.typography.titleLarge)
                        Text(state.problem ?: state.target.label, style = MaterialTheme.typography.bodyMedium, color = colors.heroContentMuted,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                next != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(maneuverIcon(next.code), contentDescription = null, tint = colors.heroAccent, modifier = Modifier.size(64.dp))
                            next.roundaboutExit?.let { Text("$it. zjazd", style = MaterialTheme.typography.labelLarge, color = colors.heroAccent) }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(navDistance(state.metersToNext), style = MaterialTheme.typography.displaySmall, modifier = Modifier.testTag("nav_distance"))
                            Text(next.message, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    state.afterNext?.let {
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Potem", style = MaterialTheme.typography.bodyMedium, color = colors.heroContentMuted)
                            Spacer(Modifier.width(8.dp))
                            Icon(maneuverIcon(it.code), contentDescription = null, tint = colors.heroContent, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(it.message, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                else -> Headline(Icons.Default.Straight, navDistance(state.metersLeft), "Jedź do celu")
            }
        }
    }
}

@Composable
private fun Headline(icon: ImageVector, title: String, text: String) {
    val colors = MaterialTheme.appColors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = colors.heroAccent, modifier = Modifier.size(56.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.heroContentMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Note(text: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.appColors.warningContainer, modifier = Modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(12.dp))
    }
}

/** Godzina przyjazdu, reszta drogi i „Zakończ”. */
@Composable
private fun BottomPanel(state: NavState, now: Long, onRetry: () -> Unit, onClose: () -> Unit, onOpenOtherApp: () -> Unit) {
    val colors = MaterialTheme.appColors
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        if (state.phase == NavState.Phase.FAILED) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(state.problem.orEmpty(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("nav_problem"))
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("nav_retry")) { Text("Spróbuj ponownie") }
                OutlinedButton(onClick = onOpenOtherApp, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("nav_other_app")) { Text("Otwórz w innej aplikacji") }
                OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Zamknij") }
            }
            return@Surface
        }
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val route = state.route
                if (route != null && state.phase == NavState.Phase.DRIVING) {
                    Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now + state.secondsLeft * 1000L)),
                        style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("nav_arrival"))
                    Text("${navDuration(state.secondsLeft)}, ${navDistance(state.metersLeft)}", style = MaterialTheme.typography.bodyLarge)
                    val delay = (route.delaySeconds / 60.0).roundToInt()
                    if (delay >= 2) Text("Ruch wydłuża trasę o $delay min", style = MaterialTheme.typography.bodyMedium,
                        color = if (delay >= 10) colors.danger else colors.warning)
                }
                Text(state.target.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onClose, shape = CircleShape, modifier = Modifier.height(56.dp).testTag("nav_close"),
                colors = if (state.phase == NavState.Phase.ARRIVED) ButtonDefaults.buttonColors()
                else ButtonDefaults.buttonColors(containerColor = colors.dangerContainer, contentColor = colors.danger)
            ) { Text(if (state.phase == NavState.Phase.ARRIVED) "Gotowe" else "Zakończ", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** Zaokrąglone, żeby liczba nie migała co sekundę. */
internal fun navDistance(meters: Double): String = when {
    meters < 100 -> "${(meters / 10).roundToInt() * 10} m"
    meters < 975 -> "${(meters / 50).roundToInt() * 50} m"
    meters < 20_000 -> String.format(Locale("pl", "PL"), "%.1f km", meters / 1000)
    else -> "${(meters / 1000).roundToInt()} km"
}

internal fun navDuration(seconds: Int): String {
    val minutes = (seconds / 60.0).roundToInt().coerceAtLeast(1)
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
}

/** Nieznany kod dostaje strzałkę prosto; opis słowny i tak mówi, co zrobić. */
internal fun maneuverIcon(code: String): ImageVector = when {
    code.startsWith("ARRIVE") || code.startsWith("WAYPOINT") -> Icons.Default.SportsScore
    code.startsWith("ROUNDABOUT") -> Icons.Default.RoundaboutRight
    code.endsWith("UTURN") -> Icons.Default.UTurnLeft
    code == "TURN_LEFT" -> Icons.Default.TurnLeft
    code == "TURN_RIGHT" -> Icons.Default.TurnRight
    code == "SHARP_LEFT" -> Icons.Default.TurnSharpLeft
    code == "SHARP_RIGHT" -> Icons.Default.TurnSharpRight
    code == "BEAR_LEFT" -> Icons.Default.TurnSlightLeft
    code == "BEAR_RIGHT" -> Icons.Default.TurnSlightRight
    code == "KEEP_LEFT" -> Icons.Default.ForkLeft
    code == "KEEP_RIGHT" -> Icons.Default.ForkRight
    code == "MOTORWAY_EXIT_LEFT" -> Icons.Default.RampLeft
    code in listOf("MOTORWAY_EXIT_RIGHT", "TAKE_EXIT", "ENTRANCE_RAMP", "ENTER_MOTORWAY", "ENTER_FREEWAY", "ENTER_HIGHWAY") -> Icons.Default.RampRight
    code == "TAKE_FERRY" -> Icons.Default.DirectionsBoat
    else -> Icons.Default.Straight
}
