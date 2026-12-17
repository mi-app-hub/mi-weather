"use client";

import { Footer } from "@/components/footer";
import { Navbar } from "@/components/navbar";
import { useHighlight } from "@/hooks/useHighlight";
import { motion } from "framer-motion";
import { DeviceMockup } from "@/components/device-mockup";
import {
  ArrowLeftRight, ArrowUp, Bell, CalendarDays, Clock, CloudSun, Hand, Info, LayoutGrid, LocateFixed,
  Languages, MapPin, Navigation, Palette, Plus, Radar, RefreshCw, Ruler, Search, Settings2, ShieldCheck, TriangleAlert, Upload, Wind,
  Pointer,
} from "lucide-react";

/** A guide section: its icon and title, then what's in it. */
function Section({ id, icon, title, children, image }: { id: string, icon: React.ReactNode, title: string, children: React.ReactNode, image?: string }) {
  const fadeInUp = { initial: { opacity: 0, y: 20 }, whileInView: { opacity: 1, y: 0 }, viewport: { once: true }, transition: { duration: 0.6 } };
  return (
    <motion.div id={id} {...fadeInUp} className="space-y-10 scroll-mt-28">
      <div className="flex items-center justify-center sm:justify-start gap-3">
        <div className="p-2 rounded-xl bg-primary-container text-on-primary-container">{icon}</div>
        <h2 className="text-2xl sm:text-3xl font-bold tracking-tight">{title}</h2>
      </div>
      <div className={image ? "grid lg:grid-cols-2 gap-12 items-center" : ""}>
        <div className="space-y-6">{children}</div>
        {image && <DeviceMockup src={image} color="blue" />}
      </div>
    </motion.div>
  );
}

function Para({ children }: { children: React.ReactNode }) {
  return <p className="text-base sm:text-lg text-on-surface-variant leading-relaxed font-medium">{children}</p>;
}

