# CutIt — Fast, Lossless On-Device Video & Audio Cutter for Android

**CutIt** is a privacy-first Android video & audio editor built around **lossless stream copy** by default. It trims single clips, cuts out multiple unwanted sections, stitches remaining parts together, extracts audio, preserves track metadata/cover art, displays real-time audio waveforms, and sets custom ringtones directly on your device—without re-encoding, uploading, or compressing your media unless you explicitly ask it to.

- **Private by design:** 100% offline, on-device processing. Your media files never leave your phone.
- **Lossless by default:** Zero decoding or re-encoding in Fast Copy mode, giving you near-instant exports at original quality.
- **Video & Audio Support:** Import and edit both video (`MP4`, `MKV`, `MOV`, `WEBM`) and standalone audio files (`MP3`, `WAV`, `M4A`, `AAC`, `OGG`).
- **Open / Share From Anywhere:** Accepts `audio/*` and `video/*` files directly via Android's **Share** and **Open with** menus from Files, WhatsApp, Voice Recorders, or Music Players.
- **Preserves Metadata:** Automatically preserves ID3 tags (Title, Artist, Album, Year, Genre, Cover Art) in exported audio files.
- **Interactive Audio Waveform:** Renders a real-time amplitude waveform display across the timeline for audio files and audio tracks.
- **Multi-Part Cutting:** Mark and remove multiple non-contiguous parts of a video or song (e.g., cut out 2–3 min AND 5–6 min) and stitch the rest into a seamless output clip.
- **Tabbed Export History:** Home screen `History 🕒` button opens a dedicated modal dialog separating **Videos** and **Audios** into independent tabs.
- **One-Tap Ringtone Assignment:** Set your newly trimmed audio clip directly as your default Ringtone, Notification Sound, or Alarm Tone.

---

## Key Features

- **Two Trim Modes (Both Lossless by Default):**
  - **Keep range:** Export only the selected `IN → OUT` segment.
  - **Cut out (Multi-Part Cut & Stitch):** Remove one or **multiple** unwanted sections from anywhere in the video or song and stitch all remaining parts together losslessly.
- **Multi-Cut Management:** Dedicated **Parts to Remove** card displaying interactive cut chips (`Cut #1`, `Cut #2`), one-tap `+ Add Cut`, selection switching, individual deletion (`×`), and `Clear all`.
- **Audio Waveform & Processing:**
  - **Visual Waveform Graph:** Renders amplitude peaks across the timeline so you can spot beats, pauses, and dialogue.
  - **Metadata Preservation:** Copies all ID3 tags and album cover artwork to exported clips.
  - **Native Audio Format Export:** Trimmed audio files save in their native audio container (`MP3`, `WAV`, `M4A`, `AAC`, `OGG`) with zero format errors.
  - **Set as Ringtone 🔔:** Set trimmed audio clips directly as system Ringtone, Notification, or Alarm tone.
  - **Audio Fade In & Fade Out:** Apply smooth volume ramping (1s, 2s, 3s) at start or end.
  - **Volume Booster:** Boost audio gain up to 200% (125%, 150%, 200%).
- **Broad File Format Support:**
  - Video: `MP4`, `MKV`, `MOV`, `WEBM`.
  - Audio: `MP3`, `WAV`, `M4A`, `AAC`, `OGG`.
- **Flexible Export Options (Opt-In Re-Encoding):**
  - **Fast copy (default):** Instant stream copy preserving original video, audio, and metadata.
  - **Precision mode:** Opt-in frame-accurate re-encoding when exact non-keyframe boundaries are required.
  - **Resolution scaling:** Keep **Original (Copy)** by default, or opt in to downscale to **1080p**, **720p**, or **480p**.
