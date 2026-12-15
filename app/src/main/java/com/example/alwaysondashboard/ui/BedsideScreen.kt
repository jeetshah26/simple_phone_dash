package com.example.alwaysondashboard.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.alwaysondashboard.ClockState
import com.example.alwaysondashboard.data.BedsidePreferences
import com.example.alwaysondashboard.data.BedsideTone
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private fun bedsideColor(tone: BedsideTone) =
    if (tone == BedsideTone.AMBER) Color(0xFFCC6500) else Color(0xFFBE2400)

@Composable
private fun BedsideTheme(tone: BedsideTone, content: @Composable () -> Unit) {
    val warm = bedsideColor(tone)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = android.graphics.Color.BLACK
            window.navigationBarColor = android.graphics.Color.BLACK
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = warm, onPrimary = Color.Black,
            primaryContainer = warm.copy(alpha = 0.12f), onPrimaryContainer = warm,
            secondary = warm, onSecondary = Color.Black,
            background = Color.Black, onBackground = warm,
            surface = Color.Black, onSurface = warm,
            surfaceVariant = Color(0xFF160900), onSurfaceVariant = warm.copy(alpha = 0.8f),
            outline = warm.copy(alpha = 0.5f), outlineVariant = warm.copy(alpha = 0.2f),
            error = warm, onError = Color.Black
        ),
        content = {
            CompositionLocalProvider(LocalContentColor provides warm, content = content)
        }
    )
}

@Composable
internal fun BedsideScreen(
    clock: ClockState,
    preferences: BedsidePreferences,
    onPreferences: (BedsidePreferences) -> Unit,
    onExit: () -> Unit
) {
    var controls by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    LaunchedEffect(controls, settings, interaction) {
        if (controls && !settings) {
            delay(8_000L)
            controls = false
        }
    }
    BackHandler {
        if (controls) controls = false else onExit()
    }
    BedsideTheme(preferences.tone) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null, role = Role.Button,
                    onClickLabel = "Show bedside controls"
                ) { controls = !controls; interaction++ },
                contentAlignment = Alignment.Center
            ) {
                val showSecondary = preferences.showSecondaryClock
                val ink = bedsideColor(preferences.tone).copy(alpha = preferences.textIntensity)
                // Fit the clock to the space left after system insets and optional controls.
                val localSize = minOf(maxWidth.value * 0.30f, maxHeight.value * if (showSecondary) 0.49f else 0.78f)
                val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val gap = (maxHeight.value * 0.025f).coerceAtMost(12f).dp
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(gap)
                ) {
                    BedsideTime(clock.timeText, localSize / fontScale, ink)
                    if (showSecondary) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                clock.secondaryZoneLabel.ifBlank { "Second time zone" },
                                color = ink,
                                fontSize = (localSize * 0.14f).coerceIn(12f, 26f).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            BedsideTime(clock.secondaryTimeText, localSize * 0.62f / fontScale, ink)
                        }
                    }
                }
            }
            if (controls) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BedsideSlider("Screen brightness", preferences.screenBrightness, 0.01f..0.15f) {
                        interaction++
                        onPreferences(preferences.copy(screenBrightness = it))
                    }
                    BedsideSlider("Clock intensity", preferences.textIntensity, 0.2f..1f) {
                        interaction++
                        onPreferences(preferences.copy(textIntensity = it))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { settings = true; interaction++ }) { Text("Bedtime settings") }
                        TextButton(onClick = onExit) { Text("Exit bedside mode") }
                    }
                }
            }
        }
        if (settings) {
            BedsideSettingsDialog(
                preferences = preferences,
                onDismiss = { settings = false; interaction++ },
                onSave = { onPreferences(it); settings = false; interaction++ }
            )
        }
    }
}

