"use client";

import { motion } from "framer-motion";
import { Download, ChevronRight, Shield, Sparkles, Check, CloudSun, BookOpen, Radar } from "lucide-react";
import { Navbar } from "@/components/navbar";
import { Footer } from "@/components/footer";
import { DeviceMockup } from "@/components/device-mockup";


export default function Home() {
  const GITHUB_URL = "https://github.com/mi-app-hub/mi-weather";

  return (
    <main className="min-h-screen bg-surface-container-low text-on-surface overflow-x-hidden transition-colors duration-300">
      <Navbar />

      {/* Hero Section */}
      <section className="pt-32 sm:pt-48 pb-16 sm:pb-20 px-6 relative">
        <div className="absolute top-20 left-1/2 -translate-x-1/2 w-full max-w-[600px] h-[300px] sm:h-[600px] bg-primary/10 rounded-full blur-[80px] sm:blur-[120px] -z-10" />

        <div className="max-w-6xl mx-auto grid lg:grid-cols-2 gap-12 sm:gap-16 items-center text-center lg:text-left">
          <motion.div initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.6 }}>
            <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-primary-container text-on-primary-container text-[10px] sm:text-xs font-bold tracking-widest uppercase mb-6 border border-primary/20">
               <Sparkles size={14} />
               Free · Open Source · For Android
            </div>
            <h1 className="text-4xl sm:text-6xl lg:text-7xl font-extrabold tracking-tighter mb-6 leading-[1.1]">
              Your sky, <span className="text-primary italic">in full</span>.
            </h1>
            <p className="text-base sm:text-xl text-on-surface-variant mb-8 max-w-lg mx-auto lg:mx-0 leading-relaxed font-medium">
              Open it and see the weather where you are: how warm it feels, when the rain starts, and whether tomorrow&apos;s any better. Then go as deep as you like: hour by hour, 16 days ahead, the radar, and the air you&apos;re breathing. Every number explains itself, so you never have to look anything up. No accounts, no ads, no tracking.
            </p>
            <div className="flex flex-col sm:flex-row justify-center lg:justify-start gap-4">
              <a href="#download" className="flex items-center justify-center gap-2 bg-primary text-on-primary px-8 py-4 rounded-2xl font-bold text-lg hover:shadow-xl hover:shadow-primary/25 transition-all active:scale-95">
                <Download size={20} />
                Download APK
              </a>
              <a href={GITHUB_URL} className="flex items-center justify-center gap-2 bg-surface-container-high px-8 py-4 rounded-2xl font-bold text-lg hover:bg-surface-container-highest transition-all border border-outline-variant">
                View on GitHub
                <ChevronRight size={20} />
              </a>
            </div>
          </motion.div>

          <motion.div
            initial={{ opacity: 0, scale: 0.9 }}
            animate={{ opacity: 1, scale: 1 }}
            transition={{ duration: 0.8, delay: 0.2 }}
            className="relative flex justify-center lg:justify-end mt-8 lg:mt-0"
          >
            <DeviceMockup src="/images/home.jpg" color="blue" />
          </motion.div>
        </div>
      </section>

      {/* Quick Specs Section */}
      <section className="py-16 sm:py-24 border-y border-outline-variant bg-surface-container">
        <div className="max-w-6xl mx-auto px-6 grid sm:grid-cols-2 md:grid-cols-3 gap-8 sm:gap-12">
           <FeatureBrief icon={<BookOpen size={24} />} title="Everything Explained" desc="Every number opens a page with a chart of what's coming and what it means for you." />
           <FeatureBrief icon={<CloudSun size={24} />} title="Nothing Left Out" desc="Hour by hour, 16 days, radar, air quality, pollen and alerts." />
           <FeatureBrief icon={<Shield size={24} />} title="Private by Default" desc="No accounts, no tracking. Your places and your location never leave your phone." />
        </div>
      </section>

      {/* Detailed Features: Alternating Sections */}
      <div className="space-y-24 sm:space-y-32 py-24 sm:py-32">

        <FeatureDetail
          image="/images/home.jpg"
          tag="Today"
          tagColor="text-on-primary-container bg-primary-container border-primary/20"
          title="What's coming, in one line."
          description="Open it to the weather where you are: the temperature, what it feels like, the day's high and low, and a line about what's coming, like “Rain likely from 3 PM”. Below are the next 24 hours, 16 days, and a tile for every number."
          bullets={[
            "Compared with yesterday and with normal",
            "Swipe the forecast between your places",
            "My Location, rounded to about a kilometre",
            "Pull down to refresh"
          ]}
          imageSide="right"
          glowColor="blue"
        />

        <FeatureDetail
          image="/images/sky.jpg"
          tag="Living Sky"
          tagColor="text-on-secondary-container bg-secondary-container border-secondary/20"
          title="The weather, alive."
          description="Clouds drift behind the forecast, rain and snow fall, fog rolls in, stars come out on a clear night and the sun lights a clear day. The big temperature wears the weather too: rain running down it and dripping off, snow settled on top, icicles in hard frost. And when rain is near, the radar says when it gets to you."
          bullets={[
            "“Rain in about 25 minutes”, from the radar itself",
            "Best Time: when to walk, run or ride",
            "Every panel dressed as its card, following your finger",
            "Each effect can be switched off"
          ]}
          imageSide="left"
          glowColor="blue"
        />

        <FeatureDetail
          image="/images/hourly.jpg"
          tag="Hour by Hour"
          tagColor="text-on-tertiary-container bg-tertiary-container border-tertiary/20"
          title="Every hour, charted."
          description="Two days hour by hour, with charts for temperature, rain, wind and UV you can scrub with a finger. Each of the 16 days opens to its own page: its hours, its rain and wind, sunrise and sunset, and the moon."
          bullets={[
            "Temperature, rain, wind and UV charts",
            "Each day in full detail",
            "Sunrise, sunset and daylight",
            "Times in the place's own time zone"
          ]}
          imageSide="right"
          glowColor="purple"
        />

        <FeatureDetail
          image="/images/radar.jpg"
          tag="Radar"
          tagColor="text-on-secondary-container bg-secondary-container border-secondary/20"
          title="Watch the rain move."
          description="Swipe the Pill up for the radar: the last two hours of rain and snow and the hour ahead, shapes that morph from frame to frame over a map that works offline. Slide along the Pill to any moment, drag and pinch to look around, and tap to come back to your place."
          bullets={[
            "The last two hours, and the hour ahead",
            "A map on your phone, online or not",
            "The whole Pill scrubs through time",
            "Your place marked on the map"
          ]}
          imageSide="left"
          glowColor="cyan"
        />

        <FeatureDetail
          image="/images/alerts.jpg"
          tag="Alerts"
          tagColor="text-on-error-container bg-error-container border-error/20"
          title="Warnings that look the part."
          description="Every US warning, watch and advisory opens a page dressed for what it warns of: a tornado's funnel turning under its wall cloud, a storm's lightning, gusts of wind, a flood rising, a blizzard, heat shimmering. A line sums it up, then the counties it covers and the statement in full."
          bullets={[
            "A scene for every kind of alert",
            "In short first, then the full statement",
            "The counties it covers",
            "Choose which warnings the radar shows"
          ]}
          imageSide="right"
          glowColor="red"
        />

        <FeatureDetail
          image="/images/air.jpg"
          tag="Air & Alerts"
          tagColor="text-on-tertiary-container bg-tertiary-container border-tertiary/20"
          title="The air, and the warnings, in full."
          description="Air quality with what it means for you, every pollutant explained, and pollen where it's measured. In the US, warnings and watches from the National Weather Service, read in full in the app, with an optional notification."
          bullets={[
            "US and European air quality indexes",
            "PM2.5, ozone and more, each explained",
            "Severe weather alerts, read in the app",
            "A morning forecast if you want one"
          ]}
          imageSide="left"
          glowColor="pink"
        />

        <FeatureDetail
          image="/images/languages.jpg"
          tag="Languages"
          tagColor="text-on-primary-container bg-primary-container border-primary/20"
          title="In your language."
          description="Use mi. Weather in English or in Spanish, French, German, Italian, Portuguese (Brazil), Japanese, Chinese (Simplified) or Korean. Each is a small download you choose in Settings › Language, and the app switches on the spot: dates, times, numbers and every word on screen."
          bullets={[
            "About 65 KB a language, downloaded only when chosen",
            "Switches instantly, with no restart",
            "Kept up to date by itself",
            "Request a Language asks for another"
          ]}
          imageSide="right"
          glowColor="blue"
        />

        <Inside />

      </div>

      {/* Download CTA */}
      <section id="download" className="py-20 sm:py-40 bg-primary-container text-on-primary-container rounded-[2rem] sm:rounded-[4rem] mx-4 mb-20 relative overflow-hidden">
        <div className="absolute top-0 left-0 w-full h-full opacity-40 pointer-events-none">
           <div className="absolute top-[-10%] left-[-10%] w-[40%] h-[40%] bg-primary rounded-full blur-[120px]" />
           <div className="absolute bottom-[-10%] right-[-10%] w-[40%] h-[40%] bg-tertiary rounded-full blur-[120px]" />
        </div>
        <div className="max-w-3xl mx-auto px-6 text-center relative z-10">
          <h2 className="text-4xl sm:text-6xl font-extrabold mb-8 tracking-tighter">Get mi. Weather.</h2>
          <p className="text-lg sm:text-xl opacity-70 mb-12 font-medium">
            Free and open source. Download the APK from GitHub and open it; mi. Weather keeps itself up to date from there.
          </p>
          <div className="flex flex-col items-center gap-6">
             <a href={`${GITHUB_URL}/releases/latest`} className="group flex items-center gap-4 bg-primary text-on-primary px-8 py-4 sm:px-12 sm:py-6 rounded-2xl sm:rounded-3xl font-black text-xl sm:text-2xl hover:scale-105 active:scale-95 transition-all shadow-2xl shadow-primary/30">
               <Download size={28} />
               Download APK
             </a>
             <span className="text-sm opacity-40 font-bold tracking-widest uppercase">Requires Android 8.0+</span>
          </div>
        </div>
      </section>

      {/* More mi. Apps: every other app in the family (mi-brand's family table) */}
      <section id="more-apps" className="max-w-6xl mx-auto px-6 pb-24">
        <h2 className="text-3xl sm:text-4xl font-extrabold tracking-tighter mb-8 text-center">More mi. Apps</h2>
        <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4 max-w-5xl mx-auto">
          {MORE_APPS.map((a) => (
            <a key={a.name} href={a.site} className="flex items-center gap-4 p-5 rounded-3xl bg-surface-container hover:bg-surface-container-high transition-colors">
              {/* an app whose site isn't up yet has no icon there: its initial instead */}
              <span className="relative w-14 h-14 rounded-2xl shrink-0 bg-[#0D0D0F] text-white flex items-center justify-center font-black text-xl overflow-hidden">
                {a.name.replace("mi. ", "").charAt(0)}
                <img src={a.icon} alt={`${a.name} icon`} className="absolute inset-0 w-full h-full" onError={(e) => { e.currentTarget.style.display = "none"; }} />
              </span>
              <span className="min-w-0">
                <span className="block font-extrabold text-lg">{a.name}</span>
                <span className="block text-sm text-on-surface-variant">{a.line}</span>
              </span>
              <ChevronRight size={20} className="ml-auto shrink-0 text-on-surface-variant" />
            </a>
          ))}
        </div>
      </section>

      {/* Footer */}
      <Footer />
    </main>
  );
}

