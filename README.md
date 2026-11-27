# CutIt — Fast, Lossless On-Device Video Cutter for Android

**CutIt** is a privacy-first Android video editor built around **lossless stream copy** by default. It trims single clips, cuts out multiple unwanted sections, stitches remaining parts together, extracts audio, rotates video, and manages streams directly on your device—without re-encoding, uploading, or compressing your footage unless you explicitly ask it to.

- **Private by design:** 100% offline, on-device processing. Your videos never leave your phone.
- **Lossless by default:** Zero decoding or re-encoding in Fast Copy mode, giving you near-instant exports at original quality.
- **Multi-Part Cutting:** Mark and remove multiple non-contiguous parts of a video (e.g., cut out 2–3 min AND 5–6 min) and stitch the rest into a seamless output clip.
- **Modern, Centered Workspace:** Centered hero selection card, feature highlight badges, and clean collapsible panels for fine controls and timestamps.

---

## Key Features

- **Two Trim Modes (Both Lossless by Default):**
  - **Keep range:** Export only the selected `IN → OUT` segment.
  - **Cut out (Multi-Part Cut & Stitch):** Remove one or **multiple** unwanted sections from anywhere in the video and stitch all remaining parts together losslessly.
- **Multi-Cut Management:** Dedicated **Parts to Remove** card displaying interactive cut chips (`Cut #1`, `Cut #2`), one-tap `+ Add Cut`, selection switching, individual deletion (`×`), and `Clear all`.
- **Keyframe Ticks & Haptic Snap:** Displays subtle keyframe markers under the timeline in Fast Copy mode and gently snaps handles with haptic feedback for clean, keyframe-aligned cuts.
- **Automated Cut Preview Skipping:** ExoPlayer preview playback automatically skips over all marked cut regions in real-time so you can hear and see the continuous stitched video.
- **Flexible Export Options (Opt-In Re-Encoding):**
  - **Fast copy (default):** Instant stream copy preserving original video, audio, and compatible subtitle tracks.
  - **Precision mode:** Opt-in frame-accurate re-encoding when exact non-keyframe boundaries are required.
  - **Resolution scaling:** Keep **Original (Copy)** by default, or opt in to downscale to **1080p**, **720p**, or **480p**.
  - **Container formats:** `MP4`, `MKV`, `MOV`, `WEBM`, and audio-only **`M4A · Audio`** extraction.
  - **Audio, Rotation & Streams:** Mute audio, rotate (`0°`, `90°`, `180°`, `270°`) with live preview, and select individual video, audio, and subtitle streams (showing language and track titles).
- **One-Tap Save + Custom Folder Choice:** Save directly to **`Movies/CutIt`** (or **`Music/CutIt`** for audio) on Android 10+, or pick any folder with **Save to another folder…**.
- **Precision Timeline & Playback:** Pinned video preview with Expand/Compact toggle, playback speed (`0.5x`–`2x`), loop toggle, frame-by-frame stepping, Undo (up to 25 steps), fine nudge controls, and flexible timecode entry.
- **Background Exports & History:** Exports run via Android WorkManager with live progress notifications, cancellation support, estimated file size, and a **Recent exports** list with quick **Open** and **Share** actions.
- **Open From Anywhere:** Supports Android **Share** and **Open with** intents for video files directly from your Gallery or file manager.

---

## How to Use CutIt

### 1. Open a Video
- Tap **Open Video File** on the centered home screen hero card (or **Change video** in the top-right bar while editing) to select any video from your device.
- Alternatively, share or open a video directly into **CutIt** from your Gallery, Google Photos, or Files app.

---

### 2. Preview & Navigate Playback
The video preview stays pinned at the top of the screen while you scroll through controls.

- **Expand / Compact** (top-right pill on the preview): Toggle between a compact and tall video preview.
- **Playhead Badge** (top-left pill): Displays current timecode, total duration, and active rotation angle.
- **Transport Bar** (directly below the preview):
  - **▶ Play / Ⅱ Pause:** Play or pause preview playback.
  - **Loop / Once:** Loop automatically inside the kept range (or skip over cut sections in *Cut out* mode), or stop at the end.
  - **1x (Speed):** Compact button to cycle playback speed (`0.5x`, `1x`, `1.5x`, `2x`).
  - **Sound / Muted:** Mute or unmute preview playback.
  - **End 2s / Splice:** Jump 2 seconds before the end of your clip (in *Keep range*) or 2 seconds before a cut point (in *Cut out*) to preview the transition across the cut.

---

### 3. Choose What to Cut (`Keep range` vs `Cut out`)
Above the timeline, choose your trim mode:

- **Keep range:** Keeps everything between the `IN` and `OUT` handles and discards the rest.
- **Cut out:** Removes highlighted cut segments and stitches all remaining parts together.
- **Undo / Reset:** Made an accidental drag? Tap **Undo** (stores up to 25 steps) to revert your last change, or **Reset** to restore the full video range.

