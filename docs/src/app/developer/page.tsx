"use client";

import { motion } from "framer-motion";
import { Navbar } from "@/components/navbar";
import { Footer } from "@/components/footer";
import { Terminal, Cpu, Layout, FolderTree, Info } from "lucide-react";
import { useHighlight } from "@/hooks/useHighlight";
import { getAssetPath } from "@/lib/asset";


const PROJECT_STRUCTURE = `
/
├── app/
│   └── src/main/
│       ├── java/com/jlees/miweather/
│       │   ├── MainActivity.kt        # Edge-to-edge host; opens places and alerts from notifications and the widget
│       │   ├── WeatherViewModel.kt    # UI state (the place showing, sheets, pages, search), refresh, places
│       │   ├── weather/               # Models, sources and their parsers (pure), rules (pure), times, stores
│       │   ├── home/                  # Today: the pager of places, the hero, hours, days, tiles; the main bar
│       │   ├── pages/                 # Places, adding one, hour by hour, a day, each metric, air, alerts
│       │   ├── radar/                 # The radar: its own offline map (Natural Earth), NOAA or RainViewer
│       │   │   └── smooth/            # Smooth, the overlay's engine: fields, motion, the morph (chip and processor)
│       │   ├── location/              # My Location: one coarse fix, rounded; the permission ask
│       │   ├── live/                  # Notifications, the background check, the morning alarm
│       │   ├── widgets/               # The Today widget
│       │   ├── onboarding/            # The gesture walkthrough
│       │   ├── update/                # GitHub release checks and installs, What's New
│       │   ├── data/ logic/           # Settings, JSON storage, backups, language packs; accent colours, feedback links
│       │   └── ui/                    # App shell, theme, sheets, dialogs; settings/ (one file per section); common/Words.kt (every shown word)
│       └── res/                       # Strings (English), Google Sans Flex, Material Symbols, launcher icon, widget layout
├── translations/              # Language packs (<lang>.json), checked by scripts/build_language_packs.py
├── docs/                      # This website (Next.js; colours from scripts/theme.mjs)
└── PRIVACY.md                 # The privacy policy, kept true by the code
`.trim();

