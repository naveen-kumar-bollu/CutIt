# CutIt — Google Play Console Submission Checklist

This guide tracks every step required to publish **CutIt** (`com.cutit.videocutter`) to Google Play.

---

## 1. Signed Release App Bundle (`.aab`)
- **Signing status:** Production `keystore.properties` is **not** stored in this repository. Before building for Play Console, create an upload keystore outside git, back it up securely, and add `keystore.properties` locally (or configure Play App Signing).
- **Build command:** `./gradlew :app:bundleRelease`
- **Version management:** Increment `VERSION_CODE` and update `VERSION_NAME` in `version.properties` before every upload (currently `1` / `1.0.0`).
- **SDK targets:** `compileSdk = 36`, `targetSdk = 36`, `minSdk = 24`, R8 minification & resource shrinking enabled.
- **ABI coverage:** `dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9` publishes `arm64-v8a` and `x86_64` (no 32-bit `armeabi-v7a` / `x86`). Confirm 16 KB page-size alignment in Play Console pre-launch checks.

---

## 2. Privacy Policy
- **Configured in-app URL:** `https://naveen-kumar-bollu.github.io/CutIt/`
- **Source file:** `docs/index.html` (updated December 30, 2026)
- **Action:** Push the updated `docs/index.html` to your GitHub Pages branch (`Settings > Pages > /docs`), confirm the URL loads over HTTPS, and paste it in **Play Console > App content > Privacy policy**.

---

## 3. Data Safety Questionnaire
- **Does your app collect or share any required user data types?** → **No**
- CutIt has **no `INTERNET` permission**, no analytics, no ads, and no cloud uploads; all editing happens strictly offline on-device.

---

## 4. Permissions & Foreground Service Declaration (`MEDIA_PROCESSING`)
- **Storage permissions:** None declared (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` are not used). Media picking uses SAF and Android Photo Picker (`PickVisualMedia`).
- **Optional `WRITE_SETTINGS`:** Used only when a user taps **Set Ringtone / Notification / Alarm** in Export History. An in-app explanation is shown before redirecting to Android Settings.
- **Optional `POST_NOTIFICATIONS`:** Used on Android 13+ for export progress/completion alerts.
- **Foreground service (`FOREGROUND_SERVICE_MEDIA_PROCESSING`):**
  1. Go to **Play Console > App content > Foreground services permissions**.
  2. Select **Media Processing**.
  3. **Justification:** *"CutIt exports and processes local video/audio files in the background using FFmpeg so exports finish reliably when the user leaves the app or locks the screen."*
  4. **Video proof:** Record and attach a short screen video showing an export starting, the app moving to the background, and the persistent progress notification.

---

## 5. Main Store Listing Assets
Prepare and upload under **Grow > Store presence > Main store listing**:
- **App Name** (≤ 30 chars): `CutIt` or `CutIt: Video & Audio Cutter`
- **App Icon:** `512 × 512 px` PNG/JPEG (≤ 1 MB)
- **Feature Graphic:** `1024 × 500 px` PNG/JPEG (≤ 1 MB)
- **Phone Screenshots:** 2–8 screenshots showing Home, Trim/Timeline, Crop & Filters, Logo/Text Overlays, Audio Waveform Trim, and Export options.
- **Short Description** (≤ 80 chars):
  > *Private offline video & audio cutter with lossless trim, overlays, and export.*
- **Full Description** (≤ 4000 chars): Highlight offline privacy, lossless Fast Copy trimming, Precision editing (crop, blur canvas, speed/reverse, filters, logo/text PiP overlays, audio waveform trim, fades, loudness normalize, merge with crossfade), target-size compression, metadata editing, and ringtone export.

---

## 6. Target Audience & Content Rating
- **Target Audience:** Select **13+** (or **18+**).
- **Content Rating:** Complete the questionnaire under **App content > Content ratings** (Utility / Productivity; no user-generated content sharing, ads, or in-app purchases).

---

## 7. Open Source & Font Licensing
- **In-app location:** **Settings > About & Legal > Open Source Licenses** (reads `app/src/main/assets/licenses/{metadata,text}`).
- **Included notices:** AndroidX, Media3, WorkManager, Kotlin, **FFmpegKit Maintained & FFmpeg (full LGPL v2.1 + Apache 2.0 notice)**, and bundled fonts (**Inter**, **Space Grotesk**, **JetBrains Mono** under **SIL Open Font License 1.1**).
- **Before release:** Review codec patent obligations for the countries where you plan to distribute CutIt (e.g., H.264/AAC/MP3), and re-verify license notices whenever dependencies change.

---

## 8. Pre-Release Device QA
- Install the **release-signed `.aab`** (via Internal Testing or `bundletool`) on at least one physical ARM64 phone.
- Verify: Fast Copy trim, multi-part Cut Out, Crop + Blur Canvas, Filters + original comparison, Logo & Text PiP overlays (drag/pinch/timing/export), Audio Waveform trim + Preview + fades, Merge + Crossfade, Target Size compression, GIF export, background export notification (and denied-notification fallback), `WRITE_SETTINGS` ringtone flow, and draft resume after process death.
