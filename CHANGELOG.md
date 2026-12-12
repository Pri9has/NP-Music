# Changelog

All notable changes to N Music are listed here, newest first.
Download the latest build from the [Releases page](https://github.com/Pri9has/NP-Music/releases/latest).

## [1.9.1] · 2026-12-12

### Changed
- **Display mode has four choices**: Plain Cover, Dynamic Cover, Round Artwork and Lyrics Only.
  - Tick **Show lyrics** under the chosen cover to see synced lyrics below it, instead of
    picking a separate "+ Lyrics" mode.
  - **Round Artwork** now also works without lyrics, large in the middle of the screen.
  - A choice keeps one background, with or without lyrics; backgrounds you set before are kept.
- The Display Mode panel stays open while you choose, so you can tick lyrics and pick a design;
  tap **Done** or swipe back to return to the player.

## [1.9.0] · 2026-12-12

### Added
- **Round Artwork + Lyrics**: a new display mode with the cover in the middle of an animated
  round design, with synced lyrics below.
  - **Turntable**: the cover is the label of a spinning record; the tonearm lowers when you play.
  - **Headphones**, **Sound Wave** and **Instruments**, which move with the music.
- **Five new frame designs** for the cover, next to Glass: **Neon**, **Gallery**,
  **Instant Photo**, **Film Strip** and **Aurora**. All are animated while music plays.
  - Pick one in the Display Mode panel (swipe sideways on the player) or Settings › Now Playing.
- **Plain Cover now has the frame too**, like Plain Cover + Lyrics.
- **Delete from phone**: in every song menu and the player menu, deletes the song's file
  after you confirm (on Android 10 and later Android asks once more).
- **Saved by**: Audio information and Settings › Library › Hidden songs show which app saved
  a file, as Android recorded it.

### Fixed
- **The framed cover's surroundings match your background**: the glow no longer leaves lighter
  bands at the sides, and with a chosen background colour that colour fills the screen.
- **Other apps' backups no longer show up as songs**: files Android lists as audio but that
  hold no sound (such as "AutoBackup", "ManualBackup" or "AutoPlaylist" files saved with a
  ".wav" name) are left out of the library. Real songs are not affected.

## [1.8.1] · 2026-12-11

### Changed
- **Long song titles now scroll** so they can be read in full: in the player, the mini player,
  the Home card and on the song that is playing in lists and the queue.
- **Rating and feedback: once per version.** After rating, the stars you gave stay shown (in the
  rating card and in Settings › Help); after sending feedback, the thank-you stays shown. Both
  open again with the next update.

### Fixed
- **Crossfade no longer pauses for a moment** at the end of a song before the next one comes in.

## [1.8.0] · 2026-12-11

### Added
- **Crossfade** (Settings › Now Playing): the end of a song fades into the start of the next.
  - Choose an overlap from 1 to 12 seconds. The two songs really overlap, with smooth
    equal-power fades, and the next song's position and lyrics stay exact.
  - **Keep albums gapless** (on by default): albums played in order still flow without a gap.
- **Edit tags**: fix a song's title, artist, album, genre, composer, year or track number from
  its ⋮ menu or the Now Playing menu.
  - The changes show everywhere in N Music and are saved in backups. Your music files are
    not changed.
- **Find cover online**: search the iTunes and Deezer catalogues for an album cover and use it
  for the song or its whole album. Only the words you search for are sent.
- **Hide song / Hide folder** in every song menu, for recordings or backups of other apps that
  Android lists as music. **Settings › Library › Hidden songs** shows them again.
- The **rating** now appears as a card on Home, some days after you start using N Music and
  after each update. **Not now** brings it back a few days later.

### Changed
- ReplayGain now switches exactly where each song starts.
- Files in apps' private folders (Android/data, Android/obb) and hidden dot-folders no longer
  join the library.

### Fixed
- The **Send** button of the feedback page was hidden behind the navigation bar.
- Choosing a photo for the **photo theme** always said "Couldn't open that picture". Camera
  photos are now also turned the right way up.

## [1.7.0] · 2026-12-10

### Added
- **ReplayGain** (Settings → Now Playing): songs and albums play at an even loudness.
  - Track, Album, or Smart (album gain while an album plays in order, track gain otherwise).
  - A pre-amp from −6 to +6 dB, and Prevent clipping, which never turns a song past its peak.
  - Reads the tags in MP3, FLAC, Ogg, Opus, M4A/ALAC, APE, WavPack, DSD and AIFF files.
- **Your photo as the theme**: pick a picture from your gallery. The app shows it behind
  everything, takes its accent colour from it, and lets you darken and blur it.
- **Five new themes** (Forest, Crimson, Graphite, Mocha, Sand) and **seven new accent
  colours** (Gold, Teal, Indigo, Peach, Crimson, Lavender, Emerald).
- **বাংলা and हिन्दी**: choose the app's language in Settings → General → Language.
- **Notification buttons** (Settings → General → Notification): put Favourite, Shuffle or
  Repeat (up to two) beside previous, play and next. A shortcut opens the system notification
  settings.
- **Rate N Music**: after you've used the app for a while, it asks once for a star rating.
  You can also rate any time from Settings → Help.
- **Feedback**: write to the developer from inside the app (Settings → Help). Adding your
  email is optional.
- **FAQ** with answers to common questions (Settings → Help).
- **Privacy Policy** and **Terms of use** in Settings → About.

### Changed
- Settings has a new **General** section (Language, Notification, Add a widget) and a new
  **Help** section (FAQ, Feedback, Rate N Music).

## [1.6.0] · 2026-12-10

### Added
- **APE (Monkey's Audio)** plays on every phone, at every compression level, in 8, 16 and 24-bit.
- **DSD (DSF and DFF)**, from DSD64 to DSD512, converted to high-resolution PCM in the app.
  - A clean low-pass filter keeps everything up to 20 kHz and removes DSD's ultrasonic noise.
  - The info sheet shows the source as DSD64, DSD128 and so on.
- **WavPack** plays on every phone, including multichannel and 32-bit float files.
- **AIFF and AIFF-C**, the uncompressed format of Mac and studio libraries.
- **ALAC** (Apple Lossless) now plays on every phone, not only on phones with a built-in decoder.
- **Music folders** (Settings → Library): add the folders that hold these files.
  - Many phones leave APE, WavPack and DSD out of their music list. N Music finds them itself
    and reads their tags and covers.
  - Rescans only open new or changed files.
- Seeking lands on the exact second in APE, WavPack and DSD files too.

### Fixed
- In the FFmpeg decoder we build on, a packet that decodes into many frames could overwrite its
  own audio. This is fixed for every format that uses it.

## [1.5.0] · 2026-12-10

### Added
- **Parametric EQ** (Sound → Equalizer → Parametric):
  - Up to 8 bands, each a Bell, Low shelf, High shelf, Low cut or High cut.
  - Frequency from 20 Hz to 20 kHz, ±15 dB gain, and Q from 0.3 to 12.
  - Shape the sound right on the graph: drag a numbered point, tap empty space to add a
    band, or double-tap a point to flatten it.
  - The live spectrum of what's playing shows behind the curve. Each band's own shape is
    drawn, the selected one highlighted.
  - The band editor has filter-shape icons, frequency/gain/Q sliders with semitone
    nudges, and switches to bypass or remove a band.
  - Seven tuned presets (Flat, Warm, Clarity, Vocal presence, Bass punch, Air, Late night),
    each with a safe preamp, plus your own saved presets.
- **Compressor**:
  - Stereo-linked, with a soft knee.
  - Threshold, ratio, attack, release, knee, and automatic or manual makeup gain.
  - A live graph shows the compressor curve, threshold and knee, with a dot that follows
    the music. A gain-reduction meter shows how hard it is working.
  - Presets: Gentle, Punchy, Night mode, Voice and Loudness.
- **Reverb**:
  - Room size, damping, pre-delay, width and amount.
  - Bass is kept out of the reverb, so low notes stay tight.
  - A graph shows the reverb's shape: dry sound, pre-delay, early echoes and a decay tail
    with its time in seconds.
  - Presets: Small room, Studio, Hall, Plate and Cathedral.
- The live spectrum also shows behind the graphic EQ curve.
- **Update message when you open the app**: when a newer version is out, N Music says so
  right away, with **Update** and **Update later**.
  - It lists what's new, what got better and which bugs were fixed, taken from the
    release notes. Long notes show one line per change; tap a line for the details.
  - It shows your version and the new one, the download size and the release date.
  - **Update later** asks again a day later. A newer release asks right away.
  - If you skipped versions, the notes of each version since yours are shown.
  - Settings → Check for updates shows the same message, and marks an update that's waiting.

### Changed
- The update notification lists the highlights of the new version, and tapping it opens the
  update message instead of starting the download straight away. It no longer repeats a
  release you've already seen in the app.
- Each GitHub release now includes its notes from this changelog.
- The update check remembers GitHub's last answer, so a check that finds nothing new
  downloads nothing and doesn't count against GitHub's request limit.
- The Equalizer screen is now **Sound**, with three tabs: Equalizer, Compressor and Reverb.
  A dot marks each effect that is on, and reset works on the tab you're on.
- Stereo controls (balance, width, mono) moved to the Reverb tab.
- Effects that are switched off fade out instead of stopping dead. The audio thread
  skips filters that aren't in use.

## [1.4.1] · 2026-12-10

### Fixed
- Widgets no longer flicker while a song plays. The background faded out and back in
  every second because the launcher replayed the fade on each progress update.
  Colour changes still fade smoothly, now only when the colours actually change.

### Changed
- Widget progress moves every 2 seconds instead of every second, and only when it has
  changed. Each update is lighter for the home screen, so it uses less battery.

## [1.4.0] · 2026-12-09

### Added
- **Home-screen widgets** in three designs:
  - **Mini Player**: cover, title, artist, a waveform that fills as the song plays,
    and previous, play/pause and next.
  - **Vinyl Spin**: a turntable whose record turns while music plays. The tonearm lifts
    when you pause, and there's a progress bar and a play/pause button.
  - **Compact**: one row with a small cover, title, artist and a play button ringed by
    the song's progress.
- **Widgets follow the Now Playing screen.** They use the background of your current
  display mode:
  - Original takes its colours from each song's cover.
  - Dark, White, Solid and Gradient use the colours and direction you chose.
  - Text, icons and the accent adjust for contrast, like in the player.
  - Background changes cross-fade smoothly.
- Widgets control real playback. Tapping one opens Now Playing, and the dot grid opens the
  Library. They keep showing the last song after the app is closed.
- Battery-friendly widgets:
  - The record spins in the home screen itself, with no work from the app.
  - It stops by itself when the screen is off.
  - Progress moves with a tiny update once a second, and only while playing with the
    screen on.
- **Backup & restore** in Settings:
  - Save your settings, equalizer and saved presets, Now Playing backgrounds, playlists
    (with covers), favourites, listening history, lyrics and custom album covers to one
    file, wherever you like.
  - Restore on this phone or a new one, and choose what to bring back.
  - Songs are found again by their path, title, artist and length, even when the files are
    on another phone.
- **Add a widget** in Settings shows the three widgets and puts one on your home screen.

## [1.3.0] · 2026-12-09

### Added
- **Update notifications**: N Music checks GitHub for a new release when you open it and
  every few hours, and shows a notification when one is out. Tap it to download the new APK.
- **Check for updates** in Settings, under About, with the installed version and build number.
- An **Update notifications** switch in Settings to turn the background check off.

## [1.2.0] · 2026-12-09

### Added
- **Advanced cover crop editor**, laid out like a photo editor with **Crop**, **Rotate** and
  **Perspective** tools:
  - Free, Original, Square, 4:5, 3:4, 3:2, 16:9 and 9:16 shapes.
  - 90° turns, flips and a straighten ruler from −45° to 45°.
  - Vertical and horizontal keystone correction.
  - A live preview of how the cover will look in the player, the mini player and lists.
- **Playback gestures**: double-tap the left or right side of the cover to skip back or
  forward by 5 or 10 seconds, and swipe up or down on the cover to change the volume.
  Each gesture can be turned on or off in Settings.
- **Library shortcut** on the player, between EQ and Queue.
- **Custom playlist covers**, picked from the gallery or from your music's artwork and
  cropped in the cover editor.
- **Add songs from inside a playlist**, using a song picker with search, the A–Z rail,
  multi-select and Select all.
- **Edit order** for playlists: drag songs by their handles to reorder them, or remove them.

### Changed
- "Add to playlist" now skips songs that are already in the playlist and says so.

## [1.1.0] · 2026-12-09

### Added
- **A–Z navigation** rail on All Songs. It supports drag-to-scrub, haptic ticks,
  accent-insensitive letters and a Bengali `অ` group.
- **Fast-scroll bar** with a letter bubble.
- **Cover editor**: long-press the cover on Now Playing to crop it, replace it or
  restore the original.
- **Background per display mode**:
  - Five background types: Original, Dark, White, Solid and Gradient.
  - 12 gradient presets, plus your own gradients with 2–4 colours.
  - Use for all modes, and Reset to default.
- **Automatic contrast**: text, icons and buttons stay readable on any custom background.

## [1.0.0] · 2026-12-08

### Added
- **Dynamic centring**: when the controls hide, the cover and lyrics glide into one
  composition centred on the screen.

### Changed
- **Auto Hide Player Interface** now hides the whole interface after 2 seconds without a
  touch, header included, and brings it back on any touch.

## [0.9.0] · 2026-12-08

### Added
- **Display Mode panel**: swipe sideways on the cover to switch between the five Now
  Playing modes.
- **Plain Cover + Lyrics** mode with a cover-tinted frame, ambient glow and slowly
  drifting particles.
- **Zoom Motion**, the seventh lyrics style.
- **Auto Hide Player Interface** in all three lyrics modes.

## [0.8.0] · 2026-12-08

### Added
- **Five Now Playing display modes**: Plain Cover, Dynamic Cover, Plain Cover + Lyrics,
  Dynamic Cover + Lyrics and Lyrics Only.
- **Custom artwork**: replace a song's cover and crop it.
- **Lyrics Style Settings** with a live preview, and new lyrics styles: Karaoke Pro, Social
  Motion, Cinematic Flow, Smooth Focus, Neon Pulse and Typewriter.

## [0.7.0] · 2026-12-07

### Added
- **Synced lyrics**. Lyrics can come from an LRCLIB search, be typed in, be imported from
  an `.lrc` file or be edited. Word-by-word karaoke works with enhanced LRC.
- Per-song lyrics timing adjustment, and a **Stamp line** editor.
- **Lock-screen lyrics**: the current line is shown in the media notification.

### Fixed
- The search field no longer drops keystrokes.
- Covers always keep their aspect ratio.

## [0.6.0] · 2026-12-07

### Added
- **Dynamic Cover Art**: the album artwork moves to the music. It is drawn as five
  panels driven by a real-time FFT of the audio, in three styles: Classic, Artwork and
  Glow.

## [0.5.x] · 2026-12-07

### Changed
- Renamed the app to **N Music**, with a new launcher icon and notification icon.
- Build and release fixes.

## [0.4.x] · 2026-12-07

### Added
- First release:
  - **Library**: songs, albums, artists, genres, folders and composers.
  - **Player**: queue, gapless playback, speed and pitch, sleep timer and resume.
  - **Resono DSP engine**: a 10-band EQ with 14 presets, bass and treble shelves,
    balance, stereo width and a limiter.
  - **Playlists**: M3U, PLS and WPL import and export.
  - 8 colour themes.
- Signed APKs are now built automatically and published to GitHub Releases.

[1.6.0]: https://github.com/Pri9has/NP-Music/releases/latest
