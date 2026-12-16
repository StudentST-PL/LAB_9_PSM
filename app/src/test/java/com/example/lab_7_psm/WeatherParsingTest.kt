package com.example.lab_7_psm

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherParsingTest {

    private fun readResourceFile(fileName: String): String {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream(fileName)) {
            "Nie znaleziono pliku zasobów testowych: $fileName"
        }
        return stream.bufferedReader().use { it.readText() }
    }

    @Test
    fun parsesSavedWeatherResponseCorrectly() {
        val rawJson = readResourceFile("weather_response.json")

        val response = RetrofitClient.json.decodeFromString<WeatherResponse>(rawJson)

        assertEquals("Tarnów", response.name)
        assertEquals("zachmurzenie małe", response.weather.first().description)
        assertEquals("03d", response.weather.first().icon)
        assertEquals(17.4, response.main.temp, 0.001)
        assertEquals(16.8, response.main.feelsLike, 0.001)
        assertEquals(62, response.main.humidity)
        assertEquals(1016, response.main.pressure)
        assertEquals(3.6, response.wind.speed, 0.001)
    }

    @Test
    fun ignoresUnknownFieldsInServerResponse() {
        val rawJson = readResourceFile("weather_response.json")
        val jsonWithExtraField = rawJson.replaceFirst(
            "{",
            """{"unknown_future_field": "unexpected_value", "uv_index": 5.2,"""
        )

        val response = RetrofitClient.json.decodeFromString<WeatherResponse>(jsonWithExtraField)

        assertEquals("Tarnów", response.name)
        assertEquals(17.4, response.main.temp, 0.001)
    }
}