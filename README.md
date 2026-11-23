<p align="center">
  <img src="docs/banners/hero.svg" alt="meteo·udine — Android weather widget in the triplet·design style" width="100%" />
</p>

<p align="center">
  <img src="docs/banners/badges.svg" alt="triplet·design · android 8+ · kotlin 2.0 · open-meteo · offline cache · widget 1–5 rows" />
</p>

A native Android app (Kotlin) with a **resizable home-screen widget**: hour-by-hour weather with a temperature curve, daily forecast, air quality, waves at the nearest sea and the snow line. It keeps working offline from its last cache and refreshes itself every hour. The app's interface is in Italian; it starts on Udine and works for any city.

The UI follows **triplet·design** ([`henrytriplette/antigrav-style`](https://github.com/henrytriplette/antigrav-style)): a pure black (or white) ground, flat panels separated by 1px hairlines over a 22px dot grid, a single red accent, monospace text, and the **Doto** dot-matrix face for numeric read-outs.

<img src="docs/banners/section-screenshots.svg" alt="// SCREENSHOTS" width="100%" />

<p align="center">
  <img src="docs/screenshots/widget-1-row.png" alt="Smallest widget: header and data line" width="560" />
  <br /><sub>Smallest size — header and data line</sub>
</p>

<p align="center">
  <img src="docs/screenshots/widget-2-rows.png" alt="Default 4×2 widget: detail tiles and hours with the temperature curve" width="560" />
  <br /><sub>Default 4×2 size on the Pixel launcher — detail tiles, hours with the red temperature curve, current hour in red</sub>
</p>

<p align="center">
  <img src="docs/screenshots/widget-3-rows.png" alt="Tall widget: two rows of tiles, hours and next days" width="560" />
  <br /><sub>Tall — two rows of tiles, hours and the next five days</sub>
</p>

<p align="center">
  <img src="docs/screenshots/app-now.png" alt="App: current conditions and next hours" width="260" />
  &nbsp;
  <img src="docs/screenshots/app-details.png" alt="App: details with Doto read-outs" width="260" />
  &nbsp;
  <img src="docs/screenshots/settings.png" alt="Settings: visibility and order of the details" width="260" />
  <br /><sub>App — now and next hours · details · settings</sub>
</p>

<img src="docs/banners/section-features.svg" alt="// FEATURES" width="100%" />

### Data

- **Hourly**: temperature (with a curve), chance of rain, day/night icon, wind with an arrow.
- **Daily**: min/max, rain (chance and mm), dominant wind.
- **Details**: feels-like temperature, rain, clouds, humidity, pressure, wind, European AQI, waves, snow line, elevation, UV index (with today's peak), dew point.
- **Wind arrows** point where the wind is going: a northerly wind → arrow pointing south (16 directions).
- **AQI and UV** carry a status dot: green (good/low), amber (moderate), red (high).
- **Waves at the nearest sea**: the sea point is found automatically for each city (for Udine: the Adriatic, ~40 km south); if there is no sea within 200 km, the value is hidden.
- **Snow line** is the forecast snowfall altitude, falling back to the freezing level.

### Widget

Add it from the launcher's widget list, or with **«aggiungi widget alla home»** in ⚙ (the launcher asks for confirmation). It starts at 4×2 and shows more as you make it taller. The layout is chosen by the height the launcher reports, so the same widget adapts to launchers with short rows (HyperOS, ~72 dp) and tall rows (Pixel, ~110 dp):

| Height | Content |
| --- | --- |
| under 125 dp | header and data line (current temperature + values) |
| 125–190 dp | + hours with temperature curve and rain |
| 190–255 dp | detail tiles (1 row) + hours with wind |
| 255–325 dp | detail tiles (2 rows) + hours with wind |
| 325 dp and up | + next five days |

Within each size, the temperature curve grows into the spare height, so a tall widget has no empty bands. On the data line all values share one text size; when they don't fit at a readable size (a narrow widget or a large font size), the last ones are left out. The **↻** (refresh now, about 1–2 s) and **⚙** (settings) buttons are always visible.

### Refresh and cache

- Hourly refresh through WorkManager, plus an hourly widget wake-up that downloads directly when the data is more than 50 minutes old (useful where the system holds back background jobs).
- The last good response is saved to a file: the widget and the app keep showing the weather without a network, with the time of the last update. That time turns **red** when the data is more than 2 hours old; without a network, ↻ shows `OFFLINE`.
- On **Xiaomi / HyperOS** phones, turn on both «consenti aggiornamenti in background» (allow background updates) and «avvio automatico» (autostart) in ⚙, or the system blocks the hourly refresh.

### Settings

Location (search by name or GPS), automatic or manual sea point, every value can be switched on or off and reordered, hour step and number of hours, number of values in the widget, theme (dark, light, follow the system), monochrome or colour icons, units (°C/°F, m/s / km/h, hPa/mmHg) and font size.

<img src="docs/banners/section-build.svg" alt="// BUILD AND INSTALL" width="100%" />

### Requirements

- Android Studio (or JDK 17+ and Android SDK Platform 35).
- A phone running Android 8.0 or later.

### Build the APK

From the command line, in the project folder (on Windows, using the JDK bundled with Android Studio):

```bash
JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew.bat assembleDebug
```

On macOS/Linux, `./gradlew assembleDebug` is enough. The APK ends up in `app/build/outputs/apk/debug/app-debug.apk`.

Or in Android Studio: **Build → Build Bundle(s) / APK(s) → Build APK(s)**. The repository also includes the `.github/workflows/android-apk.yml` workflow (**Build Android APK** in the Actions tab), which publishes the `MeteoUdine-debug-apk` artifact.

### Install

Copy the APK to the phone and open it, or, with the phone connected over USB debugging:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then add **Meteo Udine** from the widget list (or from ⚙ → «aggiungi widget alla home») and resize it with the launcher's handles.

The screenshots above were taken on an Android 16 emulator (Pixel launcher, API 36); the app was also tested on a Xiaomi phone with HyperOS.

### Project layout

| File | Role |
| --- | --- |
| `WeatherRepository.kt` | Open-Meteo calls, nearest-sea search, file cache |
| `WeatherMetrics.kt` | detail values shared by the app and the widget (order, units, status colours) |
| `WeatherWidgetProvider.kt` | widget: heights, tiles, temperature curve, direct refresh |
| `Readout.kt` | Doto read-outs drawn as images (launchers can't load an app's fonts) |
| `Ui.kt` | triplet·design tokens (colours, radii, dot grid, fonts) |
| `WeatherIcons.kt` + `res/drawable/wx_* mx_*` | line icons for weather, details and wind arrows |
| `WeatherActivity.kt`, `SettingsActivity.kt` | main screen and settings |
| `WeatherRefreshWorker.kt` | hourly background refresh |

### Data and licences

- Weather data: [Open-Meteo](https://open-meteo.com/) — Forecast, Air Quality, Marine and Geocoding APIs, no key needed, licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); free use is for non-commercial purposes. Waves, snow line and AQI are model estimates: don't rely on them for navigation or mountain safety.
- Style: [triplet·design](https://github.com/henrytriplette/antigrav-style).
- **Doto** font © 2024 The Doto Project Authors ([oliverlalan/Doto](https://github.com/oliverlalan/Doto)), SIL Open Font License 1.1 — licence text in `app/src/main/assets/licenses/Doto-OFL.txt`.
