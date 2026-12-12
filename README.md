<p align="center">
  <img src="docs/banner.png" alt="N Music: Hi-Fi music player for Android" width="100%">
</p>

<h1 align="center">N Music</h1>

<p align="center">
  <b>A beautiful, ad-free Hi-Fi music player for the songs on your phone.</b><br>
  Synced lyrics · Dynamic cover art · 10-band DSP equalizer · Home-screen widgets · Works fully offline
</p>

<p align="center">
  <a href="https://github.com/Pri9has/NP-Music/releases/latest"><img src="https://img.shields.io/github/v/release/Pri9has/NP-Music?sort=date&style=flat-square&color=FFB300&label=release" alt="Latest release"></a>
  <a href="https://github.com/Pri9has/NP-Music/releases"><img src="https://img.shields.io/github/downloads/Pri9has/NP-Music/total?style=flat-square&color=FFB300&label=downloads" alt="Downloads"></a>
  <a href="https://github.com/Pri9has/NP-Music/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/Pri9has/NP-Music/build.yml?branch=main&style=flat-square&label=build" alt="Build status"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-2.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.0">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-all%20rights%20reserved-555?style=flat-square" alt="License"></a>
</p>

<p align="center">
  <a href="https://github.com/Pri9has/NP-Music/releases/latest/download/N-Music.apk">
    <img src="https://img.shields.io/badge/Download%20APK-N--Music.apk-FFB300?style=for-the-badge&logo=android&logoColor=black&labelColor=FFB300" alt="Download N-Music.apk">
  </a>
</p>

---

## Contents

