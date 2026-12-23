package com.example.lab_7_psm

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.net.HttpURLConnection
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val WORKER_TAG = "WeatherWorker"
private const val TEMP_CHANGE_THRESHOLD = 2.0
private const val MAX_RETRY_ATTEMPTS = 3

class WeatherCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        if (!prefs.getBoolean(KEY_WEATHER_ALERTS_ENABLED, false)) {
            Log.d(WORKER_TAG, "Alerty pogodowe wyłączone – kończę pracę.")
            return Result.success()
        }

        if (!WeatherNotifications.hasNotificationPermission(applicationContext) ||
            !WeatherNotifications.areNotificationsUsable(applicationContext)
        ) {
            Log.d(WORKER_TAG, "Brak uprawnień lub wyłączony kanał powiadomień – pomijam sprawdzenie.")
            return Result.success()
        }

        val city = prefs.getString(KEY_LAST_CITY, "").orEmpty().trim()
        if (city.isBlank()) {
            Log.d(WORKER_TAG, "Brak zapisanego miasta – wyszukaj najpierw miasto w aplikacji.")
            return Result.success()
        }

        return try {
            val response = RetrofitClient.api.getCurrentWeather(
                city = city,
                lang = Locale.getDefault().language
            )

            val resolvedCity = response.name.ifBlank { city }
            val currentTemp = response.main.temp
            val currentDescription = response.weather.firstOrNull()?.description
                ?.trim()
                ?.replaceFirstChar { it.uppercase() }
                .orEmpty()

            val prevCity = prefs.getString(KEY_LAST_BG_CITY, null)
            val prevTemp = if (prefs.contains(KEY_LAST_BG_TEMP)) {
                prefs.getFloat(KEY_LAST_BG_TEMP, 0f).toDouble()
            } else {
                null
            }
            val prevDescription = prefs.getString(KEY_LAST_BG_DESCRIPTION, "").orEmpty()

            val isFirstSnapshotForCity = prevCity == null ||
                    !prevCity.equals(resolvedCity, ignoreCase = true) ||
                    prevTemp == null

            if (isFirstSnapshotForCity) {
                saveBaseline(prefs, resolvedCity, currentTemp, currentDescription)
                Log.d(
                    WORKER_TAG,
                    "Zapisano punkt odniesienia dla $resolvedCity: ${currentTemp.roundToInt()}°C, $currentDescription"
                )
                return Result.success()
            }

            val tempDiff = abs(currentTemp - prevTemp)
            val tempChanged = tempDiff >= TEMP_CHANGE_THRESHOLD
            val descriptionChanged = prevDescription.isNotBlank() &&
                    currentDescription.isNotBlank() &&
                    !currentDescription.equals(prevDescription, ignoreCase = true)

            if (tempChanged || descriptionChanged) {
                val message = buildChangeMessage(
                    city = resolvedCity,
                    prevTemp = prevTemp,
                    currentTemp = currentTemp,
                    prevDescription = prevDescription,
                    currentDescription = currentDescription,
                    tempChanged = tempChanged,
                    descriptionChanged = descriptionChanged
                )

                val sendResult = WeatherNotifications.showWeatherNotification(
                    context = applicationContext,
                    title = "Pogoda się zmieniła: $resolvedCity",
                    message = message
                )

                if (sendResult == NotificationSendResult.Sent) {
                    saveBaseline(prefs, resolvedCity, currentTemp, currentDescription)
                    Log.d(WORKER_TAG, "Wysłano powiadomienie: $message")
                } else {
                    Log.w(WORKER_TAG, "Nie wysłano powiadomienia: $sendResult")
                }
            } else {
                Log.d(
                    WORKER_TAG,
                    "Brak istotnej zmiany dla $resolvedCity (obecnie ${currentTemp.roundToInt()}°C, $currentDescription; baza ${prevTemp.roundToInt()}°C, $prevDescription)"
                )
            }

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            Log.e(WORKER_TAG, "Błąd HTTP podczas pracy w tle: ${e.code()}", e)
            when (e.code()) {
                HttpURLConnection.HTTP_NOT_FOUND,
                HttpURLConnection.HTTP_UNAUTHORIZED -> Result.failure()
                else -> retryOrFail()
            }
        } catch (e: SerializationException) {
            Log.e(WORKER_TAG, "Błąd deserializacji JSON w tle", e)
            Result.failure()
        } catch (e: IOException) {
            Log.w(WORKER_TAG, "Błąd sieci w tle (próba ${runAttemptCount + 1})", e)
            retryOrFail()
        }
    }

    private fun retryOrFail(): Result {
        return if (runAttemptCount + 1 < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.failure()
        }
    }

    private fun saveBaseline(
        prefs: SharedPreferences,
        city: String,
        temp: Double,
        description: String
    ) {
        prefs.edit()
            .putString(KEY_LAST_BG_CITY, city)
            .putFloat(KEY_LAST_BG_TEMP, temp.toFloat())
            .putString(KEY_LAST_BG_DESCRIPTION, description)
            .apply()
    }

    private fun buildChangeMessage(
        city: String,
        prevTemp: Double,
        currentTemp: Double,
        prevDescription: String,
        currentDescription: String,
        tempChanged: Boolean,
        descriptionChanged: Boolean
    ): String {
        val oldTempStr = "${prevTemp.roundToInt()}°C"
        val newTempStr = "${currentTemp.roundToInt()}°C"

        return when {
            tempChanged && descriptionChanged ->
                "$city: temperatura zmieniła się z $oldTempStr na $newTempStr, a warunki z „$prevDescription” na „$currentDescription”."
            tempChanged ->
                "$city: temperatura zmieniła się z $oldTempStr na $newTempStr ($currentDescription)."
            else ->
                "$city: zmiana warunków z „$prevDescription” na „$currentDescription” ($newTempStr)."
        }
    }
}