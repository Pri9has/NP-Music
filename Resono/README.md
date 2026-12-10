# N Music — Hi-Fi Music Player for Android

N Music (code name Resono, the name used inside the source code) is a local music player for Android with its own DSP engine. It is an original
product: the name, icon, layout and code are new, and it shares no assets or code with
Poweramp.

**This build:** version 1.5.0. Phases 1–3 are complete, the core of Phase 4 is done,
and synced lyrics (from Phase 5), five Now Playing display modes, an advanced cover
crop editor, A–Z song navigation with a fast-scroll bar, per-mode Now Playing
backgrounds, playback gestures, custom playlist covers and an in-playlist song
picker, home-screen widgets and backup & restore are in. Every control on screen is wired to real behaviour. Features from later phases
are left out of the UI rather than shown as placeholders.

---

## Build & run

Requirements: Android Studio Ladybug (2024.2) or newer, JDK 17, Android SDK 35.

1. Open the `Resono` folder in Android Studio and let Gradle sync. The wrapper
   downloads Gradle 8.11.1.
2. Run the `app` configuration on a device or emulator with Android 8.0+ (API 26).
3. Copy some music onto the device, open the app and allow access to music.

From the command line:

```bash
./gradlew assembleDebug        # build the APK
./gradlew testDebugUnitTest    # run the JVM unit tests (DSP maths, playlist parsing)
```

Stack: Kotlin 2.0.21, Jetpack Compose (BOM 2024.12.01) with Material 3, AndroidX Media3
1.5.1 (ExoPlayer + MediaSessionService), Room 2.6.1, DataStore, Coil 2 and the
Navigation component for Compose.

### What has been verified

| Check | Result |
|---|---|
| JVM unit tests (`EqDesignTest`, `PlaylistFilesTest`, `SpectrumAnalyzerTest`, `LrcParserTest`, `LyricsMatcherTest`, `CropMathTest`, `NowPlayingModeTest`, `AlphabetIndexTest`, `NowPlayingBackgroundTest`, `CropGeometryTest`, `ReleaseTagTest`, `WidgetPaletteTest`, `SongMatcherTest`, `ParametricEqTest`, `CompressorTest`, `ReverbTest`, `ReleaseNotesTest`, `UpdateSelectionTest`, `ContainerFormatsTest`, `DsdAndTagsTest`), compiled with Kotlin 2.0.21 | 176/176 pass |
| The real `DspAudioProcessor` fed with sine waves and measured | All 15 checks pass (see below) |
| Syntax check of every source file with the Kotlin 2.0.21 compiler | No syntax errors |
| Full Android build | Done by the GitHub workflow (`assembleRelease`). The authoring environment has no Android SDK. |

Measured DSP results: a +6 dB or −9 dB change on the 1 kHz band measures exactly +6.00
or −9.00 dB. The preamp is exact. The bass and treble shelves match the on-screen curve
to within 0.01 dB. Balance, mono and stereo width (0 % and 200 %) match theory. Flat or
disabled settings are bit-identical to the input. A +24 dB boost on a near-full-scale
tone never wraps around.

---

## Feature status

✅ = working in this build  🔜 = planned for the phase shown

### A. Music library
- ✅ Automatic MediaStore scan, with a rescan whenever files change (content observer)
- ✅ Browse songs, albums, artists, genres (including the pre-Android 11 genre tables),
  folders and composers
- ✅ Recently played, recently added, most played and favorites (stored in Room)
- ✅ Search across titles, artists and albums. The search field keeps responding while
  results update (its text lives in Compose state instead of a round trip through an
  asynchronous flow, which used to drop keystrokes and reset the keyboard).