- [Highlights](#highlights)
- [Screenshots](#screenshots)
- [Features](#features)
- [Install](#install)
- [Privacy](#privacy)
- [Tech stack](#tech-stack)
- [Build from source](#build-from-source)
- [Project structure](#project-structure)
- [Roadmap](#roadmap)
- [Contributing](#contributing)
- [License](#license)

## Highlights

| Feature | What you get |
|---|---|
| 🎤 **Synced lyrics** | Line-by-line and word-by-word karaoke in 7 animated styles, found automatically from LRCLIB |
| 🌈 **Dynamic cover art** | The album cover moves with the music, driven by real-time audio analysis |
| 🎚️ **Resono DSP engine** | Graphic and parametric EQ, compressor, reverb, stereo width and a limiter, the same on every phone |
| 🖼️ **Four display modes** | Plain, dynamic or round cover (each with or without lyrics) or lyrics only, in six frame and four round designs, each with its own background |
| ✂️ **Cover editor** | Crop, rotate, straighten and fix perspective on any album or playlist cover |
| 🏠 **Home-screen widgets** | Mini Player, a spinning Vinyl and Compact, in the same colours as your Now Playing screen |
| 💾 **Backup & restore** | Everything you made in one file: playlists, favourites, lyrics, covers and settings |
| 🔒 **Private by design** | No ads, no account, no tracking. Your library never leaves your phone |

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/now_playing.png" width="200" alt="Now Playing with dynamic cover and lyrics"><br><sub><b>Dynamic Cover + Lyrics</b></sub></td>
    <td align="center"><img src="docs/screenshots/plain_lyrics.png" width="200" alt="Plain cover with synced lyrics"><br><sub><b>Plain Cover + Lyrics</b></sub></td>
    <td align="center"><img src="docs/screenshots/modes.png" width="200" alt="Display mode panel"><br><sub><b>Five display modes</b></sub></td>
    <td align="center"><img src="docs/screenshots/library.png" width="200" alt="Library with A to Z rail"><br><sub><b>Library with A–Z rail</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/equalizer.png" width="200" alt="10-band equalizer"><br><sub><b>10-band equalizer</b></sub></td>
    <td align="center"><img src="docs/screenshots/crop_editor.png" width="200" alt="Cover crop editor"><br><sub><b>Cover crop editor</b></sub></td>
    <td align="center"><img src="docs/screenshots/backgrounds.png" width="200" alt="Background settings per display mode"><br><sub><b>Backgrounds per mode</b></sub></td>
    <td align="center"><img src="docs/screenshots/playlist.png" width="200" alt="Playlist with a custom cover"><br><sub><b>Custom playlist covers</b></sub></td>
  </tr>
</table>

### Sound: equalizer, compressor and reverb

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/parametric.png" width="250" alt="Parametric EQ with draggable bands over the live spectrum"><br><sub><b>Parametric EQ over the live spectrum</b></sub></td>
    <td align="center"><img src="docs/screenshots/compressor.png" width="250" alt="Compressor curve and gain-reduction meter"><br><sub><b>Compressor with a live meter</b></sub></td>
    <td align="center"><img src="docs/screenshots/reverb.png" width="250" alt="Reverb decay shape and settings"><br><sub><b>Reverb, small room to cathedral</b></sub></td>
  </tr>
</table>

### Home-screen widgets

<p align="center">
  <img src="docs/screenshots/widgets.png" width="100%" alt="Mini Player, Compact and Vinyl Spin widgets">
</p>

<table>
  <tr>
    <td width="46%"><img src="docs/screenshots/widgets_theme.png" alt="The Compact widget on three Now Playing backgrounds"></td>
    <td>
      <b>One theme, everywhere.</b> Widgets use the background of your current Now Playing display
      mode: the cover's colours with <i>Original</i>, or the Dark, White, Solid or Gradient
      background you picked. Text, icons and the accent adjust for contrast, exactly like the
      player, and colour changes cross-fade.
    </td>
  </tr>
</table>

<sub>Previews of the app's screens and widgets, shown with demo songs and original artwork.</sub>

## Features

### 🎵 Library
- Automatic scan of the music on your phone, updated whenever files change
- Browse by songs, albums, artists, genres, folders and composers
- **A–Z rail** to jump to any letter, and a **fast-scroll bar** for big libraries
- Search across titles, artists and albums, and sort by title, artist, album, date or length
- Recently played, recently added, most played and favourites
- **Edit tags** (title, artist, album, genre, composer, year, track) without touching your files
- **Hide** songs or whole folders that aren't music

### ▶️ Playback
- Gapless playback, a full queue (play next, reorder, remove) and shuffle and repeat
- Speed (0.5–2×) and pitch (±12 semitones)
- Sleep timer with fade-out or "finish this song"
- **Gestures:** double-tap the cover to skip ±5 or ±10 s, swipe up or down to change the volume
- **Crossfade** from 1 to 12 seconds with real overlap, and gapless albums kept gapless
- **ReplayGain:** Track, Album or Smart mode, a pre-amp and clipping protection, for an even loudness across songs
- Notification, lock-screen, headset and Bluetooth controls, and resume where you left off.
  Add **Favourite, Shuffle or Repeat** buttons to the notification
- Broken files are skipped instead of stopping the music
- **Formats:** MP3, AAC/M4A, FLAC, ALAC, WAV, AIFF, Ogg Vorbis, Opus, **APE**, **WavPack** and
  **DSD (DSF/DFF, DSD64–512)**, on every phone
- **Music folders** for files your phone's music list leaves out (often APE, WavPack and DSD)

### 🎚️ Sound: the Resono DSP engine
- **Graphic EQ:** 10 bands from 31 Hz to 16 kHz, ±12 dB, with 14 presets and your own
- **Parametric EQ:** up to 8 bands (bell, shelves, low and high cut), 20 Hz–20 kHz, ±15 dB, Q 0.3–12.
  Drag points on the curve over a **live spectrum** of the music
- **Compressor:** threshold, ratio, attack, release, soft knee and auto makeup, with a live curve and
  gain-reduction meter. Presets include **Night mode** for quiet listening
- **Reverb:** room size, damping, pre-delay and width, with a picture of the decay. Small room to Cathedral
- Preamp, bass and treble shelves, balance, stereo width (0–200 %) and mono
- Soft limiter and click-free control changes; switched-off effects fade out
- Runs inside the player itself, so it sounds the same on every phone and every output
- An audio info sheet shows the real codec, sample rate, bit depth and output device

### 🎤 Lyrics
- Find lyrics online (LRCLIB), type them in, import an `.lrc` file or edit them
- **Synced lyrics** with smooth auto-scroll. Tap a line to jump to it
- **Word-by-word karaoke** with enhanced LRC files
- Timing adjustment per song, and an editor to sync plain lyrics by tapping along
- **7 styles:** Karaoke Pro, Social Motion, Cinematic Flow, Smooth Focus, Neon Pulse, Typewriter and Zoom Motion
- Full styling: font, size, colours, alignment, spacing, glow and animation speed
- The current line can show on the lock screen

### 🖼️ Now Playing
- **Four display modes:** Plain Cover, Dynamic Cover and Round Artwork (each with synced lyrics below if you tick Show lyrics) and Lyrics Only
- **Animated cover designs:** six frames (Glass, Neon, Gallery, Instant Photo, Film Strip, Aurora) and four round designs (Turntable, Headphones, Sound Wave, Instruments)
- **Dynamic Cover Art** in three styles (Classic, Artwork and Glow), driven by a real FFT of the audio
- **A background per mode:** cover colours, Dark, White, Solid or Gradient, with automatic text contrast
- The controls auto-hide, and the cover and lyrics glide to the centre of the screen

### ✂️ Covers and playlists
- **Cover editor** with Crop, Rotate and Perspective tools, 8 aspect ratios and a live preview
- Custom covers for songs and playlists. Your music files are never modified
- **Find cover online** in the iTunes and Deezer catalogues, for one song or a whole album
- Create, rename and reorder playlists, and add songs with a searchable picker
- Import M3U, M3U8, PLS and WPL playlists, and export to M3U8

### 🏠 Home-screen widgets
- **Mini Player:** cover, title, artist, a waveform that fills with the song's progress, and previous / play / next
- **Vinyl Spin:** the record spins while music plays and the tonearm lifts on pause, with progress and play/pause
- **Compact:** one row with cover, title, artist and a play button ringed by the progress
- Same background and colours as your Now Playing screen, updated on every song and theme change
- Real controls through the playback service. Tap a widget to open Now Playing
- Battery-friendly: the record spins in the launcher itself and progress updates only while playing with the screen on

### 💾 Backup and restore
- One ZIP file with your settings, equalizer and presets, Now Playing backgrounds, playlists and their covers, favourites, history, lyrics and custom covers
- Restore on the same phone or a new one, and pick what to bring back
- Songs are matched by path, title, artist and length, so backups work across phones. Music files are never copied or changed

### 🎨 Look and feel
- 13 colour themes, including AMOLED black, and 15 accent colours
- **Your own photo as the theme**, with its accent colour picked from the photo, and adjustable darkening and blur
- Material You dynamic colour on Android 12+
- **English, বাংলা and हिन्दी**

### 💬 Help
- FAQ, in-app feedback and a one-tap star rating (Settings → Help)
- [Privacy Policy](PRIVACY.md) and [Terms of Use](TERMS.md) in Settings → About

The full feature list, with technical details, is in [`Resono/README.md`](Resono/README.md).

## Install

1. Download **[N-Music.apk](https://github.com/Pri9has/NP-Music/releases/latest/download/N-Music.apk)** (Android 8.0 or newer).
2. Open the file. If Android asks, allow your browser or file manager to install unknown apps.
3. Open N Music and allow access to your music.

**Updating:** when a new version is out, N Music tells you as soon as you open it, with what's
new, what got better and which bugs were fixed. Tap **Update** to download the new APK, then
install it over the old one; your playlists, lyrics and settings are kept. **Update later** asks
again the next day. A notification also tells you when the app isn't open, and you can tap
**Settings → Check for updates** at any time. Every version is listed in the [changelog](CHANGELOG.md).

## Privacy

N Music has **no ads, no account, no analytics and no tracking**. Everything it keeps
(library, playlists, lyrics, covers and settings) stays on your phone.

The app makes only these network requests: the lyrics lookup, which sends the song's
title, artist, album and duration to [LRCLIB](https://lrclib.net), the cover search, which sends
your search words to iTunes and Deezer, and the update check, which reads the public list of
N Music releases on GitHub. Both can be turned off. A star rating or a
feedback message goes to the developer only when you choose to send one.
Read the full [privacy policy](PRIVACY.md) and the [terms of use](TERMS.md).

## Tech stack

| Area | Technology |
|---|---|
| Language | Kotlin 2.0 |
| UI | Jetpack Compose, Material 3 |
| Playback | AndroidX Media3 (ExoPlayer and MediaSessionService) |
| Audio processing | Custom DSP: graphic and parametric biquad EQ, feed-forward compressor, Freeverb-style reverb, stereo width, limiter and FFT analyser |
| Formats | Media3 extractors plus our own for APE, WavPack, DSF/DFF and AIFF; FFmpeg (LGPL) decodes APE, WavPack and ALAC; DSD is converted to PCM by our own FIR decimator |
| Storage | Room, DataStore |
| Images | Coil |
| Architecture | MVVM with a single source of truth for playback state through a `MediaController` |
| CI/CD | GitHub Actions: a signed, R8-optimised APK on every release |
| Widgets | Native App Widgets (RemoteViews) sharing the app's theme and colour maths |
| Tests | 176 JVM unit tests (DSP filters, compressor and reverb, DSD conversion, APE/WavPack/AIFF parsing, tags, release notes, playlist parsing, lyrics, crop geometry, widget colours, backup song matching and more) |

## Build from source

**Requirements:** Android Studio Ladybug (2024.2) or newer, JDK 17 and Android SDK 35.

```bash
git clone https://github.com/Pri9has/NP-Music.git
cd NP-Music/Resono
./gradlew assembleDebug        # build a debug APK
./gradlew testDebugUnitTest    # run the unit tests
```

Or open the `Resono` folder in Android Studio and run the `app` configuration.

Release builds are made by [GitHub Actions](.github/workflows/build.yml): every push to
`main` builds a signed APK and publishes it on the [Releases](https://github.com/Pri9has/NP-Music/releases) page.

## Project structure

```
NP-Music/
├── Resono/                         Android project (Resono is the code name)
│   └── app/src/
│       ├── main/java/com/resono/player/
│       │   ├── audio/              DSP engine: EQ, effects and spectrum analyser
│       │   ├── playback/           Media3 service, queue, sleep timer and lock-screen lyrics
│       │   ├── data/               Room database, MediaStore scanner, playlists, lyrics, artwork and backups
│       │   ├── domain/             Models, settings and pure logic (colours, song matching)
│       │   ├── widget/             Home-screen widgets: drawing, updates and controls
│       │   └── ui/                 Jetpack Compose screens
│       └── test/                   JVM unit tests
├── docs/                           Images for this README
├── signing/                        Encrypted release key (used only by CI)
└── .github/                        Build workflow and issue templates
```

## Roadmap

- [x] Library, playback, queue and playlists
- [x] Resono DSP engine with a 10-band EQ
- [x] Synced lyrics with 7 styles
- [x] Dynamic cover art and five display modes
- [x] Cover editor and custom playlist covers
- [x] Home-screen widgets, and backup and restore
- [x] Parametric EQ, compressor and reverb
- [x] APE, WavPack, DSD, AIFF and ALAC on every phone
- [x] ReplayGain, photo theme, more themes, Bangla and Hindi, in-app help and feedback
- [x] Crossfade, tag editing and online cover lookup
- [x] Round artwork and frame designs, deleting song files
- [ ] Android Auto and Chromecast
- [ ] CUE sheets, a 24-bit DSP path and bit-perfect USB DAC output

Have an idea? [Open a feature request](https://github.com/Pri9has/NP-Music/issues/new?template=feature_request.yml).

## Contributing

Bug reports, ideas and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) first.

## Acknowledgements

- [LRCLIB](https://lrclib.net) for the free, community-run lyrics database
- [FFmpeg](https://ffmpeg.org) (LGPL 2.1+) for the APE, WavPack and ALAC decoders
- [AndroidX Media3](https://developer.android.com/media/media3), [Jetpack Compose](https://developer.android.com/compose), [Room](https://developer.android.com/training/data-storage/room) and [Coil](https://coil-kt.github.io/coil/)

## License

Copyright © 2026 Pri9has. All rights reserved.

The source code is public so you can read it, learn from it and contribute. You may
**not** redistribute the app, publish it under another name or sell it without written
permission. See [LICENSE](LICENSE) for the full terms.

The app includes open-source components under their own licences, listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md): notably FFmpeg (GNU LGPL 2.1 or later),
built unmodified from source by [Resono/ffmpeg/build_ffmpeg.sh](Resono/ffmpeg/build_ffmpeg.sh).
