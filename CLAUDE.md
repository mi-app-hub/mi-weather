# mi. Weather: code standard

Kotlin, Jetpack Compose (Material 3 Expressive). Code is in `app/src/main/java/com/jlees/miweather/`. It follows the
mi. brand standard (the `mi-brand` skill); the shared kit in `ui/common/`, `ui/OverlaySheet.kt`, `ui/Dialogs.kt`
(`ModalFrame`), `ui/settings/SettingsKit.kt`, `SettingsParts.kt`, `SettingsView.kt`, `data/Store.kt` and `update/` is
copied from mi-notes (via `scaffold/new_app.py`), with mi-sports' bottom-sheet support (`SheetBack.vertical`,
`OverlaySheet(fromBottom)`), until it moves to a shared `mi-design` library. Fix kit files here and note it in the
commit; they're copied to the other apps when those are worked on.

The goal (the user's): **everything inside the app**. Every number on screen opens a page that says what it means; no
"more on the website" links for weather.

## 1. A feature is one package

| Package | Owns |
|---|---|
| `weather/` | the models (`Models.kt`: Place, Forecast, Air, alerts, Climate, Radar), the sources and their pure parsers (`Sources.kt`: Open-Meteo forecast, air quality, geocoding and archive; NWS alerts; RainViewer), the rules (`Rules.kt`, pure: conditions, units, what each number means, the moon, the outlook line, the sky colour, fetch timing), times and dates (`Time.kt`), and the stores (`Stores.kt`: `PlaceStore`, `ForecastStore`, `WeatherData`: one copy per process for the app, the background check and the widget) |
| `home/` | the home page (`HomeScreen`: a pager of your places, each with the hero, 24 hours, 16 days and the detail tiles; the place search when the Pill is held) and the main bar (`HomePill`) |
| `pages/` | the pages sheet (`PagesView`: Places, Add a Place, and the stack), the detail pages (`Details.kt`: hour by hour, a day, each metric; `AirAlertsHistory.kt`: air quality and pollen, alerts, history), and shared parts (`Parts.kt`: tiles, the range bar, mi.'s chart) |
| `radar/` | the radar page: a small Canvas tile map (Esri's gray canvas base and labels, RainViewer frames; CARTO needs a key since 2026), no map library |
| `location/` | My Location: one coarse fix, rounded to ~1 km, named by the phone's geocoder; the permission ask (made once in App and shared through `LocalLocationAsk`: a launcher made inside a menu is gone by the time the answer comes, and launching it crashes) |
| `live/` | notifications (`Notify`), the background check and the daily forecast alarm (`Background`, `CheckJob`, `AlarmReceiver`, `BootReceiver`) |
| `widgets/` | the Today widget (RemoteViews) |
| `onboarding/` | the gesture walkthrough |
| `update/` | GitHub release checks and installs, What's New |

Shell packages: `data/` (Settings, JsonStore/Saver, Backup), `logic/` (accent colours), `ui/` (App, Theme, OverlaySheet,
Dialogs, `ui/settings/` one file per section, `ui/common/` the kit).

## 2. Saved formats are contracts
- `places.json`, `forecasts.json`, `air.json`, `alerts.json`, `climate.json`, `settings.json`, `alerted.json`, and the
  backup's `data.json` (`{settings, places}`). Change them only by adding fields with defaults; enums keep their
  `@SerialName`s.
- Everything is stored **metric**, as the sources send it; `Units` converts only when showing. A unit change never
  refetches.
- The sources' answers aren't ours: read leniently (a missing value is a default) and tested against real answers in
  `app/src/test/resources/api/` (`SourcesTest`). When a source changes shape, refresh the fixture and fix the parser.

## 3. State lives in a store; decisions are pure functions
- `PlaceStore` and `ForecastStore` own their state (Compose state, named methods, debounced `Saver`s). Fetches run on
  `Dispatchers.IO`; results go into the store on the main thread in the app. The forecast comes first
  (`fetchForecast`), then air quality, alerts and climate (`fetchExtras`), each on its own clock.
- `WeatherViewModel` holds the UI state (the place showing, sheet, pages, dialog, search) and keeps the shown place and
  its neighbours fresh while visible, backing off per place on failure.
- `Rules.kt`, `Time.kt` and the parsers are pure with JVM tests (`RulesTest`, `SourcesTest`, `StoresTest`). A test for
  a bug must fail with the bug put back. Run `./gradlew :app:testDebugUnitTest` before calling anything done.

## 4. Settings
One file per section in `ui/settings/` (`WeatherSettings.kt` holds Units and Alerts), listed in `SettingsView` under
Weather, Appearance, Navigation, General. Units are nullable (null = Auto, the phone's region). New fields go in
`data/Settings.kt` with a default; defaults change only through `Settings.migrated()`, with a test.

## 5. Privacy
Connections: Open-Meteo (forecast, air quality, geocoding, archive), NWS (alerts, US places only), RainViewer (radar),
Esri (radar map tiles), GitHub (updates). Each sends only rounded coordinates (2 decimals, `coord()`) or the name
being searched; no accounts, cookies or device ids, and the platform's own user agent except for NWS, which refuses it
(its requests name the app, `Nws.USER_AGENT`, and nothing else). Location is coarse, one fix at a time, only for
My Location. Background work is a JobScheduler check only while it has a use (every 30 minutes with Severe Weather on,
hourly for the widget; it fetches only the top place's forecast and US alerts) and one alarm for the Daily Forecast
(exact where Android allows it). Keep PRIVACY.md, the manifest comment and
Settings › About › Data Sources true when a connection changes.

## Project rules
- The in-app logo is drawn in the text colour; the app's Ice (`#A8DCFF`) is the launcher icon's and the default accent
  (light, so the + carries a black symbol). The icon is a cloud; the dot is the sun coming out from behind it.
- Settings › About › More mi. Apps lists every other mi. app in mi-brand's family table, released or not (their links
  follow `mi-app-hub.github.io/mi-<slug>/` before the pages exist), with their launcher icons
  (`drawable/ic_family_<slug>.xml`, copied from each app's `ic_launcher_foreground.xml`) and packages in the manifest's
  `<queries>`. When an app joins the family, add it to `MORE_APPS` in `AboutSettings.kt`, the queries and the README.
- Versioning: MAJOR massive, MINOR significant features, PATCH fixes/QoL. The APK is `mi-weather-<version>-release.apk`.
- Test on the `mi_weather_test` emulator (port 5630, `ANDROID_SERIAL=emulator-5630`) only when needed, and shut it
  down afterwards; never the user's phone.
- Commit or push only when asked. Never commit `keystore.properties` or `*.jks`.
