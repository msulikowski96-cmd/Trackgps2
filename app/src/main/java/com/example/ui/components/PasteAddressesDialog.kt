package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import java.util.Locale
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.PhotoLocationData
import kotlinx.coroutines.launch

/**
 * Parsuje tekst wielolinijkowy na listę par (Nazwa punktu, Adres fizyczny).
 * Obsługuje numerację: "1. ", "2) ", "- ", "• ", separatory np. "Klient A - ul. Polna 5, Poznań".
 */
fun parseMultiLineAddresses(rawText: String): List<Pair<String, String>> {
    val lines = rawText.split("\n", "\r\n")
        .map { it.trim() }
        .filter { it.isNotBlank() }

    return lines.mapIndexed { index, line ->
        // Usunięcie prefiksów numeracji, np. "1. ", "2) ", "- ", "• "
        val cleanLine = line
            .replaceFirst(Regex("^\\s*(\\[?\\d+[\\.\\)]\\s*|[-•*]\\s*)"), "")
            .trim()

        // Szukanie separatora nazwy i adresu, np. " - ", " : ", ": ", " — "
        val separators = listOf(" - ", " — ", " : ", ": ")
        var detectedName: String? = null
        var detectedAddress: String? = null

        for (sep in separators) {
            val parts = cleanLine.split(sep, limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                detectedName = parts[0].trim()
                detectedAddress = parts[1].trim()
                break
            }
        }

        if (detectedName != null && detectedAddress != null) {
            Pair(detectedName, detectedAddress)
        } else {
            // Brak separatora: cała linijka to adres, a nazwa to skrót adresu lub "Punkt X"
            val shortName = if (cleanLine.contains(",")) {
                cleanLine.substringBefore(",").trim()
            } else {
                "Punkt ${index + 1}"
            }
            Pair(shortName.ifBlank { "Punkt ${index + 1}" }, cleanLine)
        }
    }
}