export default function UserDocs() {
  useHighlight();
  return (
    <main className="min-h-screen bg-surface-container-low text-on-surface transition-colors duration-300 overflow-x-hidden">
      <Navbar />
      <div className="pt-24 sm:pt-32 pb-20 px-6">
        <div className="max-w-4xl mx-auto">
          <div className="mb-16 text-center sm:text-left">
            <h1 className="text-4xl sm:text-6xl font-extrabold tracking-tighter mb-6">
              The Complete <span className="text-primary italic">User Guide</span>
            </h1>
            <p className="text-lg sm:text-xl text-on-surface-variant leading-relaxed font-medium">Every gesture, page and setting in mi. Weather.</p>
          </div>

          <section className="space-y-24 sm:space-y-32">
            <Section id="the-pill" icon={<Navigation size={24} />} title="The Pill">
              <Para>Everything starts from the bar at the bottom: the Pill in the middle, with a button at each side of the screen.</Para>
              <div className="grid gap-6">
                <GuideItem icon={<Plus size={20} />} title="Add a Place (+)" desc="Search a city or town by name, or use My Location." />
                <GuideItem icon={<Radar size={20} />} title="Radar" desc="The button left of the +, or swipe the Pill up: the radar comes up from the bottom." />
                <GuideItem icon={<MapPin size={20} />} title="Places" desc="The pin at the left edge, or swipe the Pill right: your places." />
                <GuideItem icon={<Settings2 size={20} />} title="Settings" desc="The gear at the right edge, or swipe the Pill left." />
                <GuideItem icon={<Search size={20} />} title="Search" desc="Hold the Pill: it widens into a search field for your places and new ones." />
                <GuideItem icon={<LayoutGrid size={20} />} title="The ⋮ menu" desc="Your Places, Add a Place, Refresh All (every place at once) and My Location." />
              </div>
            </Section>

            <Section id="today" icon={<CloudSun size={24} />} title="Today" image="/images/home.jpg">
              <Para>The home page is today&apos;s weather at one of your places: the temperature large, what it feels like, the day&apos;s high and low, and a line about what&apos;s coming (&ldquo;Rain likely from 3 PM&rdquo;, &ldquo;Dry for the next 24 hours&rdquo;). While it rains or snows, or when it&apos;s due in the next twelve hours, a block above the next 24 hours says when it starts or stops, how hard, and how much in all (tap it for the Precipitation page, every hour). When the forecast expects rain or snow soon, the radar times it to the minute instead: &ldquo;Rain in about 25 minutes&rdquo;, &ldquo;Rain stopping in about 20 minutes&rdquo; (Settings › Home Page › Rain Arrival). Under it, how today compares with yesterday.</Para>
              <Para>The weather moves behind it: clouds drifting, rain or snow falling, fog, stars on a clear night and the sun&apos;s light on a clear day (Settings › Look &amp; Feel › Living Sky, with the Weather Color Style). The big temperature is dressed for it too: rain running down the numbers and dripping off them, snow settled on top, icicles and frost in hard cold, mist in fog, a storm&apos;s flash (Settings › Look &amp; Feel › Temperature Effects). They move while you&apos;re at the top of the page and fade away as you scroll.</Para>
              <div className="grid gap-6">
                <GuideItem icon={<Clock size={20} />} title="Next 24 hours" desc="Each hour's sky, temperature and chance of rain, as cards or as a graph (Settings › Home Page), with the next sunrise or sunset. Tap an hour for Hour by Hour, opened at that hour." />
                <GuideItem icon={<CalendarDays size={20} />} title="16 days" desc="Each day's sky, chance of rain, and its low to high as a bar on the shown days' scale, so warm days sit to the right. Tap a day for its page. A week shows at first; Show All 16 Days opens the rest." />
                <GuideItem icon={<LayoutGrid size={20} />} title="A card for every number" desc="Feels like, wind, humidity, UV, rain, pressure, visibility, sun (and after dark, the night with the moon moving across it), moon, air quality and pollen, each with a graphic to read at a glance. Each opens a page that explains it. Hold a card and drag it onto another to rearrange them, and switch any off in Settings › Home Page › Panels." />
                <GuideItem icon={<Clock size={20} />} title="Best Time" desc="When in the next day is best for a walk, a run or a ride, from each hour&apos;s temperature, rain, wind and sun: a bar of 3-hour blocks for each, and the best time as part of the day (&ldquo;This afternoon&rdquo;). Its page shows every hour; drag along the bars to see what each is good for." />
                <GuideItem icon={<Pointer size={20} />} title="Play with the temperature" desc="Pull the big temperature and it stretches toward your finger; let go and it springs back, throwing off the rain, snow or icicles it&apos;s wearing. The top of the page fills the screen down to Next 24 Hours, which always sits above the Pill. Settings › Look &amp; Feel › Playful Temperature." />
                <GuideItem icon={<ArrowLeftRight size={20} />} title="Swipe between places" desc="Swipe the forecast sideways; the dots under the name say where you are." />
                <GuideItem icon={<RefreshCw size={20} />} title="Always fresh" desc="The forecast refreshes when you open the app, if it&apos;s 15 minutes old, and you can pull down to refresh once it is (sooner, it says when you can). That keeps several places well within Open-Meteo&apos;s free daily limit. An old forecast says how old it is, in red, and a small spinner beside it shows when a fresh one is on its way." />
              </div>
            </Section>

            <Section id="details" icon={<Wind size={24} />} title="Every Number Explained" image="/images/hourly.jpg">
              <Para>Every tile opens its own page, dressed like its card: humidity fills with water, pressure is an old barometer, visibility a landscape going into fog. Under it, a chart of the next two days: drag along it and the picture above follows that hour, then comes back to now when you let go. Then what it means. Wind gives the Beaufort scale and gusts; humidity the dew point and how the air feels; UV when to cover up; pressure whether it&apos;s rising or falling and what that usually brings; the moon its phase and the next full and new moons.</Para>
              <Para>Hour by Hour charts temperature, rain, wind and UV for 48 hours, then lists every hour. A day&apos;s page has its hours, its rain and snow, wind, sunrise, sunset and daylight.</Para>
            </Section>

            <Section id="radar" icon={<Radar size={24} />} title="Radar" image="/images/radar.jpg">
              <Para>The last two hours of rain and snow: NOAA&apos;s radar for the lower 48 states every five minutes, with up to 16 hours of its forecast radar (or, with Settings › Radar › Source › RainViewer, RainViewer&apos;s worldwide every ten minutes), then a quick look at the hour ahead: the rain carried on the way it&apos;s been heading, a little stronger or weaker where the forecast expects it to grow or fade. The mark under the slider is now. A Radar card on the home page shows the rain around your place and gets the radar ready, so it opens at once. Showers are drawn as shapes that morph from one picture to the next, sliding, growing and shrinking, never two pictures fading into each other, and lone specks the radar picks up on a dry day (clutter, the odd cloud) are left out while storms and the showers around them stay; the button above the layers switches to Original (the source&apos;s own pictures, cut from one to the next) and back, also in Settings › Radar › Style. Swipe or tap anywhere along its Pill to move through time; it catches at now, with a tick, on the way into the forecast. The ring in the map&apos;s corner shows how much of the source&apos;s limit is in use; the radar waits rather than going over. Drag to move, pinch or double-tap to zoom, and tap the target to come back to your place. Swipe its Pill down to go back.</Para>
              <Para>The map is on your phone, so it shows at once and works offline; Settings › Radar › Map downloads a more detailed one. It&apos;s darker wherever the chosen source has no radar, so a clear sky there isn&apos;t mistaken for no rain. Just above the Pill, pick Precipitation (with RainViewer, Rain and Snow on their own: NOAA&apos;s radar can&apos;t tell them apart) or one of NOAA&apos;s forecast maps: Wind (streaks flowing the way it blows, faster where it&apos;s stronger), Temperature, and Pressure (lines of equal pressure coloured from low in red to high in blue, with the highs and lows). In the US, the National Weather Service&apos;s storm warnings (tornado, severe thunderstorm, flood) are outlined over the radar; tap one to read it. For precipitation, a key above shows what each colour means. Radar you&apos;ve looked at is kept on your phone (up to about 100 MB, Settings › Radar › Storage), so panning back or opening it again later shows it at once.</Para>
            </Section>

            <Section id="air" icon={<Wind size={24} />} title="Air Quality & Pollen" image="/images/air.jpg">
              <Para>The air quality index (the US one for US places, the European one elsewhere, with the other underneath) and what it means for you, a chart of the next four days, and every pollutant explained. Pollen forecasts are made for Europe only.</Para>
            </Section>

            <Section id="alerts" icon={<TriangleAlert size={24} />} title="Alerts" image="/images/alerts.jpg">
              <Para>For places in the US, warnings, watches and advisories from the National Weather Service show as a red banner on the home page. Tap it to read the alert: its page is dressed for what it warns of, moving behind its name (a tornado&apos;s funnel turning, a storm&apos;s lightning, gusts of wind, a flood rising, snow, heat shimmering, fog, smoke, the sea), then a line in short, when it starts and ends, the counties it covers, the statement in full and what to do. Turn on Settings › Notifications › Severe Weather to be notified of those where you are.</Para>
            </Section>

            <Section id="places" icon={<MapPin size={24} />} title="Places">
              <Para>Add as many places as you like. On the Places page, swipe a place left to remove it (with Undo), or right to move it to the top, and hold a place to drag it anywhere: the widget and the morning forecast show your top place. Adding a place from search has an Undo too.</Para>
              <div className="grid gap-6">
                <GuideItem icon={<LocateFixed size={20} />} title="My Location" desc="The weather where you are, pinned at the top. It asks for your location the first time, takes a new approximate fix when you open the app (or tap Update Now), and rounds it to about a kilometre. Turn on Settings › Notifications › Update My Location to have it follow you while the app is closed too." />
                <GuideItem icon={<ArrowUp size={20} />} title="Your top place" desc="What the widgets show (My Location when you have it: it&apos;s pinned at the top). Notifications are always about My Location." />
              </div>
            </Section>

            <Section id="widget" icon={<LayoutGrid size={24} />} title="Widgets">
              <Para>Three for your home screen, each showing your top place. Today: the temperature and sky, the day&apos;s high and low, and the next hours. Now: a small square with the temperature, sky, high and low. Next Hours: a wide strip of up to 12 hours, as many as fit. Tap one to open mi. Weather, or the refresh button to check now.</Para>
            </Section>

            <Section id="notifications" icon={<Bell size={24} />} title="Notifications">
              <Para>All are off until you turn them on in Settings › Notifications, and all are about where you are (My Location): turning one on asks for your location all the time, so they follow you while mi. Weather is closed. Current Conditions (the temperature and sky, kept in the notification shade), Severe Weather (warnings and watches, in the US), Rain Soon (when rain or snow is likely within the next 90 minutes, timed by the radar when it can see it coming), and each morning the Daily Forecast at the time you choose, plus Air Quality, UV Index and Pollen (Europe), which come only on days they&apos;re high. Alerts for your other places show on their pages.</Para>
            </Section>

            {/* Settings reference */}
            <motion.div id="customization" className="space-y-12 scroll-mt-28">
              <div className="flex items-center justify-center sm:justify-start gap-3">
                <div className="p-2 rounded-xl bg-primary-container text-on-primary-container"><Settings2 size={24} /></div>
                <h2 className="text-2xl sm:text-3xl font-bold tracking-tight">Settings</h2>
              </div>
              <SettingsSection title="Units" icon={<Ruler size={16} />}>
                <SettingItem title="Temperature" desc="°C or °F; Auto uses your region's." />
                <SettingItem title="Wind" desc="km/h, mph, m/s or knots." />
                <SettingItem title="Rain" desc="Millimetres or inches." />
                <SettingItem title="Pressure" desc="hPa, inHg or mmHg." />
                <SettingItem title="Distance" desc="Kilometres or miles, for visibility." />
              </SettingsSection>
              <SettingsSection title="Forecast" icon={<CloudSun size={16} />}>
                <SettingItem title="Summary" desc="The day in two sentences at the top of the forecast, written on your phone by Gemini Nano. Off until you turn it on; needs a phone with Gemini Nano." />
                <SettingItem title="Model" desc="Blend (the default): Open-Meteo&apos;s forecast averaged hour by hour with MET Norway&apos;s (the one behind yr.no) and, in the US, the National Weather Service&apos;s: independent forecasts averaged tend to be closer than any one. Best Match: Open-Meteo&apos;s alone. Either way, when Open-Meteo can&apos;t be had (its free daily limit is per network), MET Norway and the NWS stand in, and the page says so." />
              </SettingsSection>
              <SettingsSection title="Notifications" icon={<Bell size={16} />}>
                <SettingItem title="Current Conditions" desc="The temperature and sky where you are, kept in the notification shade." />
                <SettingItem title="Severe Weather" desc="Warnings and watches where you are (US), as notifications." />
                <SettingItem title="Rain Soon" desc="When rain or snow is likely where you are within the next 90 minutes." />
                <SettingItem title="Daily Forecast" desc="The day ahead where you are, each morning." />
                <SettingItem title="Time" desc="When the Daily Forecast comes." />
                <SettingItem title="Air Quality" desc="A morning notice on days the air is unhealthy for sensitive groups or worse." />
                <SettingItem title="UV Index" desc="A morning notice on days the UV reaches very high (8 or more)." />
                <SettingItem title="Pollen" desc="A morning notice on days pollen is high (Europe only)." />
                <SettingItem title="Background Updates" desc="Keep widgets up to date while mi. Weather is closed." />
                <SettingItem title="Update My Location" desc="My Location follows you while mi. Weather is closed, for the widgets and notifications. Asks for location all the time; turned on with any notification." />
                <SettingItem title="Wi-Fi Only" desc="Widgets and notifications wait for Wi-Fi." />
              </SettingsSection>
              <SettingsSection title="Look & Feel" icon={<Palette size={16} />}>
                <SettingItem title="Theme" desc="Light, Dark or System." />
                <SettingItem title="Color Style" desc="Weather (the default): the home page takes the colors of the sky, blue on a clear day, gray in rain, navy at night, light or dark. mi.: the plain look of every mi. app, with all its color settings." />
                <SettingItem title="Pure Black" desc="True black backgrounds in dark mode. With the mi. Color Style." />
                <SettingItem title="Accent Color" desc="Your wallpaper's colours (Android 12+), or one of mi.'s; Ice by default. With the mi. Color Style." />
                <SettingItem title="App Icon" desc="How mi. Weather looks on your home screen: the cloud on near-black (Dark) or near-white (Light)." />
                <SettingItem title="Living Sky" desc="Clouds, rain, snow, fog, stars and the sun's light behind the home page. On by default; with the Weather Color Style." />
                <SettingItem title="Playful Temperature" desc="Pull the temperature about and flick off what&apos;s on it. On by default." />
                <SettingItem title="Temperature Effects" desc="Rain running off the number, snow on it, ice, mist, warmth in great heat. On by default." />
                <SettingItem title="Font Size" desc="The app's text size, 80% to 120%." />
                <SettingItem title="Font" desc="Standard, Rounded or the phone's own." />
                <SettingItem title="Scroll Long Text" desc="Text that doesn't fit slides to show the rest, in the places you choose." />
                <SettingItem title="Corners" desc="Square, Soft or Round." />
                <SettingItem title="List Spacing" desc="Compact, Normal or Airy." />
                <SettingItem title="List Style" desc="Cards or Table." />
                <SettingItem title="Status Bar" desc="Show or hide the phone's status bar." />
                <SettingItem title="Rotate Screen" desc="Turn mi. Weather sideways with your phone." />
                <SettingItem title="Gesture Haptics" desc="A tick when a swipe passes the point where it acts." />
              </SettingsSection>
              <SettingsSection title="Home Page" icon={<Palette size={16} />}>
                <SettingItem title="Current Temperature" desc="Small beside its symbol, or large and centered (the default)." />
                <SettingItem title="Rain Arrival" desc="When rain or snow the radar sees will start or stop, said under the temperature. On by default; the radar is asked only when the forecast already expects rain or snow within three hours." />
                <SettingItem title="Next 24 Hours" desc="A card for each hour, or a graph that follows the temperature, with bars for the chance of rain." />
                <SettingItem title="Panels" desc="Each card under the forecast switched on or off: Radar, Best Time, Feels Like, Wind, Precipitation, Humidity, UV Index, Sun, Pressure, Moon, Visibility, Air Quality and Pollen." />
              </SettingsSection>
              <SettingsSection title="Radar" icon={<Radar size={16} />}>
                <SettingItem title="Style" id="setting-radar-style" desc="How rain and snow look on the radar: Smooth, shapes that morph as it plays; or Original, the radar's own pictures. Also on the radar itself." />
                <SettingItem title="GPU Acceleration" id="setting-radar-gpu" desc="On by default: draws the Smooth radar on your phone&apos;s graphics chip, smoother and cooler (Android 13 and newer). Hidden with the Original style." />
                <SettingItem title="Source" id="setting-radar-source" desc="NOAA (the default): in the lower 48 states NOAA&apos;s NEXRAD radar every 5 minutes and HRRR forecast radar to about 16 hours ahead, from Iowa State University; or RainViewer, worldwide, with tighter limits (100 pictures a minute per network). Each source is used alone, and the map is shaded wherever the chosen one has no radar." />
                <SettingItem title="Colors" id="setting-radar-colors" desc="The colours of rain and snow on the radar, each shown as a little radar: Classic, Theme (your app's colours), Ocean, Sunset, Aurora, Heat, Vivid or Colorblind Safe. Tap the colour key on the radar to choose here too." />
                <SettingItem title="Warnings" id="setting-radar-warnings" desc="On by default: the National Weather Service&apos;s tornado, storm and flood warnings outlined on the radar in the US (tap one to read it). Off, they aren&apos;t drawn or fetched. Also on the radar: tap the colour key." />
                <SettingItem title="Where" id="setting-warnings-where" desc="Across the US, or only within about 80 km of you (My Location, or the place showing when there&apos;s none): every outlined warning, or just those that matter to you." />
                <SettingItem title="Warning Types" id="setting-warning-types" desc="Each kind of outlined warning on or off: tornado, severe thunderstorm, flash flood, flood, flood advisory, snow squall, extreme wind, dust storm, special marine and special weather statements." />
                <SettingItem title="Keep Radar" id="setting-keep-radar" desc="On by default: radar you&apos;ve looked at stays on your phone, so panning back or opening it again later shows it at once. Off, nothing&apos;s kept beyond the session, and what was kept is cleared." />
                <SettingItem title="Map" id="setting-radar-map" desc="The radar&apos;s map is its own and on your phone, so it&apos;s there at once at any zoom, with or without a connection: coasts, countries and big cities come with the app; Download adds every state and province, more coast, islands, lakes and rivers, 7,000 towns, built-up areas and roads (about 11 MB, from mi. Weather&apos;s GitHub page). Remove takes it off again." />
                <SettingItem title="Storage" id="setting-radar-storage" desc="How much the radar keeps on your phone, so places you&apos;ve looked at come back at once (about 100 MB at most), and a button to clear it." />
              </SettingsSection>
              <SettingsSection title="Gestures" icon={<Hand size={16} />}>
                <SettingItem title="Long Press to Search" desc="Hold the Pill to search places." />
                <SettingItem title="Pull to Refresh" desc="Pull down at the top of the forecast to update it." />
              </SettingsSection>
              <SettingsSection title="Language" icon={<Languages size={16} />}>
                <SettingItem title="Language" desc="Which language mi. Weather uses: English, built in, or Spanish, French, German, Italian, Portuguese (Brazil), Japanese, Chinese (Simplified) or Korean, each a download of about 65 KB from mi. Weather&apos;s GitHub releases. The app switches on the spot, and a language in use is kept up to date by itself. Remove one you&apos;re not using; Request a Language asks for another." />
              </SettingsSection>
              <SettingsSection title="Backup & Reset" icon={<Upload size={16} />} id="your-data">
                <SettingItem title="Back Up" desc="Save your places and settings to one file." />
                <SettingItem title="Restore" desc="Bring them back from a backup file; your places stay." />
                <SettingItem title="Reset All Settings" desc="Back to defaults; your places are kept." />
                <SettingItem title="Wipe All Data" desc="Delete your places, saved forecasts and settings." />
              </SettingsSection>
              <SettingsSection title="About" icon={<Info size={16} />}>
                <SettingItem title="Check for Updates" desc="mi. Weather checks GitHub for a new version, and shows What's New after updating." />
                <SettingItem title="Gesture Walkthrough" desc="Try every swipe again, step by step." />
                <SettingItem title="Report a Bug" desc="Tell us what isn't working, on GitHub, with your version filled in. Nothing is sent until you submit it there." />
                <SettingItem title="Suggest a Feature" desc="Share an idea for mi. Weather, on GitHub." />
                <SettingItem title="More mi. Apps" desc="The other apps in the mi. family: tap one to open it, or its website if you don't have it." />
                <SettingItem title="Data Sources" desc="Open-Meteo, MET Norway, the National Weather Service, Copernicus, RainViewer and Natural Earth, and what each provides." />
                <SettingItem title="Credits" desc="The open-source projects mi. Weather is built with." />
              </SettingsSection>
            </motion.div>

            <Section id="privacy" icon={<ShieldCheck size={24} />} title="Privacy">
              <Para>No accounts, no ads, no tracking. Your places stay on your phone; each connection sends only a place&apos;s rounded coordinates or the name you search (with your phone&apos;s language, so places come back named in it). See the <a className="text-primary hover:underline" href="../privacy/">Privacy Policy</a>.</Para>
            </Section>
          </section>
        </div>
      </div>
      <Footer />
    </main>
  );
}

