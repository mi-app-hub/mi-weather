import type { Metadata, Viewport } from "next";
import localFont from "next/font/local";
import "./globals.css";
import theme from "./theme.json";
import { getAssetPath } from "@/lib/asset";

// the app's own typeface (Google Sans Flex, as bundled in the app)
const sans = localFont({ src: "../fonts/google_sans_flex.ttf", display: "swap", variable: "--font-sans" });

export const metadata: Metadata = {
  title: "mi. Weather | Your Sky, in Full",
  description: "The weather where you are: how warm it feels, when the rain starts and what tomorrow brings, with hour-by-hour and 16-day forecasts, radar, air quality and alerts, each explained. No accounts, no ads, no tracking.",
  // the app icon (public/icon.png), under the site's base path on GitHub Pages
  icons: { icon: getAssetPath("/icon.png") },
};

// the browser's bar takes the page's colour, light or dark (surfaceContainerLow, from scripts/theme.mjs)
export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: theme.page.light },
    { media: "(prefers-color-scheme: dark)", color: theme.page.dark },
  ],
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" className={sans.variable}>
      <body className="antialiased font-sans">{children}</body>
    </html>
  );
}