export default function DeveloperDocs() {
  useHighlight();
  const fadeInUp = {
    initial: { opacity: 0, y: 20 },
    whileInView: { opacity: 1, y: 0 },
    viewport: { once: true },
    transition: { duration: 0.6 }
  };

  return (
    <main className="min-h-screen bg-surface-container-low text-on-surface transition-colors duration-300 overflow-x-hidden">
      <Navbar />

      <div className="pt-24 sm:pt-32 pb-20 px-6">
        <div className="max-w-4xl mx-auto">
          <motion.div {...fadeInUp} className="mb-16 text-center sm:text-left">
            <h1 className="text-4xl sm:text-6xl font-extrabold tracking-tighter mb-6">
              Developer <span className="text-primary italic">Guide</span>
            </h1>
            <p className="text-lg sm:text-xl text-on-surface-variant leading-relaxed font-medium">
              Technical architecture and development setup for the mi. Weather open-source project.
            </p>
          </motion.div>

                    <section className="space-y-20">
                      {/* UI Reference */}
                      <motion.div id="ui-reference" {...fadeInUp} className="space-y-8">
                        <div className="flex items-center justify-center sm:justify-start gap-3 mb-6">
                          <div className="p-2 rounded-xl bg-primary-container text-on-primary-container">
                            <Layout size={24} />
                          </div>
                          <h2 className="text-2xl sm:text-3xl font-bold tracking-tight">UI Reference</h2>
                        </div>
                        <div className="grid grid-cols-2 sm:grid-cols-4 gap-4">
                          {[
                            { name: "Today", src: "/images/home.jpg" },
                            { name: "Hour by Hour", src: "/images/hourly.jpg" },
                            { name: "Radar", src: "/images/radar.jpg" },
                            { name: "Air Quality", src: "/images/air.jpg" },
                            { name: "An Alert", src: "/images/alerts.jpg" },
                          ].map((img) => (
                            <div key={img.name} className="space-y-2 group">
                              <div className="bg-black rounded-2xl overflow-hidden border border-outline-variant shadow-lg group-hover:scale-[1.02] transition-transform">
                                <img src={getAssetPath(img.src)} alt={img.name} className="w-full h-auto block" />
                              </div>
                              <p className="text-center text-[10px] font-bold text-on-surface-variant/80 uppercase tracking-widest">{img.name}</p>
                            </div>
                          ))}
                        </div>
                      </motion.div>
          
                      {/* Tech Stack */}
                      <motion.div id="tech-stack" {...fadeInUp} className="space-y-8">
                        <div className="flex items-center gap-3 mb-6">
                          <div className="p-2 rounded-xl bg-tertiary-container text-on-tertiary-container">
                            <Cpu size={24} />
                          </div>
                          <h2 className="text-3xl font-bold tracking-tight">Tech Stack</h2>
                        </div>
                        <div className="grid sm:grid-cols-2 gap-6">
                          <TechCard 
                            title="Core Framework" 
                            items={["Kotlin", "Jetpack Compose", "Single Activity + ViewModel"]} 
                            color="blue"
                          />
                          <TechCard 
                            title="Design" 
                            items={["Material 3 Expressive", "MaterialKolor (seed color schemes)", "Google Sans Flex", "Material Symbols Rounded"]} 
                            color="purple"
                          />
                          <TechCard 
                            title="Data & Storage" 
                            items={["Open-Meteo (forecast, air, geocoding; keyless)", "MET Norway and NWS forecasts (blended in), NWS alerts", "NOAA radar via the Iowa Environmental Mesonet, or RainViewer; Natural Earth map (on the phone)", "kotlinx.serialization (JSON, everything stored metric)", "One-file backups (.miweatherdata)"]} 
                            color="pink"
                          />
                          <TechCard 
                            title="System Integration" 
                            items={["JobScheduler (background check)", "An alarm for the morning forecast", "App widget (RemoteViews)", "Package installer (self-updates)"]} 
                            color="cyan"
                          />
                        </div>
                      </motion.div>
          
                      {/* Project Structure */}
                      <motion.div id="project-structure" {...fadeInUp} className="space-y-8">
                        <div className="flex items-center gap-3 mb-6">
                          <div className="p-2 rounded-xl bg-secondary-container text-on-secondary-container">
                            <FolderTree size={24} />
                          </div>
                          <h2 className="text-3xl font-bold tracking-tight">Project Structure</h2>
                        </div>
                        <div className="bg-surface-container-high rounded-3xl p-8 border border-outline-variant font-mono text-sm leading-relaxed overflow-x-auto">
                          <pre>{PROJECT_STRUCTURE}</pre>
                        </div>
                      </motion.div>
          
                      {/* Development Setup */}
                      <motion.div id="setup" {...fadeInUp} className="space-y-8">              <div className="flex items-center gap-3 mb-6">
                <div className="p-2 rounded-xl bg-secondary-container text-on-secondary-container">
                  <Terminal size={24} />
                </div>
                <h2 className="text-3xl font-bold tracking-tight">Development Setup</h2>
              </div>
              
              <div className="space-y-12">
                <div className="space-y-4">
                  <h3 className="text-xl font-bold">Prerequisites</h3>
                  <ul className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    {["Android Studio (latest stable)", "JDK 21", "Android SDK 37", "A device or emulator (Android 8.0+)"].map(item => (
                      <li key={item} className="flex items-center gap-3 text-on-surface-variant font-medium">
                        <div className="w-1.5 h-1.5 rounded-full bg-secondary" />
                        {item}
                      </li>
                    ))}
                  </ul>
                </div>

                <div className="space-y-6">
                  <h3 className="text-xl font-bold">Installation</h3>
                  <CodeBlock 
                    command={`git clone https://github.com/mi-app-hub/mi-weather.git\ncd mi-weather`}
                  />
                </div>

                <div className="space-y-6">
                  <h3 className="text-xl font-bold text-on-surface">Running the App</h3>
                  <CodeBlock 
                    command={`./gradlew installDebug        # build + install on the connected device\n./gradlew testDebugUnitTest    # run the logic tests`}
                  />
                  <div className="flex gap-4 text-sm font-medium text-on-surface-variant bg-surface-container-high p-4 rounded-2xl border border-outline-variant">
                    <Info size={18} className="shrink-0" />
                    <p>Or open the project folder in Android Studio and press Run. The app is a single Gradle module; the parsers are tested against real, saved answers from each source, so the tests need no device or network.</p>
                  </div>
                </div>

                <div className="space-y-6">
                  <h3 className="text-xl font-bold text-on-surface">Core Concepts</h3>
                  <div className="grid sm:grid-cols-2 gap-4">
                    <div className="p-6 rounded-2xl bg-surface-container-high border border-outline-variant">
                      <h4 className="font-bold text-sm mb-2">State Management</h4>
                      <p className="text-xs text-on-surface-variant leading-relaxed">PlaceStore owns your places; ForecastStore what was last fetched for each (forecast, air quality, alerts), shown at once at launch and then refreshed. WeatherViewModel holds the UI state and keeps the place on screen fresh, backing off when a source fails. Decisions (what a weather code means, units, the outlook line, what&apos;s due to fetch) are pure, unit-tested functions.</p>
                    </div>
                    <div className="p-6 rounded-2xl bg-surface-container-high border border-outline-variant sm:col-span-2">
                      <h4 className="font-bold text-sm mb-2">Everything Inside the App</h4>
                      <p className="text-xs text-on-surface-variant leading-relaxed">Every number on screen opens a page that explains it, so nothing needs a website. Everything is stored metric, as the sources send it, and converted only when shown, so a change of units never refetches. Each source&apos;s answers are read leniently (a missing value is dropped, never shown as 0°), and the parsers are tested against real, saved answers.</p>
                    </div>
                    <div className="p-6 rounded-2xl bg-surface-container-high border border-outline-variant">
                      <h4 className="font-bold text-sm mb-2">Gesture Logic</h4>
                      <p className="text-xs text-on-surface-variant leading-relaxed">The Pill and the sheets share one pan detector that tracks the finger in screen coordinates and always settles on release, animated with Material 3 Expressive springs.</p>
                    </div>
                  </div>
                </div>

                <div className="space-y-6">
                  <h3 className="text-xl font-bold text-on-surface">Building</h3>
                  <p className="text-sm text-on-surface-variant">Build a minified release APK with Gradle:</p>
                  <CodeBlock 
                    command={`./gradlew assembleRelease\n# → app/build/outputs/apk/release/mi-weather-<version>-release.apk`}
                  />
                  <div className="p-4 rounded-xl border border-primary/20 bg-primary/5 text-xs text-primary/80">
                    <p><strong>Signing:</strong> create a <code className="bg-surface-container-highest px-1 rounded">keystore.properties</code> file in the project root (it is git-ignored) with <code className="bg-surface-container-highest px-1 rounded">storeFile</code>, <code className="bg-surface-container-highest px-1 rounded">storePassword</code>, <code className="bg-surface-container-highest px-1 rounded">keyAlias</code> and <code className="bg-surface-container-highest px-1 rounded">keyPassword</code>. Without it, the release APK is built unsigned.</p>
                  </div>
                  <p className="text-sm text-on-surface-variant"><strong>Versioning:</strong> MAJOR.MINOR.PATCH: major for massive changes, minor for significant new features, patch for fixes and smaller improvements.</p>
                </div>
              </div>
            </motion.div>
          </section>
        </div>
      </div>

      <Footer />
    </main>
  );
}

function TechCard({ title, items, color }: { title: string, items: string[], color: string }) {
  const colors: any = {
    blue: "bg-primary",
    purple: "bg-tertiary",
    pink: "bg-tertiary",
    cyan: "bg-secondary",
  };

  return (
    <div className="p-8 rounded-[2rem] bg-surface-container-high border border-outline-variant shadow-sm">
      <h4 className="font-bold text-lg mb-4">{title}</h4>
      <ul className="space-y-2">
        {items.map(item => (
          <li key={item} className="flex items-center gap-2 text-on-surface-variant font-medium">
            <div className={`w-1.5 h-1.5 rounded-full ${colors[color]}`} />
            {item}
          </li>
        ))}
      </ul>
    </div>
  );
}

function CodeBlock({ command }: { command: string }) {
  return (
    <div className="relative group">
      <div className="absolute -inset-0.5 bg-gradient-to-r from-primary to-tertiary rounded-2xl blur opacity-20 group-hover:opacity-40 transition duration-1000"></div>
      <div className="relative bg-inverse-surface rounded-2xl p-6 font-mono text-sm text-inverse-on-surface overflow-x-auto border border-outline-variant">
        <pre>{command}</pre>
      </div>
    </div>
  );
}
