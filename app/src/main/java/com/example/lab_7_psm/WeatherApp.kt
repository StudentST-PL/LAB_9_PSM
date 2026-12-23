package com.example.lab_7_psm

import android.app.Application

class WeatherApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WeatherNotifications.createChannel(this)
    }
}