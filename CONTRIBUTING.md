# Contributing

Thanks for helping improve N Music! Bug reports, ideas and pull requests are all welcome.

## Reporting a bug

Open a [bug report](https://github.com/Pri9has/NP-Music/issues/new?template=bug_report.yml)
and include:

- the app version (Settings → About, or the release you installed)
- your phone model and Android version
- the steps that make the problem happen, and what you expected instead
- a screenshot or screen recording, if you can

## Suggesting a feature

Open a [feature request](https://github.com/Pri9has/NP-Music/issues/new?template=feature_request.yml).
Describe the problem the feature solves, not only the feature itself.

## Pull requests

1. Fork the repository and create a branch from `main`.
2. Open the `Resono` folder in Android Studio (Ladybug or newer, JDK 17).
3. Keep changes focused: one fix or feature per pull request.
4. Run the unit tests before you push:
   ```bash
   cd Resono
   ./gradlew testDebugUnitTest
   ```
5. Describe what you changed and how you tested it.

### Code style

- Kotlin with Jetpack Compose, following the
  [Kotlin coding conventions](https://kotlinlang.org/docs/coding-conventions.html).
- UI code lives in `ui/`, playback in `playback/`, audio processing in `audio/` and
  storage in `data/`.
- Pure logic (maths, parsing, matching) goes in plain Kotlin classes with unit tests.

By contributing, you agree to the terms in [LICENSE](LICENSE).