/** Every other mi. app (the family table in the mi-brand skill), released or not, each linking to its own site. */
const MORE_APPS = [
  { name: "mi. Browser", line: "A simple, private browser built around one Pill", slug: "browser" },
  { name: "mi. Notes", line: "Notes in folders on one calm page", slug: "notes" },
  { name: "mi. Budget", line: "Your purchases, budgets and subscriptions, private on your phone", slug: "budget" },
  { name: "mi. Edits", line: "A simple, private video and audio editor", slug: "edits" },
  { name: "mi. Sports", line: "Live scores for the teams, players and leagues you follow", slug: "sports" },
].map((a) => ({ ...a, site: `https://mi-app-hub.github.io/mi-${a.slug}/`, icon: `https://mi-app-hub.github.io/mi-${a.slug}/icon.png` }));

/** Everything a place's forecast holds, each with its own page in the app. */
function Inside() {
  const details = ["Feels Like", "Wind & Gusts", "Humidity & Dew Point", "UV Index", "Rain & Snow", "Pressure Trend", "Visibility", "Sunrise & Sunset", "Moon Phase", "Air Quality", "Pollen", "Severe Alerts", "Radar"];
  return (
    <section className="max-w-6xl mx-auto px-6">
      <motion.div
        initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.6 }}
        className="rounded-[2rem] sm:rounded-[3rem] bg-surface-container p-8 sm:p-14 grid lg:grid-cols-2 gap-10 items-center"
      >
        <div className="space-y-6 text-center lg:text-left">
          <span className="inline-flex items-center gap-2 px-4 py-1.5 rounded-full text-[10px] sm:text-xs font-bold tracking-[0.2em] uppercase bg-tertiary-container text-on-tertiary-container">
            <Radar size={14} /> Inside
          </span>
          <h3 className="text-3xl sm:text-4xl lg:text-5xl font-extrabold tracking-tighter leading-tight">Every number has a page.</h3>
          <p className="text-base sm:text-xl text-on-surface-variant leading-relaxed font-medium">
            Tap any of them for a chart of what&apos;s coming and plain words on what it means: when UV calls for sunscreen, what a dew point feels like, why falling pressure matters.
          </p>
        </div>
        <div className="flex flex-wrap gap-3 justify-center lg:justify-start">
          {details.map((name) => (
            <span key={name} className="inline-flex items-center gap-2 pl-3 pr-4 py-2.5 rounded-full bg-surface-container-highest text-on-surface font-bold text-sm sm:text-base">
              <Check size={16} className="text-primary" /> {name}
            </span>
          ))}
        </div>
      </motion.div>
    </section>
  );
}

