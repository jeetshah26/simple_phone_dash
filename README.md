# Encore

A second act for your old phone.

An always-on, immersive dashboard built with Kotlin + Jetpack Compose. Left side shows a live digital clock (12h) and today's calendar events; right side shows current weather, hourly forecast, and tomorrow's outlook.

## Features
- Clock panel: 12h time/date, auto dark/light based on sunrise/sunset (manual toggle still available), battery indicator.
- Weather: current, hourly, tomorrow, running-conditions indicator, unit swap (F/C), 15-minute automatic refresh, with faster retries after a failure. The weather panel shows the last update time.
- Calendar: tabs for Today / Upcoming, expired events pruned as the day progresses, auto-defaults to Upcoming if Today is empty; day change triggers refresh.
- Always-on layout: immersive, keeps screen awake; locale-based unit defaults.

## Setup (local dev)
- Requires JDK 17 and Gradle 8.2.1+ (Android Studio Giraffe+ recommended).
- OpenWeather is optional. To prefer it in local builds, set a key in `local.properties`:
  ```
  OPEN_WEATHER_API_KEY=your-key
  sdk.dir=/path/to/android/sdk
  ```
  (Release builds from CI intentionally ship without the weather key.)
- The existing `owm.key` property is also supported as an alias for `OPEN_WEATHER_API_KEY`.
- Permissions: location for automatic weather, calendar read for agenda, and network for forecasts.

## Weather setup

Choose **Settings → Weather location** to search for a city or postal code, or use device location. The selected city is saved and works without GPS permission. City search uses [Open-Meteo geocoding](https://open-meteo.com/en/docs/geocoding-api) and GeoNames.

[Open-Meteo](https://open-meteo.com/) provides the default forecast without a key or account for non-commercial use. If you configure an OpenWeather key, Encore tries OpenWeather first and falls back to Open-Meteo if the request fails. During an outage, Encore shows the last saved forecast for the current location selection with its original update time, including after a restart.

## Run on emulator/device
```
./gradlew installDebug
adb shell am start -n com.example.alwaysondashboard/.MainActivity
```

## Bedside mode

Open Settings → Bedtime & night mode to customize the daily bedtime and wake-up time.
The default schedule is 10 PM–7 AM in the device's local time zone. The schedule works offline
and returns to the dashboard at wake-up time.

Bedside mode shows the local and secondary clocks on black with adjustable amber or deep-red text.
Screen brightness, clock intensity, color, and an optional secondary clock are saved.
Tap the clock to reveal dim controls, which hide after eight seconds. Choose
"Exit bedside mode" to return immediately. Manual entry/exit lasts until the next
scheduled transition; with scheduling disabled it lasts until changed manually.

Brightness applies only to this app's window and returns to the system setting when
you leave bedside mode or switch away from the app. Minimum visible brightness depends
on the physical display. Bedtime and wake-up times must differ; this is a display
schedule rather than an alarm.

## Local phone emulator profiles

These AVDs are configured on this development machine and available in Android Studio's Device Manager:

| AVD | Android | Portrait resolution | Density | Emulator RAM |
| --- | --- | --- | --- | --- |
| `Galaxy_On5_API_23` | 6.0 (API 23) | 720 × 1280 | 320 dpi | 1536 MB |
| `Galaxy_S7_API_26` | 8.0 (API 26) | 1440 × 2560 | 640 dpi | 4096 MB |
| `Pixel_7_API_33` | 13 (API 33) | 1080 × 2400 | 420 dpi | 2048 MB |

Profiles start in landscape for desk-clock use. All use Google APIs ARM64 images for Apple Silicon. Samsung profiles approximate display dimensions and physical navigation buttons; they do not reproduce Samsung firmware or real-device performance. Pixel RAM is capped for local testing.

The app requires API 23, so On5 devices still running Android 5.1 cannot install it.

Start any profile with the Android CLI:

```sh
android emulator start Galaxy_On5_API_23
android emulator start Galaxy_S7_API_26
android emulator start Pixel_7_API_33
```

With several emulators running, select a target explicitly:

```sh
adb devices
adb -s <serial> emu avd name
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> shell am start -n com.example.alwaysondashboard/.MainActivity
```

## CI release APK (GitHub Actions)
- Workflow: `.github/workflows/build-release.yml`.
- Secrets required (repository secrets):
  - `ANDROID_KEYSTORE_BASE64` (base64 of `release.keystore`)
  - `ANDROID_KEYSTORE_PASSWORD`
  - `ANDROID_KEY_ALIAS`
  - `ANDROID_KEY_PASSWORD`
- The workflow builds a signed release APK and uploads it as an artifact. It does **not** embed `OPEN_WEATHER_API_KEY` (local.properties is generated empty in CI).
