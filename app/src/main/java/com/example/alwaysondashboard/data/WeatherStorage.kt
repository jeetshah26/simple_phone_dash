package com.example.alwaysondashboard.data

import android.content.Context
import com.squareup.moshi.FromJson
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.time.Instant

data class SavedForecast(
    val locationKey: String,
    val units: TemperatureUnit,
    val data: WeatherBundle,
    val updatedAt: Long
)

class WeatherStorage(context: Context) {
    private val preferences = context.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private val moshi = Moshi.Builder().add(InstantJsonAdapter()).add(KotlinJsonAdapterFactory()).build()
    private val cityAdapter = moshi.adapter(WeatherCity::class.java)
    private val forecastAdapter = moshi.adapter(SavedForecast::class.java)

    var apiKey: String?
        get() = preferences.getString("api_key", null)?.takeIf { it.isNotBlank() }
        set(value) {
            preferences.edit().putString("api_key", value?.trim()?.takeIf { it.isNotBlank() }).apply()
        }

    var city: WeatherCity?
        get() = runCatching { preferences.getString("city", null)?.let(cityAdapter::fromJson) }.getOrNull()
        set(value) {
            preferences.edit().putString("city", value?.let(cityAdapter::toJson)).apply()
        }

    fun readForecast(locationKey: String): SavedForecast? = runCatching {
        preferences.getString(cacheKey(locationKey), null)?.let(forecastAdapter::fromJson)
            ?.takeIf { it.locationKey == locationKey }
    }.getOrNull()

    fun saveForecast(forecast: SavedForecast) {
        preferences.edit().putString(cacheKey(forecast.locationKey), forecastAdapter.toJson(forecast)).apply()
    }

    private fun cacheKey(locationKey: String) =
        if (locationKey == "device") "forecast_device" else "forecast_selected_city"

    private class InstantJsonAdapter {
        @ToJson fun encode(value: Instant): String = value.toString()
        @FromJson fun decode(value: String): Instant = Instant.parse(value)
    }
}