- ✅ Sort by title, artist, album, date added or duration, with a reverse option
- ✅ **A–Z navigation** on All Songs: a slim dictionary-style rail on the left (`#`,
  A–Z, and `অ` when there are Bengali titles). Tap a letter to jump to the first song
  that starts with it, or drag along the rail to scrub; a large letter follows the
  finger, each new letter gives a light haptic tick, the letter at the top of the
  list is highlighted, and letters with no songs are dimmed and skipped. Accents
  are ignored (É files under E). The rail follows the name the list is sorted by
  (title, artist or album, ascending or descending) and hides for date and duration
  order, which have no letters to index.
- ✅ **Fast-scroll bar** on the right of All Songs: a slim track whose thumb follows
  the scroll position and brightens while the list moves. Tap anywhere on it to
  jump there, or drag it to fly through the list (the current letter shows beside
  it). The rail and the bar own opposite edges and their own touches, so they never
  clash with each other, the list's scrolling, the song menus or the tab swipe.
  The index is built in one pass (about 1 ms for 20 000 titles on a desktop JVM)
  and the thumb is drawn straight from the list state, so scrolling never
  recomposes the list.
- ✅ Playlists: create, rename, delete, add songs, remove songs and reorder
- ✅ **Add songs from inside a playlist**: the **+** button on the playlist page (also
  in its ⋮ menu, the empty-playlist screen and the ⋮ on each playlist in the list)
  opens a song picker with search, the A–Z rail and fast scroll. Tap as many songs
  as you like (or **Select all**) and add them in one go. Songs already in the
  playlist are marked "In this playlist" and can't be picked again; "Add to
  playlist" from a song's menu also skips songs that are already there and says so,
  so duplicates are never added by accident.
- ✅ **Edit order** (playlist ⋮ menu): drag songs by their handles to reorder, with a
  haptic tick on each step, or remove them; **Move up/down** stay in each song's menu.
