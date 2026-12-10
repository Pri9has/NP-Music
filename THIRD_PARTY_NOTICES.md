# Third-party notices

N Music is © 2026 Pri9has, all rights reserved (see [LICENSE](LICENSE)). It includes the
open-source components below, each under its own licence. Those licences apply to the
components, not to the rest of the app.

## FFmpeg

- **Used for:** decoding APE, WavPack and ALAC.
- **Version:** n6.1.2, unmodified, built with only the `alac`, `ape` and `wavpack` decoders,
  `libavcodec`, `libavutil` and `libswresample`. No GPL or non-free parts are enabled.
- **Licence:** GNU Lesser General Public License, version 2.1 or later.
  Full text: <https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html>
- **Source:** <https://github.com/FFmpeg/FFmpeg/tree/n6.1.2>
- **How it's built:** [Resono/ffmpeg/build_ffmpeg.sh](Resono/ffmpeg/build_ffmpeg.sh). FFmpeg
  is linked into `libffmpegJNI.so`, a separate library loaded by the app. Everything needed to
  rebuild that library with a different FFmpeg (the JNI code, CMake file and script) is in
  [Resono/ffmpeg](Resono/ffmpeg).

## AndroidX Media3

- **Used for:** playback (ExoPlayer, MediaSession) and, in modified form, the FFmpeg decoder
  module in [Resono/ffmpeg](Resono/ffmpeg) (from `libraries/decoder_ffmpeg` of
  androidx/media 1.5.1; each changed file says what changed).
- **Licence:** Apache License 2.0, <https://www.apache.org/licenses/LICENSE-2.0>

## Other libraries

Jetpack Compose, AndroidX (Room, DataStore, WorkManager, Lifecycle, Navigation, Palette),
Kotlin and kotlinx.coroutines, and Coil are used under the Apache License 2.0.
