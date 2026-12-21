# 🚀 CutIt - Google Play Console Submission Checklist

This document provides a step-by-step guide to successfully submitting **CutIt Video Cutter** to the Google Play Store.

---

## 1. App Bundle (.aab) File
* **File Location:** `app/release/app-release.aab`
* **File Size:** ~38.3 MB
* **Status:** Signed, minified with R8, and validated.
* **Play Console Action:**
  1. Open [Google Play Console](https://play.google.com/console).
  2. Go to **Production** (or **Internal Testing**) > **Create new release**.
  3. Drag and drop `app-release.aab`.

---

## 2. Privacy Policy (GitHub Pages)
* **Live Privacy Policy URL:** `https://naveen-kumar-bollu.github.io/CutIt/`
* **Play Console Action:**
  1. Navigate to **App content** > **Privacy Policy**.
  2. Paste the URL above.
  3. Click **Save**.

> **Note:** Ensure GitHub Pages is enabled in your GitHub repo settings (**Settings** > **Pages** > Source: `master` branch, `/docs` folder).

---

## 3. Data Safety Questionnaire
* **Play Console Action:**
  1. Go to **App content** > **Data safety**.
  2. **Does your app collect or share any of the required user data types?**  
     👉 Select **No** *(CutIt processes all media strictly offline on-device).*
  3. Save and complete the section.

---

## 4. Foreground Service Declaration (`MEDIA_PROCESSING`)
* **Permission Declared:** `FOREGROUND_SERVICE_MEDIA_PROCESSING`
* **Play Console Action:**
  1. Go to **App content** > **Foreground services permissions**.
  2. Select **Media Processing**.
  3. **Justification Text:**  
     > *"CutIt exports and processes local video/audio files in the background using FFmpeg so the user can continue using their phone while long exports finish without being killed by the Android OS."*
  4. **Video Proof:** Attach a short screen recording showing a video export starting, moving to the background, and the persistent notification displaying progress.

---

## 5. Main Store Listing Assets
Prepare and upload the following graphic assets under **Grow > Store presence > Main store listing**:

* **App Icon:** `512 x 512 px` (PNG or JPEG, up to 1 MB)
* **Feature Graphic:** `1024 x 500 px` (PNG or JPEG, up to 1 MB)
* **Phone Screenshots:** At least 2 screenshots (Max 8) showing the editor and export options.
* **Short Description** (Up to 80 chars):  
  > *Fast, private, and offline video cutter and audio trimmer with lossless export.*
* **Full Description** (Up to 4000 chars):  
  > *Highlight zero cloud uploads, privacy by design, fast FFmpeg stream copy trimming, and multi-format export capabilities (MP4, MKV, MOV, WEBM, MP3, M4A).*

---

## 6. Target Audience & Content Rating
* **Target Audience:** Select **13+** (or 18+ depending on your preference).
* **Content Rating:**
  1. Go to **App content** > **Content ratings**.
  2. Complete the short questionnaire (Select **Utility / Productivity** category).
  3. All answers regarding violence, sexual content, and user-generated content sharing will be **No**.

---

## 7. Open Source Compliance (FFmpeg LGPL)
* **Built-in Compliance:** The app contains a built-in **"Open Source Licenses"** screen accessible via the footer on the home screen.
* **Requirement:** Ensures full compliance with the FFmpeg LGPL software license and Google Play policies.

---

## 8. Diagnostics and Privacy
* **Crash reporting:** Disabled in the app so media-processing errors and file metadata are not uploaded automatically.
* **Before release:** If remote crash reporting is introduced later, document the data collected, obtain any required consent, and remove sensitive media paths/metadata from reports.

---

🎉 **You are ready to submit! Once all sections above show green checkmarks in Play Console, click "Review and rollout release".**
