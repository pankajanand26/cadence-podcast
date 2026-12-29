# Cadence — Tactile Hardware-Inspired Android Podcast App

Cadence is a minimalist, out-of-the-box native Android podcast instrument built with **Kotlin**, **Jetpack Compose (Material 3)**, **Media3 (ExoPlayer)**, **Room**, **DataStore**, **WorkManager**, **OkHttp**, and **Coil**.

Inspired by Braun SK4 / Teenage Engineering hardware and Swiss print magazines, Cadence replaces cookie-cutter card lists with a **Gallery White & Carbon Dark** aesthetic, **Electric Volt (`#B8F200` / `#C8FF00`)** tactile keys, **Signal Red (`#E63228` / `#FF3B30`)** live tape playheads, and custom **Bauhaus / Vinyl Canvas poster art**.

---

## Pre-Configured Podcast Sources (13 Total)

| Source | Status on First Launch | Capabilities |
| :--- | :--- | :--- |
| **Apple Podcasts** | Active (zero key) | Live iTunes Search API + regional Top Charts (`IN`, `US`, `GB`, `CA`, `AU`, `DE`, `FR`, `JP`, `SG`) + ID→RSS lookup |
| **Curated Catalog** | Active (zero key) | 15 verified live RSS feeds across Tech, News, Business, Design, History, Science, Security & Culture + one-tap Starter Packs |
| **Fyyd Open Directory** | Active (zero key) | Community-curated open search & hot podcasts API (`api.fyyd.de/0.2`) |
| **RSS / Atom & Podcasting 2.0** | Active (zero key) | Direct feed URLs, webpage `<link rel="alternate">` auto-discovery, `<podcast:chapters>`, `<podcast:transcript>`, `<podcast:funding>` |
| **YouTube Channels** | Active (zero key) | Converts channel IDs, playlists, and handles into official Atom RSS feeds (`youtube.com/feeds/videos.xml`) |
| **Private / Auth RSS** | Active | HTTP Basic Auth / token feeds for Patreon, Supercast, Substack, NPR+, and member feeds |
| **Platform Link Resolver** | Active | Android Share (`ACTION_SEND`) and paste resolver for Spotify, Apple Podcasts, Pocket Casts, Overcast, `feed://`, `podcast://`, `pcast://`, `itpc://` |
| **OPML Import / Export** | Active | Migrate subscriptions cleanly via Android Storage Access Framework |
| **Local Audio Files** | Active | Import audiobooks, lectures, and recordings directly from device storage |
| **Podcast Index** | Ready (`KEY`) | Full Podcast Index API v1.0 with SHA-1 HMAC header signing |
| **Listen Notes** | Ready (`KEY`) | Full-text show & episode search via `X-ListenAPI-Key` |
| **Taddy GraphQL** | Ready (`KEY`) | GraphQL podcast discovery & transcripts via `X-USER-ID` / `X-API-KEY` |
| **gPodder / Nextcloud Sync** | Ready (`KEY`) | Cross-device subscription pull/push sync |

---

## Design & UX Architecture

