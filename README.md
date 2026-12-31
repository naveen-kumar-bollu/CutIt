# CutIt — On-Device Video & Audio Cutter for Android

**CutIt** is a privacy-first Android video and audio editor built around **lossless stream copy** by default, with optional frame-accurate precision editing. Everything runs **100% offline on your device** — no `INTERNET` permission, no accounts, no ads, and no cloud uploads.

---

## Features

- **Trim & Multi-Part Cut Out:** Keep a single `IN → OUT` range or remove multiple unwanted sections and stitch the remaining clips together, with **Undo/Redo**, **Set IN/OUT**, **Split at playhead**, timeline zoom, and keyframe snapping.
- **Crop & Blur Canvas:** Visual crop editor with aspect presets (`Free`, `1:1`, `9:16`, `16:9`, `4:3`) and blurred background canvas framing (`Original`, `1:1`, `9:16`).
- **Color Filters & Adjustments:** Live preview of brightness, contrast, saturation, horizontal/vertical flip, and quick filter presets, plus press-and-hold **Original** comparison.
- **Speed & Reverse:** Adjust playback/export speed (`0.25×`–`2.0×`) and reverse video/audio on export.
- **Audio Mixing & Waveform Trim:** Add external music/audio tracks with a full-song waveform trimmer, **Preview / Stop** auditioning, mix or replace modes, per-track volume, **Start in video** offset, fade-in/fade-out, and **Normalize loudness**.
- **Merge Clips:** Concatenate multiple videos or audios with reorderable clips, per-clip trimming/cropping, and optional **Crossfade** transitions.
- **Logo & Text PiP Overlays:** Add PNG/WebP/JPEG logos via the zero-permission Android Photo Picker and styled text titles (`Clean`, `Shadow`, `Boxed`, 5 colors), drag and pinch directly on the video preview, snap to corners, adjust size/opacity, and set visibility timing. Works in both video and GIF exports.
- **Flexible Export & Compression:**
  - **Fast copy** (default lossless stream copy) or **Precision** (re-encode)
  - Video (`MP4`, `MKV`, `MOV`, `WEBM`), animated **`GIF`**, and audio (`MP3`, `M4A`, `WAV`, `AAC`, `OGG`)
  - Resolution presets, **Target size** compression (e.g., WhatsApp 16 MB), YouTube 1080p preset, and collapsible MP3/M4A **Track info** (Title/Artist/Album) editor with preserved cover art
  - Save directly to `CutIt/Videos` or `CutIt/Music`, or pick a custom folder via SAF
- **Drafts, History & Ringtones:** Auto-saved drafts on the Home screen, searchable **Export History** separated by Videos and Audios, PNG frame snapshot capture, and optional **Set as Ringtone / Notification / Alarm**.
- **Customizable Appearance:** Light/Dark/System theme, optional Material You dynamic colors, and font settings (**System**, **Inter**, **Space Grotesk**, plus optional monospace labels/timecodes).

---

## Privacy & Permissions

- **Zero storage permissions:** Uses the Android Photo Picker and Storage Access Framework (SAF).
- **Offline only:** Does not declare `INTERNET` permission.
- **Optional permissions:** `POST_NOTIFICATIONS` (export progress alerts on Android 13+) and `WRITE_SETTINGS` (only when setting a default ringtone/notification/alarm tone).
- **Legal & Licenses:** App version, Privacy Policy link, and Open Source Licenses (including FFmpegKit Maintained & FFmpeg LGPL v2.1+ notice and SIL OFL 1.1 notices for bundled fonts) are inside **Settings > About & Legal**.

---

## Tech Stack & Build

- **Min SDK:** 24 (Android 7.0) · **Target/Compile SDK:** 36 (Android 16)
- **Stack:** Kotlin, Jetpack Compose (Material 3), AndroidX Media3 ExoPlayer, WorkManager, FFmpegKit Maintained (`dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9`, LGPL configuration; `arm64-v8a` & `x86_64`).

```bash
# Build debug APK
./gradlew :app:assembleDebug

# Run unit tests
./gradlew :app:testDebugUnitTest

# Refresh release OSS dependency list
./gradlew :app:releaseOssLicensesTask

# Build signed release bundle (requires local keystore.properties)
./gradlew :app:bundleRelease
```

See [PLAY_STORE_SUBMISSION_CHECKLIST.md](PLAY_STORE_SUBMISSION_CHECKLIST.md) and [docs/RELEASE_CHECKLIST.md](docs/RELEASE_CHECKLIST.md) for Play Store publishing steps.
