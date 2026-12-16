package com.example.lab_7_psm

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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
    val isOnline by remember(context) {
        observeNetworkAvailability(context)
    }.collectAsStateWithLifecycle(initialValue = true)

    var city by remember { mutableStateOf(initialCity) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val weatherLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_CANCELED) {
            errorMessage = result.data?.getStringExtra(EXTRA_ERROR)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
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
            enabled = isOnline && city.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Pokaż pogodę")
        }
    }
}