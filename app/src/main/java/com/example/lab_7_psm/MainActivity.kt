package com.example.lab_7_psm

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION
)

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun hasLocationPermission(context: Context): Boolean {
    val fineGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val coarseGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    return fineGranted || coarseGranted
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    context.startActivity(intent)
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }
    context.startActivity(intent)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedCity = prefs.getString(KEY_LAST_CITY, "").orEmpty()

        setContent {
            Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                CityInputScreen(
                    initialCity = savedCity,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
fun CityInputScreen(
    initialCity: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember(context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    val isOnline by remember(context) {
        observeNetworkAvailability(context)
    }.collectAsStateWithLifecycle(initialValue = true)

    var city by remember { mutableStateOf(initialCity) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var locationStatusMessage by remember { mutableStateOf<String?>(null) }
    var showLocationRationale by remember { mutableStateOf(false) }
    var isLocating by remember { mutableStateOf(false) }

    var notificationsEnabled by remember {
        mutableStateOf(
            prefs.getBoolean(KEY_WEATHER_ALERTS_ENABLED, false) &&
                    WeatherNotifications.hasNotificationPermission(context) &&
                    WeatherNotifications.areNotificationsUsable(context)
        )
    }
    var notificationStatusMessage by remember { mutableStateOf<String?>(null) }
    var showNotificationRationale by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val savedEnabled = prefs.getBoolean(KEY_WEATHER_ALERTS_ENABLED, false)
                val usable = WeatherNotifications.hasNotificationPermission(context) &&
                        WeatherNotifications.areNotificationsUsable(context)
                notificationsEnabled = savedEnabled && usable

                if (savedEnabled && usable) {
                    WeatherWorkScheduler.schedulePeriodicCheck(context)
                } else {
                    WeatherWorkScheduler.cancelPeriodicCheck(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val weatherLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_CANCELED) {
            errorMessage = result.data?.getStringExtra(EXTRA_ERROR)
        }
    }

    fun fetchLocationAndOpenWeather() {
        if (isLocating) return
        locationStatusMessage = null
        errorMessage = null
        isLocating = true

        scope.launch {
            val result = fetchCurrentLocation(context)
            isLocating = false

            when (result) {
                is LocationFetchResult.Success -> {
                    val intent = Intent(context, WeatherActivity::class.java).apply {
                        putExtra(EXTRA_LAT, result.latitude)
                        putExtra(EXTRA_LON, result.longitude)
                    }
                    weatherLauncher.launch(intent)
                }

                LocationFetchResult.Disabled -> {
                    locationStatusMessage =
                        "Usługi lokalizacji są wyłączone. Włącz lokalizację w ustawieniach urządzenia."
                }

                LocationFetchResult.Unavailable -> {
                    locationStatusMessage =
                        "Nie udało się ustalić położenia. Upewnij się, że lokalizacja jest ustawiona (np. w emulatorze: Extended Controls → Location) i spróbuj ponownie."
                }

                LocationFetchResult.PermissionDenied -> {
                    locationStatusMessage =
                        "Brak uprawnień do położenia. Nadal możesz wpisać miasto ręcznie."
                }
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

        if (fineGranted || coarseGranted) {
            fetchLocationAndOpenWeather()
        } else {
            locationStatusMessage =
                "Odmówiono dostępu do położenia. Nadal możesz wpisać miasto ręcznie."
        }
    }

    fun requestLocationPermissions() {
        prefs.edit()
            .putBoolean(KEY_LOCATION_PERMISSION_ASKED, true)
            .apply()
        locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
    }

    fun handleLocationButtonClick() {
        if (hasLocationPermission(context)) {
            fetchLocationAndOpenWeather()
            return
        }

        val activity = context.findActivity()
        val shouldShowRationale = activity != null && (
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) || ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
                )
        val askedBefore = prefs.getBoolean(KEY_LOCATION_PERMISSION_ASKED, false)

        when {
            shouldShowRationale -> showLocationRationale = true
            askedBefore -> {
                Toast.makeText(
                    context,
                    "Uprawnienie do położenia jest zablokowane – otwieram ustawienia aplikacji.",
                    Toast.LENGTH_SHORT
                ).show()
                openAppSettings(context)
            }
            else -> requestLocationPermissions()
        }
    }

    fun enableNotificationsNow() {
        if (!WeatherNotifications.areNotificationsUsable(context)) {
            notificationsEnabled = false
            prefs.edit().putBoolean(KEY_WEATHER_ALERTS_ENABLED, false).apply()
            WeatherWorkScheduler.cancelPeriodicCheck(context)
            notificationStatusMessage =
                "Powiadomienia aplikacji lub kanał „${WeatherNotifications.CHANNEL_NAME}” są wyłączone w ustawieniach systemowych."
            Toast.makeText(
                context,
                "Włącz powiadomienia i kanał „${WeatherNotifications.CHANNEL_NAME}” w ustawieniach.",
                Toast.LENGTH_SHORT
            ).show()
            openNotificationSettings(context)
            return
        }

        notificationsEnabled = true
        prefs.edit().putBoolean(KEY_WEATHER_ALERTS_ENABLED, true).apply()
        WeatherWorkScheduler.schedulePeriodicCheck(context)

        val savedCity = prefs.getString(KEY_LAST_CITY, "").orEmpty()
        notificationStatusMessage = if (savedCity.isBlank()) {
            "Alerty włączone – wyszukaj najpierw miasto, aby monitorować jego pogodę co 15 min."
        } else {
            "Alerty włączone dla „$savedCity” (sprawdzanie w tle co 15 min)."
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            enableNotificationsNow()
        } else {
            notificationsEnabled = false
            prefs.edit().putBoolean(KEY_WEATHER_ALERTS_ENABLED, false).apply()
            WeatherWorkScheduler.cancelPeriodicCheck(context)
            notificationStatusMessage =
                "Odmówiono zgody na powiadomienia. Reszta aplikacji działa bez zmian."
        }
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            prefs.edit()
                .putBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, true)
                .apply()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun handleEnableNotifications() {
        if (WeatherNotifications.hasNotificationPermission(context)) {
            enableNotificationsNow()
            return
        }

        val activity = context.findActivity()
        val shouldShowRationale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS
                )
        val askedBefore = prefs.getBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)

        when {
            shouldShowRationale -> showNotificationRationale = true
            askedBefore -> {
                Toast.makeText(
                    context,
                    "Uprawnienie do powiadomień jest zablokowane – otwieram ustawienia.",
                    Toast.LENGTH_SHORT
                ).show()
                openNotificationSettings(context)
            }
            else -> requestNotificationPermission()
        }
    }

    if (showLocationRationale) {
        AlertDialog(
            onDismissRequest = { showLocationRationale = false },
            title = { Text("Dostęp do położenia") },
            text = {
                Text(
                    "Lokalizacja jest potrzebna tylko po to, aby pobrać pogodę dla miejsca, w którym się znajdujesz, bez ręcznego wpisywania nazwy miasta."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLocationRationale = false
                        requestLocationPermissions()
                    }
                ) {
                    Text("Zapytaj ponownie")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLocationRationale = false }) {
                    Text("Anuluj")
                }
            }
        )
    }

    if (showNotificationRationale) {
        AlertDialog(
            onDismissRequest = { showNotificationRationale = false },
            title = { Text("Zgoda na powiadomienia") },
            text = {
                Text(
                    "Powiadomienia służą wyłącznie do informowania o zauważalnej zmianie pogody. Jeśli odmówisz, reszta aplikacji będzie działać normalnie."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showNotificationRationale = false
                        requestNotificationPermission()
                    }
                ) {
                    Text("Zapytaj ponownie")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNotificationRationale = false }) {
                    Text("Anuluj")
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!isOnline) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Brak połączenia z internetem – wyszukiwanie niedostępne",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Text(
            text = "Sprawdź pogodę",
            style = MaterialTheme.typography.headlineMedium
        )

        OutlinedTextField(
            value = city,
            onValueChange = {
                city = it
                errorMessage = null
            },
            label = { Text("Nazwa miasta") },
            singleLine = true,
            isError = errorMessage != null,
            modifier = Modifier.fillMaxWidth()
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Button(
            onClick = {
                val intent = Intent(context, WeatherActivity::class.java).apply {
                    putExtra(EXTRA_CITY, city.trim())
                }
                weatherLauncher.launch(intent)
            },
            enabled = isOnline && city.isNotBlank() && !isLocating,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Pokaż pogodę")
        }

        OutlinedButton(
            onClick = { handleLocationButtonClick() },
            enabled = isOnline && !isLocating,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isLocating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Ustalanie położenia...")
            } else {
                Text("Pogoda w moim miejscu")
            }
        }

        if (locationStatusMessage != null) {
            Text(
                text = locationStatusMessage!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text(
            text = "Powiadomienia",
            style = MaterialTheme.typography.titleMedium
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Alerty o zmianie pogody",
                style = MaterialTheme.typography.bodyLarge
            )
            Switch(
                checked = notificationsEnabled,
                onCheckedChange = { checked ->
                    if (checked) {
                        handleEnableNotifications()
                    } else {
                        notificationsEnabled = false
                        prefs.edit().putBoolean(KEY_WEATHER_ALERTS_ENABLED, false).apply()
                        WeatherWorkScheduler.cancelPeriodicCheck(context)
                        notificationStatusMessage = "Powiadomienia i sprawdzanie w tle wyłączone."
                    }
                }
            )
        }

        OutlinedButton(
            onClick = {
                val result = WeatherNotifications.showWeatherNotification(
                    context = context,
                    title = "Pogoda się zmieniła",
                    message = "Próbne powiadomienie: temperatura wzrosła z 18°C na 21°C."
                )
                notificationStatusMessage = when (result) {
                    NotificationSendResult.Sent ->
                        "Wysłano próbne powiadomienie w kanale „${WeatherNotifications.CHANNEL_NAME}”."
                    NotificationSendResult.PermissionDenied ->
                        "Brak zgody na powiadomienia – włącz przełącznik powyżej, aby poprosić o zgodę."
                    NotificationSendResult.DisabledInSettings ->
                        "Powiadomienia aplikacji lub kanał „${WeatherNotifications.CHANNEL_NAME}” są wyłączone w ustawieniach systemowych."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Wyślij próbne powiadomienie")
        }

        OutlinedButton(
            onClick = {
                val savedCity = prefs.getString(KEY_LAST_CITY, "").orEmpty()
                if (savedCity.isBlank()) {
                    notificationStatusMessage =
                        "Najpierw wyszukaj miasto przyciskiem „Pokaż pogodę”, żeby WorkManager miał co sprawdzać."
                } else {
                    WeatherWorkScheduler.enqueueOneTimeTestCheck(context)
                    notificationStatusMessage =
                        "Zlecono jednorazowe sprawdzenie dla „$savedCity” przez WorkManager (Logcat: WeatherWorker)."
                }
            },
            enabled = notificationsEnabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Sprawdź w tle teraz (WorkManager)")
        }

        if (notificationStatusMessage != null) {
            Text(
                text = notificationStatusMessage!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}