package com.example.alwaysondashboard.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.example.alwaysondashboard.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alwaysondashboard.BedsideState
import com.example.alwaysondashboard.BedsideViewModel
import com.example.alwaysondashboard.ClockState
import com.example.alwaysondashboard.DashboardUiState
import com.example.alwaysondashboard.DashboardViewModel
import com.example.alwaysondashboard.WeatherUiState
import com.example.alwaysondashboard.data.*
import com.example.alwaysondashboard.ui.theme.AlwaysOnDashboardTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
internal fun DashboardScreen(viewModel: DashboardViewModel, bedsideViewModel: BedsideViewModel, bedside: BedsideState) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var dark by rememberSaveable { mutableStateOf(true) }
    var themeOverridden by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var citySettings by rememberSaveable { mutableStateOf(false) }
    var bedtimeSettings by rememberSaveable { mutableStateOf(false) }
    var layoutSettings by rememberSaveable { mutableStateOf(false) }
    var layout by remember(context) { mutableStateOf(DashboardLayoutPreferences.load(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated(
            hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ||
                hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION),
            hasPermission(context, Manifest.permission.READ_CALENDAR)
        )
    }
    val requestLocation = {
        permissionLauncher.launch(arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ))
    }
    LaunchedEffect(Unit) {
        viewModel.onPermissionsUpdated(
            hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ||
                hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION),
            hasPermission(context, Manifest.permission.READ_CALENDAR)
        )
    }
    LaunchedEffect(state.weather.data, state.clock.timeText) {
        val bundle = state.weather.data
        if (!themeOverridden && bundle?.sunrise != null && bundle.sunset != null) {
            val now = Instant.now()
            dark = now.isBefore(bundle.sunrise) || now.isAfter(bundle.sunset)
        }
    }
    if (bedside.active) {
        BedsideScreen(state.clock, bedside.preferences, bedsideViewModel::updatePreferences, bedsideViewModel::exit)
        return
    }
    AlwaysOnDashboardTheme(useDarkTheme = dark) {
        DashboardContent(
            state = state,
            dark = dark,
            onTheme = { themeOverridden = true; dark = !dark },
            onSettings = { settings = true },
            onRefresh = { viewModel.refreshWeather() },
            onCalendarPermission = {
                permissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR))
            },
            onLocationPermission = requestLocation,
            onChooseCity = { citySettings = true },
            layout = layout
        )
        if (settings) {
            DashboardSettings(
                zoneId = state.secondaryZoneId,
                units = state.units,
                onChooseCity = { settings = false; citySettings = true },
                onBedtimeSettings = { settings = false; bedtimeSettings = true },
                onCustomize = { settings = false; layoutSettings = true },
                onUnits = viewModel::toggleUnits,
                onRefresh = { viewModel.refreshWeather(); settings = false },
                onDismiss = { settings = false },
                onSave = { key, zone ->
                    viewModel.updateSecondaryZone(zone)
                    if (key.isNotBlank()) viewModel.updateApiKey(key)
                    settings = false
                }
            )
        }
        if (layoutSettings) {
            DashboardLayoutDialog(
                preferences = layout,
                onDismiss = { layoutSettings = false },
                onSave = {
                    it.save(context)
                    layout = it
                    layoutSettings = false
                }
            )
        }
        if (citySettings) {
            WeatherCityDialog(
                current = state.weatherCity,
                search = viewModel::searchCities,
                onCity = { viewModel.selectWeatherCity(it); citySettings = false },
                onDeviceLocation = {
                    viewModel.selectWeatherCity(null)
                    citySettings = false
                    if (!state.hasLocationPermission) requestLocation()
                },
                onDismiss = { citySettings = false }
            )
        }
        if (bedtimeSettings) {
            BedsideSettingsDialog(
                preferences = bedside.preferences,
                onDismiss = { bedtimeSettings = false },
                onSave = { bedsideViewModel.updatePreferences(it); bedtimeSettings = false },
                onEnter = {
                    bedsideViewModel.updatePreferences(it)
                    bedtimeSettings = false
                    bedsideViewModel.enter()
                }
            )
        }
    }
}

