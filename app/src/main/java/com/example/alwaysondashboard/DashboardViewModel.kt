package com.example.alwaysondashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.alwaysondashboard.data.CalendarEvent
import com.example.alwaysondashboard.data.CalendarRepository
import com.example.alwaysondashboard.data.LocationRepository
import com.example.alwaysondashboard.data.SecondaryTimeZones
import com.example.alwaysondashboard.data.SavedForecast
import com.example.alwaysondashboard.data.WeatherCity
import com.example.alwaysondashboard.data.WeatherStorage
import kotlinx.coroutines.ensureActive
import com.example.alwaysondashboard.data.TemperatureUnit
import com.example.alwaysondashboard.data.WeatherBundle
import com.example.alwaysondashboard.data.WeatherRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.example.alwaysondashboard.data.weatherFailureMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ClockState(
    val timeText: String = "--:-- --",
    val dateText: String = "--",
    val secondaryTimeText: String = "--:-- --",
    val secondaryZoneLabel: String = "",
    val localDate: LocalDate = LocalDate.now()
)

data class WeatherUiState(
    val isLoading: Boolean = true,
    val data: WeatherBundle? = null,
    val errorMessage: String? = null,
    val lastUpdatedMillis: Long? = null
)

data class DashboardUiState(
    val clock: ClockState = ClockState(),
    val calendarEvents: List<CalendarEvent> = emptyList(),
    val upcomingEvents: List<CalendarEvent> = emptyList(),
    val defaultUpcomingTab: Boolean = false,
    val hasCalendarPermission: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val weather: WeatherUiState = WeatherUiState(isLoading = false, data = null, errorMessage = "Awaiting location permission"),
    val units: TemperatureUnit = TemperatureUnit.fromLocale(),
    val weatherCity: WeatherCity? = null,
    val secondaryZoneId: String = "Asia/Kolkata"
)

