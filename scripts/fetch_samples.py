#!/usr/bin/env python3
"""Saves real weather answers for debug installs (app/src/debug/assets/samples/), so testing reads these instead of
asking the services (Samples.kt; Settings > Developer > Live Weather Data turns them off).

Run it rarely, by hand: every city costs Open-Meteo about 6 of its free daily calls (a forecast and air quality),
MET Norway one request (only after its terms are accepted: https://docs.api.met.no/doc/TermsOfService) and, for US
cities, the NWS three. Pick what to fetch with --sources (om, met, nws) and --cities (folder names; default all).

    python3 scripts/fetch_samples.py --sources nws
    python3 scripts/fetch_samples.py --sources om,met --cities london,tokyo

The Open-Meteo addresses below are the app's own (Sources.kt): keep them in step when the app's change.
"""
import argparse, json, os, subprocess, sys, time

OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "debug", "assets", "samples")
UA = "mi-weather (github.com/mi-app-hub/mi-weather)"
MET_UA = "mi-weather github.com/mi-app-hub/mi-weather"
# a spread of climates and times of day; US ones also get the NWS's forecast and alerts
CITIES = [
    ("new-york", 40.71, -74.01, True), ("los-angeles", 34.05, -118.24, True), ("miami", 25.76, -80.19, True),
    ("denver", 39.74, -104.99, True), ("kansas-city", 39.10, -94.58, True), ("london", 51.51, -0.13, False),
    ("oslo", 59.91, 10.75, False), ("tokyo", 35.68, 139.69, False), ("sydney", -33.87, 151.21, False),
    ("mumbai", 19.08, 72.88, False),
]
HOURLY = ("temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation_probability,"
          "precipitation,weather_code,is_day,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility,pressure_msl,cloud_cover")
CURRENT = ("temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation,weather_code,"
           "is_day,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility,pressure_msl,cloud_cover")
DAILY = ("weather_code,temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min,"
         "sunrise,sunset,daylight_duration,uv_index_max,precipitation_sum,precipitation_probability_max,precipitation_hours,"
         "snowfall_sum,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant")
POLLEN = ",".join(f"{p}_pollen" for p in ["alder", "birch", "olive", "grass", "mugwort", "ragweed"])


def get(url, ua=UA, accept="application/json"):
    # (through curl: it uses the system's certificates, which some Python installs lack)
    return subprocess.run(["curl", "-sS", "--fail", "--max-time", "30", "-H", f"User-Agent: {ua}", "-H", f"Accept: {accept}", "--compressed", url],
                          check=True, capture_output=True, text=True).stdout


def save(city, name, text):
    os.makedirs(os.path.join(OUT, city), exist_ok=True)
    with open(os.path.join(OUT, city, name), "w") as f:
        f.write(text)
    print(f"  {city}/{name} ({len(text) // 1024} KB)")


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--sources", default="nws", help="om,met,nws")
    a.add_argument("--cities", default="", help="folder names, comma-separated (default: all)")
    args = a.parse_args()
    sources = set(args.sources.split(","))
    pick = set(filter(None, args.cities.split(",")))
    for city, lat, lon, us in CITIES:
        if pick and city not in pick:
            continue
        print(city)
        try:
            if "om" in sources:
                save(city, "forecast.json", get(
                    f"https://api.open-meteo.com/v1/forecast?latitude={lat:.2f}&longitude={lon:.2f}&current={CURRENT}&hourly={HOURLY}"
                    f"&daily={DAILY}&timezone=auto&forecast_days=16&past_days=1&timeformat=unixtime"))
                save(city, "air.json", get(
                    f"https://air-quality-api.open-meteo.com/v1/air-quality?latitude={lat:.2f}&longitude={lon:.2f}"
                    f"&current=us_aqi,european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide,sulphur_dioxide,carbon_monoxide,{POLLEN}"
                    f"&hourly=us_aqi,european_aqi&timezone=auto&forecast_days=4&timeformat=unixtime"))
            if "met" in sources:
                save(city, "met.json", get(f"https://api.met.no/weatherapi/locationforecast/2.0/complete?lat={lat:.2f}&lon={lon:.2f}", MET_UA))
            if "nws" in sources and us:
                points = json.loads(get(f"https://api.weather.gov/points/{lat:.2f},{lon:.2f}", accept="application/geo+json"))
                save(city, "nws_hourly.json", get(points["properties"]["forecastHourly"] + "?units=si", accept="application/geo+json"))
                save(city, "alerts.json", get(f"https://api.weather.gov/alerts/active?point={lat:.2f},{lon:.2f}", accept="application/geo+json"))
        except Exception as e:  # one city failing doesn't stop the rest
            print(f"  failed: {e}", file=sys.stderr)
        time.sleep(1)  # gently
    # the index the app reads: every city with something saved
    index = [{"dir": c, "lat": la, "lon": lo} for c, la, lo, _ in CITIES if os.path.isdir(os.path.join(OUT, c))]
    with open(os.path.join(OUT, "index.json"), "w") as f:
        json.dump(index, f, indent=1)
    print(f"index: {len(index)} cities")


if __name__ == "__main__":
    main()
