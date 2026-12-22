# AHK TV

A native Android live-TV player for Android 8.0+ built with Kotlin and AndroidX Media3 (ExoPlayer).

## Scope
- Live television streams only. No VOD, movies, series, music, accounts, or advertising.
- HLS and MPEG-DASH playback.
- Adaptive quality by default; manual resolution choices are derived from tracks exposed by the active stream.
- Media3 playback controls include audio and subtitle track selection when supplied by the stream.
- Picture-in-picture, full screen, local favorites, and search by channel/country/category.
- Remote channel guide at `channels.json`; channels are accepted only when both a stream URL and an official-source reference are present.

## Channel verification policy
Only free, legal streams published by official broadcasters or free-to-air sources may be listed. A channel must be tested before it is published. Unverified streams are deliberately excluded; an empty guide is preferable to presenting unauthorized or broken links as working.

## Build
JDK 17 and Android SDK 35:
```bash
gradle assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`

GitHub Actions builds on every push to `main` and publishes the debug APK to the repository's `latest` prerelease.

## Remote catalog schema
Each channel item has `name`, `logo`, `country`, `category`, `url`, `format`, `resolutions`, `officialSource`, and `lastCheckDate`.
