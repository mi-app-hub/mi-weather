"use client";

import { Code2, FileText, Search as SearchIcon, Settings2, Shield, User, X } from "lucide-react";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { highlight } from "@/hooks/useHighlight";
import { getAssetPath } from "@/lib/asset";

interface SearchResult {
  title: string;
  type: "User Guide" | "Dev Guide" | "Settings" | "Architecture";
  href: string;
  excerpt: string;
}

const MOCK_DATA: SearchResult[] = [
  // User Guide
  { title: "The Pill", type: "User Guide", href: "/user#the-pill", excerpt: "Add a place, the radar, your places, Settings, search and the ⋮ menu." },
  { title: "Today", type: "User Guide", href: "/user#today", excerpt: "The temperature, what it feels like, and a line about what's coming." },
  { title: "Next 24 Hours", type: "User Guide", href: "/user#today", excerpt: "Each hour's sky, temperature and chance of rain." },
  { title: "16-Day Forecast", type: "User Guide", href: "/user#today", excerpt: "Each day's sky, chance of rain, and its low to high." },
  { title: "Every Number Explained", type: "User Guide", href: "/user#details", excerpt: "Wind, humidity, UV, pressure, the moon: each with a chart and what it means." },
  { title: "Hour by Hour", type: "User Guide", href: "/user#details", excerpt: "Temperature, rain, wind and UV charts for 48 hours." },
  { title: "Rain Arrival", type: "User Guide", href: "/user#today", excerpt: "The radar's own timing: Rain in about 25 minutes." },
  { title: "Best Time", type: "User Guide", href: "/user#today", excerpt: "When in the next day is best for a walk, a run or a ride." },
  { title: "Living Sky", type: "User Guide", href: "/user#today", excerpt: "Clouds, rain, snow, fog, stars and the sun behind the home page." },
  { title: "Radar", type: "User Guide", href: "/user#radar", excerpt: "The last two hours of rain and snow and the hour ahead, scrubbed along the Pill." },
  { title: "Air Quality & Pollen", type: "User Guide", href: "/user#air", excerpt: "The index, every pollutant explained, and pollen in Europe." },
  { title: "Alerts", type: "User Guide", href: "/user#alerts", excerpt: "US warnings and watches, read in full in the app." },
  { title: "Places", type: "User Guide", href: "/user#places", excerpt: "Add, remove, drag into any order; My Location." },
  { title: "Play with the Temperature", type: "User Guide", href: "/user#today", excerpt: "Pull the big temperature and it stretches; let go and it throws off the rain." },
  { title: "Languages", type: "User Guide", href: "/user#setting-language", excerpt: "Spanish, French, German, Italian, Portuguese, Japanese, Chinese and Korean, downloaded when chosen." },
  { title: "Widgets", type: "User Guide", href: "/user#widget", excerpt: "Today, Now and Next Hours for your top place, on your home screen." },
  { title: "Notifications", type: "User Guide", href: "/user#notifications", excerpt: "Current conditions, severe weather, rain soon, the daily forecast, and air quality, UV and pollen notices." },
  { title: "Privacy Policy", type: "User Guide", href: "/privacy", excerpt: "mi. Weather collects no personal data: what stays on your device and every connection it makes." },
  // Settings
  { title: "Temperature", type: "Settings", href: "/user#setting-temperature", excerpt: "°C or °F; Auto uses your region's." },
  { title: "Wind", type: "Settings", href: "/user#setting-wind", excerpt: "km/h, mph, m/s or knots." },
  { title: "Severe Weather", type: "Settings", href: "/user#setting-severe-weather", excerpt: "Warnings and watches for your US places." },
  { title: "Daily Forecast", type: "Settings", href: "/user#setting-daily-forecast", excerpt: "The day ahead for your top place, each morning." },
  { title: "Background Updates", type: "Settings", href: "/user#setting-background-updates", excerpt: "Keep widgets up to date while closed." },
  { title: "Theme", type: "Settings", href: "/user#setting-theme", excerpt: "Light, Dark or System." },
  { title: "Accent Color", type: "Settings", href: "/user#setting-accent-color", excerpt: "Your wallpaper's colours, or one of mi.'s." },
  { title: "Color Style", type: "Settings", href: "/user#setting-color-style", excerpt: "The sky's colors on the home page, or mi.'s own." },
  { title: "Current Temperature", type: "Settings", href: "/user#setting-current-temperature", excerpt: "Small and left, or large and centered." },
  { title: "Summary", type: "Settings", href: "/user#setting-summary", excerpt: "The day in two sentences, by Gemini Nano on your phone." },
  { title: "Forecast Model", type: "Settings", href: "/user#setting-model", excerpt: "A blend of four weather models, or best match." },
  { title: "Update My Location", type: "Settings", href: "/user#setting-update-my-location", excerpt: "My Location follows you while the app is closed." },
  { title: "Next 24 Hours", type: "Settings", href: "/user#setting-next-24-hours", excerpt: "Cards, or a graph with rain bars." },
  { title: "Rain Arrival", type: "Settings", href: "/user#setting-rain-arrival", excerpt: "When rain or snow the radar sees will start or stop." },
  { title: "Panels", type: "Settings", href: "/user#setting-panels", excerpt: "Each card under the forecast on or off." },
  { title: "Living Sky", type: "Settings", href: "/user#setting-living-sky", excerpt: "The weather moving behind the home page." },
  { title: "Temperature Effects", type: "Settings", href: "/user#setting-temperature-effects", excerpt: "Rain, snow, ice and mist on the big temperature." },
  { title: "Playful Temperature", type: "Settings", href: "/user#setting-playful-temperature", excerpt: "Pull the temperature about and flick off what's on it." },
  { title: "Language", type: "Settings", href: "/user#setting-language", excerpt: "Which language mi. Weather uses, and Request a Language." },
  { title: "Scroll Long Text", type: "Settings", href: "/user#setting-scroll-long-text", excerpt: "Text that doesn't fit slides to show the rest." },
  { title: "Radar layers", type: "User Guide", href: "/user#radar", excerpt: "Precipitation (or rain and snow) and wind." },
  { title: "Radar Source", type: "Settings", href: "/user#setting-radar-source", excerpt: "NOAA (the lower 48) or RainViewer (worldwide)." },
  { title: "Radar Colors", type: "Settings", href: "/user#setting-radar-colors", excerpt: "Classic, Theme, Ocean, Sunset or Colorblind Safe." },
  { title: "Radar Style", type: "Settings", href: "/user#setting-radar-style", excerpt: "Smooth or Original rain and snow." },
  { title: "GPU Acceleration", type: "Settings", href: "/user#setting-radar-gpu", excerpt: "Smooth radar drawn by the graphics chip (Android 13 and up)." },
  { title: "Where (Radar Warnings)", type: "Settings", href: "/user#setting-warnings-where", excerpt: "Radar warnings across the US, or only near you." },
  { title: "Warning Types", type: "Settings", href: "/user#setting-warning-types", excerpt: "Which kinds of warning the radar outlines." },
  { title: "Rain Block", type: "User Guide", href: "/user#today", excerpt: "When the rain starts or stops, how hard and how much." },
  { title: "Radar Map", type: "Settings", href: "/user#setting-radar-map", excerpt: "The radar's map, on your phone; a detailed one to download." },
  { title: "Radar Storage", type: "Settings", href: "/user#setting-radar-storage", excerpt: "How much the radar keeps, and clearing it." },
  { title: "App Icon", type: "Settings", href: "/user#setting-app-icon", excerpt: "The home screen icon, Dark or Light." },
  { title: "Report a Bug", type: "Settings", href: "/user#setting-report-a-bug", excerpt: "Tell us what isn't working, on GitHub." },
  { title: "Back Up", type: "Settings", href: "/user#setting-back-up", excerpt: "Your places and settings, in one file." },
  { title: "Data Sources", type: "Settings", href: "/user#setting-data-sources", excerpt: "Open-Meteo, MET Norway, NWS, Copernicus, NOAA via the Iowa Environmental Mesonet, RainViewer and Natural Earth." },
  // Dev Guide
  { title: "UI Reference", type: "Dev Guide", href: "/developer#ui-reference", excerpt: "Screenshots of the app's core screens." },
  { title: "Tech Stack", type: "Architecture", href: "/developer#tech-stack", excerpt: "Kotlin, Jetpack Compose, Material 3 Expressive, keyless weather data." },
  { title: "Project Structure", type: "Architecture", href: "/developer#project-structure", excerpt: "One package per feature: weather, home, pages, radar, location, live, widgets." },
  { title: "Development Setup", type: "Dev Guide", href: "/developer#setup", excerpt: "Clone, build and run the project." },
];

