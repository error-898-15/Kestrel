# Changelog

All notable changes to **Kestrel** are listed here. Newest version on top.

## [0.2.0] - 2026-12-01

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


### Changed — Builds & updates
- Updates now install **over the old app** (no uninstall needed). A private signing key is read from GitHub Secrets, and the version number goes up automatically on every GitHub build.
- CI now builds both **Release** (recommended) and Debug APKs for 32-bit (armeabi-v7a) and 64-bit (arm64-v8a).

> **Note for users:** if your current install was signed with the old key, uninstall once, install this version, and every later update will install normally over it.

## [0.1.0] - Initial version
- First Kestrel release (phone + TV, Manga, plugins, providers).
