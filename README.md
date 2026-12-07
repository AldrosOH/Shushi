<div align="center">

<a href="https://github.com/AldrosOH/Shushi">
    <img src="./.github/assets/logo.png" alt="Shushi logo" title="Shushi logo" width="110"/>
</a>

# Shushi

**Shushi** (`com.shushi.app`) is a dark-themed Android anime discovery and streaming app built on [Animiru](https://github.com/animiruorg/Animiru), [Aniyomi](https://github.com/aniyomiorg/aniyomi), and [Mihon](https://github.com/mihonapp/mihon).

[![License: GPLv3](https://img.shields.io/badge/License-GPLv3-0877d2.svg)](./LICENSE)
[![Android](https://img.shields.io/badge/Platform-Android-3DDC84.svg)](#building-from-source)

</div>

---

## Features

- **Pitch-Dark Kurosaw UI**: Unified `#0C0D11` / `#17181E` dark theme across Discovery, Explore, Detail, Settings, and Player screens with SF Pro typography.
- **Discovery Home Feed**:
  - **Featured Anime Hero Carousel** with fetched anime logos and full-bleed backdrops
  - **Continue Watching** row right below Featured Anime with cross-extension deduplication by anime title, watched progress bar, remaining time, direct playback resume, and quick dismiss
  - **Special For You**, **Top Weekly / Monthly / All-Time Animes & Movies**, **Top Genre Animes**, **Trending Now**, and **Most Popular**
- **Explore Catalog**: Browse and filter AniList anime by query, year, season, genres, studio, format, airing status, and sort order.
- **Anime Detail & Multi-Season Support**: Season-chain navigation, accurate movie and finite-season episode counts, AniZip/Taizen/Kitsu episode metadata & preview enrichment, trailer playback, relations, and one-tap streaming across installed sources.
- **Built-in Extension & Source Support**: Preinstalls the `AniPM` extension (`eu.kanade.tachiyomi.animeextension.en.anipm`) on first launch alongside full Aniyomi-compatible extension support.
- **mpv-android Player & Cast**: Hardware-accelerated playback, readable quality tier selector (`4K`, `FULL HD`, `HD`, `MID`, `LOW`), external & internal subtitle/audio tracks, chapters, sleep timer, playback speed presets, and Chromecast support.
- **Tracking & Library Management**: Sync progress with MyAnimeList, AniList, Kitsu, Shikimori, Simkl, Bangumi, and Hikka; local backups; categories; and `Watching Shushi` Discord Rich Presence with episode details and live playback progress.

---

## Building from Source

### Prerequisites
- **JDK 21**
- **Android SDK** (`ANDROID_HOME` configured)

### Commands

```bash
# Check formatting and run unit tests
./gradlew :app:spotlessCheck :app:testDebugUnitTest

# Build debug APK (com.shushi.app.dev)
./gradlew :app:assembleDebug

# Build minified release APK (com.shushi.app)
./gradlew :app:assembleRelease
```

*(On Windows PowerShell, use `.\gradlew.bat`.)*

---

## App Info

- **App Name:** Shushi
- **Developer:** Shushi ([AldrosOH](https://github.com/AldrosOH))
- **Package ID:** `com.shushi.app` (Debug: `com.shushi.app.dev`)

---

## Credits

Shushi builds on the open-source foundations of:
- [Animiru](https://github.com/animiruorg/Animiru)
- [Aniyomi](https://github.com/aniyomiorg/aniyomi)
- [Mihon](https://github.com/mihonapp/mihon)

---

## Disclaimer

The developer(s) of this application have no affiliation with any third-party content providers or external APIs. Shushi hosts zero video or media content.

---

## License

```text
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project
Copyright © 2024 Aniyomi Open Source Project
Copyright © 2026 Animiru Open Source Project
Copyright © 2026 Shushi (AldrosOH)

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program. If not, see https://www.gnu.org/licenses/.
```
