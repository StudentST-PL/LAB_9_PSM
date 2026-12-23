# Weather App (Lab 9 PSM)

Simple Android weather app built with Kotlin and Jetpack Compose (continued from Lab 7 and Lab 8).  
It fetches current weather from OpenWeatherMap either by city name or using the device's location, and can notify you in the background when the weather changes.

## What was added in Lab 9

- **Task 1 – Location permissions**
  - Added `ACCESS_COARSE_LOCATION` and `ACCESS_FINE_LOCATION` to `AndroidManifest.xml`.
  - Requests location permission at runtime, shows a rationale dialog after a denial, and redirects to app settings if the permission is permanently blocked.
  - Entering a city manually still works without granting location access.

- **Task 2 – Weather for current location**
  - Added `LocationHelper.kt` to fetch device coordinates (with timeout and fallback) and a button to check weather at the current location.
  - Added `getWeatherByCoordinates(lat, lon)` to `OpenWeatherApi`.
  - Updated `WeatherActivity` and `WeatherViewModel` with `WeatherRequest` to support both city names and coordinates.

- **Task 3 – Notifications**
  - Added `WeatherApp.kt` and `WeatherNotifications.kt` to create the `"Zmiany pogody"` notification channel (`weather_changes`).
  - Handles the `POST_NOTIFICATIONS` permission on Android 13+ (asked only when enabling alerts) and checks if app notifications or the channel itself are disabled in settings.
  - Added an alerts switch and a test notification button in `MainActivity`.

- **Task 4 – Background checks with WorkManager**
  - Added `WeatherCheckWorker.kt` and `WeatherWorkScheduler.kt` to run a periodic check every 15 minutes when connected to the internet (`NetworkType.CONNECTED`).
  - Checks the last searched city saved in `SharedPreferences`.
  - Saves a baseline on the first run and only sends a notification when the temperature changes by at least 2°C or the weather description changes.
  - Added a button to trigger a one-time background check for testing.

## Main features

- Weather search by city name or current location
- Displays temperature, feels like, humidity, pressure, wind speed, weather icon, and update time
- Offline banner and pull-to-refresh
- Remembers the last searched city
- Background weather change alerts with notifications and `WorkManager`

## How to run

1. Open the project in Android Studio.
2. Make sure your OpenWeatherMap API key is configured (`BuildConfig.OPENWEATHER_API_KEY`).
3. Sync Gradle and run the app on an emulator or device (use API 33+ to test the notification permission flow).

## Quick testing notes

- **Location:** set a location in emulator Extended Controls → Location.
- **Notifications:** toggle alerts on, allow the permission, and click the test notification button. You can also disable just the `"Zmiany pogody"` channel in system settings to see the fallback message.
- **WorkManager:** search a city first, turn alerts on, and press the one-time check button (check Logcat for `WeatherWorker` and `WeatherWorkScheduler`). To trigger a notification without waiting for the weather to change, edit `last_bg_temp` in `SharedPreferences` via Device Explorer and run the check again.

## Note on git commits

Changes from Task 2 were accidentally included in the Task 3 commit instead of a separate commit. Everything from both tasks is in the repository.
