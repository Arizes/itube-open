# iTube 3.8.10 Research & Clean-Room Specification

## 1. Target Artifact Summary
- **Application Name:** iTube (also known historically as PlayTube Free)
- **Original Package ID:** `com.itube.colorseverywhere` (Publisher: Colors Everywhere)
- **Version Analyzed:** `3.8.10` (released ~January 2019, `platformBuildVersionCode=23` / Android 6.0, minSdk 16)
- **APK Size / MD5:** `12,397,236` bytes / `6801ab5c9b78fe3e26daad69dac399a7`

## 2. Root Cause Analysis: Why iTube 3.8.10 Broke
Static inspection of the original package revealed five fatal failure modes on modern Android:
1. **Defunct Remote Config & JS Extraction Servers:** The app fetched runtime configuration and stream-extraction JavaScript from hardcoded legacy HTTP hosts (`wazap.biz`, `213.8.5.155`, and an external GCS `player_v2.html`). Those endpoints are permanently offline.
2. **Legacy Search & API Deprecation:** Search depended on deprecated YouTube HTML scraping patterns (`filters=channel`, `filters=playlist`) and an embedded legacy YouTube Data API v3 key that is no longer valid.
3. **Android 9+ Cleartext Network Blocking:** Multiple HTTP endpoints (including iTunes RSS `http://itunes.apple.com/...` and local `http://127.0.0.1:4000/` proxy streaming) fail under Android 9+ default `usesCleartextTraffic=false`.
4. **Android 8–14+ Background Service & MediaSession Restrictions:** `BackgroundPlayerService` was started via legacy `startService()` without a `mediaPlayback` foreground service type or modern `MediaLibraryService` / `MediaSession` integration, causing the OS to kill playback immediately in the background.
5. **Android 10–14+ Scoped Storage & Legacy Ad SDK Bloat:** Cache storage relied on `WRITE_EXTERNAL_STORAGE` / raw external paths, and the manifest contained ~15 defunct ad networks (TapCore, Smaato, AppBrain, MobPower, MillennialMedia, MoPub, AppLovin, Fabric) that crash or hang on modern Android.

## 3. Authentic UI, Theme & Navigation Specification
Verified from decoded layouts, resource tables, and reference screenshots:

### 3.1 Five-Tab Bottom Navigation (`activity_main`)
Fixed 5-icon bottom bar (no text labels, icon-only), switching between light mode (tabs 0–3) and dark mode (tab 4):
1. **Search** (magnifying glass) — Light theme (`#FFFFFF` bg, `#F5F5F5` bottom bar)
2. **Music Stories / Trending** (flame icon) — Light theme
3. **History** (clock icon, filled `#007AFF` circle when active) — Light theme
4. **Playlists** (playlist lines + music note) — Light theme
5. **Now Playing / Player** (music note, `#007AFF` when active) — Dark theme (`#000000` bg & bottom bar)

### 3.2 Exact Color Palette & Typography
- **Brand Accent (`app_blue`):** `#007AFF`
- **HD Progress Accent:** `#F72400`
- **Seekbar Buffered Progress:** `#FB7537` (orange) over `#272727` track
- **Light Screens:** `#FFFFFF` background, `#F5F5F5` bottom bar, `#212121` primary text, `#838383` secondary text, `#6D6D6D` metadata text, `#ABABAB` dividers, `#FF0000` red `Cached` status label
- **Dark Player Screen:** `#000000` video & transport controls background, `#424242` extra action toolbar, `#1E1E1E` queue list, `#FFFFFF` cached queue title, `#CECECE` uncached queue title, `#007AFF` active cached title, `#0063CE` active uncached title
- **Music Stories Ring Gradient:** `#C537EE` (purple/magenta) to `#FF9A20` (orange)
- **Typography:** `sans-serif-light` for headers (`18sp`), secondary header actions (`14sp`), timers, and metadata; bold `16sp` (2-line max) for video titles in list rows; `16sp` single-line marquee for active queue track.

### 3.3 Screen-by-Screen Fidelity
1. **Search Tab:**
   - Top search bar (`50dp`) with `Search videos…` input + blue `Clear` button (`60dp`).
   - 4-way segmented tab bar (`40dp`): `Relevance` | `Playlists` | `Channels` | `View Count`.
   - Search history list when query is empty (`No Search History` empty state); live search results list when submitted.
   - Overflow settings menu (`Cache Mode`, `HD` resolution `360p`/`720p`/`1080p`, `Delete Cached Files`, `Delete history`, `Clear Search History`, `Delete favorites`, `Lockscreen Controls`, `Orientation lock`, `Sleep Timer`, `About`).
