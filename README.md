# tvdash for Android

An Android app for one phone (Pixel 11, Android 17). Plugged into the TV, the TV shows a dashboard and the phone sits under it as a display. Unplugged, the phone is a full touch app. Kotlin and Jetpack Compose on top, Rust underneath.

**Status:** setting up. The app itself hasn't been started.

## Start here

1. [Progress](docs/android-progress.md): where things stand, tools and phone pairing.
2. [External display test app](docs/android-test-app-spec.md): built first, to learn how the phone drives the TV.
3. [Build spec](docs/android/android-build-spec.md): the app, with [screen designs](docs/android/screens/) and [measurements](docs/android/measurements.csv).

The first [plan](docs/android-plan.md) is kept for background. The build spec wins where they differ.

## What's in the repo

| Folder | What it holds |
|---|---|
| `crates/` | Rust: `core` (settings and models), `media` (Plex and Jellyfin), `discover` (TMDB), `widgets` (weather and Leaf), `events` (sports) |
| `assets/` | Service and league logos, the Inter and Open Sans fonts |
| `docs/` | Plan, specs, designs, progress |
| `scripts/` | Environment check and a small test build |

Still to come: `android/` (the Gradle project) and `crates/mobile` (the bridge from Kotlin to Rust).

## The desktop app is separate

The desktop TV app is in [`tvdash`](https://github.com/Wolvie1975/tvdash). This project was split off on 2026-12-27. The five crates were copied from its v1.28.0 (commit `8cab139`), and the docs and scripts from its `development_android` branch (commit `c10888a`), which holds the older history. A fix in one project has to be copied to the other by hand.
