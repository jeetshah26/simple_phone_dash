package com.example.alwaysondashboard.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

data class WeatherCity(val id: Long, val label: String, val latitude: Double, val longitude: Double)

internal class OpenMeteo(private val client: OkHttpClient) {
    suspend fun search(query: String): List<WeatherCity> {
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", query.trim())
            .addQueryParameter("count", "8").build()
        val results = get(url).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).map { index ->
            val item = results.getJSONObject(index)
            val label = listOf("name", "admin1", "country")
                .map { item.optString(it, "") }.filter { it.isNotBlank() }.distinct().joinToString(", ")
            WeatherCity(item.getLong("id"), label, item.getDouble("latitude"), item.getDouble("longitude"))
        }
    }

    suspend fun forecast(lat: Double, lon: Double, units: TemperatureUnit): WeatherBundle {
        val imperial = units == TemperatureUnit.IMPERIAL
        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", lat.toString())
            .addQueryParameter("longitude", lon.toString())
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("timeformat", "unixtime")
            .addQueryParameter("forecast_days", "2")
            .addQueryParameter("temperature_unit", if (imperial) "fahrenheit" else "celsius")
            .addQueryParameter("wind_speed_unit", if (imperial) "mph" else "ms")
            .addQueryParameter("current", "temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day")
            .addQueryParameter("hourly", "temperature_2m,precipitation_probability,weather_code,is_day")
            .addQueryParameter("daily", "temperature_2m_min,temperature_2m_max,weather_code,sunrise,sunset")
            .build()
        val response = get(url)
        val zone = ZoneId.of(response.getString("timezone"))
        val current = response.getJSONObject("current")
        val conditions = condition(current.getInt("weather_code"), current.optInt("is_day", 1) == 1)
        val hourly = response.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val now = current.getLong("time")
        val hours = (0 until times.length()).asSequence().filter { times.getLong(it) > now }.mapNotNull {
            val temperature = hourly.getJSONArray("temperature_2m").optDouble(it)
            if (!temperature.isFinite()) return@mapNotNull null
            HourlyWeather(
                Instant.ofEpochSecond(times.getLong(it)), temperature,
                condition(hourly.getJSONArray("weather_code").optInt(it, -1),
                    hourly.getJSONArray("is_day").optInt(it, 1) == 1).second,
                hourly.getJSONArray("precipitation_probability").optDouble(it).takeIf(Double::isFinite)?.div(100)
            )
        }.take(12).toList()
        val daily = response.getJSONObject("daily")
        val tomorrow = condition(daily.getJSONArray("weather_code").optInt(1, -1), true)
        return WeatherBundle(
            locationLabel = "Current location",
            current = CurrentWeather(current.getDouble("temperature_2m"),
                current.getDouble("apparent_temperature"), conditions.first, conditions.second,
                current.optInt("relative_humidity_2m", -1).takeIf { it >= 0 },
                current.optDouble("wind_speed_10m").takeIf(Double::isFinite)),
            hourly = hours,
            tomorrow = DailyWeather(Instant.ofEpochSecond(daily.getJSONArray("time").getLong(1)),
                daily.getJSONArray("temperature_2m_min").getDouble(1),
                daily.getJSONArray("temperature_2m_max").getDouble(1), tomorrow.first, tomorrow.second),
            sunrise = Instant.ofEpochSecond(daily.getJSONArray("sunrise").getLong(0)),
            sunset = Instant.ofEpochSecond(daily.getJSONArray("sunset").getLong(0)),
            source = "Open-Meteo",
            timeZoneId = zone.id
        )
    }

    private suspend fun get(url: HttpUrl): JSONObject = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Weather service unavailable")
            JSONObject(response.body?.string() ?: throw IOException("Empty weather response"))
        }
    }

    private fun condition(code: Int, day: Boolean): Pair<String, String> {
        val (label, icon) = when (code) {
            0 -> "Clear" to "01"
            1, 2 -> "Partly cloudy" to "02"
            3 -> "Overcast" to "04"
            45, 48 -> "Fog" to "50"
            51, 53, 55, 56, 57 -> "Drizzle" to "09"
            61, 63, 65, 66, 67, 80, 81, 82 -> "Rain" to "10"
            71, 73, 75, 77, 85, 86 -> "Snow" to "13"
            95, 96, 99 -> "Thunderstorms" to "11"
            else -> "Weather unavailable" to "04"
        }
        return label to (icon + if (day) "d" else "n")
    }
}