function FeatureBrief({ icon, title, desc }: { icon: React.ReactNode, title: string, desc: string }) {
  return (
    <div className="space-y-3">
      <div className="bg-primary-container text-on-primary-container w-12 h-12 flex items-center justify-center rounded-full mb-4">
        {icon}
      </div>
      <h4 className="font-bold text-lg tracking-tight">{title}</h4>
      <p className="text-on-surface-variant leading-relaxed font-medium">{desc}</p>
    </div>
  );
}

function FeatureDetail({ image, tag, tagColor, title, description, bullets, imageSide, glowColor }: any) {
  const content = (
    <motion.div 
      initial={{ opacity: 0, x: imageSide === 'right' ? -30 : 30 }}
      whileInView={{ opacity: 1, x: 0 }}
      viewport={{ once: true }}
      transition={{ duration: 0.8 }}
      className="flex-1 space-y-8 text-center lg:text-left"
    >
      <div className="space-y-4">
        <span className={`inline-block px-4 py-1.5 rounded-full text-[10px] sm:text-xs font-bold tracking-[0.2em] uppercase border ${tagColor}`}>
          {tag}
        </span>
        <h3 className="text-3xl sm:text-4xl lg:text-5xl font-extrabold tracking-tighter leading-tight">{title}</h3>
        <p className="text-base sm:text-xl text-on-surface-variant leading-relaxed font-medium">
          {description}
        </p>
      </div>
      <ul className="space-y-4 inline-block lg:block text-left">
        {bullets.map((b: string) => (
          <li key={b} className="flex items-center gap-3 font-bold text-on-surface text-sm sm:text-base">
            <div className={`w-2 h-2 rounded-full shrink-0 ${
              glowColor === 'blue' ? 'bg-primary' : 
              glowColor === 'purple' ? 'bg-tertiary' : 
              glowColor === 'pink' ? 'bg-tertiary' : 'bg-secondary'
            }`} />
            {b}
          </li>
        ))}
      </ul>
    </motion.div>
  );

  const imgBlock = (
    <div className="flex-1 flex justify-center mt-8 lg:mt-0">
      <DeviceMockup src={image} color={glowColor} />
    </div>
  );

  return (
    <section className="max-w-6xl mx-auto px-6">
      <div className={`flex flex-col ${imageSide === 'right' ? 'lg:flex-row' : 'lg:flex-row-reverse'} items-center gap-12 lg:gap-20`}>
        {content}
        {imgBlock}
      </div>
    </section>
  );
}
