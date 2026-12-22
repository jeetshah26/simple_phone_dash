package com.example.alwaysondashboard.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.alwaysondashboard.data.WeatherCity
import kotlinx.coroutines.CancellationException

@Composable
internal fun WeatherCityDialog(
    current: WeatherCity?,
    search: suspend (String) -> List<WeatherCity>,
    onCity: (WeatherCity) -> Unit,
    onDeviceLocation: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    var matches by remember { mutableStateOf(emptyList<WeatherCity>()) }
    var searching by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(submitted) {
        val term = submitted ?: return@LaunchedEffect
        searching = true
        message = null
        matches = emptyList()
        try {
            matches = search(term)
            if (matches.isEmpty()) message = "No cities found."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = "City search is unavailable. Check your connection and try again."
        } finally {
            searching = false
            submitted = null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Weather location") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(current?.let { "Selected: " + it.label } ?: "Using device location")
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                    label = { Text("City or postal code") }, singleLine = true)
                if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                message?.let { Text(it) }
                matches.forEach { city ->
                    TextButton(onClick = { onCity(city) }, modifier = Modifier.fillMaxWidth()) {
                        Text(city.label, Modifier.fillMaxWidth())
                    }
                }
                Text("City search by Open-Meteo · GeoNames", style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = onDeviceLocation) { Text("Use device location") }
            }
        },
        confirmButton = {
            TextButton(onClick = { submitted = query.trim() }, enabled = query.trim().length >= 2 && !searching) {
                Text("Search")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