- ✅ **Custom playlist covers**: tap the cover on the playlist page (or **Change
  cover**) to pick a photo from the gallery or artwork already in your music (this
  playlist's albums first, then every album), then crop it in the cover editor.
  The cover can be re-cropped, replaced or removed (back to the first song's
  artwork) at any time; it shows on the playlist page, the playlist list and the
  "Add to playlist" dialog, is stored in the app's private storage and survives
  restarts. The photo picker needs no storage permission.
- ✅ Playlist import (M3U, M3U8, PLS, WPL) with smart path matching
- ✅ Playlist export (extended M3U8)
- ✅ Embedded album artwork (MediaStore thumbnail, falling back to the tag picture).
  Covers are always shown whole, never cropped or stretched: square, portrait and
  landscape images keep their aspect ratio inside the frame.
- ✅ **Advanced cover crop editor** (long-press the cover on Now Playing for **Crop
  cover**, **Replace image** or **Restore original**; also in the Now Playing ⋮ menu
  and every song's ⋮ menu as **Edit cover**). Laid out like a photo editor: ✕,
  quick turn, the output size in pixels, preview, ⋮ and ✓ on top; the photo in the
  middle; tools and the **CROP · ROTATE · PERSPECTIVE** switcher below.
  - **Crop:** drag inside the box to move it, or its corner brackets and edge bars to
    resize it. A 3×3 grid is always shown, with finer lines while dragging. Shapes:
    **Free**, **Original**, **Square**, 4:5, 3:4, 3:2, 16:9 and 9:16. After each
    change the photo glides so the box stays centred and large (that is how you
    zoom in).
  - **Rotate:** turn left or right by 90°, flip across or down, and straighten with
    a ruler from −45° to 45° (double-tap the ruler to reset). The box shrinks just
    enough to stay inside the turned photo, and grows back as you turn back.
  - **Perspective:** vertical and horizontal keystone correction (−30 to 30) on the
    same ruler, also keeping the box inside the corrected photo.
  - **Preview** shows the finished image exactly as it will be saved, plus how it
    looks in the player, the mini player and lists. **✓** saves it; **✕** (or Back)
    asks before discarding and leaves the current cover untouched. ⋮ has **Reset
    edits**, **Replace image** and **Restore original**.
  - The screen and the saved image use the same transform (one 3×3 projective
    matrix, unit-tested), so what you see is what you get. The edit (crop, turns,
    flips, straightening, perspective, shape) is saved next to the original, so
    editing again starts where you left off; crops made with earlier versions open
    as square crops. Custom covers are stored in the
  app's private storage per song and show everywhere in the app, in both plain and
  dynamic cover modes, and in the media notification and lock screen. The music
  file and its embedded artwork are never changed.
- 🔜 Phase 5: online artwork lookup (needs a provider, see below)
- 🔜 Phase 6: ID3/Vorbis tag editing (needs a tag library and write access, see below)

### B. Player
- ✅ Play, pause, next, previous, accurate seeking (index seeking for VBR MP3), shuffle
  and repeat (off, all, one)
- ✅ **Playback gestures** (Settings → Playback Gesture Settings, each on by default and
  switchable separately; both work together): **double-tap** the right side of the
  cover area to skip forward and the left side to skip back, by **5 or 10 seconds**
  (repeated taps add up, shown as a soft arc with "+20 seconds"); **swipe up or
  down** on the cover area to change the music volume, with a slim volume capsule
  (level, percentage and icon) instead of the system panel. Gestures cover the
  whole area in the two cover modes and the cover itself in the cover + lyrics
  modes; lyrics keep their own taps and scrolling, so Lyrics Only has no gestures.
  Horizontal swipes still open the Display Mode panel, and long-press still opens
  the cover menu. Devices with fixed volume skip the volume gesture.
- ✅ **Library shortcut** on the player, between EQ and Queue (Device · Sleep · Speed ·
  EQ · Library · Queue, six equal columns that fit small screens): opens the
  Library tab while the current song keeps playing until you start another.
- ✅ Dynamic queue: play next, add to queue, remove, move, clear, jump to a track
- ✅ Shuffle starts on the current track. "Play next" stays next while shuffled.
- ✅ Gapless playback (ExoPlayer trims encoder delay and padding)
- ✅ Playback speed (0.5–2×) and pitch (±12 semitones), applied by Sonic
  time-stretching
- ✅ Sleep timer with a fade-out or a finish-current-track option. The service enforces
  it, so it works with the screen off.
- ✅ Resume: the queue, position, shuffle and repeat are restored. Android 13+ system
  media resumption is supported.
- ✅ Headset and Bluetooth buttons, notification and lock-screen controls (MediaSession)
- ✅ Audio focus, pause on calls, pause when headphones are unplugged (with a setting)
- ✅ Unplayable or corrupt files are skipped with a message instead of stopping the queue
- 🔜 Phase 4b: crossfade (needs a second player instance or a mixing audio sink)
- 🔜 Phase 4b: ReplayGain (needs tag parsing plus a gain stage, which is already in the
  DSP)

### J. Home-screen widgets
- ✅ **Three widgets:** **Mini Player** (4×2: cover, title, artist, waveform progress,
  previous / play-pause / next), **Vinyl Spin** (3×3: a turntable whose record label
  spins while playing, a tonearm that rests on the record and lifts on pause, progress
  bar and play/pause) and **Compact** (4×1: cover, title, artist and a play button
  ringed by the progress). All can be resized; the record is sized to the widget on
  Android 12+.
- ✅ **Same theme as Now Playing:** widgets paint the background of the current display
  mode with the player's own code paths: `appColorScheme()` (theme, accent, Material
  You), `ArtworkColors.coverTint()` (the cover tint behind Original) and
  `WidgetPalette.resolve()` on top of `ColorMath.contrastFor()` (text, icons and accent
  contrast, the readability veil for wide gradients). Linear, radial and soft-glow
  gradients keep their colours and direction. When the colours change, three blended
  cards are sent before the new one, so the change fades in over about a quarter of a
  second. (Launchers re-apply the whole widget on every update, so the card is a plain
  image: an animated flipper would replay its fade each time.)
- ✅ **Real playback:** the playback service publishes every song, play/pause and seek
  change; the last song is saved so widgets keep showing it (paused) after the app or
  phone restarts. Play starts the service in the foreground with a media "play" press
  (allowed from a widget tap; Media3 resumes the last queue if the player is empty).
  Pause, next and previous go through a `MediaController`, which waits for the restored
  queue on a cold start. Tapping a widget opens Now Playing; the dot grid opens Library.
- ✅ **Light on the battery:** the record turns by flipping 18 pre-rotated label images
  in the launcher (100 ms apart, one turn in 1.8 s like a 33⅓ rpm record), which stops by
  itself when the screen is off. Full redraws happen only when something visible
  changes; while playing with the screen on, progress moves with a partial update every
  2 seconds (a drawable level, sent only when it changed). No `updatePeriodMillis` polling.
- Settings → Home screen widgets → **Add a widget** shows the three and pins one with
  `requestPinAppWidget` where the launcher supports it.

### K. Backup & restore
- ✅ **Create backup** (Settings → Backup & restore) saves one ZIP file wherever the user
  picks: `manifest.json`, `settings.json` (settings and audio-effects DataStores, saved EQ
  presets), `library.json` (playlists, favourites, history, lyrics, custom-cover records)
  and the cover images (with their source images and crop edits).
- ✅ **Restore from backup** shows when and with which version the backup was made and
  lets the user choose parts. Settings replace the current ones, a playlist with the same
  name is replaced (so restoring twice never duplicates), and favourites, history, lyrics
  and covers are added.
- ✅ Songs are referred to by path, title, artist, album and length and found again by
  `SongMatcher` (unit-tested): the same path, the same path on another volume or phone,
  title + artist with nearly the same length, then file name + length. Songs that aren't
  on the phone are skipped and counted in the result.
- Music files are never copied or changed. Unknown or unsafe names inside a ZIP are
  ignored.

### C. Equalizer and D. Effects (Resono DSP engine)
The DSP runs inside ExoPlayer's audio sink, so it works the same on every device and
every output. The phone's own effects are not used. The chain is
preamp → equalizer + tone shelves → compressor → reverb → stereo width / mono →
balance → soft limiter. Everything lives on the **Sound** screen, in three tabs
(Equalizer · Compressor · Reverb), with a dot on each tab whose effect is on.

**Equalizer**
- ✅ 10-band graphic EQ at 31 Hz – 16 kHz, ±12 dB (RBJ peaking biquads, octave Q),
  14 built-in presets plus Custom; save and delete your own
- ✅ **Parametric EQ** (switch Graphic / Parametric): up to 8 bands, each a Bell,
  Low shelf, High shelf, Low cut or High cut (12 dB/oct, Butterworth at Q 0.71);
  20 Hz – 20 kHz, ±15 dB, Q 0.3 – 12. Drag numbered points on the curve (frequency and
  gain), tap empty space to add a band, double-tap a point to flatten it; the band
  editor has filter-shape icons, sliders with semitone / fine nudges, and bypass and
  remove. 7 tuned presets (each with a preamp that keeps its peak below 0 dB, unit-
  tested) plus saved presets of your own
- ✅ Both curves are computed from the exact filters in use and drawn over a **live
  spectrum** (64 log-spaced bands, +3 dB/oct display tilt) that is only analysed while
  the screen is open and music plays
- ✅ Preamp, bass shelf (120 Hz) and treble shelf (6 kHz)

**Compressor**
- ✅ Stereo-linked feed-forward compressor: threshold, ratio (1:1 – 20:1), attack
  (0.1 – 100 ms), release (10 – 1000 ms), soft knee (0 – 12 dB), and automatic or manual
  makeup gain. Gain is smoothed in dB with separate attack and release ("smooth
  branching" detector)
- ✅ Live transfer graph (curve, 1:1 line, threshold, knee, a dot following the music)
  and a gain-reduction meter fed from the audio thread
- ✅ Presets: Gentle, Punchy, Night mode, Voice, Loudness

**Reverb**
- ✅ Freeverb-style stereo reverb (8 damped combs + 4 all-passes per side, delays scaled
  to the sample rate) with amount, room size (decay 0.6 – 5 s), damping, pre-delay
  (0 – 120 ms) and width; a low cut on the reverb input keeps the bass tight
- ✅ A drawing of the reverb's shape: dry sound, pre-delay, early echoes and the tail
  with its decay time (high frequencies fade faster as damping rises)
- ✅ Presets: Small room, Studio, Hall, Plate, Cathedral

**Engine**
- ✅ Balance, stereo width (mid/side, 0–200 %) and mono mix (on the Reverb tab)
- ✅ Soft limiter, transparent below −1 dBFS
- ✅ Ramped gain changes and fixed filter slots, so moving a control does not click;
  idle slots are skipped. Compressor and reverb fade out when switched off and their
  tails finish before processing stops
- 🔜 20/32-band graphic mode

### G. Dynamic Cover Art (real-time visualiser)
- ✅ The album artwork is shown through five vertical panels whose heights follow five
  frequency bands of the music (bass in the centre). The image stays continuous
  across the panels.
- ✅ Three styles, switchable live in Settings → Now Playing without interrupting
  playback: **Classic** (minimal strips, thin white borders, dot level meters),
  **Artwork** (default: frosted-glass panels with ambient light from the cover's
  colours) and **Glow** (glowing borders whose intensity follows loudness; blue,
  white or accent colour).
- ✅ Real audio analysis, no random motion: a Hann-windowed FFT (~46 ms window,
  50 % overlap) runs on the decoded audio inside the DSP stage. Each frame carries
  its presentation time, and the UI shows the frame matching the position you are
  hearing (ExoPlayer's latency-corrected sink position, including Bluetooth
  delay).
- ✅ Analysis runs only while Now Playing shows a dynamic cover (or Neon Pulse lyrics).
  Switching to a plain cover mode restores the normal artwork immediately.
- The analyser doesn't need the microphone permission that Android's built-in
  Visualizer API requires.

### I. Now Playing display modes
- ✅ **Five modes:** **Show Plain Cover**, **Show Dynamic Cover**, **Plain Cover +
  Lyrics**, **Dynamic Cover + Lyrics** and **Lyrics Only**. The main screen stays
  clean: swipe horizontally on the cover/lyrics area to open the Display Mode panel,
  which lists all five with the current one highlighted. Pick one (the panel slides
  back by itself) or swipe back; the system Back gesture also returns. The swipe
  only covers the cover/lyrics area, so vertical lyrics scrolling, the seek bar and
  the buttons are unaffected. The mode can also be set in Settings → Now Playing.
  The screen changes smoothly (the cover resizes, lyrics fade in), and the choice is
  saved and restored after a restart.
- ✅ **Plain Cover + Lyrics** shows the complete artwork (never cropped or stretched)
  in a thin frame tinted from the cover's own colours, with a soft ambient glow,
  slowly drifting particles, a gentle breathing motion and the artwork's colours
  spread behind the top of the screen. The animation pauses with the music.
- ✅ **Auto Hide Player Interface** (default on) in the three lyrics modes: after
  exactly 2 seconds without a touch, everything around the artwork and lyrics fades
  away together — the header (collapse arrow, "playing from", menu), song title,
  artist, heart, format and sample-rate badge, progress bar, playback buttons, the
  shortcut row, and the lyrics source label with its menu. The header slides up,
  the rest slides down. Any touch brings it all back and restarts the countdown.
  Playback and lyrics sync are never interrupted. While a sheet or menu (including
  the lyrics menu) is open, and while TalkBack is on, nothing hides. With the
  setting off the normal layout stays, with everything visible.
- ✅ **Dynamic centring** in Plain Cover + Lyrics and Dynamic Cover + Lyrics: as the
  interface hides, the cover (growing slightly, up to 320 dp) and the lyrics glide
  into one composition centred vertically on the whole screen, with equal space
  above and below and a wider gap between cover and lyrics. On touch they glide back
  to their usual places as the interface returns. Positions are blended frame by
  frame, so there are no jumps; the artwork is never stretched, and lyrics keep
  scrolling in sync throughout. Lyrics Only keeps its layout.

- ✅ **Background per display mode**: in the Display Mode panel (swipe on the
  cover), tap **Background**, or go to Settings → Now Playing → Now Playing
  background. Each of the five modes keeps its own choice:
  **Original** (the default: colours from each song's cover, exactly as before),
  **Dark** (AMOLED black and nine deep shades), **White** (pure white and nine soft
  light shades), **Solid** (18 swatches plus a free colour picker) or **Gradient**
  (12 presets, or two to four colours of your own, four directions and three styles:
  linear, radial and soft glow, with a reverse button). The panel shows a live
  preview card of the mode, and the player behind it changes as you edit; changes
  are saved automatically and survive restarts. **Use for all modes** copies one
  background to every mode, and **Reset to default** returns a mode to Original.
- ✅ **Automatic contrast** on custom backgrounds: title, artist, icons, buttons,
  seek bar, menus and lyrics switch between dark and light (WCAG contrast of at
  least 4.5:1 for text), the accent colour is deepened or lightened to stay visible
  (play button at least 3:1), the status-bar icons follow, and a fixed lyrics colour
  that would vanish on the background is nudged just enough to read. For gradients
  that span very dark and very light colours, a light veil keeps every part
  readable. The floating controls' scrim is drawn from the background itself, so it
  blends into any gradient.

### H. Lyrics
- ✅ **Add lyrics four ways:** online search (LRCLIB), write them yourself, import an
  `.lrc` file, or edit what's there. Delete them any time. Lyrics are saved per song
  in the app's database and found again after a rescan by title and artist.
- ✅ **Matching uses title, artist and duration.** An exact LRCLIB match (within 2 s) is
  saved automatically. Otherwise you choose from the results, which show each
  one's length. If nothing is found the app says so: it never makes up lyrics.
- ✅ **Synced lyrics:** the current line is highlighted and auto-scrolls smoothly,
  following seeks, pauses and song changes. Tap a line to jump there. Scrolling
  yourself pauses auto-scroll for 3 seconds. Enhanced LRC word timestamps
  (`<mm:ss.xx>`) give word-by-word karaoke highlighting.
- ✅ **Timing:** a per-song adjustment (±0.1 s / ±0.5 s steps) for lyrics that run early
  or late, and an editor with **Stamp line** to sync plain lyrics by tapping along.
- ✅ **Lyrics Style Settings** (Settings → Lyrics Style Settings, or the lyrics ⋮ menu):
  display style, font family, size, weight, font colour, active and inactive line
  colours, alignment, line spacing, background, animation speed, highlight effect
  (glow, scale, pill or none) and glow intensity. A live preview with sample text
  shows changes before you tap Apply; settings are saved and apply to every mode
  that shows lyrics.
- ✅ **Seven display styles:** **Karaoke Pro** (each word fills with colour over its own
  timestamp slot), **Social Motion** (one line at a time, words popping in),
  **Cinematic Flow** (large single line with a slow fade), **Smooth Focus** (default:
  the page glides and lines fade with distance from the current one), **Neon Pulse**
  (glowing current line that pulses with the music's loudness from the real-time
  analyser and flashes on each word), **Typewriter** (the current line types
  itself out with a blinking cursor) and **Zoom Motion** (one centred line at a time:
  the new line zooms in as the previous one zooms out and fades, with its own
  transition duration, zoom-in speed and zoom-out speed settings). Lyrics only
  animate every frame while they are on screen.
- ✅ **Lock screen lyrics:** with synced lyrics, the current line replaces the artist in
  the media metadata, so it shows on the lock screen and in the media notification.
  This uses only the public MediaSession API. Limits: Android shows it as plain
  text in its own media controls (no custom fonts or animation), and anything else
  reading the media session (car displays, scrobbler apps) sees the line too. It can
  be turned off in the lyrics studio.
- Privacy: the only network request the app makes is the LRCLIB lyrics lookup, which
  sends the song's title, artist, album and duration to lrclib.net. Turn off
  "Find lyrics automatically" to search only when you tap Search.

### E. Hi-res audio and formats
- ✅ The audio info sheet shows the real decoded codec, sample rate, bit depth (when the
  decoder reports it), channels and bitrate. It also shows the PCM format handed to
  Android, the DSP state and the output device (the confirmed route on Android 13+).
- ✅ MP3, AAC, FLAC, WAV, Ogg Vorbis and Opus use Android's decoders.
- ✅ **APE, WavPack and ALAC** decode with FFmpeg on every phone. The `:ffmpeg` module is
  Media3's `decoder_ffmpeg` (1.5.1) with our changes: `audio/x-ape` and `audio/x-wavpack`
  mappings, the stream parameters passed to those decoders, a trim prefix so seeks inside
  big frames are exact, fewer buffers for APE, and a fix for output growth when one packet
  decodes to many frames. CI builds FFmpeg n6.1.2 (decoders `alac ape wavpack` only, LGPL)
  for arm64-v8a and armeabi-v7a with `ffmpeg/build_ffmpeg.sh` and caches it.
- ✅ Our extractors (`playback/formats`) read APE, WavPack, DSF/DFF and AIFF/AIFF-C. APE and
  WavPack packets match FFmpeg's own demuxer byte for byte, checked against real files.
- ✅ **DSD** is converted in Kotlin (`DsdDecimator`): a 16×decimation-tap Kaiser FIR
  (~100 dB stop band, flat past 20 kHz) evaluated through per-byte lookup tables, to 32-bit
  float at 88.2/96 kHz. Ten seconds of stereo DSD64 take about 60 ms on a desktop JVM.
- ✅ **Music folders** (Settings → Library): document-tree grants, scanned by
  `FolderScanner`, tags from our APEv2/ID3v2 readers, songs stored with negative ids and a
  `contentUri` (Room v4). A file both MediaStore and a folder know comes from the folder.
- Still to do, and the app never claims bit-perfect output:
  - **Bit-perfect USB DAC output** needs Android 14's
    `AudioManager.setPreferredMixerAttributes` (bit-perfect mixer behaviour) and a
    DSP bypass path. Until that exists the app does not claim it.
  - The DSP processes 16-bit PCM, so hi-res sources are reduced to 16-bit when effects
    are on. The info sheet says so.

### F–K. Later phases
- 🔜 **Phase 5:** lyrics embedded in audio tags, plus visualizers (spectrum, bars,
  waveform, circular, particle, neon, minimal)
- 🔜 **Phase 6:** full theme engine (glassmorphism, custom themes, fonts, layouts, button
  and seekbar styles, theme import and export). Home-screen widgets and backup and
  restore are done (sections J and K).
- 🔜 **Phase 7:** Android Auto (move to `MediaLibraryService` with a browse tree),
  Chromecast, headset button mapping, volume-key controls, app shortcuts, CUE sheets
- 🔜 **Phase 8:** tests, profiling, baseline profiles and Play Store release preparation

Already available from Phase 6: 13 colour themes (Premium Dark, Minimal Black, AMOLED
Black, Midnight Purple, Ocean Blue, Sunset, Forest, Crimson, Graphite, Mocha, Soft Light,
Pastel, Sand), a photo theme from the gallery, 15 accent colours, Material You dynamic
colour on Android 12+, album-art-tinted backgrounds on Now Playing, ReplayGain
(track/album/smart), and the interface in English, Bangla and Hindi (English-keyed
tables in `assets/i18n`, looked up through `t()`).

---

## Features that need external services, permissions or hardware

| Feature | Requirement |
|---|---|
| Online lyrics | Done with LRCLIB (free, no API key, community-sourced). Needs the `INTERNET` permission and a network connection. |
| Online artwork and artist images | MusicBrainz plus Cover Art Archive (free, requires a User-Agent and rate limiting) or a commercial API |
| Tag editing | A tag library (for example jaudiotagger) and, on Android 11+, a `MediaStore.createWriteRequest` user confirmation for each file |
| Chromecast | The Google Cast SDK, a receiver app ID and a local HTTP server to stream local files |
| Android Auto | `MediaLibraryService`, `automotive_app_desc.xml` and Google's review for Auto apps |
| Bit-perfect USB | Android 14+ and a USB DAC that supports the bit-perfect mixer behaviour |

---

## Architecture

```
com.resono.player
├── AppContainer.kt          Manual DI container, Application, Coil setup
├── MainActivity.kt          Edge-to-edge host, permission gate, theme
├── domain/model             Song, MusicGroup, settings enums (pure Kotlin)
├── data
│   ├── db                   Room entities, DAOs (library cache, favorites, history, playlists, EQ presets)
│   ├── scanner              MediaStore scanner
│   ├── repo                 LibraryRepository, PlaylistRepository, SettingsRepository, QueueStore
│   ├── backup               BackupManager: ZIP backups and restore with song matching
│   ├── playlist             M3U/PLS/WPL parsing, matching and writing (pure Kotlin, unit-tested)
│   ├── lyrics               LRC parser, result matching (unit-tested) and the LRCLIB client
│   └── artwork              Coil fetcher, custom artwork storage and crop maths (unit-tested)
├── audio
│   ├── dsp                  Biquad design + DspAudioProcessor (Media3 AudioProcessor)
│   ├── AudioEffects.kt      EQ state, presets, persistence
│   └── AudioInfo.kt         Audio path reporting, output device detection
├── widget                   Home-screen widgets: WidgetUpdater, WidgetArt (drawing), WidgetViews (RemoteViews), providers, controls
├── playback
│   ├── PlaybackService.kt   MediaSessionService + ExoPlayer + DSP, resume, sleep timer, error skipping
│   ├── LyricsSessionPlayer.kt  Publishes the current lyric line in the session metadata
│   ├── PlayerConnection.kt  MediaController wrapper exposing StateFlows to the UI
│   └── PlaybackSupport.kt   MediaItem mapping, app events, sleep timer state
└── ui                       Compose screens (MVVM): home, library, search, playlists,
                             settings, player (now playing, display modes, queue, sheets),
                             lyrics, artwork editor, equalizer
```

The playback service and the UI run in the same process and share the
`AppContainer`. The UI controls playback only through a Media3 `MediaController`, the
same path the notification, lock screen, Bluetooth and Android Auto use, so there is
one source of truth for playback state.

## Releases (direct APK download)

The GitHub workflow builds a signed, R8-optimised release APK on every push and
publishes it as a GitHub Release with a fixed asset name, so this link always serves
the newest build:

`https://github.com/Pri9has/NP-Music/releases/latest/download/N-Music.apk`

Signing: on the first run the workflow generates a 4096-bit RSA key, encrypts it with
the `SIGNING_PASSWORD` repository secret (AES-256, PBKDF2) and commits only the
encrypted file (`signing/release.jks.enc`). Later runs decrypt it. Keep the password
safe: without it, future builds can't be signed with the same key, and users would
have to uninstall before updating.

## Before publishing on Google Play
- Add a release signing config and enable Play App Signing
- Write a privacy policy. The app collects nothing; the only data that leaves the phone
  is the song title, artist, album and duration sent to LRCLIB for lyrics lookups.
  The Data safety form is still required.
- Add Room migrations before any schema change, so playlists and history survive updates
- Run the Phase 8 work: UI tests, baseline profiles, a battery and memory pass, and
  accessibility review
