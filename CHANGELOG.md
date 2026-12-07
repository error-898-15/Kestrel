# Changelog

All notable changes to **Kestrel** are listed here. Newest version on top.

## [0.6.0] - 2026-12-07

- Added Music: a new Music tab for phone and Android TV with search, a full player (queue, shuffle, repeat, sleep timer, lyrics) and a mini player sheet.
- Added offline music: download songs and play them from the Library tab.
- Improved video decoding on devices with weak decoders: the player now retries automatically with a software HEVC fallback and relaxed decoder capabilities.
- Fixed opening CloudStream provider settings while the screen is resuming, and added a text fallback when the web configurator (WebView) is unavailable.
- Improved Android TV: the high refresh rate is re-applied whenever the window regains focus, and Music has its own entry in the TV menu.

## [0.5.0] - 2026-12-06

- Added App UI Editor Studio (Settings → Appearance & Layout): live-edit the Home header, poster cards, top bar and dock with ready-made presets.
- Added a 200% volume booster, "Subtitles on by default", and default Quality / Audio / fallback-language pickers that auto-pick the best matching stream.
- Updated Home and the Glass Dock to follow your Studio layout live (dock height, corner radius, compact mode, custom header).
- Added Studio entries to Settings search and removed the duplicate top bar when the custom Studio header is on.

## [0.4.0] - 2026-12-06

- Added Player UI customization with an on-device Icon Creator Studio: restyle or draw your own icon for every player button.
- Added real-time Watch Party (room code, synced playback, chat, optional self-hosted relay) with a live side panel in the player.
- Redesigned Library, Settings and the dock with the new Liquid Crystal Glass look that follows your active theme.
- Added Watch Party settings page and new player widgets: custom progress bar, brightness/volume sliders, content advisory overlay.

## [Unreleased]

### Added — Liquid-glass dock, poster motion, silkier scrolling
- **New  glass dock** (Home, Manga, Novels, Settings, Library ). Wider pill; a glass lens slides between the icons and stretches like liquid while it moves (spring based, so it runs at the display's native 90/120/144/160 Hz).
- **Poster scroll animation:** posters spring in (fade + scale + rise, tiny stagger) as they scroll into view, and posters sliding under the left/right edge of a row softly shrink and fade. Applied to Home, Manga, Novels, Search and the other poster grids.
- **Silkier scrolling:** longer, smoother fling on Home, Manga, Novels, Library, Search and the "Show all" grid, and the top refresh rate is requested again every time the app returns to the foreground.

## [0.2.1] - 2026-12-02

### Improved — Smooth scrolling while a provider is loading (lag fix 2)
- **No more freezing while browsing titles with a provider active:** all provider / plugin background threads (Dispatchers.IO / Default workers, Rx, plain thread pools, QuickJS scrapers, provider HTTP calls) now run at a lower CPU priority than the UI thread, so scrolling always wins.
- **New rows no longer interrupt scrolling:** catalog rows and feed pages that arrive from providers are held back while you swipe the page or a poster row, and appear the moment the scrolling stops.
- **One shared shimmer animation** for every poster placeholder (it only runs while a placeholder is on screen) instead of one animation per loading poster, and the shimmer no longer allocates a new gradient every frame.
- **Hero trailer pauses when scrolled away:** the trailer player is torn down once the hero banner scrolls off the top.
- **Doubled provider throughput without hurting the UI:** providers loading at once 4 → 8, CloudStream sections per provider 4 → 8, QuickJS scraper VMs 3 → 6, provider HTTP limit 64 → 128 calls (5 → 12 per host) on a separate low-priority pool. Posters keep their own normal-priority downloader.

## [0.2.0] - 2026-12-02

- Added New Dynamic Header for TV Home (Play/Add/Info, pagination dots, 7s auto-trailer); switch via Settings → Customize → TV Home Header Style, with Existing Header kept.
- Improved trailer loading with multi-candidate fallback (12s budget) and fixed trailers/seasons getting dropped during hero enrichment.
- 
### Added — TV Settings & customization
- Big new **TV Settings** area (D-pad friendly): Home Layout, Home Content, Detail Page, Streams, Continue Watching, Poster Card Style, and Player sections.
- **Home layouts** for TV: Modern View (sidebar), Classic View (top bar) and Grid View, plus Auto / Phone / TV device mode.
- **Poster card style**: width presets, corner radius, card depth effect, landscape posters, expand-focused-poster-to-backdrop, autoplay trailer on focus.
- **Detail page options**: episode click behavior, blur unwatched episodes (spoiler shield), episode ratings, auto-play trailers with delay, trailer button, full release date, vertical episode list.
- **Stream result options**: quality & format badges, badge position, provider/addon badge.
- **Continue Watching options**: show/hide, episode thumbnails, blur unwatched, sort order, style.
- **Player upgrades**: new TV player HUD and Cinema HUD, loading overlay, pause overlay, OSD clock, decoder priority, auto frame-rate, Dolby Vision mode.
- **Appearance**: theme presets, app font, app language, TV search style, TV settings style.
- **Tools**: built-in TV network speed test, and a "Clear image cache" action.
- **RGB565 image decoding** option (uses about half the RAM for posters on weak TVs).

### Improved — Performance (lag fix)
- **Browse lag fix (phone Home):** posters now load through their own network dispatcher (they no longer queue behind provider / catalog requests), provider scraping runs at a lower thread priority than the UI, rows are separate skipping composables, and the next posters of each row are pre-loaded just before they scroll into view.
- **Poster load animation:** shimmer placeholder while a poster loads, smooth fade-in with a small settle zoom when it arrives (already-cached posters appear instantly), and shimmering skeleton rows instead of a spinner while the first rows load.
- Release build now uses **R8 + resource shrinking + a baseline profile**, so the app feels much smoother than the old debug-like build.
- Home screen: catalog rows load in small batches, stable list keys, no per-card animation overhead, smoother hero parallax.
- Plugin/extension lists are throttled and decoded off the main thread (no more freezes while installing plugins).
- Settings screen: stable plugin keys and fewer recompositions.
- Image cache increased to **250 MB** and Coil can reuse already cached bitmaps.

### Changed — Builds & updates
- Updates now install **over the old app** (no uninstall needed). A private signing key is read from GitHub Secrets, and the version number goes up automatically on every GitHub build.
- Repository layout: all modules (`core`, `domain`, `data`, `plugin-host`, `feature-*`) now live inside the `app/` folder. Gradle files stay in the repo root.
- CI now builds both **Release** (recommended) and Debug APKs for 32-bit (armeabi-v7a) and 64-bit (arm64-v8a).

> **Note for users:** if your current install was signed with the old key, uninstall once, install this version, and every later update will install normally over it.

## [0.1.0] - Initial version
- First Kestrel release (phone + TV, Manga, plugins, providers).