@Composable
private fun BedsideTime(time: String, size: Float, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            time.substringBeforeLast(" ", time),
            modifier = Modifier.alignByBaseline(),
            color = color,
            fontSize = size.sp,
            lineHeight = size.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
        Text(
            time.substringAfterLast(" ", ""),
            modifier = Modifier.alignByBaseline(),
            color = color,
            fontSize = (size * 0.18f).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun BedsideSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit) {
    Column {
        Text("$label · ${(value * 100).roundToInt()}%", fontSize = 12.sp)
        Slider(value = value, onValueChange = onValue, valueRange = range,
            modifier = Modifier.height(36.dp).semantics { contentDescription = label })
    }
}

@Composable
internal fun BedsideSettingsDialog(
    preferences: BedsidePreferences,
    onDismiss: () -> Unit,
    onSave: (BedsidePreferences) -> Unit,
    onEnter: ((BedsidePreferences) -> Unit)? = null
) {
    var scheduled by rememberSaveable { mutableStateOf(preferences.scheduleEnabled) }
    var bedtime by rememberSaveable { mutableIntStateOf(preferences.bedtimeMinutes) }
    var wake by rememberSaveable { mutableIntStateOf(preferences.wakeMinutes) }
    var brightness by rememberSaveable { mutableFloatStateOf(preferences.screenBrightness) }
    var intensity by rememberSaveable { mutableFloatStateOf(preferences.textIntensity) }
    var red by rememberSaveable { mutableStateOf(preferences.tone == BedsideTone.RED) }
    var secondary by rememberSaveable { mutableStateOf(preferences.showSecondaryClock) }
    var pickingBedtime by rememberSaveable { mutableStateOf(false) }
    var pickingWake by rememberSaveable { mutableStateOf(false) }
    val valid = bedtime != wake
    fun draft() = BedsidePreferences(scheduled, bedtime, wake, brightness, intensity,
        if (red) BedsideTone.RED else BedsideTone.AMBER, secondary)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bedtime & night mode", fontSize = 22.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Automatic bedtime", Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = scheduled, onCheckedChange = { scheduled = it },
                        modifier = Modifier.semantics { contentDescription = "Automatic bedtime" })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickingBedtime = true }, modifier = Modifier.weight(1f)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Bedtime", fontSize = 11.sp)
                            Text(formatBedtime(bedtime), fontSize = 14.sp)
                        }
                    }
                    OutlinedButton(onClick = { pickingWake = true }, modifier = Modifier.weight(1f)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Wake up", fontSize = 11.sp)
                            Text(formatBedtime(wake), fontSize = 14.sp)
                        }
                    }
                }
                if (!valid) {
                    Text("Choose different bedtime and wake-up times.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                Text("Every day, in your local time zone. Returns to the dashboard at wake-up time.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(color = Color.Black, shape = MaterialTheme.shapes.medium) {
                    Text("10:08 PM", Modifier.fillMaxWidth().padding(16.dp),
                        color = bedsideColor(if (red) BedsideTone.RED else BedsideTone.AMBER).copy(alpha = intensity),
                        fontSize = 32.sp, fontWeight = FontWeight.Medium)
                }
                Text("Tap the bedside clock to reveal dim controls.", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                BedsideSlider("Screen brightness", brightness, 0.01f..0.15f) { brightness = it }
                BedsideSlider("Clock intensity", intensity, 0.2f..1f) { intensity = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !red, onClick = { red = false }, label = { Text("Amber") })
                    FilterChip(selected = red, onClick = { red = true }, label = { Text("Deep red") })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show secondary clock", Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = secondary, onCheckedChange = { secondary = it },
                        modifier = Modifier.semantics { contentDescription = "Show secondary clock" })
                }
                onEnter?.let { enter ->
                    OutlinedButton(onClick = { enter(draft()) }, enabled = valid, modifier = Modifier.fillMaxWidth()) {
                        Text("Enter bedside mode")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(draft()) }, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (pickingBedtime || pickingWake) {
        BedtimePicker(
            title = if (pickingBedtime) "Bedtime" else "Wake-up time",
            initial = if (pickingBedtime) bedtime else wake,
            onDismiss = { pickingBedtime = false; pickingWake = false },
            onSave = {
                if (pickingBedtime) bedtime = it else wake = it
                pickingBedtime = false
                pickingWake = false
            }
        )
    }
}

@Composable
private fun BedtimePicker(title: String, initial: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var hour by rememberSaveable { mutableIntStateOf((initial / 60 % 12).let { if (it == 0) 12 else it }) }
    var minute by rememberSaveable { mutableIntStateOf(initial % 60) }
    var pm by rememberSaveable { mutableStateOf(initial >= 12 * 60) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                BedtimeChoice("Hour", hour.toString(), (1..12).map { it to it.toString() },
                    { hour = it }, Modifier.weight(1f))
                BedtimeChoice("Minute", minute.toString().padStart(2, '0'),
                    (0..59).map { it to it.toString().padStart(2, '0') },
                    { minute = it }, Modifier.weight(1f))
                BedtimeChoice("Period", if (pm) "PM" else "AM", listOf(0 to "AM", 1 to "PM"),
                    { pm = it == 1 }, Modifier.weight(1f))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave((hour % 12) * 60 + minute + if (pm) 720 else 0) }) { Text("Set time") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BedtimeChoice(label: String, selected: String, choices: List<Pair<Int, String>>, onSelect: (Int) -> Unit, modifier: Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            OutlinedButton(onClick = { expanded = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(selected)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 220.dp)) {
                choices.forEach { (value, text) ->
                    DropdownMenuItem(text = { Text(text) }, onClick = { onSelect(value); expanded = false })
                }
            }
        }
    }
}

private fun formatBedtime(minutes: Int): String =
    LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofPattern("h:mm a"))

@Preview(name = "Bedside · Amber", widthDp = 640, heightDp = 360)
@Composable
private fun BedsideAmberPreview() {
    BedsideScreen(ClockState("10:08 PM", "", "08:38 AM", "India"), BedsidePreferences(), {}, {})
}

@Preview(name = "Bedside · Red", widthDp = 914, heightDp = 411)
@Composable
private fun BedsideRedPreview() {
    BedsideScreen(ClockState("10:08 PM", "", "08:38 AM", "India"),
        BedsidePreferences(tone = BedsideTone.RED), {}, {})
}
