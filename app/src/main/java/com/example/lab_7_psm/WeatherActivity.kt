package com.example.lab_7_psm

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.net.HttpURLConnection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class WeatherViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(WeatherUiState())
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private var currentCity: String = ""
    private var isForeground: Boolean = true
    private var elapsedForegroundSeconds: Int = 0
    private var autoRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            observeNetworkAvailability(application).collect { online ->
                val wasOffline = !_uiState.value.isOnline
                _uiState.update { it.copy(isOnline = online) }

                if (online && wasOffline && currentCity.isNotBlank() && !_uiState.value.isInitialLoading) {
                    elapsedForegroundSeconds = 0
                    _uiState.update { it.copy(isRefreshing = true) }
                    try {
                        fetchWeatherFromApi(currentCity, source = "odzyskanie sieci")
                    } finally {
                        _uiState.update { it.copy(isRefreshing = false) }
                    }
                }
            }
        }
    }

    fun onForegroundChanged(foreground: Boolean) {
        isForeground = foreground
        Log.d("WeatherTag", "Zmiana widoczności ekranu: isForeground=$foreground (licznik=${elapsedForegroundSeconds}s)")
    }

    fun loadInitialWeather(city: String) {
        if (currentCity == city && (uiState.value.data != null || uiState.value.isInitialLoading)) {
            return
        }
        currentCity = city
        elapsedForegroundSeconds = 0

        if (city.isBlank()) {
            _uiState.update {
                it.copy(isInitialLoading = false, errorMessage = "Nie podano nazwy miasta.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isInitialLoading = true, errorMessage = null) }
            try {
                fetchWeatherFromApi(city, source = "start ekranu")
            } finally {
                _uiState.update { it.copy(isInitialLoading = false) }
            }
        }

        startAutoRefreshTimer()
    }

    fun refreshManually() {
        val city = currentCity
        if (!_uiState.value.isOnline || city.isBlank() || _uiState.value.isRefreshing || _uiState.value.isInitialLoading) {
            return
        }

        elapsedForegroundSeconds = 0
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            try {
                fetchWeatherFromApi(city, source = "gest pociągnięcia w dół")
            } finally {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    private fun startAutoRefreshTimer() {
        if (autoRefreshJob?.isActive == true) return

        autoRefreshJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                if (isForeground && _uiState.value.isOnline && currentCity.isNotBlank() && _uiState.value.data != null) {
                    elapsedForegroundSeconds++
                    if (elapsedForegroundSeconds >= 300) {
                        elapsedForegroundSeconds = 0
                        fetchWeatherFromApi(currentCity, source = "automatyczne co 5 min")
                    }
                }
            }
        }
    }

    private suspend fun fetchWeatherFromApi(city: String, source: String) {
        val now = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        Log.d("WeatherTag", "[$now] Pobieranie pogody dla: $city ($source)")

        try {
            val response = RetrofitClient.api.getCurrentWeather(
                city = city,
                lang = Locale.getDefault().language
            )

            val firstWeather = response.weather.firstOrNull()
            val description = firstWeather?.description
                ?.replaceFirstChar { it.uppercase() }
                .orEmpty()
            val iconCode = firstWeather?.icon.orEmpty()

            val updatedTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val weatherData = WeatherData(
                cityName = response.name.ifBlank { city },
                description = description,
                iconCode = iconCode,
                temp = response.main.temp,
                feelsLike = response.main.feelsLike,
                humidity = response.main.humidity,
                pressure = response.main.pressure,
                windSpeed = response.wind.speed,
                updatedAt = updatedTime
            )

            _uiState.update {
                it.copy(
                    data = weatherData,
                    errorMessage = null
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
            _uiState.update { it.copy(errorMessage = message) }
        } catch (e: SerializationException) {
            Log.e("WeatherTag", "Błąd deserializacji JSON", e)
            _uiState.update {
                it.copy(errorMessage = "Otrzymano nieoczekiwaną odpowiedź z serwera.")
            }
        } catch (e: IOException) {
            Log.e("WeatherTag", "Błąd sieci", e)
            _uiState.update {
                it.copy(errorMessage = "Brak połączenia z siecią lub przekroczono czas oczekiwania.")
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherScreen(
    city: String,
    onSaveLastCity: (String) -> Unit,
    onInitialError: (String) -> Unit,
    modifier: Modifier = Modifier,
    weatherViewModel: WeatherViewModel = viewModel()
) {
    val uiState by weatherViewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> weatherViewModel.onForegroundChanged(true)
                Lifecycle.Event.ON_STOP -> weatherViewModel.onForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(city) {
        weatherViewModel.loadInitialWeather(city)
    }

    LaunchedEffect(uiState.data, uiState.errorMessage) {
        val data = uiState.data
        val error = uiState.errorMessage
        if (data != null) {
            onSaveLastCity(data.cityName)
        } else if (error != null && !uiState.isInitialLoading) {
            onInitialError(error)
        }
    }

    when {
        uiState.isInitialLoading && uiState.data == null -> {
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
            if (uiState.isOnline) {
                val pullRefreshState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = { weatherViewModel.refreshManually() },
                    state = pullRefreshState,
                    modifier = modifier.fillMaxSize()
                ) {
                    WeatherDetailsContent(data = data, uiState = uiState)
                }
            } else {
                Box(modifier = modifier.fillMaxSize()) {
                    WeatherDetailsContent(data = data, uiState = uiState)
                }
            }
        }
    }
}

@Composable
private fun WeatherDetailsContent(
    data: WeatherData,
    uiState: WeatherUiState
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!uiState.isOnline) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Brak połączenia z internetem – odświeżanie niedostępne",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else if (uiState.errorMessage != null) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = uiState.errorMessage,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = "https://openweathermap.org/img/wn/${data.iconCode}@2x.png",
                contentDescription = data.description.ifBlank { "Ikona warunków pogodowych" },
                placeholder = rememberVectorPainter(Icons.Default.Refresh),
                error = rememberVectorPainter(Icons.Default.Warning),
                modifier = Modifier.size(64.dp)
            )

            Column {
                Text(
                    text = data.cityName,
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = data.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = "${data.temp.roundToInt()}°C",
            style = MaterialTheme.typography.displayLarge
        )

        Spacer(modifier = Modifier.height(8.dp))

        WeatherDetailRow("Odczuwalna", "${data.feelsLike.roundToInt()}°C")
        WeatherDetailRow("Wilgotność", "${data.humidity}%")
        WeatherDetailRow("Ciśnienie", "${data.pressure} hPa")
        WeatherDetailRow("Wiatr", "${data.windSpeed} m/s")

        Text(
            text = "Zaktualizowano o ${data.updatedAt}",
            style = MaterialTheme.typography.bodySmall,
            color = if (uiState.isOnline) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            }
        )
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