@Composable
private fun DashboardContent(
    state: DashboardUiState,
    dark: Boolean,
    onTheme: () -> Unit = {},
    onSettings: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onCalendarPermission: () -> Unit = {},
    onLocationPermission: () -> Unit = {},
    onChooseCity: () -> Unit = {},
    layout: DashboardLayoutPreferences = DashboardLayoutPreferences()
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val landscape = maxWidth > maxHeight
            val compact = maxHeight < 420.dp
            val gap = if (compact) 10.dp else 16.dp
            Column(
                Modifier.fillMaxSize().padding(horizontal = if (compact) 16.dp else 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                DashboardHeader(state.clock.localDate, dark, onTheme, onSettings)
                val weatherPanel: @Composable (Modifier) -> Unit = { modifier ->
                    WeatherFace(
                        state.weather, state.units, state.hasLocationPermission || state.weatherCity != null,
                        onRefresh, onLocationPermission, onChooseCity,
                        compact, layout.showRunningConditions, modifier
                    )
                }
                if (landscape) {
                    val leftShare = when (layout.focus) {
                        DashboardFocus.CLOCK -> 0.57f
                        DashboardFocus.WEATHER -> 0.43f
                        DashboardFocus.AGENDA -> if (layout.showAgenda) 0.53f else 0.47f
                        DashboardFocus.BALANCED -> 0.47f
                    }
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Column(Modifier.weight(leftShare).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                            val clockShare = when (layout.focus) {
                                DashboardFocus.CLOCK -> 0.65f
                                DashboardFocus.AGENDA -> 0.45f
                                else -> 0.61f
                            }
                            ClockFace(state.clock, compact, Modifier.weight(clockShare), layout.showSecondaryClock)
                            if (layout.showAgenda) {
                                Agenda(state, onCalendarPermission, Modifier.weight(1f - clockShare), compact)
                            }
                        }
                        if (layout.showWeather) {
                            weatherPanel(Modifier.weight(1f - leftShare).fillMaxHeight())
                        }
                    }
                } else if (!layout.showWeather && !layout.showAgenda) {
                    ClockFace(state.clock, compact, Modifier.weight(1f), layout.showSecondaryClock)
                } else {
                    val clockHeight = if (layout.showWeather) 230.dp else maxOf(230.dp, this@BoxWithConstraints.maxHeight - 320.dp)
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        ClockFace(state.clock, false, Modifier.fillMaxWidth().height(clockHeight), layout.showSecondaryClock)
                        if (layout.showWeather) weatherPanel(Modifier.fillMaxWidth().height(420.dp))
                        if (layout.showAgenda) {
                            Agenda(state, onCalendarPermission, Modifier.fillMaxWidth().height(240.dp), false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardHeader(date: java.time.LocalDate, dark: Boolean, onTheme: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Update, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.app_name).uppercase(java.util.Locale.getDefault()), fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(16.dp))
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            val locale = java.util.Locale.getDefault()
            val showContext = maxWidth >= 320.dp
            val narrow = maxWidth < 160.dp
            val monthPattern = if (narrow) "MMM d" else "MMMM d"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        date.format(DateTimeFormatter.ofPattern("EEEE · yyyy", locale)),
                        fontSize = if (narrow) 12.sp else 16.sp, lineHeight = if (narrow) 16.sp else 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        date.format(DateTimeFormatter.ofPattern(monthPattern, locale)),
                        fontSize = if (narrow) 18.sp else 20.sp,
                        lineHeight = if (narrow) 22.sp else 24.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (showContext) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val week = date.get(java.time.temporal.WeekFields.of(locale).weekOfWeekBasedYear())
                        Text("Week $week", fontSize = 16.sp, lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                        Text("Day ${date.dayOfYear} of ${date.lengthOfYear()}", fontSize = 14.sp, lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        BatteryStatus()
        IconButton(onClick = onTheme, modifier = Modifier.size(48.dp)) {
            Icon(if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                if (dark) "Use light theme" else "Use dark theme", Modifier.size(19.dp))
        }
        IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.Tune, "Settings", Modifier.size(19.dp))
        }
    }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))) {
        Column(Modifier.fillMaxSize(), content = content)
    }
}

