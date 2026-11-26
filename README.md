# CutIt — Fast, Lossless On-Device Video Cutter for Android

**CutIt** is a privacy-first Android video trimmer built around **lossless stream copy** by default. It trims clips, cuts out unwanted middle sections, extracts audio, rotates video, and manages tracks directly on your device—without re-encoding, uploading, or compressing your footage unless you explicitly ask it to.

- **Private by design:** 100% offline, on-device processing. Your videos never leave your phone.
- **Lossless by default:** Zero decoding or re-encoding in Fast Copy mode, giving you near-instant exports at original quality.
- **Uncluttered workspace:** Core cutting controls stay front and center; fine nudges, exact timestamps, and advanced export options stay neatly tucked into collapsible panels.

---

## Key Features

- **Two Trim Modes (Both Lossless by Default):**
  - **Keep range:** Export only the selected `IN → OUT` segment.
  - **Cut out middle:** Remove an unwanted section from the middle and stitch the before/after parts together via lossless stream copy (no re-encoding).
- **Keyframe Ticks & Haptic Snap:** Displays subtle keyframe markers under the timeline in Fast Copy mode and gently snaps the `IN` handle with haptic feedback so lossless cuts land cleanly.
- **Flexible Export Options (Opt-In Re-Encoding):**
  - **Fast copy (default):** Instant stream copy preserving original video, audio, and compatible subtitle tracks.
  - **Precision mode:** Opt-in frame-accurate re-encoding when exact non-keyframe boundaries are required.
  - **Resolution scaling:** Keep **Original (Copy)** by default, or opt in to downscale to **1080p**, **720p**, or **480p**.
  - **Container formats:** `MP4`, `MKV`, `MOV`, `WEBM`, and audio-only **`M4A · Audio`** extraction.
  - **Audio, Rotation & Streams:** Mute audio, rotate (`0°`, `90°`, `180°`, `270°`) with live preview, and select individual video, audio, and subtitle streams (showing language and track titles).
- **One-Tap Save + Custom Folder Choice:** Save directly to **`Movies/CutIt`** (or **`Music/CutIt`** for audio) on Android 10+, or pick any folder with **Save to another folder…**.
- **Precision Timeline & Playback:** Pinned video preview with Expand/Compact toggle, playback speed (`0.5x`–`2x`), loop toggle, frame-by-frame stepping, timeline zoom up to `16x`, Undo (up to 25 steps), fine nudge controls, and flexible timecode entry.
- **Background Exports & History:** Exports run via Android WorkManager with live progress notifications, cancellation support, estimated file size, and a **Recent exports** list with quick **Open** and **Share** actions.
- **Open From Anywhere:** Supports Android **Share** and **Open with** intents for video files directly from your Gallery or file manager.

---

## How to Use CutIt

### 1. Open a Video
- Tap **Open a video** on the home screen (or **Change video** in the top-right bar while editing) to select any video from your device.
- Alternatively, share or open a video directly into **CutIt** from your Gallery, Google Photos, or Files app.

---

### 2. Preview & Navigate Playback
The video preview stays pinned at the top of the screen while you scroll through controls.

- **Expand / Compact** (top-right pill on the preview): Toggle between a compact and tall video preview.
- **Playhead Badge** (top-left pill): Displays the current timecode, total duration, and active rotation angle (for example, `↻90°`) when rotated.
- **Transport Bar** (directly below the preview):
  - **▶ Play / Ⅱ Pause:** Play or pause preview playback.
  - **Loop / Once:** Loop automatically inside the kept range (or skip over the cut section in *Cut out middle* mode), or stop at the end.
  - **1x (Speed):** Tap to cycle playback speed through `0.5x`, `1x`, `1.5x`, and `2x`.
  - **Sound / Muted:** Mute or unmute preview playback (this affects preview only; to mute the exported file, see *More options* below).
  - **End 2s / Splice:** Jump 2 seconds before the end of your clip (in *Keep range*) or 2 seconds before the cut point (in *Cut out middle*) to preview how the ending or splice feels.

---

### 3. Choose What to Cut (`Keep range` vs `Cut out middle`)
Above the timeline, choose your trim mode:

- **Keep range:** Keeps everything between the `IN` and `OUT` handles and discards the rest.
- **Cut out middle:** Removes the highlighted middle segment and stitches the remaining start and end parts together.
- **Undo / Reset:** Made an accidental drag? Tap **Undo** (stores up to 25 steps) to revert your last change, or **Reset** to restore the full video range.

---

### 4. Set Your Cut Points on the Timeline
- **Drag the `IN` and `OUT` handles** on the filmstrip timeline to adjust your selection, or tap/drag along the track to scrub the playhead.
- **Keyframe Ticks & Snap:** In *Fast copy* mode, subtle ticks below the timeline mark keyframes. Dragging the `IN` handle near a keyframe gently snaps to it with a subtle haptic tick for clean lossless cuts.
- **Timeline Zoom (`−`, `1x`–`16x`, `+`):** Zoom in on long videos for easier dragging. When zoomed in, **‹** and **›** buttons appear to pan the visible window.
- **Set IN here / Set OUT here** (or **Set cut start / Set cut end**): Pause or scrub to the exact moment you want and tap to snap the boundary right to the current playhead.
- **‹ Prev frame / Next frame ›:** Step backward or forward one frame at a time for exact positioning.

