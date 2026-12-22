package com.example.alwaysondashboard.data

import android.util.Log
import com.example.alwaysondashboard.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

class WeatherRepository(
    private val service: OpenWeatherService,
    private val locale: Locale = Locale.getDefault(),
    client: OkHttpClient = OkHttpClient()
    ) {

    private val openMeteo = OpenMeteo(client)

    suspend fun searchCities(query: String): List<WeatherCity> = openMeteo.search(query)

    suspend fun loadWeather(
        latitude: Double,
        longitude: Double,
        units: TemperatureUnit,
        apiKeyOverride: String? = null
    ): Result<WeatherBundle> {
        val apiKey = apiKeyOverride?.takeIf { it.isNotBlank() } ?: BuildConfig.OPEN_WEATHER_API_KEY
        return try {
            val forecast = if (apiKey.isBlank()) null else try {
                withContext(Dispatchers.IO) {
                    val current = service.currentWeather(latitude, longitude, units.apiValue, apiKey)
                    val forecast = service.forecast(latitude, longitude, units.apiValue, apiKey)
                    toDomain(current, forecast, locale)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("EncoreWeather", "OpenWeather failed (${weatherFailureMessage(error)}). Trying Open-Meteo.")
                null
            }
            Result.success(forecast ?: openMeteo.forecast(latitude, longitude, units))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val causes = generateSequence<Throwable>(error) { it.cause }.joinToString(" -> ") { it.javaClass.simpleName }
            Log.w("EncoreWeather", "Weather refresh failed (${weatherFailureMessage(error)}). $causes")
            Result.failure(error)
        }
    }

    companion object {
        fun create(): WeatherRepository {
            val client = weatherHttpClient()

            val moshi = Moshi.Builder()
                .add(KotlinJsonAdapterFactory())
                .build()
            val retrofit = Retrofit.Builder()
                .baseUrl("https://api.openweathermap.org/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()

            return WeatherRepository(retrofit.create(OpenWeatherService::class.java), client = client)
        }
    }
}

internal fun weatherHttpClient(): OkHttpClient {
    val platformTrust = TrustManagerFactory.getInstance(
        TrustManagerFactory.getDefaultAlgorithm()
    ).apply { init(null as KeyStore?) }
    val trustStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null)
    }
    platformTrust.trustManagers.filterIsInstance<X509TrustManager>()
        .flatMap { it.acceptedIssuers.toList() }
        .forEachIndexed { index, certificate -> trustStore.setCertificateEntry("platform_$index", certificate) }

    // Current weather providers use ISRG and Sectigo roots missing on older phones.
    // Public roots come from letsencrypt.org/certificates and Sectigo's CA downloads.
    val certificates = requireNotNull(WeatherRepository::class.java.getResourceAsStream("/weather_roots.pem"))
        .use { CertificateFactory.getInstance("X.509").generateCertificates(it) }
    certificates.forEachIndexed { index, certificate ->
        trustStore.setCertificateEntry("weather_$index", certificate)
    }
    val trustManager = TrustManagerFactory.getInstance(
        TrustManagerFactory.getDefaultAlgorithm()
    ).apply { init(trustStore) }.trustManagers.filterIsInstance<X509TrustManager>().single()
    val tls = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(trustManager), null)
    }
    return OkHttpClient.Builder()
        .sslSocketFactory(tls.socketFactory, trustManager)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
}

internal fun weatherFailureMessage(error: Exception): String = when (error) {
    is java.net.UnknownHostException -> "Cannot reach the weather service. Check your internet connection."
    is javax.net.ssl.SSLException -> "Cannot establish a secure weather connection. Check the device date and time."
    is java.io.InterruptedIOException -> "The weather service took too long to respond. Try again."
    is retrofit2.HttpException -> when (error.code()) {
        401, 403 -> "The weather service rejected the API key. Check your key in Settings."
        429 -> "The weather service request limit was reached. Try again later."
        else -> "The weather service is unavailable. Try again later."
    }
    is java.io.IOException -> "Cannot connect to the weather service. Check your internet connection."
    else -> "Could not read the weather forecast. Try again later."
}

