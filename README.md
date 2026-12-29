# Local Share

**Local Share** is an Android phone and **Google TV / Android TV** app for fast, direct Wi-Fi file, folder, media, and APK sharing — with live peer status detection, a built-in file browser, Media3 video & audio player, APK installer, and automatic updates from GitHub Releases.

## Features

- **Google TV & Android Phone Support**
  - Single APK works on both Android phones/tablets and Google TV / Android TV (`LEANBACK_LAUNCHER` + TV banner + full D-pad remote navigation).
- **Live Same-Wi-Fi Detection & Status**
  - Automatically detects open **Local Share** apps on the same Wi-Fi network (via dual UDP broadcast/multicast + Android NSD/mDNS + optional manual IP fallback).
  - Clearly shows whether each device is **Online**, **Waiting to Receive**, **Waiting to Send** (with the exact file/folder name, item count, and size), or **Transferring**.
  - Supports both **Push** (send directly to a device) and **Pull** (grab a file or folder another device staged as *Waiting to Send*).
- **Files & Folders**
  - Send single files, multiple files, or entire recursive folder trees with full subfolder preservation.
  - Built-in **File Browser** with quick categories (*Received*, *Storage*, *Downloads*, *Videos*, *Audio*, *APKs*), multi-select, and storage permission management.
- **Built-in Video & Audio Player**
  - Powered by **AndroidX Media3 (ExoPlayer)** for smooth local playback of videos (MP4, MKV, WebM, MOV, etc.) and audio (MP3, FLAC, WAV, AAC, M4A, OGG, OPUS).
  - Full Google TV remote controls, playback speed selector, video resize mode (Fit / Zoom / Fill), and folder-based audio playlists.
- **APK Sideloading / Installer**
  - Send any `.apk` from your phone to your Google TV (or another Android device) and install it directly inside Local Share with APK metadata preview.
- **Auto-Update from GitHub**
  - Checks `https://api.github.com/repos/tehred5pade/local-share/releases/latest` automatically on startup (and on-demand in **Settings**), downloads the latest APK with progress, and installs the update in-app.

## Installation

1. Download the latest `LocalShare-*.apk` from the [GitHub Releases](https://github.com/tehred5pade/local-share/releases) page.
2. Install on both your Android phone and Google TV.
3. Open **Local Share** on both devices while connected to the same Wi-Fi network.
4. Grant **All Files Access** (to browse device storage) and **Install unknown apps** (to install received APKs and GitHub auto-updates).

## Building from Source

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

To publish a new auto-update release, bump `versionCode` and `versionName` in `app/build.gradle.kts`, push a version tag (e.g. `v1.0.1`), and GitHub Actions will automatically build and attach the APK to a GitHub Release.
