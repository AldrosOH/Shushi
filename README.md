<a href="https://github.com/AldrosOH/Shushi">
    <img src="./.github/assets/logo.png" alt="Shushi logo" title="Shushi logo" width="110"/>
</a>

# Shushi

Shushi is an Android anime streaming app based on [Animiru](https://github.com/animiruorg/Animiru), [Aniyomi](https://github.com/aniyomiorg/aniyomi), and [Mihon](https://github.com/mihonapp/mihon).

### Watch anime on Android

Browse, discover, and stream anime, movies, and more from different sources.

[GitHub Repository](https://github.com/AldrosOH/Shushi) · [GitHub Releases](https://github.com/AldrosOH/Shushi/releases/latest)

[![License: GPLv3](https://img.shields.io/badge/License-GPLv3-0877d2.svg)](./LICENSE)
[![Android](https://img.shields.io/badge/Platform-Android-3DDC84.svg)](#)
## Screenshots

<p align="center">
&#x20; <img src="./.github/assets/Screenshot_20261214_214312_Shushi.webp" width="30%">
&#x20; <img src="./.github/assets/Screenshot_20261214_214320_Shushi.webp" width="30%">
&#x20; <img src="./.github/assets/Screenshot_20261214_214325_Shushi.webp" width="30%">
</p>

<p align="center">
&#x20; <img src="./.github/assets/Screenshot_20261214_214332_Shushi.webp" width="30%">
&#x20; <img src="./.github/assets/Screenshot_20261214_214335_Shushi.webp" width="30%">
&#x20; <img src="./.github/assets/Screenshot_20261214_214340_Shushi.webp" width="30%">
</p>

## Features

- Browse anime using AniList.
- Discover trending, popular, and seasonal anime.
- Continue watching from where you left off.
- Browse anime by genre, year, season, studio, and format.
- View anime details, trailers, relations, and multiple seasons.
- Stream anime from installed extensions and sources.
- Built-in AniPM extension.
- Video player powered by mpv-android.
- Inbuilt Anime4K support in the video player.
- Music section to stream anime OP/ED songs with an inbuilt video and audio music player (supporting background playback and media notifications).
- Internal and external subtitle and audio tracks.
- Track anime progress with MyAnimeList, AniList, Kitsu, Shikimori, Simkl, Bangumi, and Hikka.
- Local backups.
- Discord Rich Presence.

## Building from Source

### Requirements

- JDK 21
- Android SDK
- `ANDROID_HOME` configured

### Build

```bash
# Run tests
./gradlew :app:spotlessCheck :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Build release APK
./gradlew :app:assembleRelease
```

On Windows, use `.\gradlew.bat` instead.

## App Information

- **Name:** Shushi
- **Developer:** [AldrosOH](https://github.com/AldrosOH)
- **Package:** `com.shushi.app`

## Credits

Shushi is built on the open-source projects:

- [Animiru](https://github.com/animiruorg/Animiru)
- [Aniyomi](https://github.com/aniyomiorg/aniyomi)
- [Mihon](https://github.com/mihonapp/mihon)

## Disclaimer

Shushi is not affiliated with any third-party content providers or external APIs. The application does not host or distribute any video or media content.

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