export function Search() {
  const [isOpen, setIsOpen] = useState(false);
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<SearchResult[]>([]);
  const [mounted, setMounted] = useState(false);
  const searchRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setMounted(true);
  }, []);

  useEffect(() => {
    if (query.trim() === "") {
      setResults([]);
      return;
    }
    const filtered = MOCK_DATA.filter(item =>
      item.title.toLowerCase().includes(query.toLowerCase()) ||
      item.excerpt.toLowerCase().includes(query.toLowerCase())
    );
    setResults(filtered);
  }, [query]);

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "k" && (e.metaKey || e.ctrlKey)) {
        e.preventDefault();
        setIsOpen(true);
      }
      if (e.key === "Escape") setIsOpen(false);
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, []);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (searchRef.current && !searchRef.current.contains(e.target as Node)) {
        setIsOpen(false);
      }
    };
    if (isOpen) {
      document.addEventListener("mousedown", handleClickOutside);
      document.body.style.overflow = 'hidden';
    } else {
      document.body.style.overflow = '';
    }
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
      document.body.style.overflow = '';
    };
  }, [isOpen]);

  const handleResultClick = (e: React.MouseEvent, href: string) => {
    setIsOpen(false);

    // Check if we're navigating to an anchor on the current page
    const [path, hash] = href.split('#');
    const currentPath = window.location.pathname.replace(getAssetPath(""), ""); // without the site's base path (/mi-weather)
    const normalizedPath = currentPath.endsWith('/') ? currentPath.slice(0, -1) : currentPath;
    const targetPath = path.endsWith('/') ? path.slice(0, -1) : path;

    if (hash && (normalizedPath === targetPath || targetPath === "")) {
      e.preventDefault();
      const element = document.getElementById(hash);
      if (element) {
        highlight(element);
        window.history.pushState(null, '', getAssetPath(href)); // the address, without a jump
      }
    }
  };

  const ModalContent = (
    <div className="fixed inset-0 z-[9999] bg-inverse-surface/40 backdrop-blur-md p-4 sm:p-4 flex items-start justify-center overflow-hidden">
      <div
        ref={searchRef}
        className="w-full max-w-2xl bg-surface-container-high rounded-4xl shadow-2xl border border-outline-variant overflow-hidden mt-12 sm:mt-20 flex flex-col max-h-[70vh] sm:max-h-[80vh]"
      >
        <div className="flex items-center p-4 sm:p-6 border-b border-outline-variant shrink-0">
          <SearchIcon className="text-on-surface-variant/80 mr-3 sm:mr-4" size={20} />
          <input
            autoFocus
            type="text"
            placeholder="Search..."
            className="flex-1 bg-transparent border-none outline-none text-lg sm:text-xl text-on-surface font-medium placeholder:text-on-surface-variant/60"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
          <button
            onClick={() => setIsOpen(false)}
            className="p-2 hover:bg-surface-container-high rounded-xl transition-colors ml-2"
          >
            <X size={20} className="text-on-surface-variant/80" />
          </button>
        </div>
        <div className="p-2 overflow-y-auto flex-1">
          {results.length > 0 ? (
            <div className="space-y-1">
              {results.map((result, idx) => (
                <Link
                  key={idx}
                  href={result.href}
                  onClick={(e) => handleResultClick(e, result.href)}
                  className="flex items-start gap-4 p-4 rounded-2xl hover:bg-surface-container-high transition-colors group"
                >
                  <div className="mt-1 p-2 rounded-lg bg-primary-container text-on-primary-container group-hover:bg-primary group-hover:text-on-primary transition-colors">
                    {result.type === "Settings" ? <Settings2 size={18} /> :
                      result.type === "Architecture" ? <Code2 size={18} /> :
                        result.title === "Privacy Commitment" ? <Shield size={18} /> :
                          result.type === "User Guide" ? <User size={18} /> : <FileText size={18} />}
                  </div>
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-2 mb-1">
                      <span className="font-bold text-on-surface truncate">{result.title}</span>
                      <span className="shrink-0 text-[9px] font-bold uppercase tracking-widest text-on-surface-variant/70 px-1.5 py-0.5 rounded-md border border-outline-variant">
                        {result.type}
                      </span>
                    </div>
                    <p className="text-xs sm:text-sm text-on-surface-variant line-clamp-2">{result.excerpt}</p>
                  </div>
                </Link>
              ))}
            </div>
          ) : query ? (
            <div className="p-12 text-center text-on-surface-variant/60">
              <p className="text-lg font-medium">No results found for &quot;{query}&quot;</p>
            </div>
          ) : (
            <div className="p-12 text-center text-on-surface-variant/60">
              <p className="text-sm font-medium">Try searching for &quot;Gestures&quot; or &quot;Tech Stack&quot;</p>
            </div>
          )}
        </div>
      </div>
    </div>
  );

  return (
    <>
      <button
        onClick={() => setIsOpen(true)}
        className="flex items-center justify-center gap-1 sm:gap-2 px-2 sm:px-4 py-2 rounded-xl bg-surface-container-high border border-outline-variant text-on-surface-variant/80 hover:bg-surface-container-highest transition-all text-xs sm:text-sm font-semibold w-full sm:max-w-sm"
      >
        <SearchIcon size={14} className="sm:size-4" />
        <span className="text-center">Search</span>
        <kbd className="hidden sm:inline-flex h-5 select-none items-center gap-1 rounded border border-outline-variant bg-surface-container-high px-1.5 font-mono text-[10px] font-bold opacity-100">
          <span className="text-xs">⌘</span>K
        </kbd>
      </button>

      {isOpen && mounted && createPortal(ModalContent, document.body)}
    </>
  );
}