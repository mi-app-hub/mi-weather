<p align="center"><img src="docs/public/icon.png" width="96" alt="mi. Weather icon: an ice-blue cloud, with a sun peeking out at its corner" /></p>

<h1 align="center">mi. Weather</h1>

<p align="center">
  <strong>Every detail of the weather where you are, all inside the app. No accounts, no ads, no tracking.</strong>
</p>

<p align="center">
  <a href="https://github.com/mi-app-hub/mi-weather/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/mi-app-hub/mi-weather?sort=semver"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Material 3 Expressive" src="https://img.shields.io/badge/Material%203-Expressive-A8DCFF">
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/License-MIT-green.svg"></a>
</p>

<p align="center">
  <img src="docs/public/images/home.jpg" width="240" alt="Today's weather: the temperature large, a line about what's coming, the next 24 hours and 16 days" />
  <img src="docs/public/images/hourly.jpg" width="240" alt="Hour by hour: a temperature chart for two days, then every hour" />
  <img src="docs/public/images/alerts.jpg" width="240" alt="A tornado warning's page: a funnel turning in the rain behind its name, then what it says and the counties it covers" />
</p>

**mi. Weather** is a weather app that never sends you somewhere else to find out more. Open it to today's weather where
you are: the temperature, what it feels like, and a line about what's coming ("Rain likely from 3 PM"). Below are the
next 24 hours and 16 days, then a tile for every number (wind, humidity, UV, rain, pressure, visibility, sunrise and
sunset, the moon, air quality and pollen), and each one opens a page with a chart
and plain words on what it means. Watch rain move on the radar, and read severe weather alerts in full. Save as many places as you like, in any order, and swipe between them. Use it in English or one of eight more languages.

**[Download](https://github.com/mi-app-hub/mi-weather/releases/latest)** · [Website & user guide](https://mi-app-hub.github.io/mi-weather/)

## Highlights
- **Everything in the app**: every number explains itself, with a chart of what's coming. No "more on the website".
- **Hour by hour and 16 days**, with temperature, rain, wind and UV charts, and each day's full details.
- **Radar**: NOAA's radar for the lower 48 every 5 minutes, or RainViewer's worldwide, morphing over a map that works offline, with the storm warnings you choose, across the US or only near you.
- **Rain arrival**: the radar's own timing, "Rain in about 25 minutes", on the home page and in the Rain Soon notification.
- **Best Time**: when in the next day is best for a walk, a run or a ride.
- **In your language**: Spanish, French, German, Italian, Portuguese (Brazil), Japanese, Chinese (Simplified) and Korean, each a small download chosen in Settings › Language.
- **A living sky**: clouds, rain, snow, fog, stars and the sun's light behind the home page, and the big temperature dressed for the weather (rain running off it, snow on it, icicles in hard frost), which you can pull and shake. Each can be switched off.
- **Air quality and pollen**: the index, every pollutant and what it means for you.
- **Rain at a glance**: while it rains, or when it's due, a block above the next 24 hours says when it starts or stops, how hard and how much.
- **Alerts**: US warnings and watches, each on a page dressed for what it warns of (a tornado's funnel, a storm's lightning, a flood rising), with a summary, the counties it covers and the statement in full, and optional notifications.
- **One Pill**: + adds a place, hold to search, swipe right for your places, left for Settings, up for the radar.
- **Widgets and notifications**: three widget sizes; current conditions, severe weather, rain soon, a morning forecast and air, UV and pollen notices, all optional.
- **Private**: no account, no tracking; your location is used only for My Location, rounded to about a kilometre.

## Install
Download the latest APK from [Releases](https://github.com/mi-app-hub/mi-weather/releases/latest) and open it. Android
8.0 or newer. mi. Weather updates itself from GitHub releases.

## Build from source
```
./gradlew :app:assembleDebug        # mi. Weather dev, installed beside the release
./gradlew :app:testDebugUnitTest
```

## More mi. Apps
- [mi. Browser](https://github.com/mi-app-hub/mi-browser): a simple, private browser built around one Pill
- [mi. Notes](https://github.com/mi-app-hub/mi-notes): notes in folders on one calm page
- [mi. Budget](https://github.com/mi-app-hub/mi-budget): your purchases, budgets and subscriptions, private on your phone
- [mi. Edits](https://github.com/mi-app-hub/mi-edits): a simple, private video and audio editor
- [mi. Sports](https://github.com/mi-app-hub/mi-sports): live scores for the teams, players and leagues you follow

## License
MIT. Google Sans Flex (SIL Open Font License) and Material Symbols (Apache 2.0) keep their own licences. Weather data
by [Open-Meteo.com](https://open-meteo.com) (CC BY 4.0) and [MET Norway](https://api.met.no) (CC BY 4.0), alerts and the
US hourly forecast from the National Weather Service, radar from NOAA via the
[Iowa Environmental Mesonet](https://mesonet.agron.iastate.edu) and from [RainViewer](https://www.rainviewer.com), map
from [Natural Earth](https://www.naturalearthdata.com) (public domain).