---

### 5. Fine Controls, Exact Timestamps & Frame Strip *(Optional)*
Tap **Fine controls & timestamps** to expand precision tools when you need them:

- **Nudge Step (`0.1s`, `1s`, `5s`, `30s`):** Pick a step size and tap `−` / `+` buttons to nudge **IN**, **OUT**, or the **Preview** playhead cleanly.
- **Exact Timecode Entry:** Type exact start/end times directly. Flexible formats are accepted:
  - Seconds: `15` or `15.5`
  - Minutes & seconds: `01:25` or `01:25.250`
  - Hours, minutes & seconds: `01:02:03.500`
- **Tap a Frame to Jump:** Scroll through extracted preview thumbnails and tap any frame to jump the playhead directly to that timestamp.

---

### 6. Export & Save Your Video (or Audio)
Inside the **Export** card:

1. **Choose a Format:** Pick from compatible container chips (`MP4`, `MKV`, `MOV`, `WEBM`, or `M4A · Audio` to extract just the audio track). Incompatible containers for the selected streams are automatically disabled in Fast Copy mode.
2. **Check the Summary & Estimated Size:** The header displays your active settings (for example, `Lossless copy` or `720p · Muted · 90°`) and an estimated output file size.
3. **Save in One Tap:**
   - Tap **Save to Movies/CutIt** (or **Save audio to Music/CutIt** for `M4A`, or **Cut out & save to Movies/CutIt**) to start immediately with no file-picker dialog on Android 10+.
   - Or tap **Save to another folder…** to choose a custom folder and filename using Android's file picker.
4. **Background Progress:** Exports run in the background with a progress bar and notification. You can tap **Cancel export** at any time.

---

### 7. Advanced Export Settings (`More options`)
Tap **More options ▼** inside the Export card to reveal optional controls:

- **Processing Mode:**
  - **Fast copy (default):** Copies streams directly with zero re-encoding. Fastest speed, original quality, cuts align to keyframe boundaries.
  - **Precision:** Re-encodes the exported range for exact frame-accurate cut points (subtitles are excluded when re-encoding).
- **Resolution:**
  - **Original (Copy):** Keeps original resolution with no re-encoding.
  - **1080p / 720p / 480p:** Opt-in downscaling (automatically re-encodes the video track to fit the selected height while preserving aspect ratio).
- **Audio & Rotation:**
  - **Mute audio:** Strips audio from the exported video.
  - **Rotation (`0°`, `↻ 90°`, `↻ 180°`, `↻ 270°`):** Rotates the video and updates the **live preview immediately** so you can verify orientation before exporting. In Fast Copy mode, rotation is written via lossless display metadata (zero re-encoding).
- **Streams:** Check or uncheck individual **Video**, **Audio**, and **Subtitle** tracks (labeled with track title, language, codec, and stream index).

---

### 8. Manage Recent Exports
The **Recent exports** card (available on both the home screen and below the editor) tracks completed, active, and failed exports with format, duration, and final file size:

- **Open:** Play the exported clip in your preferred video/audio player.
- **Share:** Send the clip directly via Android's share sheet.
- **Cancel:** Stop a currently running export.
- **× / Clear finished:** Remove individual completed entries or clear all finished items from history (your saved media files remain untouched on disk).

---

## Fast Copy vs. Precision Mode

| Scenario | Processing Used | Speed & Quality |
| --- | --- | --- |
| **Keep range** (default) | Lossless Stream Copy | Instant, 100% original quality, keyframe-aligned |
| **Cut out middle** (default) | Lossless Stream Copy + Concat | Very fast, 100% original quality, keyframe-aligned |
| **Extract audio (`M4A`)** (default) | Lossless Stream Copy | Instant, original audio quality |
| **Rotate video** in Fast Copy mode | Lossless Metadata Rotation | Instant, 100% original quality |
| **Precision mode** selected | Re-encode | Slower, frame-accurate boundaries |
| **1080p / 720p / 480p** selected | Re-encode + Scale | Slower, smaller file size at target resolution |

---

## Requirements & Building from Source

- **Minimum Android Version:** Android 7.0 (API 24)
- **Target / Compile SDK:** Android 16 (API 36)
- **One-Tap Gallery Save (`Movies/CutIt` / `Music/CutIt`):** Android 10 (API 29) and newer; older versions automatically use the system file picker.
- **Tech Stack:** Kotlin, Jetpack Compose (Material 3), AndroidX Media3 ExoPlayer, WorkManager, FFmpegKit.

### Build & Test Commands

```bash
# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest
```