- **Gallery White & Carbon Dark Modes**: Crisp `#FFFFFF` white canvas and `#0A0A0A` matte OLED carbon black with **Electric Volt** active keys and **Signal Red** live/playhead indicators. Zero blue, pink, or purple tint.
- **Floating Pill Dock (`NOW` / `SHELF` / `FIND`)**: Replaces generic full-width bottom bars with a compact floating pill switcher.
- **NOW — Live Tape & Waveform Deck**: Hero carbon deck featuring a spinning vinyl platter, **interactive clickable/draggable 48-bar waveform scrubber**, monospaced timecode, inline hardware toggles (`1.25×`, `TRIM`, `BOOST`, `STUDIO`), and a **numbered editorial timeline (`01`, `02`, `03`…)**.
- **SHELF — Asymmetric Poster Wall**: Featured hero show + crisp 2-column **Canvas-drawn Bauhaus/vinyl poster tiles** (6 geometric compositions across Taxi Yellow, Signal Red, Electric Volt, Kelly Emerald, Warm Chalk, and Carbon), inline `SHOWS` / `OFFLINE` / `SAVED` keys, and a top-right `SOURCES` button.
- **FIND — Radio Band Tuner**: Oversized borderless search field + one-tap genre frequency keys (`TECH`, `NEWS`, `BUSINESS`, `DESIGN`, `HISTORY`, `SCIENCE`, `SECURITY`) searching all active sources simultaneously + `+ RSS / LINK` modal.
- **STUDIO — Full-Screen Vinyl Player**: Rotating vinyl record, 52-bar draggable waveform scrubber, chunky `-15` / Volt Play / `+30` keys, and 4-key strip (**`AUDIO` / `SLEEP` / `MARK` / `INDEX`**).
- **SOURCES — Swiss-Grid Hardware Panel**: All 13 pre-configured sources with `ON` / `KEY` / `OFF` LED indicators, theme switcher (`Auto` / `Light` / `Dark`), playback audio toggles, OPML backup, and local audio import.

---

## Rich Audio Engine (Media3 `MediaSessionService`)

- Background & lock-screen playback with audio focus & headphone disconnect pause
- Pitch-corrected variable speed (`0.5×`–`3.0×`) + per-podcast override
- **Trim Silence** (`ExoPlayer.skipSilenceEnabled`)
- **Voice Boost** (`LoudnessEnhancer` subtle +6.5 dB vocal leveling)
- Sleep timer (`5m`, `15m`, `30m`, `45m`, `60m`, End of Episode)
- Auto-advance continuous **Up Next** queue & automatic position persistence
- **Show Notes**, **Chapters** (Podcasting 2.0 JSON + timestamp extraction), synced **Transcripts** (SRT / WebVTT / JSON), and timestamped **Bookmarks**
- Resumable OkHttp episode downloads & WorkManager periodic background feed refresh

---

## Project Structure

- `app/src/main/java/com/cadence/podcast/data/model/` — Domain models & all 13 `SourceType` definitions
- `app/src/main/java/com/cadence/podcast/data/local/` — Room DB (`CadenceDatabase`, entities, DAOs) & `SettingsDataStore`
- `app/src/main/java/com/cadence/podcast/data/parser/` — `RssFeedParser` (RSS 2.0, Atom, YouTube, P2.0), `ChapterAndTranscriptParser`, `OpmlProcessor`, `TimeUtils`
- `app/src/main/java/com/cadence/podcast/data/sources/` — `ApplePodcastsSource`, `CuratedCatalog`, `FyydSource`, `PodcastIndexSource`, `ListenNotesSource`, `TaddySource`, `UrlAndShareResolver`, `GPodderSyncClient`
- `app/src/main/java/com/cadence/podcast/data/repository/` — `PodcastRepository`
- `app/src/main/java/com/cadence/podcast/playback/` — `PlaybackService` (Media3) & `PlaybackController`
- `app/src/main/java/com/cadence/podcast/work/` — `EpisodeDownloadManager` & `FeedRefreshWorker`
- `app/src/main/java/com/cadence/podcast/ui/` — Gallery/Carbon `Theme.kt`, Canvas `Components.kt`, `CadenceViewModel`, Floating Pill Dock `CadenceApp.kt`, and all 6 screens
- `app/src/main/res/` — Adaptive Carbon/Volt/Signal-Red vinyl launcher icon & splash screen
- `app/src/test/java/com/cadence/podcast/CadenceParsersTest.kt` — JVM unit tests for parsers, OPML, SHA-1 signing, and URL resolution

---

## Build & Run

1. Open `/home/antigravity/cadence-podcast` in **Android Studio** (requires network access to Google Maven & Maven Central).
2. Let Gradle sync (`AGP 8.7.3`, `Gradle 8.9`, `Kotlin 2.0.21`, `compileSdk 35`, `minSdk 26`).
3. Run unit tests:
   ```bash
   gradle :app:testDebugUnitTest
   ```
4. Build & install debug APK:
   ```bash
   gradle :app:installDebug
   ```
