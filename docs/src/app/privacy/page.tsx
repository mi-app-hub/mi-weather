"use client";

import { Navbar } from "@/components/navbar";
import { Footer } from "@/components/footer";

const UPDATED = "November 27, 2026";

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="space-y-3">
      <h2 className="text-xl sm:text-2xl font-bold tracking-tight">{title}</h2>
      <div className="space-y-3 text-base leading-relaxed text-on-surface-variant">{children}</div>
    </section>
  );
}

export default function Privacy() {
  return (
    <main className="min-h-screen bg-surface-container-low text-on-surface transition-colors duration-300 overflow-x-hidden">
      <Navbar />
      <div className="pt-24 sm:pt-32 pb-20 px-6">
        <article className="max-w-3xl mx-auto space-y-12">
          <header className="space-y-4">
            <h1 className="text-4xl sm:text-6xl font-extrabold tracking-tighter">
              Privacy <span className="text-primary italic">Policy</span>
            </h1>
            <p className="text-sm text-on-surface-variant font-medium">Last updated {UPDATED}</p>
            <p className="text-lg leading-relaxed text-on-surface-variant">
              mi. Weather collects no personal data. There are no accounts, no analytics, no ads and no crash reporters.
              Your places stay on your device.
            </p>
          </header>

          <Section title="What stays on your device">
            <p>
              Your places, your settings, and the forecasts, air quality and alerts last fetched for them (so they
              show at once). They are stored in the app&apos;s private storage on your phone and nowhere else, and leave it
              only when you export a backup. You can delete them at any time with Settings → Backup &amp; Reset → Wipe All
              Data, or by uninstalling mi. Weather. Radar images are kept in memory only while the radar is open.
            </p>
          </Section>

          <Section title="Connections mi. makes">
            <p>
              Each is made straight from your phone and sends only what it needs: a place&apos;s coordinates, rounded to
              about a kilometre, or the name you type to find a place. No account, no cookies, no device identifiers.
            </p>
            <ul className="list-disc pl-6 space-y-2">
              <li><strong>Open-Meteo</strong> (api.open-meteo.com, air-quality-api.open-meteo.com, geocoding-api.open-meteo.com): forecasts (at most every 15 minutes), air quality and pollen, and finding places by name (the search also sends your phone&apos;s language, so places come back named in it).</li>
              <li><strong>MET Norway</strong> (api.met.no, the Norwegian Meteorological Institute): its forecast for your places, averaged in with Blend and standing in when Open-Meteo can&apos;t be had; at most every 3 hours a place. Each request names the app (&ldquo;mi-weather&rdquo; and its GitHub page), as its terms require, and nothing about your phone or you.</li>
              <li><strong>National Weather Service</strong> (api.weather.gov): warnings, watches and advisories, and with Blend (or when Open-Meteo can&apos;t be had) its hourly forecast, only for places in the US and its territories; and for the radar&apos;s map, the whole country&apos;s storm warnings that have an outline, when the radar opens over the lower 48, at most every 2 minutes (no place is sent). NWS requires each request to name the app it comes from, so these say &ldquo;mi-weather&rdquo; and nothing about your phone or you.</li>
              <li><strong>RainViewer</strong> (api.rainviewer.com, tilecache.rainviewer.com): only with Settings › Radar › Source › RainViewer: the list of radar frames (the same for everyone) when the app or the radar opens, at most every 10 minutes; radar images and its coverage map when you open the radar (and for the home page&apos;s Radar card); and, only when rain or snow is expected within three hours, the images around that place, for Rain Arrival and Rain Soon.</li>
              <li><strong>Iowa Environmental Mesonet</strong> (mesonet.agron.iastate.edu, Iowa State University): the radar, by default (Settings › Radar › Source › NOAA), when you look at it: NOAA&apos;s NEXRAD radar and HRRR forecast tiles (lower 48 states) for the area on screen, and two small files saying which are newest (the same for everyone). The home page&apos;s Radar card (on unless you switch it off in Settings › Home Page › Panels) reads the same tiles for the place showing, when the app opens. Also, only when the forecast already expects rain or snow where you are within three hours: the tiles around that place, to say when the rain arrives (Settings › Home Page › Rain Arrival, when the app opens; and Rain Soon&apos;s notification, in its background check).</li>
              <li><strong>NOAA GFS</strong> (noaa-gfs-bdp-pds.s3.amazonaws.com, NOAA&apos;s open data on Amazon): only while one of the radar&apos;s forecast maps is showing (wind, temperature, pressure): the whole world&apos;s forecast of that one thing for each 3 hours shown, the same files for everyone.</li>
              <li><strong>GitHub</strong> (api.github.com): checking for a newer version of mi. Weather (at most every 12 hours, and when you tap Check for Updates), downloading it if you choose Install, and that version&apos;s release notes for What&apos;s New. It also serves the detailed offline map, only when you download it (Settings › Radar › Map), and a language pack, only when you choose that language (Settings › Language); with one in use, the list of language packs, at most every 12 hours, to fetch a corrected one.</li>
            </ul>
            <p>
              While mi. Weather is closed it checks your places only when something needs it: about every 30 minutes with
              Severe Weather alerts on (alerts only), hourly for the widget on your home screen (your top place&apos;s
              forecast only; Settings → Alerts → Background Updates, optionally on Wi-Fi only), and once each morning for
              the Daily Forecast if you turn it on.
            </p>
            <p>
              Each of these services receives your IP address and basic device information, as with any web request,
              under its own privacy policy.
            </p>
          </Section>

          <Section title="Permissions">
            <ul className="list-disc pl-6 space-y-2">
              <li><strong>Internet</strong>: for the connections above.</li>
              <li><strong>Approximate location</strong>: asked the first time you use My Location. It&apos;s taken once each time (never tracked), rounded to about a kilometre, and used only to fetch the weather there. Without it, searching a place by name works the same.</li>
              <li><strong>Notifications</strong>: asked the first time you turn on Severe Weather or the Daily Forecast.</li>
              <li><strong>Alarms &amp; reminders</strong>: so the Daily Forecast comes at the minute you chose; where Android doesn&apos;t allow it, it comes within the hour after.</li>
              <li><strong>Run at startup</strong>: to set the background check and the morning alarm again after a restart.</li>
              <li><strong>Install apps</strong>: asked by Android the first time you install an update from inside mi. Weather.</li>
            </ul>
          </Section>

          <Section title="Children">
            <p>mi. Weather collects nothing from anyone, children included.</p>
          </Section>

          <Section title="Changes and contact">
            <p>
              If this policy changes, the new version will be posted on this page with a new date. Questions? Open an
              issue on <a className="text-primary hover:underline" href="https://github.com/mi-app-hub/mi-weather/issues" target="_blank" rel="noopener noreferrer">GitHub</a>.
            </p>
            <p>mi. Weather is not affiliated with or endorsed by Open-Meteo, MET Norway, the National Weather Service, NOAA, Iowa State University, RainViewer, Natural Earth or Google.</p>
          </Section>
        </article>
      </div>
      <Footer />
    </main>
  );
}