@Composable
private fun ClockFace(clock: ClockState, compact: Boolean, modifier: Modifier, showSecondaryClock: Boolean) {
    Panel(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 16.dp)) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val secondarySize = (maxHeight.value * 0.12f).coerceIn(16f, 32f) / fontScale
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Eyebrow("LOCAL TIME", MaterialTheme.colorScheme.primary)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val numberSize = minOf(maxWidth.value * 0.34f, maxHeight.value * 0.90f, 240f)
                        .coerceAtLeast(1f)
                    val period = clock.timeText.substringAfterLast(" ", "")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        Text(
                            clock.timeText.substringBeforeLast(" ", clock.timeText),
                            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                            fontSize = (numberSize / fontScale).sp,
                            lineHeight = (numberSize / fontScale).sp,
                            fontWeight = FontWeight.Light,
                            letterSpacing = (-2).sp,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (period.isNotEmpty()) {
                            Text(
                                period,
                                modifier = Modifier.alignByBaseline(),
                                fontSize = ((numberSize * 0.19f).coerceIn(12f, 34f) / fontScale).sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (showSecondaryClock) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        Icon(Icons.Outlined.Public, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            clock.secondaryZoneLabel.ifBlank { "Secondary" }.replace('_', ' '),
                            modifier = Modifier.weight(1f, fill = false),
                            fontSize = (secondarySize * 0.8f).sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            clock.secondaryTimeText, fontSize = secondarySize.sp, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface, maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Agenda(state: DashboardUiState, onPermission: () -> Unit, modifier: Modifier, compact: Boolean) {
    var upcoming by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.defaultUpcomingTab) { upcoming = state.defaultUpcomingTab }
    val events = if (upcoming) state.upcomingEvents else state.calendarEvents
    Panel(modifier) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = if (compact) 2.dp else 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("AGENDA", MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { upcoming = false }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Today", fontSize = 12.sp, color = if (!upcoming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { upcoming = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Upcoming", fontSize = 12.sp, color = if (upcoming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!state.hasCalendarPermission) {
                TextButton(onClick = onPermission, contentPadding = PaddingValues(0.dp)) {
                    Icon(Icons.Outlined.Event, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Connect your calendar", fontSize = 13.sp)
                }
            } else if (events.isEmpty()) {
                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(if (upcoming) "A little room ahead." else "Your day is clear.", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (!compact) Text("Nothing scheduled ${if (upcoming) "this week" else "today"}.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(events, key = { "${it.id}-${it.startMillis}" }) { event ->
                        Row {
                            Box(Modifier.width(3.dp).height(30.dp).background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(2.dp)))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(event.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val zone = ZoneId.systemDefault()
                                val start = Instant.ofEpochMilli(event.startMillis).atZone(zone)
                                val end = Instant.ofEpochMilli(event.endMillis).atZone(zone)
                                val formatter = DateTimeFormatter.ofPattern("h:mm a")
                                val day = if (upcoming) start.format(DateTimeFormatter.ofPattern("EEE, MMM d")) + " · " else ""
                                val time = day + if (event.allDay) "All day" else "${start.format(formatter)} – ${end.format(formatter)}"
                                Text(time, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherFace(
    state: WeatherUiState, units: TemperatureUnit, permission: Boolean,
    onRefresh: () -> Unit, onPermission: () -> Unit,
    onChooseCity: () -> Unit, compact: Boolean, showRunningConditions: Boolean, modifier: Modifier
) {
    Panel(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(if (compact) 12.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LocationOn, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(4.dp))
                Text(state.data?.locationLabel ?: "Your weather", Modifier.weight(1f),
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                state.lastUpdatedMillis?.let {
                    val updated = Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MMM d, h:mm a"))
                    Text("Updated $updated", Modifier.padding(start = 8.dp),
                        fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.padding(start = 4.dp).size(20.dp), contentAlignment = Alignment.Center) {
                    if (state.isLoading && state.data != null) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp)
                    }
                }
            }
            val data = state.data
            if (data != null) {
                WeatherDetails(data, units, compact, showRunningConditions)
                Text("Weather by " + data.source, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.errorMessage != null) {
                    Text(state.errorMessage + " Showing the saved forecast.", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                Column(Modifier.fillMaxWidth().padding(vertical = if (compact) 12.dp else 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.CloudQueue, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.secondary)
                    Text(if (state.isLoading) "Finding your forecast" else if (!permission) "Choose a weather location" else "Weather unavailable",
                        fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    Text(when {
                        state.isLoading -> "Getting the latest conditions…"
                        !permission -> "Choose a city or use your device location."
                        else -> state.errorMessage ?: "Try again in a moment."
                    },
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    else Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = if (permission) onRefresh else onChooseCity) {
                            Text(if (permission) "Try again" else "Choose city")
                        }
                        TextButton(onClick = if (permission) onChooseCity else onPermission) {
                            Text(if (permission) "Change location" else "Use device location")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherDetails(bundle: WeatherBundle, units: TemperatureUnit, compact: Boolean, showRunningConditions: Boolean) {
    val zone = bundle.timeZoneId?.let(ZoneId::of) ?: ZoneId.systemDefault()
    val now = Instant.now()
    val remainingHours = bundle.hourly.filter { it.time.isAfter(now) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(bundle.current.temperature.roundToInt().toString(), fontSize = if (compact) 44.sp else 64.sp,
                    lineHeight = if (compact) 46.sp else 66.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp)
                Text(units.symbol, Modifier.padding(start = 4.dp), fontSize = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${bundle.current.description} · Feels ${bundle.current.feelsLike.roundToInt()}°",
                fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Icon(weatherIcon(bundle.current.icon), bundle.current.description,
            Modifier.size(if (compact) 46.dp else 64.dp), tint = MaterialTheme.colorScheme.primary)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    if (remainingHours.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(remainingHours, key = { it.time }) { hour ->
                Column(Modifier.width(62.dp).background(MaterialTheme.colorScheme.background, RoundedCornerShape(12.dp))
                    .padding(horizontal = 4.dp, vertical = if (compact) 6.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(hour.time.atZone(zone).format(DateTimeFormatter.ofPattern("ha")), fontSize = 10.sp, lineHeight = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Icon(weatherIcon(hour.icon), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("${hour.temperature.roundToInt()}°", fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WaterDrop, null, Modifier.size(10.dp), tint = MaterialTheme.colorScheme.secondary)
                        Text("${((hour.precipitationChance ?: 0.0) * 100).roundToInt()}%", fontSize = 10.sp, lineHeight = 13.sp,
                            color = MaterialTheme.colorScheme.secondary, maxLines = 1)
                    }
                }
            }
        }
    }
    bundle.tomorrow?.takeIf { it.date.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate().plusDays(1) }?.let { day ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(weatherIcon(day.icon), null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Tomorrow", fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
                Text(day.description, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${day.maxTemp.roundToInt()}°", fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(" / ${day.minTemp.roundToInt()}°", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (!showRunningConditions) return
    val feelsF = if (units == TemperatureUnit.IMPERIAL) bundle.current.feelsLike else bundle.current.feelsLike * 9 / 5 + 32
    val severe = feelsF <= 20 || feelsF >= 88 || (bundle.current.humidity ?: 0) >= 85
    val caution = feelsF >= 75 || (bundle.current.humidity ?: 0) >= 70
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.DirectionsRun, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(6.dp))
            Text(if (severe) "Running · Consider an indoor session" else if (caution) "Running · Take it easy and hydrate" else "Running · Comfortable conditions",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun Eyebrow(text: String, color: Color) {
    Text(text, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold, color = color)
}

@Composable
private fun BatteryStatus() {
    val context = LocalContext.current
    var level by remember { mutableStateOf<Int?>(null) }
    var charging by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val raw = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                level = if (raw >= 0 && scale > 0) raw * 100 / scale else null
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        val battery = ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        battery?.let { receiver.onReceive(context, it) }
        onDispose { context.unregisterReceiver(receiver) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (charging) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryFull,
            if (charging) "Connected to power" else "On battery", Modifier.size(15.dp),
            tint = MaterialTheme.colorScheme.secondary)
        level?.let { Text("$it%", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun DashboardSettings(
    zoneId: String, units: TemperatureUnit,
    onChooseCity: () -> Unit,
    onBedtimeSettings: () -> Unit,
    onCustomize: () -> Unit,
    onUnits: () -> Unit, onRefresh: () -> Unit,
    onDismiss: () -> Unit, onSave: (String, String) -> Unit
) {
    var key by rememberSaveable { mutableStateOf("") }
    var selectedZone by rememberSaveable { mutableStateOf(zoneId) }
    var expanded by remember { mutableStateOf(false) }
    val zones = SecondaryTimeZones.choices
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Dashboard settings", fontSize = 22.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCustomize, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Dashboard, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Customize dashboard")
                }
                TextButton(onClick = onBedtimeSettings, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Bedtime, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Bedtime & night mode")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onUnits) {
                        Text(if (units == TemperatureUnit.IMPERIAL) "Use Celsius (°C)" else "Use Fahrenheit (°F)")
                    }
                    TextButton(onClick = onRefresh) { Text("Refresh weather") }
                }
                TextButton(onClick = onChooseCity) { Text("Weather location") }
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("OpenWeather API key") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                Text("Optional. Open-Meteo works without an account.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("SECONDARY CLOCK", fontSize = 10.sp, letterSpacing = 1.5.sp, color = MaterialTheme.colorScheme.primary)
                Box {
                    TextButton(onClick = { expanded = true }) {
                        Text(SecondaryTimeZones.settingsLabel(selectedZone), Modifier.weight(1f))
                        Icon(Icons.Outlined.ExpandMore, "Choose secondary time zone")
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        zones.forEach { zone ->
                            DropdownMenuItem(text = { Text(zone.settingsLabel) }, onClick = { selectedZone = zone.zoneId; expanded = false })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(key, selectedZone) }) { Text("Save changes") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun weatherIcon(code: String?): ImageVector = when (code?.take(2)) {
    "01" -> if (code.endsWith("n")) Icons.Outlined.DarkMode else Icons.Outlined.WbSunny
    "02" -> Icons.Outlined.WbCloudy
    "03", "04" -> Icons.Outlined.Cloud
    "09", "10" -> Icons.Outlined.Grain
    "11" -> Icons.Outlined.Thunderstorm
    "13" -> Icons.Outlined.AcUnit
    "50" -> Icons.Outlined.BlurOn
    else -> Icons.Outlined.CloudQueue
}

private fun hasPermission(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

@Preview(name = "On5 · Night", widthDp = 640, heightDp = 360)
@Preview(name = "S7 · Night", widthDp = 640, heightDp = 360, fontScale = 1.3f)
@Preview(name = "Pixel 7 · Night", widthDp = 914, heightDp = 411)
@Composable
private fun DashboardNightPreview() {
    AlwaysOnDashboardTheme(useDarkTheme = true) { DashboardContent(previewState(), true) }
}

@Preview(name = "On5 · Day", widthDp = 640, heightDp = 360)
@Preview(name = "Phone · Portrait", widthDp = 360, heightDp = 740)
@Composable
private fun DashboardDayPreview() {
    AlwaysOnDashboardTheme(useDarkTheme = false) { DashboardContent(previewState(), false) }
}

private fun previewState(): DashboardUiState {
    val now = Instant.now()
    return DashboardUiState(
        clock = ClockState("09:00 PM", java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d yyyy")), "07:30 AM", SecondaryTimeZones.clockLabel("Asia/Kolkata")),
        hasCalendarPermission = true, hasLocationPermission = true,
        weather = WeatherUiState(isLoading = false, data = WeatherBundle(
            "Detroit", CurrentWeather(32.0, 20.0, "Light snow", "13n", 80, 8.0),
            (0..7).map { HourlyWeather(now.plusSeconds(it * 10800L), 32.0 - it, "13n", if (it == 1) 1.0 else 0.2) },
            DailyWeather(now.plusSeconds(86400), 25.0, 31.0, "Snow showers", "13d"), null, null
        ), lastUpdatedMillis = now.toEpochMilli())
    )
}
