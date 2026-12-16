package com.example.lab_7_psm

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.net.HttpURLConnection
import java.util.Locale
import kotlin.math.roundToInt

class WeatherViewModel : ViewModel() {
    var uiState by mutableStateOf<WeatherUiState>(WeatherUiState.Loading)
        private set

    private var started = false

    fun loadWeather(city: String) {
        if (started) return
        started = true

        if (city.isBlank()) {
            uiState = WeatherUiState.Error("Nie podano nazwy miasta.")
            return
        }

        viewModelScope.launch {
            uiState = WeatherUiState.Loading
            uiState = fetchWeatherFromApi(city)
        }
    }

    private suspend fun fetchWeatherFromApi(city: String): WeatherUiState {
        return try {
            val response = RetrofitClient.api.getCurrentWeather(
                city = city,
                lang = Locale.getDefault().language
            )
            Log.d("WeatherTag", "Odpowiedź Retrofit: $response")

            val description = response.weather.firstOrNull()?.description
                ?.replaceFirstChar { it.uppercase() }
                .orEmpty()

            WeatherUiState.Success(
                WeatherData(
                    cityName = response.name.ifBlank { city },
                    description = description,
                    temp = response.main.temp,
                    feelsLike = response.main.feelsLike,
                    humidity = response.main.humidity,
                    pressure = response.main.pressure,
                    windSpeed = response.wind.speed
                )
            )
        } catch (e: HttpException) {
            Log.e("WeatherTag", "Błąd HTTP: ${e.code()}", e)
            when (e.code()) {
                HttpURLConnection.HTTP_NOT_FOUND ->
                    WeatherUiState.Error("Nie znaleziono takiego miasta. Proszę sprawdzić pisownię.")
                HttpURLConnection.HTTP_UNAUTHORIZED ->
                    WeatherUiState.Error("Błąd autoryzacji (HTTP 401) – nieprawidłowy lub nieaktywny klucz API.")
                else ->
                    WeatherUiState.Error("Błąd serwera (HTTP ${e.code()}).")
            }
        } catch (e: SerializationException) {
            Log.e("WeatherTag", "Błąd deserializacji JSON", e)
            WeatherUiState.Error("Otrzymano nieoczekiwaną odpowiedź z serwera.")
        } catch (e: IOException) {
            Log.e("WeatherTag", "Błąd sieci", e)
            WeatherUiState.Error("Brak połączenia z siecią lub przekroczono czas oczekiwania.")
        }
    }
}

class WeatherActivity : ComponentActivity() {
    private val viewModel: WeatherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val city = intent.getStringExtra(EXTRA_CITY).orEmpty()
        viewModel.loadWeather(city)

        setContent {
            val state = viewModel.uiState

            LaunchedEffect(state) {
                when (state) {
                    is WeatherUiState.Success -> {
                        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_LAST_CITY, state.data.cityName)
                            .apply()
                    }

                    is WeatherUiState.Error -> {
                        val resultIntent = Intent().apply {
                            putExtra(EXTRA_ERROR, state.message)
                        }
                        setResult(Activity.RESULT_CANCELED, resultIntent)
                        finish()
                    }

                    is WeatherUiState.Loading -> Unit
                }
            }

            Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                WeatherScreen(
                    city = city,
                    state = state,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
fun WeatherScreen(
    city: String,
    state: WeatherUiState,
    modifier: Modifier = Modifier
) {
    when (state) {
        is WeatherUiState.Loading -> {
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

        is WeatherUiState.Success -> {
            val data = state.data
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

        is WeatherUiState.Error -> Unit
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