# TH Player

**TH Player** is a free, open-source Android video player by **Techhelperz**, inspired by the features people love in classic players like MX Player — built from scratch with AndroidX Media3 (ExoPlayer). It is an original app and is not affiliated with MX Player or Amazon.

📣 **Telegram channel:** https://t.me/techmalayalamz
▶️ **YouTube / Instagram:** @tech_helperz

## Download

Get the latest APK from the [Releases](../../releases) page, or from the **Actions** tab (latest *Build APK* run → `TH-Player-APK` artifact).

## Features

- 📁 Video library with folders, search, sorting (date / name / size / duration) and recent videos
- 🎬 Plays local videos and network streams — MP4, MKV, WebM, MOV, HLS (`.m3u8`), DASH and more
- 🔗 Open stream URL and open file from storage
- 💬 Subtitle track selection + external subtitles (`.srt`, `.vtt`, `.ass`)
- 🎧 Audio track selection
- ⏩ Playback speed 0.25x – 3.0x
- 📐 Aspect ratio: Fit / Fill / Zoom
- 👆 Gestures: double-tap to seek ±10s, swipe for seek, volume and brightness
- 🔒 Controls lock (kids lock)
- 🖼️ Picture-in-picture (PiP)
- 🎵 Background play
- ⏰ Sleep timer
- 🔁 Repeat (one / all) and shuffle playlist
- ↩️ Resume playback from where you stopped, with progress in the video list
- 📱 Bottom bar: Local, Music, Live, Folder and Me, with MX-style folder icons
- 📺 **Live TV** — free, official live channels (incl. Asianet News Malayalam), with search and categories; the channel list updates online from the Techhelperz helperzplaylist, with a built-in fallback list
- 📻 **Radio** — Malayalam Akashvani (All India Radio / Prasar Bharati) stations incl. FM Rainbow Kochi, with play/pause and next/previous
- ⚙️ Settings with ☀️ Day mode / 🌙 Night mode / follow system
- ▦ View types: list view, grid view and small cards view
- 🎵 Built-in music player with search, shuffle and repeat
- 🔍 Black search box with grey text
- 🌙 Dark, clean interface with Techhelperz colours
- ℹ️ About screen with Telegram channel link

## Changelog

### v1.3.0
- Added **Live** tab: Live TV + Radio in one screen with search and category filters
- Live TV plays free official HLS channels in the built-in player (channel list fetched from helperzplaylist at runtime, built-in fallback included)
- Radio plays Malayalam Akashvani (All India Radio) stations with an in-app player bar
- Live streams no longer save/resume playback position

### v1.2.0
- Bottom bar (Local | Music | Folder | Me), MX-style folder icons, top-spacing fix

## Build

Requirements: JDK 17 and Gradle 8.9 (or Android Studio).

```bash
gradle assembleDebug
```

The APK is created at `app/build/outputs/apk/debug/app-debug.apk`.
Every push to `main` also builds the APK automatically with GitHub Actions, and pushing a tag like `v1.0.0` publishes a GitHub Release with the APK attached.

## Tech

- Kotlin, AndroidX, Material 3
- AndroidX Media3 ExoPlayer (HLS + DASH)
- Minimum Android: 8.0 (API 26)

## License

MIT — see [LICENSE](LICENSE). AndroidX Media3 is licensed under Apache License 2.0.