@Composable
fun PasteAddressesDialog(
    initialRouteName: String = "",
    isCreatingNewRoute: Boolean = false,
    titleText: String = if (isCreatingNewRoute) "Nowa trasa z wklejonych adresów" else "Wklej listę adresów",
    confirmButtonLabel: String? = null,
    onDismiss: () -> Unit,
    onGeocodeAddress: suspend (String) -> Pair<Double, Double>?,
    onConfirmPoints: (List<PhotoLocationData>, String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()

    var routeName by remember { mutableStateOf(initialRouteName) }
    var inputText by remember { mutableStateOf("") }
    var autoOptimize by remember { mutableStateOf(true) }
    var isGeocoding by remember { mutableStateOf(false) }
    var progressStatus by remember { mutableStateOf("") }
    var progressValue by remember { mutableFloatStateOf(0f) }

    val parsedList = remember(inputText) {
        parseMultiLineAddresses(inputText)
    }

    AlertDialog(
        onDismissRequest = {
            if (!isGeocoding) onDismiss()
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column {
                    Text(titleText, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        "Każda linijka to osobna pineska na mapie",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isCreatingNewRoute) {
                    OutlinedTextField(
                        value = routeName,
                        onValueChange = { routeName = it },
                        label = { Text("Nazwa nowej trasy (opcjonalnie)") },
                        placeholder = { Text("np. Moja trasa dostaw") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                // Szybkie akcje schowka i przykładu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Wklej ze schowka
                    FilledTonalButton(
                        onClick = {
                            val clipText = clipboardManager.getText()?.text
                            if (!clipText.isNullOrBlank()) {
                                inputText = if (inputText.isBlank()) clipText else "$inputText\n$clipText"
                                Toast.makeText(context, "Wklejono tekst ze schowka", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Schowek jest pusty", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Wklej schowek", fontSize = 11.sp)
                    }

                    // Wstaw przykładowy tekst
                    OutlinedButton(
                        onClick = {
                            inputText = """
                                1. Magazyn Centralny - ul. Marszałkowska 104, Warszawa
                                2. Odbiorca A - Rynek Główny 12, Kraków
                                3. Sklep Partner - ul. Piotrkowska 50, Łódź
                                4. Filia Północ - Długi Targ 24, Gdańsk
                                5. Punkt Tatry - Krupówki 20, Zakopane
                            """.trimIndent()
                        },
                        modifier = Modifier.weight(1.1f),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Przykład", fontSize = 11.sp)
                    }

                    // Wyczyść
                    if (inputText.isNotBlank()) {
                        OutlinedButton(
                            onClick = { inputText = "" },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Clear, contentDescription = "Wyczyść", modifier = Modifier.size(14.dp))
                        }
                    }
                }

                // Pole tekstowe do wklejenia wielu linijek
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("Wklej tutaj adresy (1 w każdej linii)") },
                    placeholder = {
                        Text(
                            "np.\n" +
                            "ul. Marszałkowska 104, Warszawa\n" +
                            "Rynek Główny 2, Kraków\n" +
                            "ul. Piotrkowska 50, Łódź\n" +
                            "lub: Klient A - ul. Polna 5, Poznań",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .testTag("paste_addresses_text_field"),
                    shape = RoundedCornerShape(12.dp)
                )

                // Przełącznik optymalizacji trasy (TSP)
                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (autoOptimize) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Optymalizuj trasę (TSP)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (autoOptimize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Najkrótsza i najbardziej optymalna kolejność punktów",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoOptimize,
                            onCheckedChange = { autoOptimize = it }
                        )
                    }
                }

                // Informacja o liczbie wykrytych punktów
                if (parsedList.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Wykryte punkty: ${parsedList.size}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Automatyczne geokodowanie",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Podgląd wykrytych punktów w małej liście
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(parsedList) { index, item ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocationOn,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${index + 1}. ${item.first}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = item.second,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Wskaźnik postępu geokodowania
                if (isGeocoding) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { progressValue },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = progressStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Przycisk Główny: Optymalizuj i Rozpocznij nawigację punkt po punkcie
                Button(
                    onClick = {
                        if (parsedList.isEmpty()) {
                            Toast.makeText(context, "Wpisz lub wklej przynajmniej jeden adres!", Toast.LENGTH_SHORT).show()
                            return@Button
                        }

                        coroutineScope.launch {
                            isGeocoding = true
                            val results = mutableListOf<PhotoLocationData>()
                            val missing = mutableListOf<String>()
                            val total = parsedList.size

                            parsedList.forEachIndexed { index, (name, address) ->
                                progressStatus = "Wyszukiwanie GPS (${index + 1}/$total): $address"
                                progressValue = (index + 1).toFloat() / total.toFloat()

                                val coords = onGeocodeAddress(address)
                                if (coords == null) {
                                    missing += address
                                } else {
                                    results.add(
                                        PhotoLocationData(
                                            photoUri = "",
                                            address = address,
                                            name = name,
                                            latitude = coords.first,
                                            longitude = coords.second
                                        )
                                    )
                                }
                                kotlinx.coroutines.delay(100)
                            }

                            if (missing.isNotEmpty()) {
                                Toast.makeText(
                                    context,
                                    "Nie znaleziono na mapie (${missing.size}): ${missing.take(3).joinToString("; ")}" +
                                        if (missing.size > 3) "…" else "",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            if (results.isEmpty()) {
                                isGeocoding = false
                                return@launch
                            }
                            val finalPoints = if (autoOptimize && results.size > 2) {
                                val opt = com.example.data.navigation.CuOptOptimizer.optimizeWithCuOpt(results)
                                if (opt.distanceSavedMeters > 300) {
                                    val savedKm = opt.distanceSavedMeters / 1000.0
                                    Toast.makeText(context, "Zoptymalizowano trasę przez NVIDIA cuOpt! Zaoszczędzono ${String.format(Locale.getDefault(), "%.1f km", savedKm)}", Toast.LENGTH_LONG).show()
                                }
                                opt.orderedPoints
                            } else {
                                results
                            }

                            isGeocoding = false
                            Toast.makeText(context, "Uruchamianie nawigacji dla ${finalPoints.size} punktów!", Toast.LENGTH_SHORT).show()
                            onConfirmPoints(finalPoints, routeName, true)
                            onDismiss()
                        }
                    },
                    enabled = !isGeocoding && parsedList.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_and_navigate_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    if (isGeocoding) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Text("Przetwarzanie GPS...", fontSize = 13.sp)
                        }
                    } else {
                        Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isCreatingNewRoute) "Optymalizuj i Nawiguj punkt po punkcie" else "Wprowadź i Nawiguj",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                // Przycisk poboczny: Tylko zapisz trasę / wstaw punkty do listy
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (parsedList.isEmpty()) return@FilledTonalButton
                            coroutineScope.launch {
                                isGeocoding = true
                                val results = mutableListOf<PhotoLocationData>()
                                val missing = mutableListOf<String>()
                                val total = parsedList.size

                                parsedList.forEachIndexed { index, (name, address) ->
                                    progressStatus = "GPS (${index + 1}/$total): $address"
                                    progressValue = (index + 1).toFloat() / total.toFloat()

                                    val coords = onGeocodeAddress(address)
                                    if (coords == null) {
                                        missing += address
                                    } else {
                                        results.add(
                                            PhotoLocationData(
                                                photoUri = "",
                                                address = address,
                                                name = name,
                                                latitude = coords.first,
                                                longitude = coords.second
                                            )
                                        )
                                    }
                                    kotlinx.coroutines.delay(80)
                                }

                                if (missing.isNotEmpty()) {
                                    Toast.makeText(
                                        context,
                                        "Nie znaleziono na mapie (${missing.size}): ${missing.take(3).joinToString("; ")}" +
                                            if (missing.size > 3) "…" else "",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                if (results.isEmpty()) {
                                    isGeocoding = false
                                    return@launch
                                }
                                val finalPoints = if (autoOptimize && results.size > 2) {
                                    val opt = com.example.data.navigation.CuOptOptimizer.optimizeWithCuOpt(results)
                                    opt.orderedPoints
                                } else {
                                    results
                                }

                                isGeocoding = false
                                Toast.makeText(context, "Zapisano trasę (${finalPoints.size} punktów)!", Toast.LENGTH_SHORT).show()
                                onConfirmPoints(finalPoints, routeName, false)
                                onDismiss()
                            }
                        },
                        enabled = !isGeocoding && parsedList.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_only_button")
                    ) {
                        Text(if (isCreatingNewRoute) "Tylko zapisz" else "Tylko dodaj", fontSize = 12.sp)
                    }

                    TextButton(
                        onClick = onDismiss,
                        enabled = !isGeocoding,
                        modifier = Modifier.testTag("dismiss_dialog_button")
                    ) {
                        Text("Anuluj", fontSize = 12.sp)
                    }
                }
            }
        },
        dismissButton = {}
    )
}
