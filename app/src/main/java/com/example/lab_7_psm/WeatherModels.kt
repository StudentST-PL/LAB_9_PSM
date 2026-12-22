package com.example.lab_7_psm

const val EXTRA_CITY = "extra_city"
const val EXTRA_ERROR = "extra_error"
const val PREFS_NAME = "weather_prefs"
const val KEY_LAST_CITY = "last_city"

const val KEY_LOCATION_PERMISSION_ASKED = "location_permission_asked"

const val EXTRA_LAT = "extra_lat"

const val EXTRA_LON = "extra_lon"
data class WeatherData(
    val cityName: String,
    val description: String,
    val iconCode: String,
    val temp: Double,
    val feelsLike: Double,
    val humidity: Int,
    val pressure: Int,
    val windSpeed: Double,
    val updatedAt: String
)

data class WeatherUiState(
    val data: WeatherData? = null,
    val errorMessage: String? = null,
    val isInitialLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isOnline: Boolean = true
)