- **One-Tap Save + Custom Folder Choice:** Save directly to **`CutIt/Videos`** (or **`CutIt/Music`** for audio) on Android 10+, or pick any folder with **Save to another folder…**.
- **Background Exports & Tabbed History:** Home page `History 🕒` button opens a tabbed dialog separating **Videos** and **Audios** with quick **Open**, **Share**, **Set Ringtone 🔔**, and **Clear finished** actions.

---

## How to Use CutIt

### 1. Open or Share a Video/Audio File
- On the home screen, tap **Select Video File** (or **Select Audio File**) to pick any media file from your device.
- Alternatively, tap **Share** or **Open with** on any audio file (`MP3`, `WAV`, `M4A`, `AAC`, `OGG`) or video file in your Files app, WhatsApp, Voice Recorder, or Gallery to launch **CutIt** directly into the audio/video editor!

---

### 2. Preview & Navigate Playback
- **Transport Bar:**
  - **▶ Play / Ⅱ Pause:** Play or pause preview playback.
  - **Loop / Once:** Loop automatically inside the kept range (or skip over cut sections in *Cut out* mode).
  - **1x (Speed):** Cycle playback speed (`0.5x`, `1x`, `1.5x`, `2x`).
  - **Sound / Muted:** Mute or unmute preview playback.
  - **End 2s / Splice:** Jump 2 seconds before the end of your clip (in *Keep range*) or 2 seconds before a cut point (in *Cut out*) to preview the transition across the cut.

---

### 3. Remove Multiple Parts of a Video or Song (*Multi-Part Cut*)
1. Switch to **Cut out** mode.
2. Adjust the handles or timestamps for your first cut range (e.g., `02:00 – 03:00`).
3. Tap **`+ Add Cut`** inside the **Parts to Remove** card above Fine Controls.
4. Set your second cut range (e.g., `05:00 – 06:00`).
5. **Manage Cuts:** Tap any cut chip (`Cut #1`, `Cut #2`) to select it for editing, tap **`×`** to delete a specific cut, or tap **Clear all** to reset all cuts.
6. Press **Play ▶** to preview—CutIt automatically skips over all red cut sections during preview!

---

### 4. Audio Fade & Volume Boosting
Inside **More options ▼** in the Export panel:
- **Fade In / Fade Out:** Select `1s`, `2s`, or `3s` to smoothly ramp volume at the start/end of custom ringtones or clips.
- **Volume Boost:** Set gain to `125%`, `150%`, or `200%` for quiet recordings.

---

### 5. Export & Set as Ringtone
1. **Choose a Format:** Pick from `MP4`, `MKV`, `MOV`, `WEBM`, `MP3`, `WAV`, `M4A`, `AAC`, or `OGG`.
2. **Save:** Tap **Save to CutIt/Videos** (or **Save to CutIt/Music**).
3. **Set as Ringtone:** Open the **History 🕒** dialog on the top right of the home page, switch to the **Audios** tab, and tap **Set Ringtone 🔔** next to any completed audio clip!

---

## Fast Copy vs. Precision Mode

| Scenario | Processing Used | Speed & Quality |
| --- | --- | --- |
| **Keep range** (default) | Lossless Stream Copy | Instant, 100% original quality |
| **Cut out / Multi-cut** (default) | Lossless Stream Copy + Concat | Very fast, 100% original quality |
| **Audio Trim (`MP3`, `WAV`, `M4A`)** | Lossless Stream Copy + ID3 Copy | Instant, original audio quality & metadata |
| **Audio Fade / Volume Boost** | Audio Filter Re-encode | Fast, smooth volume curves & gain boost |
| **Precision mode** selected | Re-encode | Slower, frame-accurate boundaries |

---

## Requirements & Building from Source

- **Minimum Android Version:** Android 7.0 (API 24)
- **Target / Compile SDK:** Android 16 (API 36)
- **Tech Stack:** Kotlin, Jetpack Compose (Material 3), AndroidX Media3 ExoPlayer, WorkManager, FFmpegKit.

### Build & Test Commands

```bash
# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest
```
