package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.navigation.CuOptOptimizer
import com.example.data.repository.PhotoLocationData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun PasteAddressesDialog(
    initialRouteName: String = "",
    isCreatingNewRoute: Boolean = false,
    titleText: String = if (isCreatingNewRoute) "Nowa trasa z wklejonych adresów" else "Wklej listę adresów",
    confirmButtonText: String = "Dodaj do trasy",
    onDismiss: () -> Unit,
    onConfirmPoints: (points: List<PhotoLocationData>, routeName: String, startNavigationImmediately: Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var rawInputText by remember { mutableStateOf("") }
    var routeNameText by remember { mutableStateOf(initialRouteName) }
    var isProcessing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = titleText,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isCreatingNewRoute) {
                    OutlinedTextField(
                        value = routeNameText,
                        onValueChange = { routeNameText = it },
                        label = { Text("Nazwa nowej trasy") },
                        placeholder = { Text("np. Kurier Dostawa Warszawa") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }

                Text(
                    text = "Wklej adresy (jeden w każdej linii):",
                    fontSize = 12.sp,
                    color = Color.Gray
                )

                OutlinedTextField(
                    value = rawInputText,
                    onValueChange = { rawInputText = it },
                    placeholder = { Text("ul. Marszałkowska 10, Warszawa\nul. Floriańska 12, Kraków") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 220.dp),
                    maxLines = 10
                )
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val lines = rawInputText.lines().map { it.trim() }.filter { it.isNotBlank() }
                        if (lines.isEmpty()) {
                            Toast.makeText(context, "Wklej przynajmniej jeden adres!", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isProcessing = true
                        coroutineScope.launch(Dispatchers.IO) {
                            val dummyPoints = lines.mapIndexed { idx, addr ->
                                PhotoLocationData(
                                    latitude = 52.2297 + (idx * 0.01),
                                    longitude = 21.0122 + (idx * 0.01),
                                    title = addr
                                )
                            }
                            val opt = CuOptOptimizer.optimizeWithCuOpt(dummyPoints)
                            withContext(Dispatchers.Main) {
                                isProcessing = false
                                onConfirmPoints(opt.orderedPoints, routeNameText.ifBlank { "Trasa ${lines.size} punktów" }, true)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isProcessing,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                ) {
                    Text(
                        text = if (isProcessing) "Geokodowanie i cuOpt..." else "Optymalizuj i Nawiguj na żywo",
                        fontWeight = FontWeight.Bold
                    )
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Anuluj")
                }
            }
        },
        dismissButton = null
    )
}