2. **Music Stories / Trending Tab:**
   - Centered `Music Stories` header (`50dp`, light).
   - 3-column grid of circular 1:1 genre bubbles with 2dp `#C537EE -> #FF9A20` gradient rings and white shadowed labels:
     `New Music`, `Electronic`, `Dance`, `Rock`, `Hip Hop`, `Metal`, `Latino`, `Pop`, `Alternative`, `Country`, `Indie`, `Chillout`.
   - Powered by HTTPS iTunes RSS Top 100 (`https://itunes.apple.com/{cc}/rss/topsongs/limit=100/genre={id}/json`) with instant tap-to-play chart view (`TOP CHARTS`).
3. **History Tab:**
   - Top header (`50dp`): `A…Z` (sort toggle) | `History` | `Edit` (multi-select delete / add to playlist mode).
   - Summary sub-header: `<N> Songs` | `HH:MM:SS Mins.` | `Shuffle` button with shuffle icon.
   - Video rows (`114x85dp` 16:9 thumbnail, bold 2-line title, `Views: ...`, bold duration + publisher, `(i)` info button, and red **`Cached`** badge on the bottom-right when cached locally).
   - Empty state: `"Press Search to\nPlay Music"`.
4. **Playlists Tab:**
   - Top header (`50dp`): `Playlists` | `New` (create playlist dialog) and inside a playlist: `A…Z` | `<Playlist Name>` | `Edit`.
   - Local playlists list + `Save current playlist` option + `Favorites` / `TOP 100` entry points.
   - Inner playlist view uses the same song count / total duration / `Shuffle` header and video row layout with red `Cached` indicators.
5. **Now Playing / Player Tab:**
   - Top `200dp` 16:9 video viewport (black background) with animated 5-bar `FivePulse` loader (`#007AFF` standard / `#F72400` HD) and landscape fullscreen overlay with zoom toggle.
   - Seek bar row (`18dp` height): elapsed time | seekbar (blue progress, orange buffered progress, white thumb) | duration.
   - Transport controls (`60dp` black): `Repeat` | `Prev` | `Play/Pause` | `Next` | `Shuffle`.
   - Extra controls toolbar (`40dp`, `#424242`):
     - `(+)` Add to Playlist
     - Lyrics toggle (opens translucent blurred lyrics overlay)
     - Sleep Timer (alarm icon -> shows countdown minutes when active; dialog to set minutes or stop)
     - Share button (Android share sheet)
     - In-app Volume control (`100%` + mini slider, opens Bass & Treble Equalizer card)
     - Heart / Favorite button (with heartbeat scale animation)
     - `autoplay` toggle in `#007AFF`
   - Queue list (dark): `40dp` circular thumbnails (blue border on active track + 5-bar pulse overlay), marquee title, right-aligned duration.

## 4. Clean-Room Modern Android Architecture
- **Language & UI:** Kotlin + Jetpack Compose (with exact iTube 3.8.10 light/dark color tokens, dimensions, animations, and zero Material-3 bloat that would alter the original layout).
- **Package ID:** `org.itubeopen.app` (clean-room open-source identity, zero ad SDKs).
- **Min/Target SDK:** `minSdk = 26` (Android 8.0), `targetSdk = 35` (Android 15), `compileSdk = 35`.
- **Playback Engine:** AndroidX Media3 (`ExoPlayer` + `MediaSessionService` with `foregroundServiceType="mediaPlayback"`), supporting background playback, lockscreen/notification controls, `AUDIO_BECOMING_NOISY` handling, and `BassBoost`/`Equalizer` bound to `audioSessionId`.
- **Persistent Cache Engine:** Dedicated `CacheManager` backed by Media3 `SimpleCache` (`NoOpCacheEvictor` for explicit persistent caching when Cache Mode is enabled, with configurable storage quota and safe free-space check) + Room database (`videos`, `playlists`, `playlist_videos`, `search_history`) tracking exact `isCached` status, `cachedBytes`, and `cacheKey` so cached items show the red **`Cached`** badge and play 100% offline.
- **Media Provider Layer (Pluggable):** Clean `MediaProvider` interface with:
  1. `NewPipeMediaProvider` (powered by open-source NewPipeExtractor for search, playlists, channels, and stream resolution of user-authorized public streams).
  2. `ItunesChartsProvider` (HTTPS iTunes RSS Top 100 by genre for Music Stories).
  3. `DirectMediaProvider` (supports direct HTTP/HTTPS & local user-supplied media URLs for deterministic offline/cache testing).