class DashboardViewModel(
    private val calendarRepository: CalendarRepository,
    private val locationRepository: LocationRepository,
    private val weatherRepository: WeatherRepository,
    private val weatherStorage: WeatherStorage,
    private val locale: Locale = Locale.getDefault()
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState(weatherCity = weatherStorage.city))
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private var clockJob: Job? = null
    private var customApiKey: String? = weatherStorage.apiKey
    private var weatherAutoJob: Job? = null
    private var weatherJob: Job? = null
    private var weatherAttemptAt = 0L
    private var lastCalendarDay: LocalDate? = null
    private var lastCalendarPruneMinute: Long? = null

    init {
        startClock()
        if (_uiState.value.weatherCity != null) refreshWeather()
        startWeatherAutoRefresh()
    }

    fun onPermissionsUpdated(hasLocation: Boolean, hasCalendar: Boolean) {
        val needWeatherRefresh = _uiState.value.weatherCity == null && hasLocation != _uiState.value.hasLocationPermission
        val needCalendarRefresh = hasCalendar && !_uiState.value.hasCalendarPermission

        _uiState.update {
            it.copy(
                hasLocationPermission = hasLocation,
                hasCalendarPermission = hasCalendar
            )
        }

        if (needWeatherRefresh) {
            refreshWeather()
            startWeatherAutoRefresh()
        }
        if (needCalendarRefresh) {
            refreshCalendar()
        }
    }

    fun refreshCalendar() {
        if (!_uiState.value.hasCalendarPermission) return
        viewModelScope.launch {
            val todayDate = LocalDate.now()
            lastCalendarDay = todayDate
            val todayResult = calendarRepository.todaysEvents()
            val upcomingResult = calendarRepository.upcomingEvents()

            todayResult.onSuccess { events ->
                _uiState.update { it.copy(calendarEvents = pruneExpired(events)) }
            }.onFailure { error ->
                _uiState.update { it.copy(calendarEvents = emptyList()) }
                println("Calendar load error: ${error.localizedMessage}")
            }

            upcomingResult.onSuccess { events ->
                _uiState.update { it.copy(upcomingEvents = events) }
            }.onFailure { error ->
                _uiState.update { it.copy(upcomingEvents = emptyList()) }
                println("Upcoming calendar load error: ${error.localizedMessage}")
            }

            val todayEvents = _uiState.value.calendarEvents
            val upcomingEvents = _uiState.value.upcomingEvents
            val defaultUpcoming = todayEvents.isEmpty() && upcomingEvents.isNotEmpty()
            _uiState.update { it.copy(defaultUpcomingTab = defaultUpcoming) }
        }
    }

    private fun startWeatherAutoRefresh() {
        weatherAutoJob?.cancel()
        weatherAutoJob = viewModelScope.launch {
            while (isActive) {
                delay(60_000L)
                val state = _uiState.value
                val interval = if (state.weather.errorMessage != null) 120_000L else 900_000L
                if ((state.hasLocationPermission || state.weatherCity != null) &&
                    weatherJob?.isActive != true && android.os.SystemClock.elapsedRealtime() - weatherAttemptAt >= interval
                ) {
                    refreshWeather()
                }
            }
        }
    }

    suspend fun searchCities(query: String): List<WeatherCity> = weatherRepository.searchCities(query)

    fun selectWeatherCity(city: WeatherCity?) {
        if (_uiState.value.weatherCity == city) return
        weatherStorage.city = city
        _uiState.update { it.copy(weatherCity = city, weather = WeatherUiState()) }
        refreshWeather()
    }

    fun refreshWeather(forceFreshLocation: Boolean = false) {
        weatherJob?.cancel()
        val state = _uiState.value
        val city = state.weatherCity
        if (city == null && !state.hasLocationPermission) {
            _uiState.update { it.copy(weather = WeatherUiState(isLoading = false)) }
            return
        }

        if (state.hasCalendarPermission) refreshCalendar()
        weatherAttemptAt = android.os.SystemClock.elapsedRealtime()
        val locationKey = city?.let { "city_" + it.id } ?: "device"
        _uiState.update { it.copy(weather = it.weather.copy(isLoading = true, errorMessage = null)) }
        weatherJob = viewModelScope.launch {
            try {
                withTimeout(45_000L) {
                    val saved = withContext(Dispatchers.IO) { weatherStorage.readForecast(locationKey) }
                    ensureActive()
                    _uiState.update {
                        val data = it.weather.data ?: saved?.let { convertBundleUnits(it.data, it.units, state.units) }
                        it.copy(weather = it.weather.copy(data = data,
                            lastUpdatedMillis = it.weather.lastUpdatedMillis ?: saved?.updatedAt))
                    }
                    val location = if (city == null) {
                        locationRepository.getCurrentLocation(forceFresh = forceFreshLocation).getOrNull()
                    } else null
                    ensureActive()
                    val latitude = city?.latitude ?: location?.latitude
                    val longitude = city?.longitude ?: location?.longitude
                    if (latitude == null || longitude == null) {
                        android.util.Log.w("EncoreWeather", "Refresh stopped because device location is unavailable.")
                        showWeatherError("Device location is unavailable. Choose a city in Settings or turn on location.")
                        return@withTimeout
                    }
                    val forecast = weatherRepository.loadWeather(latitude, longitude, state.units, customApiKey).getOrThrow()
                    ensureActive()
                    val bundle = if (city == null) forecast else forecast.copy(locationLabel = city.label)
                    val updatedAt = System.currentTimeMillis()
                    withContext(Dispatchers.IO) {
                        weatherStorage.saveForecast(SavedForecast(locationKey, state.units, bundle, updatedAt))
                    }
                    ensureActive()
                    _uiState.update { it.copy(weather = WeatherUiState(false, bundle, lastUpdatedMillis = updatedAt)) }
                }
            } catch (_: TimeoutCancellationException) {
                ensureActive()
                showWeatherError("Weather refresh timed out. Try again or choose a city in Settings.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                android.util.Log.w("EncoreWeather", "Refresh stopped (${weatherFailureMessage(error)}).")
                showWeatherError(weatherFailureMessage(error))
            }
        }
    }

    private fun showWeatherError(message: String) {
        _uiState.update { it.copy(weather = it.weather.copy(isLoading = false, errorMessage = message)) }
    }

    fun updateApiKey(key: String) {
        customApiKey = key.trim().ifEmpty { null }
        weatherStorage.apiKey = customApiKey
        refreshWeather()
        startWeatherAutoRefresh()
    }

    fun toggleUnits() {
        val newUnits = if (_uiState.value.units == TemperatureUnit.METRIC) {
            TemperatureUnit.IMPERIAL
        } else {
            TemperatureUnit.METRIC
        }
        val converted = _uiState.value.weather.data?.let { bundle ->
            convertBundleUnits(bundle, _uiState.value.units, newUnits)
        }
        _uiState.update {
            it.copy(
                units = newUnits,
                weather = it.weather.copy(data = converted ?: it.weather.data)
            )
        }
        refreshWeather()
    }

    private fun convertBundleUnits(
        bundle: WeatherBundle,
        from: TemperatureUnit,
        to: TemperatureUnit
    ): WeatherBundle {
        if (from == to) return bundle
        val tempConverter: (Double) -> Double = { value ->
            if (to == TemperatureUnit.IMPERIAL) (value * 9 / 5) + 32 else (value - 32) * 5 / 9
        }
        val windConverter: (Double?) -> Double? = { value ->
            value?.let {
                if (to == TemperatureUnit.IMPERIAL) it * 2.23694 else it / 2.23694
            }
        }

        fun convertCurrent(c: com.example.alwaysondashboard.data.CurrentWeather) =
            c.copy(
                temperature = tempConverter(c.temperature),
                feelsLike = tempConverter(c.feelsLike),
                windSpeed = windConverter(c.windSpeed)
            )

        fun convertHourly(h: com.example.alwaysondashboard.data.HourlyWeather) =
            h.copy(temperature = tempConverter(h.temperature))

        fun convertDaily(d: com.example.alwaysondashboard.data.DailyWeather) =
            d.copy(
                minTemp = tempConverter(d.minTemp),
                maxTemp = tempConverter(d.maxTemp)
            )

        return bundle.copy(
            current = convertCurrent(bundle.current),
            hourly = bundle.hourly.map { convertHourly(it) },
            tomorrow = bundle.tomorrow?.let { convertDaily(it) }
        )
    }

    fun updateSecondaryZone(zoneId: String) {
        _uiState.update { it.copy(secondaryZoneId = zoneId) }
    }

    private fun startClock() {
        clockJob?.cancel()
        clockJob = viewModelScope.launch {
            val timeFormatter = DateTimeFormatter.ofPattern("hh:mm a", locale)
            val dateFormatter = DateTimeFormatter.ofPattern("EEE, MMM d yyyy", locale)
            while (isActive) {
                val now = LocalDateTime.now()
                val secondaryZone = java.time.ZoneId.of(_uiState.value.secondaryZoneId)
                val secondaryTime = now.atZone(java.time.ZoneId.systemDefault()).withZoneSameInstant(secondaryZone)
                _uiState.update {
                    it.copy(
                        clock = ClockState(
                            timeText = now.format(timeFormatter),
                            dateText = now.format(dateFormatter),
                            secondaryTimeText = secondaryTime.toLocalTime().format(timeFormatter),
                            secondaryZoneLabel = SecondaryTimeZones.clockLabel(secondaryZone.id, locale),
                            localDate = now.toLocalDate()
                        )
                    )
                }
                val today = now.toLocalDate()
                if (lastCalendarDay != today && _uiState.value.hasCalendarPermission) {
                    lastCalendarDay = today
                    refreshCalendar()
                }
                val minuteBucket = System.currentTimeMillis() / 60_000L
                if (lastCalendarPruneMinute != minuteBucket) {
                    lastCalendarPruneMinute = minuteBucket
                    pruneExpiredToday()
                }
                val millisUntilNextSecond = 1000 - (System.currentTimeMillis() % 1000)
                delay(millisUntilNextSecond)
            }
        }
    }

    private fun pruneExpiredToday() {
        val nowMillis = System.currentTimeMillis()
        val filtered = pruneExpired(_uiState.value.calendarEvents, nowMillis)
        if (filtered != _uiState.value.calendarEvents) {
            _uiState.update { it.copy(calendarEvents = filtered) }
        }
    }

    private fun pruneExpired(events: List<CalendarEvent>, nowMillis: Long = System.currentTimeMillis()): List<CalendarEvent> {
        return events.filter { it.allDay || it.endMillis >= nowMillis }
    }

    override fun onCleared() {
        clockJob?.cancel()
        weatherAutoJob?.cancel()
        super.onCleared()
    }

    companion object {
        fun Factory(appContext: Context): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val weatherRepo = WeatherRepository.create()
                    val locationRepo = LocationRepository.create(appContext)
                    val calendarRepo = CalendarRepository(appContext)
                    return DashboardViewModel(
                        calendarRepository = calendarRepo,
                        locationRepository = locationRepo,
                        weatherRepository = weatherRepo,
                        weatherStorage = WeatherStorage(appContext)
                    ) as T
                }
            }
        }
    }
}
