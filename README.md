# iTube Open

An open-source, clean-room Android restoration of **iTube 3.8.10**, built from scratch with modern Android architecture (Kotlin, Jetpack Compose, AndroidX Media3, Room) while faithfully preserving the original 3.8.10 interface, 5-tab workflow, dark player + light library aesthetic, and persistent offline cache support.

## Key Features
- **Faithful 5-Tab Interface:** Search (with Relevance / Playlists / Channels / View Count filters), Music Stories (12 genre bubbles powered by iTunes Top 100 RSS), History (with `A…Z` sort, `Edit` batch mode, song count & total duration, `Shuffle`, and red `Cached` badges), Playlists, and Dark-Mode Now Playing.
- **Persistent Cache & Offline Playback:** Stream-while-caching via Media3 `SimpleCache` + `CacheDataSource`. Cached tracks display the signature red **`Cached`** indicator and play offline without an internet connection. Includes cache size display, Cache Mode toggle, and "Delete Cached Files" (preserving song metadata and playlists).
- **Background Playback & Lockscreen Controls:** Proper Android 8–15 `MediaSessionService` foreground service with notification media controls, headset unplug pause (`AUDIO_BECOMING_NOISY`), and orientation lock.
- **Player Extras:** Repeat/Shuffle, Autoplay toggle, Sleep Timer with live countdown, in-app Volume slider, Bass & Treble Equalizer, Lyrics overlay, Favorites with heartbeat animation, and Share.
- **Clean & Ad-Free:** Zero ad SDKs, zero tracking, zero proprietary binary blobs.

## Documentation
- [Research & Clean-Room Specification](docs/RESEARCH_AND_SPEC.md)

## Requirements & Building
- **JDK:** OpenJDK 17
- **Android SDK:** Compile SDK 35, Build Tools 35.0.0, Min SDK 26 (Android 8.0+)
- **Build Debug APK:**
  ```bash
  ./gradlew assembleDebug
  ```
- **Run Unit Tests:**
  ```bash
  ./gradlew testDebugUnitTest
  ```

## License
Released under the [MIT License](LICENSE).
