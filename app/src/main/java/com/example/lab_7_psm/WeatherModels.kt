package com.example.lab_7_psm

const val EXTRA_CITY = "extra_city"
const val EXTRA_ERROR = "extra_error"
const val PREFS_NAME = "weather_prefs"
const val KEY_LAST_CITY = "last_city"

data class WeatherData(
    val cityName: String,
    val description: String,
    val temp: Double,
    val feelsLike: Double,
    val humidity: Int,
    val pressure: Int,
    val windSpeed: Double
)

data class WeatherUiState(
    val data: WeatherData? = null,
    val errorMessage: String? = null,
    val isLoading: Boolean = false,
    val isOnline: Boolean = true
)