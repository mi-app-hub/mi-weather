# mi. Weather: a home page you can play with

A plan for making the top of the home page tactile: the temperature and the sky react to touch, the day can be
scrubbed, and (optionally) the weather can be heard. Inspired by the kind of play Not Boring Weather has, built as
mi. Weather's own: its living sky, its dressed temperature, mi.'s springs and haptics. Tilt (the motion sensor) is
left out.

## The play area: a fixed box

The fidget features get one bounded area at the top of the first screen, and they never reach outside it.

- **Top:** the top of the screen (under the status bar, as the hero is now).
- **Bottom:** wherever the **Next 24 Hours** row has to start so that the whole row is **above the Pill** when the
  page opens. The hours never sit behind the Pill on the first screen.
- So the play area is *taller than today's hero* on most phones: the hero grows to fill the space down to that line
  instead of leaving it to whatever comes next.
- Worked out in one layout pass (`HeroHeader`'s `Layout`, which already measures the header):
  - available height = screen height − status bar − Pill space (`SheetPillSpace` 112dp + navigation bar) −
    the Next 24 Hours row's height (heading + cards, or the graph) − anything that sits between them when it's there
    (the alert banner, the summary, the rain block);
  - hero height = **max**(today's natural height, available height); on a short phone (or large text) it's simply
    today's hero, and the hours follow below as now.
- Inside the box the hero's parts keep their places (name and dots at the top, then the temperature and its sky,
  then the condition lines); the extra room goes **around the temperature** (above and below it), which is where the
  play happens.
- The box is also the hit area for play gestures: touches outside it (the hours, the cards) behave exactly as now.
- The header still folds into the slim bar as the page scrolls (`Collapse`); its open height is just taller. Folding
  stops all play.

## Rules for all of it

- **Play, not chrome:** nothing new on screen. It's the hero and sky that already exist, answering a finger.
- **Costs nothing when nobody touches it:** effects run only while touched or settling, then stop. The living sky's
  rules apply: only the place showing, header open, not under a sheet (`LocalHomeCovered`), app in front.
- **Never in the way:** the page still scrolls, the pager still swipes between places, pull to refresh still works, the
  Pill's swipes still work. Play gestures start only where and how they can't be mistaken for those.
- **mi.'s feel:** `Motion` springs (follow 1:1, keep the fling's speed, settle without wobble), haptics only at
  decision points (mi-brand §4), and the more often a thing is used the less it animates.
- **Accessible:** Remove Animations turns the movement off (touches still tick and still do what they mean); nothing
  essential is play-only; TalkBack is unaffected.
- **Switchable:** Settings › Look & Feel › Weather Effects gets a **Play** switch (on by default), beside the existing
  effect switches; **Sound** is its own switch (off by default).
- **Words** for any new label or TalkBack action go in `strings.xml` (the app is set up for languages).

## 1. Squish the temperature

**What:** press or drag the big temperature and it squashes toward the finger and stretches as it's pulled, then
springs back when let go: a tick on a firm press, a soft thud on letting go after a pull. Its dressing reacts:
raindrops running off it shake loose, snow on its tops slides off, icicles wobble, the warm shimmer ripples outward.

**How:**
- `home/HeroEffects.kt` (`HeroTemperature`): a `pointerInput` on the number. One `Animatable<Offset>` for the pull and
  one for the squash, driven 1:1 while held and released with `Motion.spatial()` carrying the fling's velocity. Drawn
  in `graphicsLayer` (scale and translation; no recomposition per frame), squash keeping its area (`sx × sy ≈ 1`),
  capped at about 12%, and the pull limited to the play area.
- The dressing reacts through `TempLook`'s existing drawers: a `poke` (where, how hard, when) handed to the drips, snow
  and icicles, which already run on `rememberSeconds`; the clock also runs while a poke fades on a look that's
  otherwise still.
- Gesture safety: it takes only touches that start on the digits (`DigitShape`); a vertical move before the slop goes
  to the list (scroll, pull to refresh), a horizontal one to the pager.

**Cost:** about half a day, mostly in one file. Nothing saved, nothing fetched.

## 2. Touch the sky

**What:** the sky behind the hero answers the finger, in the weather it's showing:
- **Rain:** taps send splashes; a drag sweeps a clear lane that closes behind it.
- **Snow:** a drag stirs the flakes into swirls that drift back.
- **Clouds:** a drag pushes them aside; they drift back over a few seconds.
- **Storm:** a tap fires the flash (and its thunder with Sound on), at most once every few seconds.
- **Clear night:** a tap makes nearby stars twinkle; a long drag draws a shooting star.
- **Sun:** a drag leans the glint and its rays a little toward the finger.

