package com.example.alwaysondashboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.alwaysondashboard.data.DashboardFocus
import com.example.alwaysondashboard.data.DashboardLayoutPreferences

@Composable
internal fun DashboardLayoutDialog(
    preferences: DashboardLayoutPreferences,
    onDismiss: () -> Unit,
    onSave: (DashboardLayoutPreferences) -> Unit
) {
    var secondary by rememberSaveable { mutableStateOf(preferences.showSecondaryClock) }
    var weather by rememberSaveable { mutableStateOf(preferences.showWeather) }
    var running by rememberSaveable { mutableStateOf(preferences.showRunningConditions) }
    var agenda by rememberSaveable { mutableStateOf(preferences.showAgenda) }
    var focus by rememberSaveable { mutableStateOf(preferences.focus) }
    var showFocusOptions by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customize dashboard", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LayoutToggle("Secondary clock", secondary, onChange = { secondary = it })
                LayoutToggle("Weather", weather, onChange = { weather = it })
                LayoutToggle(
                    "Running conditions", running, enabled = weather,
                    modifier = Modifier.padding(start = 16.dp),
                    onChange = { running = it }
                )
                LayoutToggle("Agenda", agenda, onChange = { agenda = it })
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Landscape emphasis", Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { showFocusOptions = true }) { Text(focus.label) }
                        DropdownMenu(expanded = showFocusOptions, onDismissRequest = { showFocusOptions = false }) {
                            DashboardFocus.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        focus = option
                                        showFocusOptions = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(DashboardLayoutPreferences(secondary, weather, running, agenda, focus)) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun LayoutToggle(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier.fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), color = LocalContentColor.current.let { if (enabled) it else it.copy(alpha = 0.38f) })
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
