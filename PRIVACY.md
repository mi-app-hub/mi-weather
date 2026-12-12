# mi. Weather privacy policy

mi. Weather collects no personal data. There are no accounts, no analytics, no ads and no crash reporters.

## What stays on your device

Your places, your settings, and the forecasts, air quality and alerts last fetched for them (so they show at
once). They're stored in the app's private storage on your phone and nowhere else, and leave it only when you export a
backup. Radar pictures you've seen are kept in the app's cache (up to about 50 MB), and the radar's rain read from its pictures (up to about 50 MB more; Settings › Radar › Storage shows and clears both, and Keep Radar off keeps neither), so they come back
quickly; the forecast layers are kept in memory only while the radar is open.

## Connections mi. Weather makes

Each one is made straight from your phone and sends only what it needs: a place's coordinates, rounded to about a
kilometre, or the name you type to find a place. No account, no cookies, no device identifiers.

- **Open-Meteo** (api.open-meteo.com, air-quality-api.open-meteo.com, geocoding-api.open-meteo.com): forecasts (its
  best match for the place), air quality and pollen, and finding places by name (the search also sends your phone's
  language, so places come back named in it). A forecast is fetched at most every 15 minutes.
- **MET Norway** (api.met.no, the Norwegian Meteorological Institute): its forecast for your places, averaged in with
  Settings › Forecast › Model › Blend and standing in when Open-Meteo can't be had; asked at most every 3 hours per
  place. It requires each request to name the app, so these say "mi-weather" and the app's GitHub page, nothing about
  your phone or you.
- **National Weather Service** (api.weather.gov): warnings, watches and advisories, and with Blend (or when Open-Meteo
  can't be had) its hourly forecast, at most hourly, only for places in the US and its territories; and for the radar's
  map, the whole country's storm warnings that have an outline (tornado, severe thunderstorm, flood), when the radar opens
  over the lower 48, at most every 2 minutes (the same for everyone: no place is sent; Settings › Radar › Warnings off, never). NWS requires each request to name
  the app it comes from, so these say "mi-weather" and nothing about your phone or you.
- **Iowa Environmental Mesonet** (mesonet.agron.iastate.edu, Iowa State University): the radar, by default (Settings ›
  Radar › Source › NOAA), when you look at it: NOAA's NEXRAD radar and HRRR forecast tiles (lower 48 states) for the area
  on screen, and two small files saying which are newest (the same for everyone). The home page's Radar card (on unless
  you switch it off in Settings › Home Page › Panels) reads the same tiles for the place showing, when the app opens.
  Also, only when the forecast already
  expects rain or snow where you are within three hours: the tiles around that place, to say when the rain arrives
  (Settings › Home Page › Rain Arrival, when the app opens; and Rain Soon's notification, in its background check).
- **RainViewer** (api.rainviewer.com, tilecache.rainviewer.com): only with Settings › Radar › Source › RainViewer: the list
  of radar frames (the same for everyone, nothing about you), when the app or the radar opens, at most every 10 minutes,
  so the radar starts at once; radar images and its coverage map, when you open the radar (and for the home page's Radar
  card, as with NOAA above); and, as with NOAA above, the
  images around a place when rain is expected there within three hours, for Rain Arrival and Rain Soon.
- **NOAA GFS** (noaa-gfs-bdp-pds.s3.amazonaws.com, NOAA's open data on Amazon): only while one of the radar's forecast
  maps is showing (wind, temperature, pressure): the whole world's forecast of that one thing for
  each 3 hours shown (the same files for everyone, nothing about you or where you are).
- **GitHub**: checking for a newer version of mi. Weather (at most every 12 hours, and when you tap Check for
  Updates), downloading it if you choose Install, and that version's release notes for What's New. It also serves the
  detailed offline map, only when you download it (Settings › Radar › Map), and a language pack, only when you choose
  that language (Settings › Language); with one in use, the list of language packs, at most every 12 hours, to fetch
  a corrected one.

While mi. Weather is closed it checks only when something needs it: about every 30 minutes with Severe Weather or Rain
Soon on, hourly for a widget (Settings › Notifications › Background Updates; your top place's forecast) or the Current
Conditions, UV Index, Air Quality and Pollen notifications, optionally on Wi-Fi only, and once each morning for the Daily
Forecast if you turn it on. Every notification is about where you are (My Location): only its forecast, its air quality
(for the Air Quality and Pollen notices) and, in the US, its alerts are fetched for them; and, for Rain Soon, when its
forecast expects rain within three hours, the radar around it, to time the notice. With Update My Location on
(turned on with any notification when you allow location all the time), those checks also take a new approximate fix,
so My Location follows you.

The weather summary (Settings › Forecast › Summary, off until you turn it on) is written on your phone by Gemini Nano,
part of Android (AICore). The forecast it reads never leaves your phone for it.

## Permissions

- **Internet:** for the connections above.
- **Approximate location:** asked the first time you use My Location. A fix is taken when you open the app (or
  when you tap Update Now), rounded to about a kilometre, and used only to fetch
  the weather there. Without it, searching a place by name works the same.
- **Location all the time:** asked only when you turn on a notification or Settings › Notifications › Update My Location,
  so My Location follows you while mi. Weather is closed (for the widget and your notifications). Still approximate and rounded, and
  never sent anywhere but to fetch the weather there.
- **Notifications:** asked the first time you turn one on in Settings › Notifications.
- **Alarms & reminders:** so the Daily Forecast comes at the minute you chose. Where Android doesn't allow it, the
  forecast comes within the hour after instead.
- **Run at startup:** to set the background check and the morning alarm again after a restart.
- **Install apps:** asked by Android the first time you install an update from inside mi. Weather.
- **Vibration:** so pulling the temperature about and letting it go feels like elastic (Look & Feel › Weather Effects ›
  Play). Off with Gesture Haptics, or your phone's own touch vibration.

## Children

mi. Weather collects nothing from anyone, children included.

## Changes and contact

Changes to this policy are made in the app's repository and noted in the release notes. Questions or problems:
open an issue at https://github.com/mi-app-hub/mi-weather/issues.

mi. Weather is not affiliated with or endorsed by Open-Meteo, MET Norway, the National Weather Service, NOAA, Iowa State University, RainViewer, Natural Earth or Google.