function GuideItem({ icon, title, desc }: { icon: React.ReactNode, title: string, desc: string }) {
  return (
    <div className="flex gap-4">
      <div className="shrink-0 w-10 h-10 rounded-xl bg-surface-container-high border border-outline-variant flex items-center justify-center text-on-surface-variant/80">
        {icon}
      </div>
      <div>
        <h4 className="font-bold text-lg leading-tight mb-1">{title}</h4>
        <p className="text-on-surface-variant font-medium leading-relaxed">{desc}</p>
      </div>
    </div>
  );
}

function SettingsSection({ title, icon, children, id: given }: { title: string, icon: React.ReactNode, children: React.ReactNode, id?: string }) {
  const id = given ?? title.toLowerCase().replace(/&/g, 'and').replace(/\s+/g, '-');
  return (
    <div id={id} className="space-y-6 scroll-mt-28">
      <div className="flex items-center gap-2 pb-2 border-b border-outline-variant">
        <div className="text-primary">{icon}</div>
        <h3 className="font-bold text-xl tracking-tight uppercase text-xs tracking-[0.2em] opacity-50">{title}</h3>
      </div>
      <div className="grid sm:grid-cols-2 gap-6">
        {children}
      </div>
    </div>
  );
}

function SettingItem({ title, desc, id: given }: { title: string, desc: string, id?: string }) {
  // its link (#setting-…) from its name
  const id = given ?? `setting-${title.toLowerCase().replace(/&/g, 'and').replace(/\s+/g, '-')}`;
  return (
    <div id={id} className="p-6 rounded-2xl bg-surface-container-high border border-outline-variant shadow-sm hover:border-primary/40 transition-colors scroll-mt-28">
      <h4 className="font-bold text-sm mb-2">{title}</h4>
      <p className="text-xs text-on-surface-variant leading-relaxed font-medium">{desc}</p>
    </div>
  );
}