---

### 4. Remove Multiple Parts of a Video (*Multi-Part Cut*)
1. Switch to **Cut out** mode.
2. Adjust the handles or timestamps for your first cut range (e.g., `02:00 – 03:00`). The section turns red on the timeline.
3. Tap **`+ Add Cut`** inside the **Parts to Remove** card above Fine Controls.
4. Set your second cut range (e.g., `05:00 – 06:00`).
5. **Manage Cuts:** Tap any cut chip (`Cut #1`, `Cut #2`) to select it for editing, tap **`×`** to delete a specific cut, or tap **Clear all** to reset all cuts.
6. Press **Play ▶** to preview your video—CutIt automatically skips over all red cut sections during preview!

---

### 5. Set Cut Points & Frame Stepping
- **Drag the `IN` and `OUT` handles** on the filmstrip timeline to adjust your selection, or tap/drag along the track to scrub the playhead.
- **Keyframe Ticks & Snap:** In *Fast copy* mode, subtle ticks below the timeline mark keyframes. Dragging near a keyframe gently snaps to it with a subtle haptic tick for clean, lossless cuts.
- **Set IN here / Set OUT here** (or **Set cut start / Set cut end**): Snap boundary right to the current playhead.
- **‹ Prev frame / Next frame ›:** Step backward or forward one frame at a time.

---

### 6. Fine Controls & Exact Timestamps *(Optional)*
Tap **Fine controls & timestamps** to expand precision tools when you need them:

- **Nudge Step (`0.1s`, `1s`, `5s`, `30s`):** Pick a step size and tap `−` / `+` buttons to nudge **IN**, **OUT**, or the **Preview** playhead cleanly.
- **Exact Timecode Entry:** Type exact start/end times directly (`15`, `01:25`, or `01:02:03.500`).
- **Tap a Frame to Jump:** Scroll through extracted preview thumbnails and tap any frame to jump the playhead directly to that timestamp.

---

### 7. Export & Save Your Video (or Audio)
Inside the **Export** card:

1. **Choose a Format:** Pick from compatible container chips (`MP4`, `MKV`, `MOV`, `WEBM`, or `M4A · Audio` to extract just the audio track).
2. **Check Summary & Estimated Size:** Displays active settings and estimated output file size.
3. **Save in One Tap:**
   - Tap **Save to Movies/CutIt** (or **Save audio to Music/CutIt** for `M4A`) to start immediately on Android 10+.
   - Or tap **Save to another folder…** to choose a custom folder and filename.
4. **Background Progress:** Exports run via WorkManager with live progress notifications and cancellation support.

---

### 8. Advanced Export Settings (`More options`)
Tap **More options ▼** inside the Export card:

- **Processing Mode:**
  - **Fast copy (default):** Copies streams directly with zero re-encoding.
  - **Precision:** Re-encodes the exported range for exact frame-accurate cut points.
- **Resolution:** **Original (Copy)**, **1080p**, **720p**, or **480p**.
- **Audio & Rotation:** Mute audio, rotate (`0°`, `↻ 90°`, `↻ 180°`, `↻ 270°`) with immediate live preview.
- **Streams:** Select or deselect individual **Video**, **Audio**, and **Subtitle** tracks.

---

### 9. Manage Recent Exports
The **Recent exports** card tracks completed, active, and failed exports:

- **Open:** Play the exported clip in your preferred player.
- **Share:** Send the clip via Android's share sheet.
- **Cancel:** Stop a running export.
- **× / Clear finished:** Clear finished entries from history.

---

## Fast Copy vs. Precision Mode

| Scenario | Processing Used | Speed & Quality |
| --- | --- | --- |
| **Keep range** (default) | Lossless Stream Copy | Instant, 100% original quality, keyframe-aligned |
| **Cut out / Multi-cut** (default) | Lossless Stream Copy + Concat | Very fast, 100% original quality, keyframe-aligned |
| **Extract audio (`M4A`)** (default) | Lossless Stream Copy | Instant, original audio quality |
| **Rotate video** in Fast Copy mode | Lossless Metadata Rotation | Instant, 100% original quality |
| **Precision mode** selected | Re-encode | Slower, frame-accurate boundaries |
| **1080p / 720p / 480p** selected | Re-encode + Scale | Slower, target resolution |

---

## Requirements & Building from Source

- **Minimum Android Version:** Android 7.0 (API 24)
- **Target / Compile SDK:** Android 16 (API 36)
- **One-Tap Gallery Save (`Movies/CutIt` / `Music/CutIt`):** Android 10 (API 29) and newer.
- **Tech Stack:** Kotlin, Jetpack Compose (Material 3), AndroidX Media3 ExoPlayer, WorkManager, FFmpegKit.

### Build & Test Commands

```bash
# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest
```
