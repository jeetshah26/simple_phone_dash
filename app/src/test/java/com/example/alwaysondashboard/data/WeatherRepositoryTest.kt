package com.example.alwaysondashboard.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class WeatherRepositoryTest {
    @Test
    fun currentWeatherCertificateRootsAreValidAndTrusted() {
        val expected = setOf(
            "96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6",
            "69729b8e15a86efc177a57afb7171dfc64add28c2fca8cf1507e34453ccb1470",
            "7bb647a62aeeac88bf257aa522d01ffea395e0ab45c73f93f65654ec38f25a06"
        )
        val roots = requireNotNull(javaClass.getResourceAsStream("/weather_roots.pem")).use {
            java.security.cert.CertificateFactory.getInstance("X.509").generateCertificates(it)
        }.map { it as java.security.cert.X509Certificate }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        fun fingerprint(certificate: java.security.cert.X509Certificate) =
            digest.digest(certificate.encoded).joinToString("") { "%02x".format(it) }

        assertEquals(expected, roots.map(::fingerprint).toSet())
        roots.forEach {
            it.checkValidity()
            it.verify(it.publicKey)
            assertTrue(it.basicConstraints >= 0)
        }
        val trusted = requireNotNull(weatherHttpClient().x509TrustManager).acceptedIssuers.map(::fingerprint).toSet()
        assertTrue(trusted.containsAll(expected))
        assertTrue(trusted.size > expected.size)
    }

    @Test
    fun openWeatherForecastUsesProvidedKeyAndBothEndpoints() = runBlocking {
        val keys = mutableListOf<String>()
        val service = object : OpenWeatherService {
            override suspend fun currentWeather(lat: Double, lon: Double, units: String, apiKey: String): CurrentWeatherResponse {
                keys.add(apiKey)
                return CurrentWeatherResponse(
                    listOf(WeatherIcon(800, "Clear", "clear sky", "01d")),
                    WeatherMain(32.0, 28.0, humidity = 60), null, null
                )
            }

            override suspend fun forecast(lat: Double, lon: Double, units: String, apiKey: String): ForecastResponse {
                keys.add(apiKey)
                return ForecastResponse(ForecastCity("Detroit", -18000), emptyList())
            }
        }

        val result = WeatherRepository(service).loadWeather(42.33, -83.05, TemperatureUnit.IMPERIAL, "test-key")
        assertTrue(result.isSuccess)
        assertEquals(listOf("test-key", "test-key"), keys)
        assertEquals("Detroit", result.getOrThrow().locationLabel)
        assertEquals("OpenWeather", result.getOrThrow().source)
    }

    @Test
    fun cancelledOpenWeatherRequestDoesNotStartFallback() = runBlocking {
        val cancelled = CancellationException("Superseded refresh")
        val service = object : OpenWeatherService {
            override suspend fun currentWeather(lat: Double, lon: Double, units: String, apiKey: String): CurrentWeatherResponse {
                throw cancelled
            }

            override suspend fun forecast(lat: Double, lon: Double, units: String, apiKey: String): ForecastResponse {
                error("Cancelled refresh must stop before requesting the forecast")
            }
        }

        try {
            WeatherRepository(service).loadWeather(42.33, -83.05, TemperatureUnit.IMPERIAL, "test-key")
            fail("Cancellation must propagate")
        } catch (error: CancellationException) {
            assertEquals(cancelled.message, error.message)
        }
    }

    @Test
    fun authenticationAndRateLimitFailuresHaveDistinctMessages() {
        val authentication = weatherFailureMessage(HttpException(Response.error<Any>(401, "{}".toResponseBody())))
        val limit = weatherFailureMessage(HttpException(Response.error<Any>(429, "{}".toResponseBody())))
        assertTrue(authentication.contains("API key"))
        assertTrue(limit.contains("limit"))
    }

    @Test
    fun diagnosticMessagesExcludeRequestUrlsAndCredentials() {
        val detail = "https://weather.example/?appid=secret-test-key"
        for (error in listOf(UnknownHostException(detail), SSLHandshakeException(detail), IllegalStateException(detail))) {
            val message = weatherFailureMessage(error)
            assertFalse(message.contains(detail))
            assertFalse(message.contains("secret-test-key"))
        }
        assertTrue(weatherFailureMessage(UnknownHostException()).contains("internet"))
        assertTrue(weatherFailureMessage(SSLHandshakeException("")).contains("date and time"))
    }
}
