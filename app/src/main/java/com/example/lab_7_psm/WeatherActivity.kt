package com.example.lab_7_psm

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.net.HttpURLConnection
import java.util.Locale
import kotlin.math.roundToInt

class WeatherViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(WeatherUiState())
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private var loadedCity: String? = null

    fun loadWeather(city: String) {
        if (loadedCity == city) return
        loadedCity = city

        if (city.isBlank()) {
            _uiState.update {
                it.copy(isLoading = false, errorMessage = "Nie podano nazwy miasta.")
            }
            return
        }

        viewModelScope.launch {
            Log.d("WeatherTag", "Wysyłam zapytanie o pogodę dla: $city")
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            fetchWeatherFromApi(city)
        }
    }

    private suspend fun fetchWeatherFromApi(city: String) {
        try {
            val response = RetrofitClient.api.getCurrentWeather(
                city = city,
                lang = Locale.getDefault().language
            )
            Log.d("WeatherTag", "Odpowiedź Retrofit: $response")

            val description = response.weather.firstOrNull()?.description
                ?.replaceFirstChar { it.uppercase() }
                .orEmpty()

            val weatherData = WeatherData(
                cityName = response.name.ifBlank { city },
                description = description,
                temp = response.main.temp,
                feelsLike = response.main.feelsLike,
                humidity = response.main.humidity,
                pressure = response.main.pressure,
                windSpeed = response.wind.speed
            )

            _uiState.update {
                it.copy(
                    data = weatherData,
                    errorMessage = null,
                    isLoading = false
                )
            }
        } catch (e: HttpException) {
            Log.e("WeatherTag", "Błąd HTTP: ${e.code()}", e)
            val message = when (e.code()) {
                HttpURLConnection.HTTP_NOT_FOUND ->
                    "Nie znaleziono takiego miasta. Proszę sprawdzić pisownię."
                HttpURLConnection.HTTP_UNAUTHORIZED ->
                    "Błąd autoryzacji (HTTP 401) – nieprawidłowy lub nieaktywny klucz API."
                else ->
                    "Błąd serwera (HTTP ${e.code()})."
            }
            _uiState.update { it.copy(isLoading = false, errorMessage = message) }
        } catch (e: SerializationException) {
            Log.e("WeatherTag", "Błąd deserializacji JSON", e)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "Otrzymano nieoczekiwaną odpowiedź z serwera."
                )
            }
        } catch (e: IOException) {
            Log.e("WeatherTag", "Błąd sieci", e)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "Brak połączenia z siecią lub przekroczono czas oczekiwania."
                )
            }
        }
    }
}

class WeatherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val city = intent.getStringExtra(EXTRA_CITY).orEmpty()

        setContent {
            Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                WeatherScreen(
                    city = city,
                    onSaveLastCity = { validCity ->
                        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_LAST_CITY, validCity)
                            .apply()
                    },
                    onInitialError = { errorMsg ->
                        val resultIntent = Intent().apply {
                            putExtra(EXTRA_ERROR, errorMsg)
                        }
                        setResult(Activity.RESULT_CANCELED, resultIntent)
                        finish()
                    },
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
fun WeatherScreen(
    city: String,
    onSaveLastCity: (String) -> Unit,
    onInitialError: (String) -> Unit,
    modifier: Modifier = Modifier,
    weatherViewModel: WeatherViewModel = viewModel()
) {
    val uiState by weatherViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(city) {
        weatherViewModel.loadWeather(city)
    }

    LaunchedEffect(uiState.data, uiState.errorMessage) {
        val data = uiState.data
        val error = uiState.errorMessage
        if (data != null) {
            onSaveLastCity(data.cityName)
        } else if (error != null) {
            onInitialError(error)
        }
    }

    when {
        uiState.isLoading && uiState.data == null -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Pobieranie pogody dla: $city...",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }

        uiState.data != null -> {
            val data = uiState.data!!
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = data.cityName,
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = data.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${data.temp.roundToInt()}°C",
                    style = MaterialTheme.typography.displayLarge
                )

                Spacer(modifier = Modifier.height(8.dp))

                WeatherDetailRow("Odczuwalna", "${data.feelsLike.roundToInt()}°C")
                WeatherDetailRow("Wilgotność", "${data.humidity}%")
                WeatherDetailRow("Ciśnienie", "${data.pressure} hPa")
                WeatherDetailRow("Wiatr", "${data.windSpeed} m/s")
            }
        }
    }
}

@Composable
fun WeatherDetailRow(label: String, value: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(text = value, style = MaterialTheme.typography.titleMedium)
        }
    }
}