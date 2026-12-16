package com.example.lab_7_psm

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

fun observeNetworkAvailability(context: Context): Flow<Boolean> = callbackFlow {
    val appContext = context.applicationContext
    val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)

    fun hasValidatedInternet(): Boolean {
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    val initialState = hasValidatedInternet()
    Log.d("WeatherTag", "Stan sieci (start): isOnline=$initialState")
    trySend(initialState)

    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val online = hasValidatedInternet()
            Log.d("WeatherTag", "Sieć dostępna: isOnline=$online")
            trySend(online)
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            val online = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            Log.d("WeatherTag", "Zmiana możliwości sieci: isOnline=$online")
            trySend(online)
        }

        override fun onLost(network: Network) {
            val online = hasValidatedInternet()
            Log.d("WeatherTag", "Utracono sieć: isOnline=$online")
            trySend(online)
        }
    }

    connectivityManager.registerDefaultNetworkCallback(callback)

    awaitClose {
        Log.d("WeatherTag", "Wyrejestrowanie NetworkCallback")
        connectivityManager.unregisterNetworkCallback(callback)
    }
}.distinctUntilChanged()