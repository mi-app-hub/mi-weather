"use client";

import { Footer } from "@/components/footer";
import { Navbar } from "@/components/navbar";
import { useHighlight } from "@/hooks/useHighlight";
import { motion } from "framer-motion";
import { DeviceMockup } from "@/components/device-mockup";
import {
  ArrowLeftRight, ArrowUp, Bell, CalendarDays, Clock, CloudSun, Hand, History, Info, LayoutGrid, LocateFixed,
  MapPin, Navigation, Palette, Plus, Radar, RefreshCw, Ruler, Search, Settings2, ShieldCheck, TriangleAlert, Upload, Wind,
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
                <GuideItem icon={<LayoutGrid size={20} />} title="The ⋮ menu" desc="Refresh now, Hour by Hour, Air Quality & Pollen, History & Records, Alerts (US places), and your places." />
              </div>
            </Section>

            <Section id="today" icon={<CloudSun size={24} />} title="Today" image="/images/home.jpg">
              <Para>The home page is today&apos;s weather at one of your places: the temperature large, what it feels like, the day&apos;s high and low, and a line about what&apos;s coming (&ldquo;Rain likely from 3 PM&rdquo;, &ldquo;Dry for the next 24 hours&rdquo;). Under it, how today compares with yesterday and with the normal for the date.</Para>
              <div className="grid gap-6">
                <GuideItem icon={<Clock size={20} />} title="Next 24 hours" desc="Each hour's sky, temperature and chance of rain, with the next sunrise or sunset. Tap for Hour by Hour." />
                <GuideItem icon={<CalendarDays size={20} />} title="16 days" desc="Each day's sky, chance of rain, and its low to high as a bar on the whole forecast's scale, so warm days sit to the right. Tap a day for its page." />
                <GuideItem icon={<LayoutGrid size={20} />} title="A tile for every number" desc="Feels like, wind, humidity, UV, rain, pressure, visibility, sun, moon, air quality, pollen and the normal high. Each opens a page that explains it." />
                <GuideItem icon={<ArrowLeftRight size={20} />} title="Swipe between places" desc="Swipe the forecast sideways; the dots under the name say where you are." />
                <GuideItem icon={<RefreshCw size={20} />} title="Always fresh" desc="The forecast refreshes every 15 minutes while you look, and you can pull down to refresh now. An old forecast says how old it is, in red." />
              </div>
            </Section>

            <Section id="details" icon={<Wind size={24} />} title="Every Number Explained" image="/images/hourly.jpg">
              <Para>Every tile opens its own page: the number now, a chart of the next two days (touch it to read any hour), and what it means. Wind gives the Beaufort scale and gusts; humidity the dew point and how the air feels; UV when to cover up; pressure whether it&apos;s rising or falling and what that usually brings; the moon its phase and the next full and new moons.</Para>
              <Para>Hour by Hour charts temperature, rain, wind and UV for 48 hours, then lists every hour. A day&apos;s page has its hours, its rain and snow, wind, sunrise, sunset and daylight, and the normal and records for that date.</Para>
            </Section>

            <Section id="radar" icon={<Radar size={24} />} title="Radar" image="/images/radar.jpg">
              <Para>The last two hours of rain and snow, every ten minutes, looping over a map in your theme. Drag to move, pinch or double-tap to zoom, pause and scrub to any frame, and tap the target to come back to your place. With Android&apos;s &ldquo;Remove animations&rdquo; on, it starts paused.</Para>
            </Section>

            <Section id="air" icon={<Wind size={24} />} title="Air Quality & Pollen" image="/images/air.jpg">
              <Para>The air quality index (the US one for US places, the European one elsewhere, with the other underneath) and what it means for you, a chart of the next four days, and every pollutant explained. Pollen forecasts are made for Europe only.</Para>
            </Section>

            <Section id="alerts" icon={<TriangleAlert size={24} />} title="Alerts">
              <Para>For places in the US, warnings, watches and advisories from the National Weather Service show as a red banner on the home page. Tap it to read the alert in full: when it starts and ends, the areas, what&apos;s happening and what to do. Turn on Settings › Alerts › Severe Weather to be notified.</Para>
            </Section>

            <Section id="history" icon={<History size={24} />} title="History & Records">
              <Para>Today against the 1991–2020 normal for the date, the record high and low with their years, the week ahead against normal, and the normal high through the year, from 85 years of daily weather.</Para>
            </Section>

            <Section id="places" icon={<MapPin size={24} />} title="Places">
              <Para>Add as many places as you like. On the Places page, swipe a place left to remove it (with Undo), or right to move it to the top: the widget and the morning forecast show your top place.</Para>
              <div className="grid gap-6">
                <GuideItem icon={<LocateFixed size={20} />} title="My Location" desc="The weather where you are. It asks for your location the first time, takes one approximate fix each time (never tracking), and rounds it to about a kilometre." />
                <GuideItem icon={<ArrowUp size={20} />} title="Your top place" desc="What the widget and the Daily Forecast show." />
              </div>
            </Section>

            <Section id="widget" icon={<LayoutGrid size={24} />} title="The Widget">
              <Para>Today, for your home screen: your top place&apos;s temperature and sky, the day&apos;s high and low, and the next hours. Tap it to open mi. Weather, or the refresh button to check now.</Para>
            </Section>

            <Section id="notifications" icon={<Bell size={24} />} title="Notifications">
              <Para>Both are off until you turn them on in Settings › Alerts: Severe Weather (warnings and watches for your US places) and Daily Forecast (the day ahead for your top place, each morning at the time you choose).</Para>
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
              <SettingsSection title="Alerts" icon={<Bell size={16} />}>
                <SettingItem title="Severe Weather" desc="Warnings and watches for your US places, as notifications." />
                <SettingItem title="Daily Forecast" desc="The day ahead for your top place, each morning." />
                <SettingItem title="Time" desc="When the Daily Forecast comes." />
                <SettingItem title="Background Updates" desc="Keep the widget up to date while mi. Weather is closed." />
                <SettingItem title="Wi-Fi Only" desc="Background updates wait for Wi-Fi." />
              </SettingsSection>
              <SettingsSection title="Look & Feel" icon={<Palette size={16} />}>
                <SettingItem title="Theme" desc="Light, Dark or System." />
                <SettingItem title="Pure Black" desc="True black backgrounds in dark mode." />
                <SettingItem title="Accent Color" desc="Your wallpaper's colours (Android 12+), or one of mi.'s; Ice by default." />
                <SettingItem title="Font Size" desc="The app's text size, 80% to 120%." />
                <SettingItem title="Font" desc="Standard, Rounded or the phone's own." />
                <SettingItem title="Pan Overflowed Text" desc="Text that doesn't fit slides to show the rest, in the places you choose." />
                <SettingItem title="Corners" desc="Square, Soft or Round." />
                <SettingItem title="List Spacing" desc="Compact, Normal or Airy." />
                <SettingItem title="List Style" desc="Cards or Table." />
                <SettingItem title="Status Bar" desc="Show or hide the phone's status bar." />
                <SettingItem title="Rotate Screen" desc="Turn mi. Weather sideways with your phone." />
                <SettingItem title="Gesture Haptics" desc="A tick when a swipe passes the point where it acts." />
              </SettingsSection>
              <SettingsSection title="Gestures" icon={<Hand size={16} />}>
                <SettingItem title="Long Press to Search" desc="Hold the Pill to search places." />
                <SettingItem title="Pull to Refresh" desc="Pull down at the top of the forecast to update it." />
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
                <SettingItem title="More mi. Apps" desc="The other apps in the mi. family: tap one to open it, or its website if you don't have it." />
                <SettingItem title="Data Sources" desc="Open-Meteo, the National Weather Service, Copernicus, RainViewer and Esri, and what each provides." />
                <SettingItem title="Credits" desc="The open-source projects mi. Weather is built with." />
              </SettingsSection>
            </motion.div>

            <Section id="privacy" icon={<ShieldCheck size={24} />} title="Privacy">
              <Para>No accounts, no ads, no tracking. Your places stay on your phone; each connection sends only a place&apos;s rounded coordinates or the name you search. See the <a className="text-primary hover:underline" href="../privacy/">Privacy Policy</a>.</Para>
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