**How:**
- `home/LivingSky.kt`: a small touch field in the sky's state (the last few touches: where, when, velocity) that the
  existing drawers read: rain and snow offset by a decaying push around each touch, clouds by a spring each, the flash
  through the existing storm path with a cooldown. Plain arrays reused frame to frame (no allocation per frame).
- Touches come from the play area outside the digits (the space the new layout opens up around the temperature), handed
  to the sky (`LocalSkyTouch`). Taps on the rain block and the alert banner, below the box, still open them.
- The clock already runs while something falls; for still skies (clear day, clouds) it runs only while a touch fades.
- Which reactions a sky has is decided from `SkyLook` by one small pure function in `Rules.kt`, with a test.

**Cost:** about a day, the biggest of the three; mostly `LivingSky.kt` and the touch plumbing.

## 3. Scrub the day

**What:** hold the play area, then slide left and right to move through the next 24 hours. The sky, the temperature,
its dressing and the condition line change to that hour as you go: the sun sets, the rain arrives, the number counts
down. A tick at each hour, a stronger one at now. Let go and it springs back to now.

**How:**
- The gesture: **long-press first**, then a horizontal drag, so a plain horizontal swipe still changes place (the
  pager) and a vertical one still scrolls. While scrubbing, the pager is held (`userScrollEnabled = false`).
- State: `HomeScreen` keeps a `scrubHour: Hour?` for the place showing; `HeroHeader` and `LivingSky` read that hour's
  values instead of `current` while it's set (temperature, code, isDay, rain, cloud, visibility), through the existing
  `skyLook` and `tempLook` rules. The number animates between hours.
- The same picking as the detail pages' charts (`pickAlong`, `glided`), so it feels the same: snapping, haptics.
- A small "3 PM" label above the number while scrubbing; TalkBack gets the same as a custom action.
- The Next 24 Hours row below can highlight the hour being scrubbed, tying the two together (it's on screen by
  design now, above the Pill).

**Cost:** about a day; mostly state through the hero and sky, and the gesture arbitration with the pager.

## 4. Sound (optional: its own switch, off by default)

**What:** short, quiet sounds for play only: a soft tap on squishes, rain patter while sweeping the rain, a muffled
thunder with the storm's flash, a crunch in snow. Never for alerts or navigation; silent when the phone is.

**How:**
- `SoundPool` with a handful of short OGG clips (well under 200 KB in all), loaded when Sound is first switched on and
  released when the app goes to the background. `AudioAttributes.USAGE_ASSISTANCE_SONIFICATION`, so the phone's own
  settings and silent mode govern it.
- One kit-style file (`ui/common/Sounds.kt`) other mi. apps could use. It would be the family's first sound, so it's a
  mi-brand decision as much as this app's (§1 "Friendly and physical").
- Clips our own or clearly licensed (CC0), credited in About › Credits.

**Cost:** half a day of code; most of the time goes into choosing sounds that feel right.

## Shared pieces

- Settings: `playfulHome` (default true) and `sounds` (default false), new fields with defaults (saved formats are
  contracts), in Look & Feel › Weather Effects.
- One `PlayState` for the place showing: the active touch, the scrub hour, the cooldowns. Nothing saved.
- The play area's bound computed once per layout and shared (`LocalPlayArea`), so every effect clips and limits to it.
- Battery: profile the home page idle (must match today) and while playing (bounded: 60 fps at most where something
  falls, 30 where it only drifts).

## Order and estimate

1. **The play area** (half a day): the taller hero with Next 24 Hours kept above the Pill. Worth shipping first on its
   own: it changes the first screen's look, so check it on several screen sizes and text sizes.
2. **Squish the temperature** (half a day): quick to feel, and proves the gesture rules inside the box.
3. **Scrub the day** (about a day): the most useful of the play features.
4. **Touch the sky** (about a day): the most visual; builds on the touch plumbing from 2.
5. **Sound** (half a day plus finding sounds): only if wanted, as a family decision.

Each step ships on its own behind the Play switch (step 1 needs no switch), with its rules in `Rules.kt` tested, and an
emulator check on the newest Android and on Android 8 (gestures, and frame rate on a slow phone).

## Risks and open questions

- **Gesture conflicts** are the main risk: the play area is where people also scroll and swipe between places.
  Starting squishes only on the digits and scrubbing only after a long-press keeps them apart; try it on a real phone
  early.
- **The taller hero on very tall phones:** cap the extra height so the temperature doesn't float in a sea of sky
  (for example, at most half again today's height), and let the rest go to the content as now.
- **When the rain block or an alert banner shows,** the box shrinks to keep the hours above the Pill; on a short phone
  it may be no taller than today. That's fine: play works at any size.
- **Too much motion:** play should feel like a reward, not noise; keep reactions short and let them settle quickly.
- **Sound** is new for the family: whether to have it, and which sounds.
- **Not a copy:** take the idea (a weather app you can touch), not Not Boring's look, scenes or sounds.
