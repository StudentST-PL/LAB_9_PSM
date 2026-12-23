package com.example.lab_7_psm

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

private const val SCHEDULER_TAG = "WeatherWorkScheduler"

object WeatherWorkScheduler {
    const val UNIQUE_PERIODIC_WORK_NAME = "weather_periodic_check"
    const val UNIQUE_ONE_TIME_WORK_NAME = "weather_one_time_check"

    private fun networkConstraints(): Constraints {
        return Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
    }

    fun schedulePeriodicCheck(context: Context) {
        val request = PeriodicWorkRequestBuilder<WeatherCheckWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
        Log.d(SCHEDULER_TAG, "Zaplanowano cykliczne sprawdzanie pogody co 15 minut.")
    }

    fun enqueueOneTimeTestCheck(context: Context) {
        val request = OneTimeWorkRequestBuilder<WeatherCheckWorker>()
            .setConstraints(networkConstraints())
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_ONE_TIME_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
        Log.d(SCHEDULER_TAG, "Zlecono jednorazowe sprawdzenie pogody w tle.")
    }

    fun cancelPeriodicCheck(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
        workManager.cancelUniqueWork(UNIQUE_ONE_TIME_WORK_NAME)
        Log.d(SCHEDULER_TAG, "Anulowano zadania sprawdzania pogody w tle.")
    }
}