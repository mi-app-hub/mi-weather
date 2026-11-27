# mi. Weather privacy policy

mi. Weather collects no personal data. There are no accounts, no analytics, no ads and no crash reporters.

## What stays on your device

Your places, your settings, and the forecasts, air quality, alerts and history last fetched for them (so they show at
once). They're stored in the app's private storage on your phone and nowhere else, and leave it only when you export a
backup. Radar images are kept in memory only while the radar is open.

## Connections mi. Weather makes

Each one is made straight from your phone and sends only what it needs: a place's coordinates, rounded to about a
kilometre, or the name you type to find a place. No account, no cookies, no device identifiers.

- **Open-Meteo** (api.open-meteo.com, air-quality-api.open-meteo.com, geocoding-api.open-meteo.com,
  archive-api.open-meteo.com): forecasts, air quality and pollen, finding places by name, and each place's weather
  history (fetched once a year).
- **National Weather Service** (api.weather.gov): warnings, watches and advisories, only for places in the US and its
  territories. NWS requires each request to name the app it comes from, so these say "mi-weather" and nothing about
  your phone or you.
- **RainViewer** (api.rainviewer.com, tilecache.rainviewer.com): radar images, when you open the radar.
- **Esri** (server.arcgisonline.com): the map under the radar, when you open it.
- **GitHub**: checking for a newer version of mi. Weather (at most every 12 hours, and when you tap Check for
  Updates), downloading it if you choose Install, and that version's release notes for What's New.

While mi. Weather is closed it checks your places only when something needs it: about every 30 minutes with Severe
Weather alerts on (alerts only), hourly for the widget on your home screen (your top place's forecast only) (Settings › Alerts › Background Updates, optionally on
Wi-Fi only), and once each morning for the Daily Forecast if you turn it on.

## Permissions

- **Internet:** for the connections above.
- **Approximate location:** asked the first time you use My Location. It's taken once each time (never tracked),
  rounded to about a kilometre, and used only to fetch the weather there. Without it, searching a place by name works
  the same.
- **Notifications:** asked the first time you turn on Severe Weather or the Daily Forecast.
- **Alarms & reminders:** so the Daily Forecast comes at the minute you chose. Where Android doesn't allow it, the
  forecast comes within the hour after instead.
- **Run at startup:** to set the background check and the morning alarm again after a restart.
- **Install apps:** asked by Android the first time you install an update from inside mi. Weather.

## Children

mi. Weather collects nothing from anyone, children included.

## Changes and contact

Changes to this policy are made in the app's repository and noted in the release notes. Questions or problems:
open an issue at https://github.com/mi-app-hub/mi-weather/issues.

mi. Weather is not affiliated with or endorsed by Open-Meteo, the National Weather Service, RainViewer, Esri or
OpenStreetMap.