private fun toDomain(
    current: CurrentWeatherResponse,
    forecast: ForecastResponse,
    locale: Locale
): WeatherBundle {
    val description = current.weather.firstOrNull()?.description
    val offset = ZoneOffset.ofTotalSeconds(forecast.city.timezone ?: 0)
    val zoneId: ZoneId = offset

    val currentWeather = CurrentWeather(
        temperature = current.main.temp,
        feelsLike = current.main.feelsLike,
        description = description?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
            ?: "Unknown",
        icon = current.weather.firstOrNull()?.icon,
        humidity = current.main.humidity,
        windSpeed = current.wind?.speed
    )
    val sunrise = current.sys?.sunrise?.let { Instant.ofEpochSecond(it) }
    val sunset = current.sys?.sunset?.let { Instant.ofEpochSecond(it) }

    val hourlyDomain = forecast.list.take(12).map {
        HourlyWeather(
            time = Instant.ofEpochSecond(it.dt),
            temperature = it.main.temp,
            icon = it.weather.firstOrNull()?.icon,
            precipitationChance = it.pop
        )
    }

    val tomorrowDate = LocalDate.now(zoneId).plusDays(1)
    val tomorrowItems = forecast.list.filter {
        Instant.ofEpochSecond(it.dt).atZone(zoneId).toLocalDate() == tomorrowDate
    }
    val tomorrow = if (tomorrowItems.isNotEmpty()) {
        val minCandidates = tomorrowItems.mapNotNull { it.main.tempMin }
        val maxCandidates = tomorrowItems.mapNotNull { it.main.tempMax }
        val minTemp = minCandidates.minOrNull() ?: tomorrowItems.minOf { it.main.temp }
        val maxTemp = maxCandidates.maxOrNull() ?: tomorrowItems.maxOf { it.main.temp }
        val desc = tomorrowItems.firstOrNull()?.weather?.firstOrNull()?.description
        DailyWeather(
            date = tomorrowDate.atStartOfDay(zoneId).toInstant(),
            minTemp = minTemp,
            maxTemp = maxTemp,
            description = desc?.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString() }
                ?: "N/A",
            icon = tomorrowItems.firstOrNull()?.weather?.firstOrNull()?.icon
        )
    } else null

    return WeatherBundle(
        locationLabel = forecast.city.name ?: "Current location",
        current = currentWeather,
        hourly = hourlyDomain,
        tomorrow = tomorrow,
        sunrise = sunrise,
        sunset = sunset,
        timeZoneId = zoneId.id
    )
}

interface OpenWeatherService {
    @GET("data/2.5/weather")
    suspend fun currentWeather(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("units") units: String,
        @Query("appid") apiKey: String
    ): CurrentWeatherResponse

    @GET("data/2.5/forecast")
    suspend fun forecast(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("units") units: String,
        @Query("appid") apiKey: String
    ): ForecastResponse
}

data class WeatherIcon(
    val id: Int,
    val main: String?,
    val description: String?,
    val icon: String?
)

data class WeatherMain(
    val temp: Double,
    @Json(name = "feels_like") val feelsLike: Double,
    @Json(name = "temp_min") val tempMin: Double? = null,
    @Json(name = "temp_max") val tempMax: Double? = null,
    val humidity: Int?
)

data class Wind(val speed: Double?)

data class CurrentWeatherResponse(
    val weather: List<WeatherIcon>,
    val main: WeatherMain,
    val wind: Wind?,
    val sys: CurrentSys?
)

data class ForecastResponse(
    val city: ForecastCity,
    val list: List<ForecastItem>
)

data class ForecastCity(
    val name: String?,
    val timezone: Int?
)

data class ForecastItem(
    val dt: Long,
    val main: WeatherMain,
    val weather: List<WeatherIcon>,
    val pop: Double?
)

data class CurrentSys(
    val sunrise: Long?,
    val sunset: Long?
)
