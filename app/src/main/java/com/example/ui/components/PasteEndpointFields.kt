package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.routes.RouteEndpoint

/** Punkt początkowy i końcowy wklejonej trasy. Puste pola: start z GPS, koniec w ostatnim punkcie. */
@Composable
fun PasteEndpointFields(
    start: String,
    end: String,
    onStartChange: (String) -> Unit,
    onEndChange: (String) -> Unit,
    startNotFound: Boolean = false,
    endNotFound: Boolean = false,
    enabled: Boolean = true
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EndpointField(
            start, onStartChange, "Punkt początkowy", "Moja pozycja GPS", Icons.Default.Home, startNotFound, enabled, "paste_start"
        )
        EndpointField(
            end, onEndChange, "Punkt końcowy", "Ostatni punkt z listy", Icons.Default.Flag, endNotFound, enabled, "paste_end"
        )
        if (start.isNotBlank() && end.trim() != start.trim()) {
            TextButton(
                onClick = { onEndChange(start) },
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.testTag("paste_end_same")
            ) { Text("Koniec tam, gdzie początek") }
        }
    }
}

@Composable
private fun EndpointField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    emptyText: String,
    icon: ImageVector,
    notFound: Boolean,
    enabled: Boolean,
    tag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text("Ulica, numer, miasto") },
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = if (value.isEmpty()) null else {
            {
                IconButton(onClick = { onChange("") }, enabled = enabled, modifier = Modifier.testTag("${tag}_clear")) {
                    Icon(Icons.Default.Clear, contentDescription = "Wyczyść: $label")
                }
            }
        },
        supportingText = when {
            notFound -> ({ Text("Nie znaleziono na mapie. Dopisz miasto albo popraw adres.") })
            value.isBlank() -> ({ Text("Puste: $emptyText") })
            else -> null
        },
        isError = notFound,
        singleLine = true,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag(tag)
    )
}

/** Wynik szukania adresu początkowego lub końcowego: pusty tekst to brak adresu, a nie błąd. */
data class EndpointLookup(val endpoint: RouteEndpoint?, val notFound: Boolean)

/** Szuka adresu na mapie; niezmieniony adres z poprzedniego razu ([known]) nie wymaga ponownego szukania. */
suspend fun lookupEndpoint(
    text: String,
    known: List<RouteEndpoint?>,
    geocode: suspend (String) -> Pair<Double, Double>?
): EndpointLookup {
    val query = text.trim()
    if (query.isEmpty()) return EndpointLookup(null, notFound = false)
    val found = known.firstOrNull { it?.label == query } ?: geocode(query)?.let { RouteEndpoint(query, it.first, it.second) }
    return EndpointLookup(found, notFound = found == null)
}
